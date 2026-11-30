import { assertEquals } from "jsr:@std/assert@1";
import { createHandler as createInitializeHandler } from "./paystack-initialize/index.ts";
import { createHandler as createVerifyHandler } from "./paystack-verify/index.ts";
import { createHandler as createWebhookHandler } from "./paystack-webhook/index.ts";

interface MockOrderRow {
  id: number;
  customer_id: string;
  payment_method: string;
  payment_status: string;
  status: string;
  total_pesewas: number;
}

interface MockPaymentRow {
  id: number;
  order_id: number;
  customer_id: string;
  provider: string;
  channel: string;
  reference: string;
  amount_pesewas: number;
  currency: string;
  status: string;
  authorization_url?: string | null;
  access_code?: string | null;
  provider_payload?: unknown;
}

interface MockDbState {
  orders: MockOrderRow[];
  payments: MockPaymentRow[];
  rpcCalls: Array<{ fn: string; params: Record<string, unknown> }>;
  nextPaymentId: number;
}

function createMockSupabaseAdmin(initial?: Partial<MockDbState>) {
  const state: MockDbState = {
    orders: initial?.orders ?? [],
    payments: initial?.payments ?? [],
    rpcCalls: [],
    nextPaymentId: initial?.nextPaymentId ?? 1,
  };

  function getRows(table: string): Record<string, unknown>[] {
    if (table === "orders") return state.orders as unknown as Record<string, unknown>[];
    if (table === "payments") return state.payments as unknown as Record<string, unknown>[];
    throw new Error(`Unexpected table: ${table}`);
  }

  const client = {
    from(table: string) {
      return {
        select(_cols?: string) {
          const filters: Array<[string, unknown]> = [];
          const builder = {
            eq(col: string, val: unknown) {
              filters.push([col, val]);
              return builder;
            },
            maybeSingle() {
              const rows = getRows(table).filter((r) =>
                filters.every(([c, v]) => r[c] === v)
              );
              return Promise.resolve({ data: rows[0] ?? null, error: null });
            },
            single() {
              const rows = getRows(table).filter((r) =>
                filters.every(([c, v]) => r[c] === v)
              );
              if (rows.length === 0) {
                return Promise.resolve({
                  data: null,
                  error: { message: "Row not found" },
                });
              }
              return Promise.resolve({ data: rows[0], error: null });
            },
          };
          return builder;
        },
        insert(payload: Record<string, unknown>) {
          const row = {
            id: state.nextPaymentId++,
            ...payload,
          } as unknown as MockPaymentRow;
          if (table === "payments") {
            state.payments.push(row);
          }
          return {
            select(_cols?: string) {
              return {
                single() {
                  return Promise.resolve({ data: row, error: null });
                },
              };
            },
          };
        },
        update(patch: Record<string, unknown>) {
          const filters: Array<[string, unknown]> = [];
          const builder = {
            eq(col: string, val: unknown) {
              filters.push([col, val]);
              const rows = getRows(table).filter((r) =>
                filters.every(([c, v]) => r[c] === v)
              );
              for (const row of rows) {
                Object.assign(row, patch);
              }
              return Promise.resolve({ data: rows, error: null });
            },
          };
          return builder;
        },
      };
    },
    rpc(fn: string, params?: Record<string, unknown>) {
      const resolvedParams = params ?? {};
      state.rpcCalls.push({ fn, params: resolvedParams });
      const payment = state.payments.find(
        (p) => p.reference === resolvedParams.p_reference,
      );
      const order = payment
        ? state.orders.find((o) => o.id === payment.order_id)
        : undefined;

      if (fn === "internal_confirm_momo_payment" && payment && order) {
        payment.status = "success";
        order.status = "placed";
        order.payment_status = "paid";
      } else if (fn === "internal_fail_momo_payment" && payment && order) {
        payment.status = "failed";
        order.status = "payment_failed";
        order.payment_status = "failed";
      }

      return Promise.resolve({ data: order ?? null, error: null });
    },
  };

  return { client, state };
}

function createMockUserClientFactory(user: { id: string; email?: string } | null) {
  return (authHeader: string) => ({
    auth: {
      getUser: (jwt?: string) => {
        const expectedToken = authHeader.replace(/^Bearer\s+/i, "").trim();
        assertEquals(typeof jwt, "string");
        assertEquals((jwt ?? "").length > 0, true);
        assertEquals(jwt, expectedToken);
        return Promise.resolve({
          data: { user },
          error: user ? null : { message: "Invalid JWT" },
        });
      },
    },
  });
}

async function signBody(secret: string, body: string): Promise<string> {
  const encoder = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-512" },
    false,
    ["sign"],
  );
  const sigBuffer = await crypto.subtle.sign("HMAC", key, encoder.encode(body));
  return Array.from(new Uint8Array(sigBuffer))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

// ============================================================================
// paystack-initialize tests
// ============================================================================

Deno.test("handleInitialize rejects unauthenticated calls with 401", async () => {
  const { client } = createMockSupabaseAdmin();
  const handler = createInitializeHandler({
    createUserClient: createMockUserClientFactory(null),
    supabaseAdmin: client,
    paystackSecretKey: "sk_test_123",
  });

  const resNoHeader = await handler(
    new Request("http://localhost/paystack-initialize", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ order_id: 1 }),
    }),
  );
  assertEquals(resNoHeader.status, 401);

  const resBadUser = await handler(
    new Request("http://localhost/paystack-initialize", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer bad-token",
      },
      body: JSON.stringify({ order_id: 1 }),
    }),
  );
  assertEquals(resBadUser.status, 401);
});

Deno.test("handleInitialize rejects non-owner (403), non-momo (400), and non-pending (400) orders", async () => {
  const { client } = createMockSupabaseAdmin({
    orders: [
      {
        id: 1,
        customer_id: "other-user",
        payment_method: "momo",
        payment_status: "pending",
        status: "pending_payment",
        total_pesewas: 3500,
      },
      {
        id: 2,
        customer_id: "user-1",
        payment_method: "cod",
        payment_status: "pending",
        status: "placed",
        total_pesewas: 3500,
      },
      {
        id: 3,
        customer_id: "user-1",
        payment_method: "momo",
        payment_status: "paid",
        status: "placed",
        total_pesewas: 3500,
      },
    ],
  });

  const handler = createInitializeHandler({
    createUserClient: createMockUserClientFactory({
      id: "user-1",
      email: "student@ug.edu.gh",
    }),
    supabaseAdmin: client,
    paystackSecretKey: "sk_test_123",
  });

  const nonOwnerRes = await handler(
    new Request("http://localhost/paystack-initialize", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer valid",
      },
      body: JSON.stringify({ order_id: 1 }),
    }),
  );
  assertEquals(nonOwnerRes.status, 403);

  const codRes = await handler(
    new Request("http://localhost/paystack-initialize", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer valid",
      },
      body: JSON.stringify({ order_id: 2 }),
    }),
  );
  assertEquals(codRes.status, 400);

  const alreadyPlacedRes = await handler(
    new Request("http://localhost/paystack-initialize", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer valid",
      },
      body: JSON.stringify({ order_id: 3 }),
    }),
  );
  assertEquals(alreadyPlacedRes.status, 400);
});

Deno.test("handleInitialize creates CHOW payment row and calls Paystack with GHS, mobile_money, and exact total_pesewas", async () => {
  const { client, state } = createMockSupabaseAdmin({
    orders: [
      {
        id: 42,
        customer_id: "user-1",
        payment_method: "momo",
        payment_status: "failed",
        status: "payment_failed",
        total_pesewas: 5700,
      },
    ],
  });

  const paystackRequests: Array<{ url: string; body: Record<string, unknown> }> =
    [];

  const mockFetch: typeof fetch = async (input, init) => {
    const url = typeof input === "string" ? input : input.toString();
    const body = JSON.parse(String(init?.body ?? "{}"));
    paystackRequests.push({ url, body });

    return new Response(
      JSON.stringify({
        status: true,
        message: "Authorization URL created",
        data: {
          authorization_url: "https://checkout.paystack.com/xyz123",
          access_code: "access_xyz123",
          reference: body.reference,
        },
      }),
      { status: 200, headers: { "Content-Type": "application/json" } },
    );
  };

  const handler = createInitializeHandler({
    createUserClient: createMockUserClientFactory({
      id: "user-1",
      email: "ama@example.com",
    }),
    supabaseAdmin: client,
    paystackSecretKey: "sk_test_123",
    fetchImpl: mockFetch,
    now: () => 1700000000000,
  });

  const res = await handler(
    new Request("http://localhost/paystack-initialize", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer valid-jwt",
      },
      body: JSON.stringify({ order_id: 42 }),
    }),
  );

  assertEquals(res.status, 200);
  const json = await res.json();
  assertEquals(json, {
    authorization_url: "https://checkout.paystack.com/xyz123",
    access_code: "access_xyz123",
    reference: "CHOW-42-1700000000000",
  });

  assertEquals(paystackRequests.length, 1);
  assertEquals(
    paystackRequests[0].url,
    "https://api.paystack.co/transaction/initialize",
  );
  assertEquals(paystackRequests[0].body.amount, 5700);
  assertEquals(paystackRequests[0].body.currency, "GHS");
  assertEquals(paystackRequests[0].body.channels, ["mobile_money"]);
  assertEquals(paystackRequests[0].body.reference, "CHOW-42-1700000000000");

  assertEquals(state.payments.length, 1);
  assertEquals(state.payments[0].order_id, 42);
  assertEquals(state.payments[0].amount_pesewas, 5700);
  assertEquals(state.payments[0].currency, "GHS");
  assertEquals(state.payments[0].authorization_url, "https://checkout.paystack.com/xyz123");
  assertEquals(state.payments[0].access_code, "access_xyz123");
});

Deno.test("handleInitialize returns 502 and marks payment failed when Paystack initialize fails", async () => {
  const { client, state } = createMockSupabaseAdmin({
    orders: [
      {
        id: 43,
        customer_id: "user-1",
        payment_method: "momo",
        payment_status: "pending",
        status: "pending_payment",
        total_pesewas: 4900,
      },
    ],
  });

  const handler = createInitializeHandler({
    createUserClient: createMockUserClientFactory({
      id: "user-1",
      email: "ama@example.com",
    }),
    supabaseAdmin: client,
    paystackSecretKey: "sk_test_123",
    fetchImpl: async () =>
      new Response(
        JSON.stringify({ status: false, message: "Paystack gateway error" }),
        { status: 500, headers: { "Content-Type": "application/json" } },
      ),
    now: () => 1700000000999,
  });

  const res = await handler(
    new Request("http://localhost/paystack-initialize", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer valid-jwt",
      },
      body: JSON.stringify({ order_id: 43 }),
    }),
  );

  assertEquals(res.status, 502);
  assertEquals(state.payments.length, 1);
  assertEquals(state.payments[0].reference, "CHOW-43-1700000000999");
  assertEquals(state.payments[0].status, "failed");
});

// ============================================================================
// paystack-webhook tests
// ============================================================================

Deno.test("handleWebhook returns 401 on invalid signature", async () => {
  const { client, state } = createMockSupabaseAdmin();
  const handler = createWebhookHandler({
    supabaseAdmin: client,
    paystackSecretKey: "sk_test_webhook_secret",
  });

  const res = await handler(
    new Request("http://localhost/paystack-webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-paystack-signature": "bad-signature",
      },
      body: JSON.stringify({
        event: "charge.success",
        data: { reference: "CHOW-1-1", amount: 5000, currency: "GHS" },
      }),
    }),
  );

  assertEquals(res.status, 401);
  assertEquals(state.rpcCalls.length, 0);
});

Deno.test("handleWebhook invokes internal_confirm_momo_payment on valid charge.success", async () => {
  const secret = "sk_test_webhook_secret";
  const { client, state } = createMockSupabaseAdmin({
    orders: [
      {
        id: 10,
        customer_id: "user-1",
        payment_method: "momo",
        payment_status: "pending",
        status: "pending_payment",
        total_pesewas: 4200,
      },
    ],
    payments: [
      {
        id: 1,
        order_id: 10,
        customer_id: "user-1",
        provider: "paystack",
        channel: "mobile_money",
        reference: "CHOW-10-1700000000000",
        amount_pesewas: 4200,
        currency: "GHS",
        status: "initialized",
      },
    ],
  });

  const payload = {
    event: "charge.success",
    data: {
      reference: "CHOW-10-1700000000000",
      amount: 4200,
      currency: "GHS",
      status: "success",
    },
  };
  const rawBody = JSON.stringify(payload);
  const signature = await signBody(secret, rawBody);

  const handler = createWebhookHandler({
    supabaseAdmin: client,
    paystackSecretKey: secret,
  });

  const res = await handler(
    new Request("http://localhost/paystack-webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-paystack-signature": signature,
      },
      body: rawBody,
    }),
  );

  assertEquals(res.status, 200);
  assertEquals(state.rpcCalls.length, 1);
  assertEquals(state.rpcCalls[0].fn, "internal_confirm_momo_payment");
  assertEquals(state.rpcCalls[0].params.p_reference, "CHOW-10-1700000000000");
});

Deno.test("handleWebhook rejects charge.success with wrong amount or currency without confirming", async () => {
  const secret = "sk_test_webhook_secret";
  const { client, state } = createMockSupabaseAdmin({
    payments: [
      {
        id: 1,
        order_id: 10,
        customer_id: "user-1",
        provider: "paystack",
        channel: "mobile_money",
        reference: "CHOW-10-1700000000000",
        amount_pesewas: 4200,
        currency: "GHS",
        status: "initialized",
      },
    ],
  });

  const handler = createWebhookHandler({
    supabaseAdmin: client,
    paystackSecretKey: secret,
  });

  const wrongAmountBody = JSON.stringify({
    event: "charge.success",
    data: {
      reference: "CHOW-10-1700000000000",
      amount: 100,
      currency: "GHS",
    },
  });
  const resAmount = await handler(
    new Request("http://localhost/paystack-webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-paystack-signature": await signBody(secret, wrongAmountBody),
      },
      body: wrongAmountBody,
    }),
  );
  assertEquals(resAmount.status, 400);
  assertEquals(state.rpcCalls.length, 0);

  const wrongCurrencyBody = JSON.stringify({
    event: "charge.success",
    data: {
      reference: "CHOW-10-1700000000000",
      amount: 4200,
      currency: "NGN",
    },
  });
  const resCurrency = await handler(
    new Request("http://localhost/paystack-webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-paystack-signature": await signBody(secret, wrongCurrencyBody),
      },
      body: wrongCurrencyBody,
    }),
  );
  assertEquals(resCurrency.status, 400);
  assertEquals(state.rpcCalls.length, 0);
});

Deno.test("handleWebhook invokes internal_fail_momo_payment on charge.failed", async () => {
  const secret = "sk_test_webhook_secret";
  const { client, state } = createMockSupabaseAdmin({
    orders: [
      {
        id: 11,
        customer_id: "user-1",
        payment_method: "momo",
        payment_status: "pending",
        status: "pending_payment",
        total_pesewas: 2500,
      },
    ],
    payments: [
      {
        id: 2,
        order_id: 11,
        customer_id: "user-1",
        provider: "paystack",
        channel: "mobile_money",
        reference: "CHOW-11-1700000000000",
        amount_pesewas: 2500,
        currency: "GHS",
        status: "initialized",
      },
    ],
  });

  const rawBody = JSON.stringify({
    event: "charge.failed",
    data: {
      reference: "CHOW-11-1700000000000",
      amount: 2500,
      currency: "GHS",
      gateway_response: "Insufficient funds",
    },
  });
  const handler = createWebhookHandler({
    supabaseAdmin: client,
    paystackSecretKey: secret,
  });

  const res = await handler(
    new Request("http://localhost/paystack-webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-paystack-signature": await signBody(secret, rawBody),
      },
      body: rawBody,
    }),
  );

  assertEquals(res.status, 200);
  assertEquals(state.rpcCalls.length, 1);
  assertEquals(state.rpcCalls[0].fn, "internal_fail_momo_payment");
  assertEquals(state.rpcCalls[0].params.p_reference, "CHOW-11-1700000000000");
});

Deno.test("handleWebhook returns 200 on duplicate and ignored events without re-triggering RPCs", async () => {
  const secret = "sk_test_webhook_secret";
  const { client, state } = createMockSupabaseAdmin({
    orders: [
      {
        id: 12,
        customer_id: "user-1",
        payment_method: "momo",
        payment_status: "paid",
        status: "placed",
        total_pesewas: 3000,
      },
    ],
    payments: [
      {
        id: 3,
        order_id: 12,
        customer_id: "user-1",
        provider: "paystack",
        channel: "mobile_money",
        reference: "CHOW-12-1700000000000",
        amount_pesewas: 3000,
        currency: "GHS",
        status: "success",
      },
    ],
  });

  const handler = createWebhookHandler({
    supabaseAdmin: client,
    paystackSecretKey: secret,
  });

  const dupBody = JSON.stringify({
    event: "charge.success",
    data: {
      reference: "CHOW-12-1700000000000",
      amount: 3000,
      currency: "GHS",
    },
  });
  const dupRes = await handler(
    new Request("http://localhost/paystack-webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-paystack-signature": await signBody(secret, dupBody),
      },
      body: dupBody,
    }),
  );
  assertEquals(dupRes.status, 200);

  const ignoredBody = JSON.stringify({
    event: "transfer.success",
    data: { reference: "TRF-999" },
  });
  const ignoredRes = await handler(
    new Request("http://localhost/paystack-webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-paystack-signature": await signBody(secret, ignoredBody),
      },
      body: ignoredBody,
    }),
  );
  assertEquals(ignoredRes.status, 200);
  assertEquals(state.rpcCalls.length, 0);
});

Deno.test("handleWebhook returns 200 on unknown reference and duplicate charge.failed without invoking RPCs", async () => {
  const secret = "sk_test_webhook_secret";
  const { client, state } = createMockSupabaseAdmin({
    payments: [
      {
        id: 4,
        order_id: 13,
        customer_id: "user-1",
        provider: "paystack",
        channel: "mobile_money",
        reference: "CHOW-13-1700000000000",
        amount_pesewas: 2800,
        currency: "GHS",
        status: "failed",
      },
    ],
  });

  const handler = createWebhookHandler({
    supabaseAdmin: client,
    paystackSecretKey: secret,
  });

  const unknownBody = JSON.stringify({
    event: "charge.success",
    data: {
      reference: "CHOW-999-1700000000000",
      amount: 2800,
      currency: "GHS",
    },
  });
  const unknownRes = await handler(
    new Request("http://localhost/paystack-webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-paystack-signature": await signBody(secret, unknownBody),
      },
      body: unknownBody,
    }),
  );
  assertEquals(unknownRes.status, 200);
  assertEquals((await unknownRes.json()).reason, "unknown_reference");

  const dupFailedBody = JSON.stringify({
    event: "charge.failed",
    data: {
      reference: "CHOW-13-1700000000000",
      amount: 2800,
      currency: "GHS",
    },
  });
  const dupFailedRes = await handler(
    new Request("http://localhost/paystack-webhook", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-paystack-signature": await signBody(secret, dupFailedBody),
      },
      body: dupFailedBody,
    }),
  );
  assertEquals(dupFailedRes.status, 200);
  assertEquals((await dupFailedRes.json()).duplicate, true);
  assertEquals(state.rpcCalls.length, 0);
});

// ============================================================================
// paystack-verify tests
// ============================================================================

Deno.test("handleVerify rejects unauthenticated calls (401) and unknown references (404)", async () => {
  const { client, state } = createMockSupabaseAdmin();

  const unauthHandler = createVerifyHandler({
    createUserClient: createMockUserClientFactory(null),
    supabaseAdmin: client,
    paystackSecretKey: "sk_test_123",
  });

  const noHeaderRes = await unauthHandler(
    new Request("http://localhost/paystack-verify", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ reference: "CHOW-1-1" }),
    }),
  );
  assertEquals(noHeaderRes.status, 401);

  const badJwtRes = await unauthHandler(
    new Request("http://localhost/paystack-verify", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer bad-jwt",
      },
      body: JSON.stringify({ reference: "CHOW-1-1" }),
    }),
  );
  assertEquals(badJwtRes.status, 401);

  const authHandler = createVerifyHandler({
    createUserClient: createMockUserClientFactory({ id: "user-1" }),
    supabaseAdmin: client,
    paystackSecretKey: "sk_test_123",
  });
  const notFoundRes = await authHandler(
    new Request("http://localhost/paystack-verify", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer valid-jwt",
      },
      body: JSON.stringify({ reference: "CHOW-MISSING-1" }),
    }),
  );
  assertEquals(notFoundRes.status, 404);
  assertEquals(state.rpcCalls.length, 0);
});

Deno.test("handleVerify rejects unowned references with 403", async () => {
  const { client, state } = createMockSupabaseAdmin({
    payments: [
      {
        id: 1,
        order_id: 20,
        customer_id: "owner-user",
        provider: "paystack",
        channel: "mobile_money",
        reference: "CHOW-20-1700000000000",
        amount_pesewas: 4000,
        currency: "GHS",
        status: "initialized",
      },
    ],
  });

  const handler = createVerifyHandler({
    createUserClient: createMockUserClientFactory({
      id: "attacker-user",
      email: "attacker@example.com",
    }),
    supabaseAdmin: client,
    paystackSecretKey: "sk_test_123",
  });

  const res = await handler(
    new Request("http://localhost/paystack-verify", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer valid",
      },
      body: JSON.stringify({ reference: "CHOW-20-1700000000000" }),
    }),
  );

  assertEquals(res.status, 403);
  assertEquals(state.rpcCalls.length, 0);
});

Deno.test("handleVerify calls internal_confirm_momo_payment only on status === 'success', GHS, and exact amount match", async () => {
  const baseOrders: MockOrderRow[] = [
    {
      id: 21,
      customer_id: "user-1",
      payment_method: "momo",
      payment_status: "pending",
      status: "pending_payment",
      total_pesewas: 6100,
    },
  ];
  const basePayments: MockPaymentRow[] = [
    {
      id: 1,
      order_id: 21,
      customer_id: "user-1",
      provider: "paystack",
      channel: "mobile_money",
      reference: "CHOW-21-1700000000000",
      amount_pesewas: 6100,
      currency: "GHS",
      status: "initialized",
    },
  ];

  // Case 1: Paystack returns pending/abandoned -> does NOT confirm
  {
    const { client, state } = createMockSupabaseAdmin({
      orders: structuredClone(baseOrders),
      payments: structuredClone(basePayments),
    });
    const handler = createVerifyHandler({
      createUserClient: createMockUserClientFactory({ id: "user-1" }),
      supabaseAdmin: client,
      paystackSecretKey: "sk_test_123",
      fetchImpl: async () =>
        new Response(
          JSON.stringify({
            status: true,
            data: {
              status: "abandoned",
              currency: "GHS",
              amount: 6100,
              reference: "CHOW-21-1700000000000",
            },
          }),
          { status: 200 },
        ),
    });

    const res = await handler(
      new Request("http://localhost/paystack-verify", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer valid",
        },
        body: JSON.stringify({ reference: "CHOW-21-1700000000000" }),
      }),
    );
    assertEquals(res.status, 200);
    const json = await res.json();
    assertEquals(json.verified, false);
    assertEquals(state.rpcCalls.length, 0);
  }

  // Case 2a: Paystack returns success but wrong currency -> 400 and does NOT confirm
  {
    const { client, state } = createMockSupabaseAdmin({
      orders: structuredClone(baseOrders),
      payments: structuredClone(basePayments),
    });
    const handler = createVerifyHandler({
      createUserClient: createMockUserClientFactory({ id: "user-1" }),
      supabaseAdmin: client,
      paystackSecretKey: "sk_test_123",
      fetchImpl: async () =>
        new Response(
          JSON.stringify({
            status: true,
            data: {
              status: "success",
              currency: "NGN",
              amount: 6100,
              reference: "CHOW-21-1700000000000",
            },
          }),
          { status: 200 },
        ),
    });

    const res = await handler(
      new Request("http://localhost/paystack-verify", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer valid",
        },
        body: JSON.stringify({ reference: "CHOW-21-1700000000000" }),
      }),
    );
    assertEquals(res.status, 400);
    assertEquals(state.rpcCalls.length, 0);
  }

  // Case 2b: Paystack returns success + GHS but wrong integer amount -> 400 and does NOT confirm
  {
    const { client, state } = createMockSupabaseAdmin({
      orders: structuredClone(baseOrders),
      payments: structuredClone(basePayments),
    });
    const handler = createVerifyHandler({
      createUserClient: createMockUserClientFactory({ id: "user-1" }),
      supabaseAdmin: client,
      paystackSecretKey: "sk_test_123",
      fetchImpl: async () =>
        new Response(
          JSON.stringify({
            status: true,
            data: {
              status: "success",
              currency: "GHS",
              amount: 100,
              reference: "CHOW-21-1700000000000",
            },
          }),
          { status: 200 },
        ),
    });

    const res = await handler(
      new Request("http://localhost/paystack-verify", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer valid",
        },
        body: JSON.stringify({ reference: "CHOW-21-1700000000000" }),
      }),
    );
    assertEquals(res.status, 400);
    assertEquals(state.rpcCalls.length, 0);
  }

  // Case 3: Paystack returns success + GHS + exact amount -> calls internal_confirm_momo_payment
  {
    const { client, state } = createMockSupabaseAdmin({
      orders: structuredClone(baseOrders),
      payments: structuredClone(basePayments),
    });
    const handler = createVerifyHandler({
      createUserClient: createMockUserClientFactory({ id: "user-1" }),
      supabaseAdmin: client,
      paystackSecretKey: "sk_test_123",
      fetchImpl: async () =>
        new Response(
          JSON.stringify({
            status: true,
            data: {
              status: "success",
              currency: "GHS",
              amount: 6100,
              reference: "CHOW-21-1700000000000",
            },
          }),
          { status: 200 },
        ),
    });

    const res = await handler(
      new Request("http://localhost/paystack-verify", {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Authorization: "Bearer valid",
        },
        body: JSON.stringify({ reference: "CHOW-21-1700000000000" }),
      }),
    );
    assertEquals(res.status, 200);
    const json = await res.json();
    assertEquals(json.verified, true);
    assertEquals(json.status, "success");
    assertEquals(state.rpcCalls.length, 1);
    assertEquals(state.rpcCalls[0].fn, "internal_confirm_momo_payment");
    assertEquals(
      state.rpcCalls[0].params.p_reference,
      "CHOW-21-1700000000000",
    );
  }
});

Deno.test("handleVerify supports GET ?reference=... and payment.status === 'success' idempotent fast-path without calling Paystack", async () => {
  const { client, state } = createMockSupabaseAdmin({
    orders: [
      {
        id: 22,
        customer_id: "user-1",
        payment_method: "momo",
        payment_status: "paid",
        status: "placed",
        total_pesewas: 7500,
      },
    ],
    payments: [
      {
        id: 5,
        order_id: 22,
        customer_id: "user-1",
        provider: "paystack",
        channel: "mobile_money",
        reference: "CHOW-22-1700000000000",
        amount_pesewas: 7500,
        currency: "GHS",
        status: "success",
      },
    ],
  });

  let fetchCalled = false;
  const handler = createVerifyHandler({
    createUserClient: createMockUserClientFactory({ id: "user-1" }),
    supabaseAdmin: client,
    paystackSecretKey: "sk_test_123",
    fetchImpl: async () => {
      fetchCalled = true;
      throw new Error("Should not call Paystack when payment already success");
    },
  });

  const res = await handler(
    new Request(
      "http://localhost/paystack-verify?reference=CHOW-22-1700000000000",
      {
        method: "GET",
        headers: {
          Authorization: "Bearer fast-path-jwt",
        },
      },
    ),
  );

  assertEquals(res.status, 200);
  const json = await res.json();
  assertEquals(json.verified, true);
  assertEquals(json.status, "success");
  assertEquals(json.order.id, 22);
  assertEquals(fetchCalled, false);
  assertEquals(state.rpcCalls.length, 0);
});
