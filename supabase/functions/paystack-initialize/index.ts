import { createClient } from "npm:@supabase/supabase-js@2";
import {
  authenticateUser,
  corsHeaders,
  type CreateUserClientFn,
  initializePaystackTransaction,
  jsonResponse,
  type SupabaseAdminLike,
} from "../_shared/paystack.ts";

export interface InitializeDeps {
  createUserClient: CreateUserClientFn;
  supabaseAdmin: SupabaseAdminLike;
  paystackSecretKey: string;
  fetchImpl?: typeof fetch;
  now?: () => number;
}

export function createHandler(deps: InitializeDeps) {
  return async (req: Request): Promise<Response> => {
    if (req.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: corsHeaders });
    }
    if (req.method !== "POST") {
      return jsonResponse({ error: "Method not allowed" }, 405);
    }

    const { user, error: authError } = await authenticateUser(
      req,
      deps.createUserClient,
    );
    if (!user) {
      return jsonResponse({ error: authError ?? "Unauthorized" }, 401);
    }

    let body: { order_id?: unknown; callback_url?: unknown };
    try {
      body = await req.json();
    } catch {
      return jsonResponse({ error: "Invalid JSON body" }, 400);
    }

    const orderId = Number(body?.order_id);
    if (!Number.isInteger(orderId) || orderId <= 0) {
      return jsonResponse({ error: "Valid order_id is required" }, 400);
    }

    const callbackUrl =
      typeof body?.callback_url === "string" && body.callback_url.trim() !== ""
        ? body.callback_url.trim()
        : undefined;

    const { data: order, error: orderError } = await deps.supabaseAdmin
      .from("orders")
      .select(
        "id, customer_id, payment_method, payment_status, status, total_pesewas",
      )
      .eq("id", orderId)
      .maybeSingle();

    if (orderError) {
      return jsonResponse({ error: "Failed to load order" }, 500);
    }
    if (!order) {
      return jsonResponse({ error: "Order not found" }, 404);
    }
    if (order.customer_id !== user.id) {
      return jsonResponse({ error: "Forbidden: not order owner" }, 403);
    }
    if (order.payment_method !== "momo") {
      return jsonResponse(
        { error: "Order payment_method must be momo" },
        400,
      );
    }
    if (
      !["pending_payment", "payment_failed"].includes(order.status) ||
      order.payment_status === "paid"
    ) {
      return jsonResponse(
        { error: "Order is not awaiting mobile money payment" },
        400,
      );
    }
    if (!Number.isInteger(order.total_pesewas) || order.total_pesewas <= 0) {
      return jsonResponse({ error: "Invalid order total" }, 400);
    }

    const timestamp = (deps.now ?? Date.now)();
    const reference = `CHOW-${order.id}-${timestamp}`;

    const { error: insertError } = await deps.supabaseAdmin
      .from("payments")
      .insert({
        order_id: order.id,
        customer_id: user.id,
        provider: "paystack",
        channel: "mobile_money",
        reference,
        amount_pesewas: order.total_pesewas,
        currency: "GHS",
        status: "initialized",
      })
      .select("id, reference")
      .single();

    if (insertError) {
      return jsonResponse({ error: "Failed to create payment record" }, 500);
    }

    const email =
      user.email && user.email.trim().length > 0
        ? user.email.trim()
        : `customer-${user.id}@chowdash.app`;

    try {
      const initialized = await initializePaystackTransaction(
        {
          email,
          amountPesewas: order.total_pesewas,
          reference,
          channels: ["mobile_money"],
          metadata: {
            order_id: order.id,
            customer_id: user.id,
          },
          callbackUrl,
        },
        deps.paystackSecretKey,
        deps.fetchImpl,
      );

      const { error: updateError } = await deps.supabaseAdmin
        .from("payments")
        .update({
          authorization_url: initialized.authorization_url,
          access_code: initialized.access_code,
          provider_payload: initialized.raw,
        })
        .eq("reference", reference);

      if (updateError) {
        return jsonResponse(
          { error: "Failed to persist Paystack authorization details" },
          500,
        );
      }

      return jsonResponse(
        {
          authorization_url: initialized.authorization_url,
          access_code: initialized.access_code,
          reference: initialized.reference,
        },
        200,
      );
    } catch (err) {
      await deps.supabaseAdmin
        .from("payments")
        .update({
          status: "failed",
          provider_payload: {
            error: err instanceof Error ? err.message : String(err),
          },
        })
        .eq("reference", reference);

      return jsonResponse(
        {
          error:
            err instanceof Error
              ? err.message
              : "Failed to initialize Paystack transaction",
        },
        502,
      );
    }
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
