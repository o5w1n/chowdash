import { describe, expect, it } from "vitest";
import {
  canAdminAssignRider,
  canAdminConfirmDelivery,
  canAdminMarkRefunded,
  canManageUser,
  isAdminProfile,
  isOrderChatWritable,
  isOrderPinLockedAndUnresolved,
} from "../orders";
import type { OrderRow, OrderSecretRow, ProfileRow } from "../types";

function makeOrder(overrides: Partial<OrderRow> = {}): OrderRow {
  return {
    id: 1,
    order_code: "CD-000001",
    customer_id: "cust-1",
    vendor_id: 10,
    rider_id: "rider-1",
    fulfillment_mode: "delivery",
    payment_method: "momo",
    payment_status: "paid",
    status: "picked_up",
    campus_location_id: 1,
    delivery_zone_id: 1,
    delivery_location_name: "Hostel A",
    delivery_notes: null,
    delivery_lat: null,
    delivery_lng: null,
    subtotal_pesewas: 3000,
    delivery_fee_pesewas: 500,
    service_fee_pesewas: 200,
    total_pesewas: 3700,
    commission_bps: 1500,
    commission_pesewas: 450,
    vendor_net_pesewas: 2550,
    rider_payout_pesewas: 400,
    delivery_photo_path: null,
    cancel_reason: null,
    cancelled_by: null,
    placed_at: "2026-12-01T10:00:00Z",
    accepted_at: "2026-12-01T10:05:00Z",
    preparing_at: "2026-12-01T10:10:00Z",
    ready_at: "2026-12-01T10:20:00Z",
    picked_up_at: "2026-12-01T10:25:00Z",
    delivered_at: null,
    cancelled_at: null,
    created_at: "2026-12-01T10:00:00Z",
    updated_at: "2026-12-01T10:25:00Z",
    ...overrides,
  };
}

function makeSecret(overrides: Partial<OrderSecretRow> = {}): OrderSecretRow {
  return {
    order_id: 1,
    delivery_code: "4821",
    failed_attempts: 5,
    locked_at: "2026-12-01T10:35:00Z",
    verified_at: null,
    ...overrides,
  };
}

describe("order & admin domain guards", () => {
  describe("isAdminProfile", () => {
    const baseProfile: ProfileRow = {
      id: "admin-1",
      full_name: "Ops Admin",
      phone: "0240000000",
      avatar_url: null,
      role: "admin",
      default_location_id: null,
      is_active: true,
      created_at: "2026-12-01T00:00:00Z",
      updated_at: "2026-12-01T00:00:00Z",
    };

    it("returns true only for active admin profiles", () => {
      expect(isAdminProfile(baseProfile)).toBe(true);
      expect(isAdminProfile({ ...baseProfile, is_active: false })).toBe(false);
      expect(isAdminProfile({ ...baseProfile, role: "customer" })).toBe(false);
      expect(isAdminProfile({ ...baseProfile, role: "vendor" })).toBe(false);
      expect(isAdminProfile({ ...baseProfile, role: "rider" })).toBe(false);
      expect(isAdminProfile(null)).toBe(false);
      expect(isAdminProfile(undefined)).toBe(false);
    });
  });

  describe("isOrderPinLockedAndUnresolved (Review Focus #1)", () => {
    it("returns true when locked_at is set, verified_at is null, and order is not delivered/cancelled", () => {
      expect(
        isOrderPinLockedAndUnresolved(makeOrder({ status: "picked_up" }), makeSecret()),
      ).toBe(true);
      expect(
        isOrderPinLockedAndUnresolved(makeOrder({ status: "ready_for_pickup" }), makeSecret()),
      ).toBe(true);
    });

    it("returns false when order is delivered or cancelled even if locked_at remains set", () => {
      expect(
        isOrderPinLockedAndUnresolved(makeOrder({ status: "delivered" }), makeSecret()),
      ).toBe(false);
      expect(
        isOrderPinLockedAndUnresolved(makeOrder({ status: "cancelled" }), makeSecret()),
      ).toBe(false);
    });

    it("returns false when verified_at is set, locked_at is null, or secret is missing", () => {
      expect(
        isOrderPinLockedAndUnresolved(
          makeOrder({ status: "picked_up" }),
          makeSecret({ verified_at: "2026-12-01T10:40:00Z" }),
        ),
      ).toBe(false);
      expect(
        isOrderPinLockedAndUnresolved(
          makeOrder({ status: "picked_up" }),
          makeSecret({ locked_at: null }),
        ),
      ).toBe(false);
      expect(isOrderPinLockedAndUnresolved(makeOrder({ status: "picked_up" }), null)).toBe(false);
      expect(isOrderPinLockedAndUnresolved(makeOrder({ status: "picked_up" }), undefined)).toBe(
        false,
      );
    });
  });

  describe("canAdminConfirmDelivery (Review Focus #4)", () => {
    it("requires rider_id != null for delivery orders", () => {
      expect(
        canAdminConfirmDelivery(
          makeOrder({ fulfillment_mode: "delivery", rider_id: "rider-1", status: "picked_up" }),
        ),
      ).toBe(true);
      expect(
        canAdminConfirmDelivery(
          makeOrder({ fulfillment_mode: "delivery", rider_id: null, status: "ready_for_pickup" }),
        ),
      ).toBe(false);
    });

    it("allows rider_id == null for pickup orders in active statuses", () => {
      expect(
        canAdminConfirmDelivery(
          makeOrder({ fulfillment_mode: "pickup", rider_id: null, status: "ready_for_pickup" }),
        ),
      ).toBe(true);
      expect(
        canAdminConfirmDelivery(
          makeOrder({ fulfillment_mode: "pickup", rider_id: null, status: "preparing" }),
        ),
      ).toBe(true);
    });

    it("rejects terminal or unpaid statuses", () => {
      expect(canAdminConfirmDelivery(makeOrder({ status: "delivered" }))).toBe(false);
      expect(canAdminConfirmDelivery(makeOrder({ status: "cancelled" }))).toBe(false);
      expect(canAdminConfirmDelivery(makeOrder({ status: "pending_payment" }))).toBe(false);
      expect(canAdminConfirmDelivery(makeOrder({ status: "payment_failed" }))).toBe(false);
    });
  });

  describe("canAdminAssignRider", () => {
    it("allows delivery orders in active dispatchable statuses", () => {
      expect(
        canAdminAssignRider(makeOrder({ fulfillment_mode: "delivery", status: "placed" })),
      ).toBe(true);
      expect(
        canAdminAssignRider(makeOrder({ fulfillment_mode: "delivery", status: "accepted" })),
      ).toBe(true);
      expect(
        canAdminAssignRider(makeOrder({ fulfillment_mode: "delivery", status: "preparing" })),
      ).toBe(true);
      expect(
        canAdminAssignRider(
          makeOrder({ fulfillment_mode: "delivery", status: "ready_for_pickup" }),
        ),
      ).toBe(true);
      expect(
        canAdminAssignRider(makeOrder({ fulfillment_mode: "delivery", status: "picked_up" })),
      ).toBe(true);
    });

    it("rejects pickup orders and terminal/unpaid statuses", () => {
      expect(
        canAdminAssignRider(makeOrder({ fulfillment_mode: "pickup", status: "ready_for_pickup" })),
      ).toBe(false);
      expect(canAdminAssignRider(makeOrder({ status: "delivered" }))).toBe(false);
      expect(canAdminAssignRider(makeOrder({ status: "cancelled" }))).toBe(false);
      expect(canAdminAssignRider(makeOrder({ status: "pending_payment" }))).toBe(false);
      expect(canAdminAssignRider(makeOrder({ status: "payment_failed" }))).toBe(false);
    });
  });

  describe("canAdminMarkRefunded", () => {
    it("returns true only when payment_status is refund_pending", () => {
      expect(canAdminMarkRefunded(makeOrder({ payment_status: "refund_pending" }))).toBe(true);
      expect(canAdminMarkRefunded(makeOrder({ payment_status: "paid" }))).toBe(false);
      expect(canAdminMarkRefunded(makeOrder({ payment_status: "pending" }))).toBe(false);
      expect(canAdminMarkRefunded(makeOrder({ payment_status: "failed" }))).toBe(false);
      expect(canAdminMarkRefunded(makeOrder({ payment_status: "refunded" }))).toBe(false);
    });
  });

  describe("isOrderChatWritable", () => {
    it("enforces delivery mode, assigned rider, and preparing/ready_for_pickup/picked_up status", () => {
      expect(
        isOrderChatWritable(
          makeOrder({ fulfillment_mode: "delivery", rider_id: "rider-1", status: "preparing" }),
        ),
      ).toBe(true);
      expect(
        isOrderChatWritable(
          makeOrder({
            fulfillment_mode: "delivery",
            rider_id: "rider-1",
            status: "ready_for_pickup",
          }),
        ),
      ).toBe(true);
      expect(
        isOrderChatWritable(
          makeOrder({ fulfillment_mode: "delivery", rider_id: "rider-1", status: "picked_up" }),
        ),
      ).toBe(true);

      expect(
        isOrderChatWritable(
          makeOrder({ fulfillment_mode: "pickup", rider_id: "rider-1", status: "preparing" }),
        ),
      ).toBe(false);
      expect(
        isOrderChatWritable(
          makeOrder({ fulfillment_mode: "delivery", rider_id: null, status: "preparing" }),
        ),
      ).toBe(false);
      expect(
        isOrderChatWritable(
          makeOrder({ fulfillment_mode: "delivery", rider_id: "rider-1", status: "placed" }),
        ),
      ).toBe(false);
      expect(
        isOrderChatWritable(
          makeOrder({ fulfillment_mode: "delivery", rider_id: "rider-1", status: "delivered" }),
        ),
      ).toBe(false);
      expect(
        isOrderChatWritable(
          makeOrder({ fulfillment_mode: "delivery", rider_id: "rider-1", status: "cancelled" }),
        ),
      ).toBe(false);
    });
  });

  describe("canManageUser (Review Focus #5 self-lockout guard)", () => {
    it("returns false when target user is the current admin", () => {
      expect(canManageUser("admin-1", "admin-1")).toBe(false);
    });

    it("returns true for any other user", () => {
      expect(canManageUser("user-2", "admin-1")).toBe(true);
    });
  });
});
