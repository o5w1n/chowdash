import { createClient } from "npm:@supabase/supabase-js@2";
import {
  authenticateUser,
  corsHeaders,
  type CreateUserClientFn,
  jsonResponse,
  type SupabaseAdminLike,
  validatePaystackCharge,
  verifyPaystackTransaction,
} from "../_shared/paystack.ts";

export interface VerifyDeps {
  createUserClient: CreateUserClientFn;
  supabaseAdmin: SupabaseAdminLike;
  paystackSecretKey: string;
  fetchImpl?: typeof fetch;
}

export function createHandler(deps: VerifyDeps) {
  return async (req: Request): Promise<Response> => {
    if (req.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders });
    }
    if (req.method !== "POST" && req.method !== "GET") {
      return jsonResponse({ error: "Method not allowed" }, 405);
    }

    const { user, error: authError } = await authenticateUser(
      req,
      deps.createUserClient,
    );
    if (!user) {
      return jsonResponse({ error: authError ?? "Unauthorized" }, 401);
    }

    let reference = "";
    if (req.method === "GET") {
      reference =
        new URL(req.url).searchParams.get("reference")?.trim() ?? "";
    } else {
      try {
        const body = await req.json();
        reference =
          typeof body?.reference === "string" ? body.reference.trim() : "";
      } catch {
        return jsonResponse({ error: "Invalid JSON body" }, 400);
      }
    }

    if (!reference) {
      return jsonResponse({ error: "Payment reference is required" }, 400);
    }

    const { data: payment, error: paymentError } = await deps.supabaseAdmin
      .from("payments")
      .select(
        "id, order_id, customer_id, reference, amount_pesewas, currency, status",
      )
      .eq("reference", reference)
      .maybeSingle();

    if (paymentError) {
      return jsonResponse({ error: "Failed to load payment" }, 500);
    }
    if (!payment) {
      return jsonResponse({ error: "Payment reference not found" }, 404);
    }
    if (payment.customer_id !== user.id) {
      return jsonResponse({ error: "Forbidden: not payment owner" }, 403);
    }

    if (payment.status === "success") {
      const { data: order, error: orderError } = await deps.supabaseAdmin
        .from("orders")
        .select("*")
        .eq("id", payment.order_id)
        .maybeSingle();

      if (orderError) {
        return jsonResponse({ error: "Failed to load order" }, 500);
      }
      return jsonResponse({ verified: true, status: "success", order }, 200);
    }

    let txData;
    try {
      txData = await verifyPaystackTransaction(
        reference,
        deps.paystackSecretKey,
        deps.fetchImpl,
      );
    } catch (err) {
      return jsonResponse(
        {
          error:
            err instanceof Error
              ? err.message
              : "Failed to verify Paystack transaction",
        },
        502,
      );
    }

    if (txData.status !== "success") {
      return jsonResponse(
        { verified: false, status: txData.status },
        200,
      );
    }

    const check = validatePaystackCharge(txData, payment.amount_pesewas);
    if (!check.ok) {
      return jsonResponse({ error: check.reason }, 400);
    }

    const { data: confirmedOrder, error: rpcError } = await deps.supabaseAdmin
      .rpc("internal_confirm_momo_payment", {
        p_reference: reference,
        p_payload: txData,
      });

    if (rpcError) {
      return jsonResponse(
        { error: rpcError.message ?? "Failed to confirm payment" },
        500,
      );
    }

    return jsonResponse(
      {
        verified: true,
        status: "success",
        order: confirmedOrder,
      },
      200,
    );
  };
}

if (import.meta.main) {
  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const supabaseAnonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
  const supabaseServiceRoleKey =
    Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  const paystackSecretKey = Deno.env.get("PAYSTACK_SECRET_KEY") ?? "";

  const supabaseAdmin = createClient(supabaseUrl, supabaseServiceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const handler = createHandler({
    createUserClient: (authHeader: string) =>
      createClient(supabaseUrl, supabaseAnonKey, {
        auth: { persistSession: false, autoRefreshToken: false },
        global: { headers: { Authorization: authHeader } },
      }),
    supabaseAdmin,
    paystackSecretKey,
  });

  Deno.serve(handler);
}
