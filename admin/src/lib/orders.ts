import type { OrderRow, OrderSecretRow, OrderStatus, ProfileRow } from "./types";

const CHAT_WRITABLE_STATUSES: ReadonlySet<OrderStatus> = new Set([
  "preparing",
  "ready_for_pickup",
  "picked_up",
]);

const ASSIGNABLE_RIDER_STATUSES: ReadonlySet<OrderStatus> = new Set([
  "placed",
  "accepted",
  "preparing",
  "ready_for_pickup",
  "picked_up",
]);

const NON_CONFIRMABLE_STATUSES: ReadonlySet<OrderStatus> = new Set([
  "delivered",
  "cancelled",
  "pending_payment",
  "payment_failed",
]);

export function isAdminProfile(
  profile: Pick<ProfileRow, "role" | "is_active"> | null | undefined,
): boolean {
  return profile?.role === "admin" && profile.is_active === true;
}

/**
 * `finalize_delivery_and_post_ledgers` and `admin_cancel_order` leave
 * `order_secrets.locked_at` intact, so unresolved PIN-locked orders MUST
 * require `locked_at != null && verified_at == null` AND an active order status.
 */
export function isOrderPinLockedAndUnresolved(
  order: Pick<OrderRow, "status">,
  secret: Pick<OrderSecretRow, "locked_at" | "verified_at"> | null | undefined,
): boolean {
  if (!secret || secret.locked_at === null || secret.verified_at !== null) {
    return false;
  }
  return order.status !== "delivered" && order.status !== "cancelled";
}

export function isOrderChatWritable(
  order: Pick<OrderRow, "fulfillment_mode" | "rider_id" | "status">,
): boolean {
  return (
    order.fulfillment_mode === "delivery" &&
    order.rider_id !== null &&
    CHAT_WRITABLE_STATUSES.has(order.status)
  );
}

/**
 * `admin_confirm_delivery` rejects delivered/cancelled/unpaid orders and
 * requires `rider_id != null` for delivery orders while allowing pickup orders
 * without a rider.
 */
export function canAdminConfirmDelivery(
  order: Pick<OrderRow, "fulfillment_mode" | "rider_id" | "status">,
): boolean {
  if (NON_CONFIRMABLE_STATUSES.has(order.status)) {
    return false;
  }
  if (order.fulfillment_mode === "delivery" && order.rider_id === null) {
    return false;
  }
  return true;
}

export function canAdminAssignRider(
  order: Pick<OrderRow, "fulfillment_mode" | "status">,
): boolean {
  return (
    order.fulfillment_mode === "delivery" &&
    ASSIGNABLE_RIDER_STATUSES.has(order.status)
  );
}

export function canAdminMarkRefunded(
  order: Pick<OrderRow, "payment_status">,
): boolean {
  return order.payment_status === "refund_pending";
}

/**
 * Self-lockout guard: prevents the signed-in admin from suspending or
 * changing their own role.
 */
export function canManageUser(
  targetUserId: string,
  currentAdminId: string,
): boolean {
  return targetUserId !== currentAdminId;
}
