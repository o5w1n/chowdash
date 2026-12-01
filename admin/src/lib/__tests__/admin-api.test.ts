import { describe, expect, it, vi } from "vitest";
import {
  assignRider,
  cancelOrder,
  confirmDelivery,
  createDeliveryProofSignedUrl,
  fetchAllPages,
  markOrderRefunded,
  recordCashRemittance,
  recordRiderPayout,
  recordVendorPayout,
  reviewRiderApplication,
  reviewVendorApplication,
  sendAdminOrderMessage,
  setUserRole,
} from "../supabase/admin-api";
import { resolveMiddlewareRedirect } from "../../middleware";

function createMockSupabaseClient(rpcResult: { data: unknown; error: unknown } = { data: { id: 1 }, error: null }) {
  const rpc = vi.fn().mockResolvedValue(rpcResult);
  const createSignedUrl = vi.fn().mockResolvedValue({
    data: { signedUrl: "https://example.supabase.co/storage/v1/object/sign/delivery-proofs/proof.jpg?token=abc" },
    error: null,
  });
  const fromStorage = vi.fn().mockReturnValue({ createSignedUrl });

  return {
    client: {
      rpc,
      storage: {
        from: fromStorage,
      },
    } as unknown as Parameters<typeof cancelOrder>[0],
    rpc,
    fromStorage,
    createSignedUrl,
  };
}

describe("fetchAllPages", () => {
  it("stitches multiple 1000-row pages (1000 + 1000 + 250 -> 2250) and stops on short page", async () => {
    const calls: Array<[number, number]> = [];
    const page1 = Array.from({ length: 1000 }, (_, i) => ({ id: i + 1 }));
    const page2 = Array.from({ length: 1000 }, (_, i) => ({ id: i + 1001 }));
    const page3 = Array.from({ length: 250 }, (_, i) => ({ id: i + 2001 }));
    const pages = [page1, page2, page3];

    const result = await fetchAllPages(async (from, to) => {
      calls.push([from, to]);
      return pages[calls.length - 1] ?? [];
    });

    expect(result).toHaveLength(2250);
    expect(result[0]).toEqual({ id: 1 });
    expect(result[2249]).toEqual({ id: 2250 });
    expect(calls).toEqual([
      [0, 999],
      [1000, 1999],
      [2000, 2999],
    ]);
  });

  it("terminates cleanly when first page is empty", async () => {
    const fetchPage = vi.fn().mockResolvedValue([]);
    const result = await fetchAllPages(fetchPage);
    expect(result).toEqual([]);
    expect(fetchPage).toHaveBeenCalledTimes(1);
    expect(fetchPage).toHaveBeenCalledWith(0, 999);
  });

  it("terminates cleanly when total rows is an exact multiple of pageSize", async () => {
    const page1 = Array.from({ length: 10 }, (_, i) => i);
    const fetchPage = vi
      .fn()
      .mockResolvedValueOnce(page1)
      .mockResolvedValueOnce([]);

    const result = await fetchAllPages(fetchPage, 10);
    expect(result).toHaveLength(10);
    expect(fetchPage).toHaveBeenCalledTimes(2);
    expect(fetchPage).toHaveBeenNthCalledWith(1, 0, 9);
    expect(fetchPage).toHaveBeenNthCalledWith(2, 10, 19);
  });
});

describe("resolveMiddlewareRedirect", () => {
  it("redirects unauthenticated users on protected routes to /login", () => {
    expect(resolveMiddlewareRedirect("/", false)).toBe("/login");
    expect(resolveMiddlewareRedirect("/orders", false)).toBe("/login");
    expect(resolveMiddlewareRedirect("/finance", false)).toBe("/login");
  });

  it("allows unauthenticated users on /login", () => {
    expect(resolveMiddlewareRedirect("/login", false)).toBeNull();
  });

  it("NEVER redirects authenticated users away from /login (prevents non-admin/suspended loops)", () => {
    expect(resolveMiddlewareRedirect("/login", true)).toBeNull();
  });

  it("allows authenticated users on protected routes", () => {
    expect(resolveMiddlewareRedirect("/", true)).toBeNull();
    expect(resolveMiddlewareRedirect("/orders", true)).toBeNull();
  });
});

describe("admin-api RPC wrappers", () => {
  it("reviewVendorApplication rejects blank reason when rejecting and calls admin_review_vendor_application", async () => {
    const { client, rpc } = createMockSupabaseClient();

    await expect(
      reviewVendorApplication(client, 42, "rejected", "   "),
    ).rejects.toThrow(/reason/i);
    expect(rpc).not.toHaveBeenCalled();

    await reviewVendorApplication(client, 42, "approved");
    expect(rpc).toHaveBeenCalledWith("admin_review_vendor_application", {
      p_vendor_id: 42,
      p_decision: "approved",
      p_reason: null,
    });

    await reviewVendorApplication(client, 42, "rejected", " Incomplete docs ");
    expect(rpc).toHaveBeenLastCalledWith("admin_review_vendor_application", {
      p_vendor_id: 42,
      p_decision: "rejected",
      p_reason: "Incomplete docs",
    });
  });

  it("reviewRiderApplication rejects blank reason when rejecting and calls admin_review_rider_application", async () => {
    const { client, rpc } = createMockSupabaseClient();

    await expect(
      reviewRiderApplication(client, "rider-1", "rejected", ""),
    ).rejects.toThrow(/reason/i);
    expect(rpc).not.toHaveBeenCalled();

    await reviewRiderApplication(client, "rider-1", "approved");
    expect(rpc).toHaveBeenCalledWith("admin_review_rider_application", {
      p_rider_id: "rider-1",
      p_decision: "approved",
      p_reason: null,
    });
  });

  it("setUserRole calls admin_set_user_role with exact params", async () => {
    const { client, rpc } = createMockSupabaseClient();
    await setUserRole(client, "user-1", "vendor", 7);
    expect(rpc).toHaveBeenCalledWith("admin_set_user_role", {
      p_user_id: "user-1",
      p_role: "vendor",
      p_vendor_id: 7,
    });
  });

  it("assignRider calls admin_assign_rider with exact params", async () => {
    const { client, rpc } = createMockSupabaseClient();
    await assignRider(client, 101, "rider-9", true);
    expect(rpc).toHaveBeenCalledWith("admin_assign_rider", {
      p_order_id: 101,
      p_rider_id: "rider-9",
      p_force: true,
    });
  });

  it("cancelOrder rejects blank reason and calls admin_cancel_order", async () => {
    const { client, rpc } = createMockSupabaseClient();

    await expect(cancelOrder(client, 101, "   ")).rejects.toThrow(/reason/i);
    expect(rpc).not.toHaveBeenCalled();

    await cancelOrder(client, 101, " Vendor closed early ");
    expect(rpc).toHaveBeenCalledWith("admin_cancel_order", {
      p_order_id: 101,
      p_reason: "Vendor closed early",
    });
  });

  it("confirmDelivery rejects blank reason and calls admin_confirm_delivery", async () => {
    const { client, rpc } = createMockSupabaseClient();

    await expect(confirmDelivery(client, 101, "")).rejects.toThrow(/reason/i);
    expect(rpc).not.toHaveBeenCalled();

    await confirmDelivery(client, 101, " Verified by phone with customer ");
    expect(rpc).toHaveBeenCalledWith("admin_confirm_delivery", {
      p_order_id: 101,
      p_reason: "Verified by phone with customer",
    });
  });

  it("markOrderRefunded rejects blank reference and calls admin_mark_order_refunded", async () => {
    const { client, rpc } = createMockSupabaseClient();

    await expect(markOrderRefunded(client, 101, "   ")).rejects.toThrow(/reference/i);
    expect(rpc).not.toHaveBeenCalled();

    await markOrderRefunded(client, 101, " PSK_REF_9988 ");
    expect(rpc).toHaveBeenCalledWith("admin_mark_order_refunded", {
      p_order_id: 101,
      p_refund_reference: "PSK_REF_9988",
    });
  });

  it("recordVendorPayout enforces settlement guard and calls admin_record_vendor_payout", async () => {
    const { client, rpc } = createMockSupabaseClient();

    await expect(recordVendorPayout(client, 5, 0, 5000)).rejects.toThrow(/positive/i);
    await expect(recordVendorPayout(client, 5, -100, 5000)).rejects.toThrow(/positive/i);
    await expect(recordVendorPayout(client, 5, 5001, 5000)).rejects.toThrow(/exceeds/i);
    expect(rpc).not.toHaveBeenCalled();

    await recordVendorPayout(client, 5, 5000, 5000, " Weekly MoMo batch ");
    expect(rpc).toHaveBeenCalledWith("admin_record_vendor_payout", {
      p_vendor_id: 5,
      p_amount_pesewas: 5000,
      p_note: "Weekly MoMo batch",
    });
  });

  it("recordRiderPayout enforces settlement guard and calls admin_record_rider_payout", async () => {
    const { client, rpc } = createMockSupabaseClient();

    await expect(recordRiderPayout(client, "rider-1", 0, 3000)).rejects.toThrow(/positive/i);
    await expect(recordRiderPayout(client, "rider-1", 3001, 3000)).rejects.toThrow(/exceeds/i);
    expect(rpc).not.toHaveBeenCalled();

    await recordRiderPayout(client, "rider-1", 2500, 3000, null);
    expect(rpc).toHaveBeenCalledWith("admin_record_rider_payout", {
      p_rider_id: "rider-1",
      p_amount_pesewas: 2500,
      p_note: null,
    });
  });

  it("recordCashRemittance enforces cash-on-hand cap and calls admin_record_cash_remittance", async () => {
    const { client, rpc } = createMockSupabaseClient();

    await expect(recordCashRemittance(client, "rider-1", 0, 4200)).rejects.toThrow(/positive/i);
    await expect(recordCashRemittance(client, "rider-1", 4201, 4200)).rejects.toThrow(/exceeds/i);
    expect(rpc).not.toHaveBeenCalled();

    await recordCashRemittance(client, "rider-1", 4200, 4200, " Handed to ops desk ");
    expect(rpc).toHaveBeenCalledWith("admin_record_cash_remittance", {
      p_rider_id: "rider-1",
      p_amount_pesewas: 4200,
      p_note: "Handed to ops desk",
    });
  });

  it("sendAdminOrderMessage validates chat body and calls send_order_message", async () => {
    const { client, rpc } = createMockSupabaseClient();

    await expect(sendAdminOrderMessage(client, 101, "   ")).rejects.toThrow(/empty/i);
    await expect(sendAdminOrderMessage(client, 101, "a".repeat(1001))).rejects.toThrow(/1,000/i);
    expect(rpc).not.toHaveBeenCalled();

    await sendAdminOrderMessage(client, 101, " Rider is at the gate ");
    expect(rpc).toHaveBeenCalledWith("send_order_message", {
      p_order_id: 101,
      p_body: "Rider is at the gate",
    });
  });

  it("createDeliveryProofSignedUrl requests a signed URL from delivery-proofs bucket", async () => {
    const { client, fromStorage, createSignedUrl } = createMockSupabaseClient();

    const url = await createDeliveryProofSignedUrl(client, "101/proof.jpg", 1800);
    expect(fromStorage).toHaveBeenCalledWith("delivery-proofs");
    expect(createSignedUrl).toHaveBeenCalledWith("101/proof.jpg", 1800);
    expect(url).toContain("delivery-proofs/proof.jpg");
  });
});
