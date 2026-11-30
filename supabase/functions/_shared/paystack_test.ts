import { assertEquals } from "jsr:@std/assert@1";
import {
  validatePaystackCharge,
  verifyPaystackSignature,
} from "./paystack.ts";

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

Deno.test("verifyPaystackSignature returns true for valid HMAC-SHA512 signature", async () => {
  const secret = "sk_test_chowdash_secret";
  const body = JSON.stringify({
    event: "charge.success",
    data: { reference: "CHOW-1-1700000000000", amount: 5200, currency: "GHS" },
  });
  const signature = await signBody(secret, body);

  assertEquals(await verifyPaystackSignature(body, signature, secret), true);
  assertEquals(
    await verifyPaystackSignature(body, signature.toUpperCase(), secret),
    true,
  );
});

Deno.test("verifyPaystackSignature returns false for tampered body", async () => {
  const secret = "sk_test_chowdash_secret";
  const originalBody = JSON.stringify({
    event: "charge.success",
    data: { reference: "CHOW-1-1700000000000", amount: 5200, currency: "GHS" },
  });
  const tamperedBody = JSON.stringify({
    event: "charge.success",
    data: { reference: "CHOW-1-1700000000000", amount: 100, currency: "GHS" },
  });
  const signature = await signBody(secret, originalBody);

  assertEquals(
    await verifyPaystackSignature(tamperedBody, signature, secret),
    false,
  );
});

Deno.test("verifyPaystackSignature returns false for missing, malformed, or wrong signature", async () => {
  const secret = "sk_test_chowdash_secret";
  const body = '{"event":"charge.success"}';
  const validSig = await signBody(secret, body);
  const wrongSig = (validSig[0] === "a" ? "b" : "a") + validSig.slice(1);

  assertEquals(await verifyPaystackSignature(body, null, secret), false);
  assertEquals(await verifyPaystackSignature(body, "", secret), false);
  assertEquals(await verifyPaystackSignature(body, "not-hex", secret), false);
  assertEquals(
    await verifyPaystackSignature(body, validSig.slice(0, 64), secret),
    false,
  );
  assertEquals(await verifyPaystackSignature(body, wrongSig, secret), false);
  assertEquals(
    await verifyPaystackSignature(body, validSig, "wrong_secret"),
    false,
  );
  assertEquals(await verifyPaystackSignature(body, validSig, ""), false);
});

Deno.test("validatePaystackCharge accepts exact GHS amount in integer pesewas", () => {
  const result = validatePaystackCharge(
    { currency: "GHS", amount: 4700 },
    4700,
  );
  assertEquals(result.ok, true);
});

Deno.test("validatePaystackCharge rejects currency !== 'GHS'", () => {
  for (const currency of ["NGN", "USD", "ghs", "", null, undefined]) {
    const result = validatePaystackCharge(
      { currency, amount: 4700 },
      4700,
    );
    assertEquals(result.ok, false);
  }
});

Deno.test("validatePaystackCharge rejects amount !== expectedPesewas or invalid pesewas", () => {
  for (
    const amount of [4699, 4701, 0, -4700, 4700.5, "4700", null, undefined]
  ) {
    const result = validatePaystackCharge(
      { currency: "GHS", amount },
      4700,
    );
    assertEquals(result.ok, false);
  }

  assertEquals(
    validatePaystackCharge({ currency: "GHS", amount: 0 }, 0).ok,
    false,
  );
});
