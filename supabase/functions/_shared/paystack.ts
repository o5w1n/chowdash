export const corsHeaders: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers":
    "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
};

export interface AuthUserLike {
  id: string;
  email?: string | null;
}

export type CreateUserClientFn = (authHeader: string) => {
  auth: {
    getUser: (jwt?: string) => Promise<{
      data: { user: AuthUserLike | null };
      error: unknown;
    }>;
  };
};

export interface SupabaseAdminLike {
  // deno-lint-ignore no-explicit-any
  from: (table: string) => any;
  rpc: (
    fn: string,
    params?: Record<string, unknown>,
  ) => PromiseLike<{ data: unknown; error: { message?: string } | null }>;
}

export function jsonResponse(
  body: unknown,
  status = 200,
  includeCors = true,
): Response {
  const headers: Record<string, string> = {
    "Content-Type": "application/json",
    ...(includeCors ? corsHeaders : {}),
  };
  return new Response(JSON.stringify(body), { status, headers });
}

export async function authenticateUser(
  req: Request,
  createUserClient: CreateUserClientFn,
): Promise<{ user: AuthUserLike | null; error: string | null }> {
  const authHeader = req.headers.get("Authorization");
  if (!authHeader || !/^Bearer\s+\S+/i.test(authHeader)) {
    return { user: null, error: "Missing or invalid Authorization header" };
  }

  const token = authHeader.replace(/^Bearer\s+/i, "").trim();
  if (!token) {
    return { user: null, error: "Missing or invalid Authorization header" };
  }

  const client = createUserClient(authHeader);
  const { data, error } = await client.auth.getUser(token);
  if (error || !data?.user) {
    return { user: null, error: "Unauthorized" };
  }
  return { user: data.user, error: null };
}

function hexToBytes(hex: string): Uint8Array | null {
  const normalized = hex.trim();
  if (
    normalized.length === 0 ||
    normalized.length % 2 !== 0 ||
    !/^[0-9a-fA-F]+$/.test(normalized)
  ) {
    return null;
  }
  const bytes = new Uint8Array(normalized.length / 2);
  for (let i = 0; i < normalized.length; i += 2) {
    bytes[i / 2] = parseInt(normalized.slice(i, i + 2), 16);
  }
  return bytes;
}

function constantTimeEqual(a: Uint8Array, b: Uint8Array): boolean {
  if (a.length !== b.length) {
    return false;
  }
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a[i] ^ b[i];
  }
  return diff === 0;
}

/**
 * Verifies a Paystack webhook `x-paystack-signature` using Web Crypto HMAC-SHA512
 * and constant-time byte comparison.
 */
export async function verifyPaystackSignature(
  rawBody: string,
  signatureHeader: string | null,
  secretKey: string,
): Promise<boolean> {
  if (!secretKey || !signatureHeader) {
    return false;
  }

  const providedBytes = hexToBytes(signatureHeader);
  if (!providedBytes || providedBytes.length !== 64) {
    return false;
  }

  const encoder = new TextEncoder();
  const cryptoKey = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secretKey),
    { name: "HMAC", hash: "SHA-512" },
    false,
    ["sign"],
  );
  const expectedBuffer = await crypto.subtle.sign(
    "HMAC",
    cryptoKey,
    encoder.encode(rawBody),
  );
  const expectedBytes = new Uint8Array(expectedBuffer);

  return constantTimeEqual(providedBytes, expectedBytes);
}

/**
 * Enforces GHS currency and exact integer pesewa amount match against the
 * server-side payment record.
 */
export function validatePaystackCharge(
  charge: { amount?: unknown; currency?: unknown },
  expectedPesewas: number,
): { ok: true } | { ok: false; reason: string } {
  if (!Number.isInteger(expectedPesewas) || expectedPesewas <= 0) {
    return { ok: false, reason: "Invalid expected pesewas amount" };
  }
  if (charge.currency !== "GHS") {
    return {
      ok: false,
      reason: `Invalid currency: expected GHS, got ${String(charge.currency)}`,
    };
  }
  if (
    typeof charge.amount !== "number" ||
    !Number.isInteger(charge.amount) ||
    charge.amount !== expectedPesewas
  ) {
    return {
      ok: false,
      reason: `Amount mismatch: expected ${expectedPesewas}, got ${String(charge.amount)}`,
    };
  }
  return { ok: true };
}

export interface InitializePaystackParams {
  email: string;
  amountPesewas: number;
  reference: string;
  channels?: string[];
  metadata?: Record<string, unknown>;
  callbackUrl?: string;
}

export interface InitializePaystackResult {
  authorization_url: string;
  access_code: string;
  reference: string;
  raw: Record<string, unknown>;
}

export async function initializePaystackTransaction(
  params: InitializePaystackParams,
  secretKey: string,
  fetchImpl: typeof fetch = fetch,
): Promise<InitializePaystackResult> {
  const payload: Record<string, unknown> = {
    email: params.email,
    amount: params.amountPesewas,
    currency: "GHS",
    reference: params.reference,
    channels: params.channels ?? ["mobile_money"],
  };
  if (params.metadata) {
    payload.metadata = params.metadata;
  }
  if (params.callbackUrl) {
    payload.callback_url = params.callbackUrl;
  }

  const res = await fetchImpl("https://api.paystack.co/transaction/initialize", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${secretKey}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify(payload),
  });

  const json = (await res.json().catch(() => null)) as
    | {
        status?: boolean;
        message?: string;
        data?: {
          authorization_url?: string;
          access_code?: string;
          reference?: string;
        };
      }
    | null;

  if (
    !res.ok ||
    !json?.status ||
    !json.data?.authorization_url ||
    !json.data?.access_code
  ) {
    throw new Error(
      json?.message || `Paystack initialize failed with status ${res.status}`,
    );
  }

  return {
    authorization_url: json.data.authorization_url,
    access_code: json.data.access_code,
    reference: json.data.reference ?? params.reference,
    raw: json as unknown as Record<string, unknown>,
  };
}

export interface PaystackVerifyData {
  status: string;
  amount: unknown;
  currency: unknown;
  reference: string;
  [key: string]: unknown;
}

export async function verifyPaystackTransaction(
  reference: string,
  secretKey: string,
  fetchImpl: typeof fetch = fetch,
): Promise<PaystackVerifyData> {
  const res = await fetchImpl(
    `https://api.paystack.co/transaction/verify/${encodeURIComponent(reference)}`,
    {
      method: "GET",
      headers: {
        Authorization: `Bearer ${secretKey}`,
      },
    },
  );

  const json = (await res.json().catch(() => null)) as
    | {
        status?: boolean;
        message?: string;
        data?: PaystackVerifyData;
      }
    | null;

  if (!res.ok || !json?.status || !json.data) {
    throw new Error(
      json?.message || `Paystack verify failed with status ${res.status}`,
    );
  }

  return json.data;
}
