import { createClient } from "npm:@supabase/supabase-js@2";
import {
  jsonResponse,
  type SupabaseAdminLike,
  validatePaystackCharge,
  verifyPaystackSignature,
} from "../_shared/paystack.ts";

export interface WebhookDeps {
  supabaseAdmin: SupabaseAdminLike;
  paystackSecretKey: string;
}

export function createHandler(deps: WebhookDeps) {
  return async (req: Request): Promise<Response> => {
    if (req.method !== "POST") {
      return jsonResponse({ error: "Method not allowed" }, 405, false);
    }

    const rawBody = await req.text();
    const signature = req.headers.get("x-paystack-signature");
    const isValidSignature = await verifyPaystackSignature(
      rawBody,
      signature,
      deps.paystackSecretKey,
    );
    if (!isValidSignature) {
      return jsonResponse({ error: "Invalid Paystack signature" }, 401, false);
    }

    let payload: Record<string, unknown>;
    try {
      const parsed = JSON.parse(rawBody);
      if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
        return jsonResponse({ error: "Invalid webhook payload" }, 400, false);
      }
      payload = parsed as Record<string, unknown>;
    } catch {
      return jsonResponse({ error: "Invalid JSON payload" }, 400, false);
    }

    const event = payload.event;
    if (event !== "charge.success" && event !== "charge.failed") {
      return jsonResponse({ received: true, ignored: true }, 200, false);
    }

    const data = payload.data as
      | { reference?: unknown; amount?: unknown; currency?: unknown }
      | undefined;
    const reference =
      typeof data?.reference === "string" ? data.reference.trim() : "";
    if (!reference) {
      return jsonResponse({ error: "Missing payment reference" }, 400, false);
    }

    const { data: payment, error: paymentError } = await deps.supabaseAdmin
      .from("payments")
      .select("id, order_id, reference, amount_pesewas, currency, status")
      .eq("reference", reference)
      .maybeSingle();

    if (paymentError) {
      return jsonResponse({ error: "Failed to load payment" }, 500, false);
    }
    if (!payment) {
      return jsonResponse(
        { received: true, ignored: true, reason: "unknown_reference" },
        200,
        false,
      );
    }

    if (event === "charge.success") {
      const check = validatePaystackCharge(data ?? {}, payment.amount_pesewas);
      if (!check.ok) {
        return jsonResponse({ error: check.reason }, 400, false);
      }

      if (payment.status === "success") {
        return jsonResponse({ received: true, duplicate: true }, 200, false);
      }

      const { error: rpcError } = await deps.supabaseAdmin.rpc(
        "internal_confirm_momo_payment",
        {
          p_reference: reference,
          p_payload: payload,
        },
      );
      if (rpcError) {
        return jsonResponse(
          { error: rpcError.message ?? "Failed to confirm payment" },
          500,
          false,
        );
      }

      return jsonResponse({ received: true, status: "confirmed" }, 200, false);
    }

    // event === "charge.failed"
    if (payment.status === "success" || payment.status === "failed") {
      return jsonResponse({ received: true, duplicate: true }, 200, false);
    }

    const { error: rpcError } = await deps.supabaseAdmin.rpc(
      "internal_fail_momo_payment",
      {
        p_reference: reference,
        p_payload: payload,
      },
    );
    if (rpcError) {
      return jsonResponse(
        { error: rpcError.message ?? "Failed to record payment failure" },
        500,
        false,
      );
    }

    return jsonResponse({ received: true, status: "failed" }, 200, false);
  };
}

if (import.meta.main) {
  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const supabaseServiceRoleKey =
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  const paystackSecretKey = Deno.env.get("PAYSTACK_SECRET_KEY") ?? "";

  const supabaseAdmin = createClient(supabaseUrl, supabaseServiceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const handler = createHandler({
    supabaseAdmin,
    paystackSecretKey,
  });

  Deno.serve(handler);
}
