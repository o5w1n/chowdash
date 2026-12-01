"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import Image from "next/image";
import {
  AlertTriangle,
  Bike,
  Camera,
  CheckCircle2,
  Clock,
  ExternalLink,
  KeyRound,
  MapPin,
  MessageSquare,
  Phone,
  RefreshCw,
  RotateCcw,
  Send,
  ShieldAlert,
  Store,
  User,
  X,
  XCircle,
} from "lucide-react";
import { ErrorBanner } from "@/components/ErrorBanner";
import { Modal } from "@/components/Modal";
import { StatusBadge, type BadgeTone } from "@/components/StatusBadge";
import {
  mapSupabaseError,
  validateChatBody,
  validateRequiredText,
} from "@/lib/errors";
import { formatBpsAsPercent, formatPesewas } from "@/lib/money";
import {
  canAdminAssignRider,
  canAdminConfirmDelivery,
  canAdminMarkRefunded,
  isOrderChatWritable,
  isOrderPinLockedAndUnresolved,
} from "@/lib/orders";
import {
  assignRider,
  cancelOrder,
  confirmDelivery,
  createDeliveryProofSignedUrl,
  fetchOrderDetail,
  markOrderRefunded,
  sendAdminOrderMessage,
  type OrderDetailBundle,
} from "@/lib/supabase/admin-api";
import { createBrowserSupabaseClient } from "@/lib/supabase/client";
import type {
  CampusLocationRow,
  OrderItemOptionRow,
  OrderMessageRow,
  OrderMessageSenderRole,
  ProfileRow,
  RiderProfileRow,
  VendorRow,
} from "@/lib/types";

interface OrderDetailDrawerProps {
  orderId: number | null;
  onClose: () => void;
  vendors: VendorRow[];
  riderProfiles: RiderProfileRow[];
  profiles: ProfileRow[];
  campusLocations: CampusLocationRow[];
  onOrderUpdated: () => Promise<void> | void;
}

type ActiveOverrideModal =
  | null
  | "assign_rider"
  | "confirm_delivery"
  | "cancel_order"
  | "mark_refunded";

function formatDateTime(iso: string | null | undefined): string {
  if (!iso) return "—";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("en-GH", {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function formatVehicleLabel(
  vehicleType: RiderProfileRow["vehicle_type"],
): string {
  switch (vehicleType) {
    case "motorbike":
      return "Motorbike";
    case "bicycle":
      return "Bicycle";
    case "foot":
      return "On Foot";
    case "car":
      return "Car";
  }
}

function getSenderRoleTone(role: OrderMessageSenderRole): BadgeTone {
  switch (role) {
    case "admin":
      return "ember";
    case "rider":
      return "info";
    case "customer":
      return "neutral";
  }
}

function mergeUniqueMessages(
  existing: OrderMessageRow[],
  incoming: OrderMessageRow,
): OrderMessageRow[] {
  if (existing.some((msg) => msg.id === incoming.id)) {
    return existing;
  }
  return [...existing, incoming].sort((a, b) => {
    const timeDiff =
      new Date(a.created_at).getTime() - new Date(b.created_at).getTime();
    return timeDiff !== 0 ? timeDiff : a.id - b.id;
  });
}

function formatMetadataValue(value: unknown): string {
  if (value === null || value === undefined) return "null";
  if (typeof value === "string") return value;
  if (typeof value === "number" || typeof value === "boolean") {
    return String(value);
  }
  try {
    return JSON.stringify(value);
  } catch {
    return String(value);
  }
}

export function OrderDetailDrawer({
  orderId,
  onClose,
  vendors,
  riderProfiles,
  profiles,
  campusLocations,
  onOrderUpdated,
}: OrderDetailDrawerProps) {
  const [bundle, setBundle] = useState<OrderDetailBundle | null>(null);
  const [loading, setLoading] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [actionSuccess, setActionSuccess] = useState<string | null>(null);

  // Proof-of-delivery signed URL state
  const [proofUrl, setProofUrl] = useState<string | null>(null);
  const [proofLoading, setProofLoading] = useState(false);
  const [proofError, setProofError] = useState<string | null>(null);

  // Live chat state
  const [messages, setMessages] = useState<OrderMessageRow[]>([]);
  const [chatBody, setChatBody] = useState("");
  const [chatError, setChatError] = useState<string | null>(null);
  const [chatSending, setChatSending] = useState(false);
  const [chatLive, setChatLive] = useState(false);
  const chatEndRef = useRef<HTMLDivElement | null>(null);

  // Override modals state
  const [activeModal, setActiveModal] = useState<ActiveOverrideModal>(null);
  const [modalError, setModalError] = useState<string | null>(null);
  const [modalSubmitting, setModalSubmitting] = useState(false);

  // Assign rider modal fields
  const [selectedRiderId, setSelectedRiderId] = useState<string>("");
  const [forceAssign, setForceAssign] = useState(false);

  // Confirm delivery / Cancel / Refund modal fields
  const [confirmReason, setConfirmReason] = useState("");
  const [cancelReason, setCancelReason] = useState("");
  const [refundReference, setRefundReference] = useState("");

  const vendorById = useMemo(() => {
    const map = new Map<number, VendorRow>();
    for (const vendor of vendors) map.set(vendor.id, vendor);
    return map;
  }, [vendors]);

  const profileById = useMemo(() => {
    const map = new Map<string, ProfileRow>();
    for (const profile of profiles) map.set(profile.id, profile);
    return map;
  }, [profiles]);

  const riderById = useMemo(() => {
    const map = new Map<string, RiderProfileRow>();
    for (const rider of riderProfiles) map.set(rider.user_id, rider);
    return map;
  }, [riderProfiles]);

  const campusLocationById = useMemo(() => {
    const map = new Map<number, CampusLocationRow>();
    for (const loc of campusLocations) map.set(loc.id, loc);
    return map;
  }, [campusLocations]);

  const eligibleRiders = useMemo(() => {
    return riderProfiles
      .filter((rider) => {
        if (rider.approval_status !== "approved" || !rider.is_approved) {
          return false;
        }
        const profile = profileById.get(rider.user_id);
        return profile?.is_active === true && profile.role === "rider";
      })
      .map((rider) => ({
        rider,
        profile: profileById.get(rider.user_id)!,
      }))
      .sort((a, b) => {
        if (a.rider.is_online !== b.rider.is_online) {
          return a.rider.is_online ? -1 : 1;
        }
        const nameA = a.profile.full_name ?? "";
        const nameB = b.profile.full_name ?? "";
        return nameA.localeCompare(nameB);
      });
  }, [riderProfiles, profileById]);

  const loadDetail = useCallback(
    async (targetOrderId: number, silent = false) => {
      if (silent) {
        setRefreshing(true);
      } else {
        setLoading(true);
      }
      setError(null);

      try {
        const client = createBrowserSupabaseClient();
        const detail = await fetchOrderDetail(client, targetOrderId);
        setBundle(detail);
        setMessages(detail.messages);
      } catch (err) {
        setError(mapSupabaseError(err));
      } finally {
        setLoading(false);
        setRefreshing(false);
      }
    },
    [],
  );

  // Initial load whenever orderId changes
  useEffect(() => {
    if (orderId === null) {
      setBundle(null);
      setMessages([]);
      setProofUrl(null);
      setProofError(null);
      setError(null);
      setActionSuccess(null);
      setActiveModal(null);
      return;
    }

    setActionSuccess(null);
    setChatBody("");
    setChatError(null);
    void loadDetail(orderId, false);
  }, [orderId, loadDetail]);

  // Escape key closes drawer (unless a child modal is open, which handles its own Escape)
  useEffect(() => {
    if (orderId === null || activeModal !== null) return;

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === "Escape") {
        onClose();
      }
    }

    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [orderId, activeModal, onClose]);

  // Generate signed URL when delivery_photo_path is present
  const deliveryPhotoPath = bundle?.order.delivery_photo_path ?? null;
  useEffect(() => {
    if (!deliveryPhotoPath) {
      setProofUrl(null);
      setProofError(null);
      setProofLoading(false);
      return;
    }

    let cancelled = false;
    setProofLoading(true);
    setProofError(null);

    const client = createBrowserSupabaseClient();
    void createDeliveryProofSignedUrl(client, deliveryPhotoPath)
      .then((signedUrl) => {
        if (!cancelled) {
          setProofUrl(signedUrl);
        }
      })
      .catch((err) => {
        if (!cancelled) {
          setProofUrl(null);
          setProofError(mapSupabaseError(err));
        }
      })
      .finally(() => {
        if (!cancelled) {
          setProofLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [deliveryPhotoPath]);

  // Realtime subscription to public.order_messages for this order
  useEffect(() => {
    if (orderId === null) {
      setChatLive(false);
      return;
    }

    const client = createBrowserSupabaseClient();
    const channel = client
      .channel(`admin-order-messages-${orderId}`)
      .on(
        "postgres_changes",
        {
          event: "INSERT",
          schema: "public",
          table: "order_messages",
          filter: `order_id=eq.${orderId}`,
        },
        (payload) => {
          const incoming = payload.new as OrderMessageRow | null;
          if (!incoming || typeof incoming.id !== "number") return;
          setMessages((prev) => mergeUniqueMessages(prev, incoming));
        },
      )
      .subscribe((status) => {
        setChatLive(status === "SUBSCRIBED");
      });

    return () => {
      setChatLive(false);
      void client.removeChannel(channel);
    };
  }, [orderId]);

  // Scroll chat to bottom when new messages arrive
  useEffect(() => {
    chatEndRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages.length]);

  const optionsByItemId = useMemo(() => {
    const map = new Map<number, OrderItemOptionRow[]>();
    if (!bundle) return map;
    for (const opt of bundle.itemOptions) {
      const list = map.get(opt.order_item_id) ?? [];
      list.push(opt);
      map.set(opt.order_item_id, list);
    }
    return map;
  }, [bundle]);

  function openAssignRiderModal() {
    if (!bundle) return;
    setSelectedRiderId(bundle.order.rider_id ?? "");
    setForceAssign(false);
    setModalError(null);
    setActiveModal("assign_rider");
  }

  function openConfirmDeliveryModal() {
    setConfirmReason("");
    setModalError(null);
    setActiveModal("confirm_delivery");
  }

  function openCancelOrderModal() {
    setCancelReason("");
    setModalError(null);
    setActiveModal("cancel_order");
  }

  function openMarkRefundedModal() {
    setRefundReference("");
    setModalError(null);
    setActiveModal("mark_refunded");
  }

  async function handleAssignRiderSubmit() {
    if (!bundle) return;
    setModalSubmitting(true);
    setModalError(null);

    try {
      const client = createBrowserSupabaseClient();
      const targetRiderId =
        selectedRiderId.trim().length > 0 ? selectedRiderId.trim() : null;
      await assignRider(client, bundle.order.id, targetRiderId, forceAssign);
      setActiveModal(null);
      setActionSuccess(
        targetRiderId
          ? "Rider assignment updated successfully."
          : "Rider unassigned from order.",
      );
      await loadDetail(bundle.order.id, true);
      await onOrderUpdated();
    } catch (err) {
      setModalError(mapSupabaseError(err));
    } finally {
      setModalSubmitting(false);
    }
  }

  async function handleConfirmDeliverySubmit() {
    if (!bundle) return;
    const validationError = validateRequiredText(
      confirmReason,
      "Confirmation reason",
    );
    if (validationError) {
      setModalError(validationError);
      return;
    }

    setModalSubmitting(true);
    setModalError(null);

    try {
      const client = createBrowserSupabaseClient();
      await confirmDelivery(client, bundle.order.id, confirmReason);
      setActiveModal(null);
      setActionSuccess("Order force-confirmed as delivered.");
      await loadDetail(bundle.order.id, true);
      await onOrderUpdated();
    } catch (err) {
      setModalError(mapSupabaseError(err));
    } finally {
      setModalSubmitting(false);
    }
  }

  async function handleCancelOrderSubmit() {
    if (!bundle) return;
    const validationError = validateRequiredText(
      cancelReason,
      "Cancellation reason",
    );
    if (validationError) {
      setModalError(validationError);
      return;
    }

    setModalSubmitting(true);
    setModalError(null);

    try {
      const client = createBrowserSupabaseClient();
      await cancelOrder(client, bundle.order.id, cancelReason);
      setActiveModal(null);
      setActionSuccess("Order cancelled successfully.");
      await loadDetail(bundle.order.id, true);
      await onOrderUpdated();
    } catch (err) {
      setModalError(mapSupabaseError(err));
    } finally {
      setModalSubmitting(false);
    }
  }

  async function handleMarkRefundedSubmit() {
    if (!bundle) return;
    const validationError = validateRequiredText(
      refundReference,
      "Paystack refund reference",
    );
    if (validationError) {
      setModalError(validationError);
      return;
    }

    setModalSubmitting(true);
    setModalError(null);

    try {
      const client = createBrowserSupabaseClient();
      await markOrderRefunded(client, bundle.order.id, refundReference);
      setActiveModal(null);
      setActionSuccess("Order marked as refunded.");
      await loadDetail(bundle.order.id, true);
      await onOrderUpdated();
    } catch (err) {
      setModalError(mapSupabaseError(err));
    } finally {
      setModalSubmitting(false);
    }
  }

  async function handleSendChatMessage(event: React.FormEvent) {
    event.preventDefault();
    if (!bundle || !isOrderChatWritable(bundle.order)) return;

    const validationError = validateChatBody(chatBody);
    if (validationError) {
      setChatError(validationError);
      return;
    }

    setChatSending(true);
    setChatError(null);

    try {
      const client = createBrowserSupabaseClient();
      const created = await sendAdminOrderMessage(
        client,
        bundle.order.id,
        chatBody,
      );
      setMessages((prev) => mergeUniqueMessages(prev, created));
      setChatBody("");
    } catch (err) {
      setChatError(mapSupabaseError(err));
    } finally {
      setChatSending(false);
    }
  }

  if (orderId === null) return null;

  const order = bundle?.order ?? null;
  const secret = bundle?.secret ?? null;

  const customerProfile = order ? profileById.get(order.customer_id) : undefined;
  const vendor = order ? vendorById.get(order.vendor_id) : undefined;
  const assignedRiderProfile =
    order && order.rider_id ? profileById.get(order.rider_id) : undefined;
  const assignedRiderRecord =
    order && order.rider_id ? riderById.get(order.rider_id) : undefined;
  const campusLocation =
    order && order.campus_location_id !== null
      ? campusLocationById.get(order.campus_location_id)
      : undefined;

  const isPinLocked = order
    ? isOrderPinLockedAndUnresolved(order, secret)
    : false;
  const canAssign = order ? canAdminAssignRider(order) : false;
  const canConfirm = order ? canAdminConfirmDelivery(order) : false;
  const needsRiderBeforeConfirm =
    order !== null &&
    order.fulfillment_mode === "delivery" &&
    order.rider_id === null &&
    order.status !== "delivered" &&
    order.status !== "cancelled" &&
    order.status !== "pending_payment" &&
    order.status !== "payment_failed";
  const canCancel =
    order !== null &&
    order.status !== "delivered" &&
    order.status !== "cancelled";
  const canRefund = order ? canAdminMarkRefunded(order) : false;
  const chatWritable = order ? isOrderChatWritable(order) : false;

  return (
    <>
      <div
        className="fixed inset-0 z-40 flex justify-end bg-ink/45 backdrop-blur-[1px]"
        role="dialog"
        aria-modal="true"
        aria-label="Order detail drawer"
        onClick={onClose}
      >
        <aside
          className="flex h-full w-full max-w-2xl flex-col border-l border-cream-variant bg-cream shadow-2xl"
          onClick={(event) => event.stopPropagation()}
        >
          {/* Drawer Header */}
          <div className="flex items-start justify-between gap-4 border-b border-cream-variant bg-surface px-6 py-4">
            <div className="min-w-0">
              <div className="flex flex-wrap items-center gap-2">
                <h2 className="font-mono text-lg font-bold text-ink">
                  {order ? order.order_code : `Order #${orderId}`}
                </h2>
                {order ? <StatusBadge value={order.status} /> : null}
                {order ? <StatusBadge value={order.payment_status} /> : null}
                {order ? (
                  <StatusBadge
                    value={order.payment_method}
                    label={order.payment_method === "momo" ? "MoMo" : "COD"}
                    tone="neutral"
                  />
                ) : null}
                {order ? (
                  <StatusBadge
                    value={order.fulfillment_mode}
                    label={
                      order.fulfillment_mode === "delivery"
                        ? "Delivery"
                        : "Pickup"
                    }
                    tone="neutral"
                  />
                ) : null}
              </div>
              {order ? (
                <p className="mt-1 text-xs text-muted-ink">
                  Order #{order.id} • Created {formatDateTime(order.created_at)}
                </p>
              ) : null}
            </div>

            <div className="flex shrink-0 items-center gap-1.5">
              <button
                type="button"
                onClick={() => void loadDetail(orderId, true)}
                disabled={loading || refreshing}
                aria-label="Refresh order details"
                className="rounded-lg border border-cream-variant bg-surface p-2 text-muted-ink transition-colors hover:border-ember hover:text-ember-dark disabled:opacity-50"
              >
                <RefreshCw
                  className={`h-4 w-4 ${refreshing ? "animate-spin" : ""}`}
                />
              </button>
              <button
                type="button"
                onClick={onClose}
                aria-label="Close drawer"
                className="rounded-lg border border-cream-variant bg-surface p-2 text-muted-ink transition-colors hover:bg-cream hover:text-ink"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
          </div>

          {/* Drawer Body */}
          <div className="flex-1 space-y-5 overflow-y-auto px-6 py-5">
            <ErrorBanner message={error} onDismiss={() => setError(null)} />

            {actionSuccess ? (
              <div
                role="status"
                className="flex items-center justify-between gap-3 rounded-xl border border-success/30 bg-success/10 px-4 py-2.5 text-xs font-semibold text-success"
              >
                <span className="flex items-center gap-2">
                  <CheckCircle2 className="h-4 w-4 shrink-0" />
                  {actionSuccess}
                </span>
                <button
                  type="button"
                  onClick={() => setActionSuccess(null)}
                  className="rounded p-0.5 hover:bg-success/15"
                  aria-label="Dismiss notice"
                >
                  <X className="h-3.5 w-3.5" />
                </button>
              </div>
            ) : null}

            {loading && !bundle ? (
              <div className="space-y-4">
                {Array.from({ length: 4 }).map((_, idx) => (
                  <div
                    key={idx}
                    className="h-28 animate-pulse rounded-2xl border border-cream-variant bg-surface"
                  />
                ))}
              </div>
            ) : null}

            {bundle && order ? (
              <>
                {/* Cancellation Banner */}
                {order.status === "cancelled" ? (
                  <div className="rounded-xl border border-danger/30 bg-danger/10 px-4 py-3 text-xs text-danger">
                    <p className="font-bold">Order Cancelled</p>
                    <p className="mt-0.5">
                      Reason: {order.cancel_reason ?? "No reason recorded"}
                    </p>
                    {order.cancelled_at ? (
                      <p className="mt-0.5 text-[11px] opacity-80">
                        Cancelled at {formatDateTime(order.cancelled_at)}
                      </p>
                    ) : null}
                  </div>
                ) : null}

                {/* Admin Override Actions */}
                <section className="rounded-2xl border border-cream-variant bg-surface p-4 shadow-xs">
                  <h3 className="text-xs font-bold uppercase tracking-wide text-muted-ink">
                    Admin Dispatch &amp; Override Actions
                  </h3>
                  <div className="mt-3 flex flex-wrap items-center gap-2">
                    {canAssign ? (
                      <button
                        type="button"
                        onClick={openAssignRiderModal}
                        className="inline-flex items-center gap-1.5 rounded-xl border border-ember/40 bg-ember/10 px-3 py-2 text-xs font-semibold text-ember-dark transition-colors hover:bg-ember hover:text-white"
                      >
                        <Bike className="h-3.5 w-3.5" />
                        {order.rider_id ? "Reassign / Unassign Rider" : "Assign Rider"}
                      </button>
                    ) : null}

                    {canConfirm ? (
                      <button
                        type="button"
                        onClick={openConfirmDeliveryModal}
                        className="inline-flex items-center gap-1.5 rounded-xl bg-success px-3 py-2 text-xs font-semibold text-white transition-opacity hover:opacity-90"
                      >
                        <CheckCircle2 className="h-3.5 w-3.5" />
                        Force Confirm Delivery
                      </button>
                    ) : needsRiderBeforeConfirm ? (
                      <button
                        type="button"
                        disabled
                        title="Assign a rider first before force-confirming a delivery order"
                        className="inline-flex cursor-not-allowed items-center gap-1.5 rounded-xl border border-cream-variant bg-cream px-3 py-2 text-xs font-semibold text-muted-ink opacity-70"
                      >
                        <CheckCircle2 className="h-3.5 w-3.5" />
                        Force Confirm Delivery
                      </button>
                    ) : null}

                    {canCancel ? (
                      <button
                        type="button"
                        onClick={openCancelOrderModal}
                        className="inline-flex items-center gap-1.5 rounded-xl border border-danger/30 bg-danger/10 px-3 py-2 text-xs font-semibold text-danger transition-colors hover:bg-danger hover:text-white"
                      >
                        <XCircle className="h-3.5 w-3.5" />
                        Cancel Order
                      </button>
                    ) : null}

                    {canRefund ? (
                      <button
                        type="button"
                        onClick={openMarkRefundedModal}
                        className="inline-flex items-center gap-1.5 rounded-xl bg-ember px-3 py-2 text-xs font-semibold text-white transition-colors hover:bg-ember-dark"
                      >
                        <RotateCcw className="h-3.5 w-3.5" />
                        Mark Refunded
                      </button>
                    ) : null}

                    {!canAssign &&
                    !canConfirm &&
                    !needsRiderBeforeConfirm &&
                    !canCancel &&
                    !canRefund ? (
                      <p className="text-xs text-muted-ink">
                        No further admin override actions are available for this
                        order state.
                      </p>
                    ) : null}
                  </div>

                  {needsRiderBeforeConfirm ? (
                    <p className="mt-2.5 flex items-center gap-1.5 text-xs text-amber-800">
                      <AlertTriangle className="h-3.5 w-3.5 shrink-0" />
                      Assign a rider first before force-confirming a delivery
                      order.
                    </p>
                  ) : null}
                </section>

                {/* Parties & Campus Drop-off */}
                <section className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                  <div className="rounded-2xl border border-cream-variant bg-surface p-4 shadow-xs">
                    <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wide text-muted-ink">
                      <User className="h-3.5 w-3.5 text-ember-dark" />
                      Customer
                    </div>
                    <p className="mt-2 text-sm font-bold text-ink">
                      {customerProfile?.full_name?.trim() || "Unnamed Customer"}
                    </p>
                    <p className="mt-0.5 flex items-center gap-1.5 text-xs text-muted-ink">
                      <Phone className="h-3 w-3" />
                      {customerProfile?.phone || "No phone on file"}
                    </p>
                  </div>

                  <div className="rounded-2xl border border-cream-variant bg-surface p-4 shadow-xs">
                    <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wide text-muted-ink">
                      <Store className="h-3.5 w-3.5 text-ember-dark" />
                      Vendor
                    </div>
                    <p className="mt-2 text-sm font-bold text-ink">
                      {vendor?.name ?? `Vendor #${order.vendor_id}`}
                    </p>
                    <p className="mt-0.5 text-xs text-muted-ink">
                      {vendor?.address_notes || "Campus partner kitchen"}
                    </p>
                  </div>

                  <div className="rounded-2xl border border-cream-variant bg-surface p-4 shadow-xs">
                    <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wide text-muted-ink">
                      <Bike className="h-3.5 w-3.5 text-ember-dark" />
                      Assigned Rider
                    </div>
                    {order.fulfillment_mode === "pickup" ? (
                      <p className="mt-2 text-xs font-medium text-muted-ink">
                        Customer pickup (no rider required)
                      </p>
                    ) : order.rider_id ? (
                      <>
                        <p className="mt-2 text-sm font-bold text-ink">
                          {assignedRiderProfile?.full_name?.trim() ||
                            "Assigned Rider"}
                        </p>
                        <p className="mt-0.5 flex items-center gap-1.5 text-xs text-muted-ink">
                          <Phone className="h-3 w-3" />
                          {assignedRiderProfile?.phone || "No phone on file"}
                        </p>
                        {assignedRiderRecord ? (
                          <p className="mt-1 text-[11px] text-muted-ink">
                            {formatVehicleLabel(assignedRiderRecord.vehicle_type)}
                            {assignedRiderRecord.plate_number
                              ? ` • ${assignedRiderRecord.plate_number}`
                              : ""}
                          </p>
                        ) : null}
                      </>
                    ) : (
                      <p className="mt-2 text-xs font-semibold text-amber-800">
                        Unassigned
                      </p>
                    )}
                  </div>

                  <div className="rounded-2xl border border-cream-variant bg-surface p-4 shadow-xs">
                    <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wide text-muted-ink">
                      <MapPin className="h-3.5 w-3.5 text-ember-dark" />
                      Campus Drop-off
                    </div>
                    <p className="mt-2 text-sm font-bold text-ink">
                      {order.delivery_location_name ||
                        campusLocation?.name ||
                        (order.fulfillment_mode === "pickup"
                          ? "Vendor Counter Pickup"
                          : "Campus Drop-off")}
                    </p>
                    {campusLocation?.landmark_notes ? (
                      <p className="mt-0.5 text-xs text-muted-ink">
                        Landmark: {campusLocation.landmark_notes}
                      </p>
                    ) : null}
                    {order.delivery_notes ? (
                      <p className="mt-1 rounded-lg bg-cream px-2.5 py-1.5 text-xs text-ink">
                        Note: {order.delivery_notes}
                      </p>
                    ) : null}
                  </div>
                </section>

                {/* Line Items & Totals Breakdown */}
                <section className="rounded-2xl border border-cream-variant bg-surface p-4 shadow-xs">
                  <h3 className="text-xs font-bold uppercase tracking-wide text-muted-ink">
                    Order Items &amp; Financial Breakdown
                  </h3>

                  <div className="mt-3 divide-y divide-cream-variant">
                    {bundle.items.length === 0 ? (
                      <p className="py-3 text-xs text-muted-ink">
                        No line items found for this order.
                      </p>
                    ) : (
                      bundle.items.map((item) => {
                        const opts = optionsByItemId.get(item.id) ?? [];
                        return (
                          <div key={item.id} className="py-3 first:pt-0">
                            <div className="flex items-start justify-between gap-3">
                              <div className="min-w-0">
                                <p className="text-sm font-semibold text-ink">
                                  <span className="mr-1.5 inline-flex h-5 min-w-5 items-center justify-center rounded-md bg-cream px-1.5 font-mono text-xs font-bold text-ember-dark">
                                    {item.quantity}×
                                  </span>
                                  {item.item_name}
                                </p>
                                <p className="mt-0.5 text-[11px] text-muted-ink">
                                  Unit: {formatPesewas(item.unit_price_pesewas)}
                                </p>
                                {opts.length > 0 ? (
                                  <ul className="mt-1.5 space-y-0.5 pl-2 text-xs text-muted-ink">
                                    {opts.map((opt) => (
                                      <li key={opt.id}>
                                        • {opt.option_group_name}:{" "}
                                        <span className="font-medium text-ink">
                                          {opt.option_name}
                                        </span>
                                        {opt.price_delta_pesewas !== 0 ? (
                                          <span>
                                            {" "}
                                            (+
                                            {formatPesewas(
                                              opt.price_delta_pesewas,
                                            )}
                                            )
                                          </span>
                                        ) : null}
                                      </li>
                                    ))}
                                  </ul>
                                ) : null}
                                {item.special_instructions ? (
                                  <div className="mt-2 rounded-lg border border-gold bg-gold/25 px-2.5 py-1.5 text-xs text-ink">
                                    <span className="font-semibold">
                                      Special instructions:{" "}
                                    </span>
                                    {item.special_instructions}
                                  </div>
                                ) : null}
                              </div>
                              <span className="shrink-0 font-mono text-sm font-semibold text-ink">
                                {formatPesewas(item.line_total_pesewas)}
                              </span>
                            </div>
                          </div>
                        );
                      })
                    )}
                  </div>

                  {/* Full Integer Totals Breakdown */}
                  <div className="mt-4 space-y-1.5 border-t border-cream-variant pt-3 text-xs">
                    <div className="flex items-center justify-between text-muted-ink">
                      <span>Subtotal</span>
                      <span className="font-mono text-ink">
                        {formatPesewas(order.subtotal_pesewas)}
                      </span>
                    </div>
                    <div className="flex items-center justify-between text-muted-ink">
                      <span>Delivery Fee</span>
                      <span className="font-mono text-ink">
                        {formatPesewas(order.delivery_fee_pesewas)}
                      </span>
                    </div>
                    <div className="flex items-center justify-between text-muted-ink">
                      <span>Service Fee</span>
                      <span className="font-mono text-ink">
                        {formatPesewas(order.service_fee_pesewas)}
                      </span>
                    </div>
                    <div className="flex items-center justify-between text-muted-ink">
                      <span>
                        Commission ({formatBpsAsPercent(order.commission_bps)})
                      </span>
                      <span className="font-mono text-ink">
                        {formatPesewas(order.commission_pesewas)}
                      </span>
                    </div>
                    <div className="flex items-center justify-between text-muted-ink">
                      <span>Vendor Net</span>
                      <span className="font-mono text-ink">
                        {formatPesewas(order.vendor_net_pesewas)}
                      </span>
                    </div>
                    <div className="flex items-center justify-between text-muted-ink">
                      <span>Rider Payout</span>
                      <span className="font-mono text-ink">
                        {formatPesewas(order.rider_payout_pesewas)}
                      </span>
                    </div>
                    <div className="flex items-center justify-between border-t border-cream-variant pt-2 text-sm font-bold text-ink">
                      <span>Total</span>
                      <span className="font-mono">
                        {formatPesewas(order.total_pesewas)}
                      </span>
                    </div>
                  </div>
                </section>

                {/* Order Secrets & Proof-of-Delivery Photo Panel */}
                <section className="rounded-2xl border border-cream-variant bg-surface p-4 shadow-xs">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wide text-muted-ink">
                      <KeyRound className="h-3.5 w-3.5 text-ember-dark" />
                      Delivery PIN &amp; Proof of Delivery
                    </div>
                    {isPinLocked ? (
                      <StatusBadge
                        value="pin_locked"
                        label="PIN-LOCKED"
                        tone="danger"
                        icon={<ShieldAlert className="h-3 w-3" />}
                      />
                    ) : null}
                  </div>

                  {isPinLocked ? (
                    <div className="mt-3 rounded-xl border border-danger/30 bg-danger/10 px-3.5 py-2.5 text-xs text-danger">
                      <p className="font-bold">
                        Delivery PIN is locked after repeated failed attempts.
                      </p>
                      <p className="mt-0.5">
                        Verify drop-off with the customer/rider (or proof photo
                        below) and use <strong>Force Confirm Delivery</strong>{" "}
                        to resolve.
                      </p>
                    </div>
                  ) : null}

                  {secret ? (
                    <div className="mt-3 grid grid-cols-2 gap-3 sm:grid-cols-4">
                      <div className="rounded-xl bg-cream px-3 py-2.5">
                        <p className="text-[11px] font-medium text-muted-ink">
                          Delivery Code
                        </p>
                        <p className="mt-1 font-mono text-base font-bold tracking-widest text-ink">
                          {secret.delivery_code}
                        </p>
                      </div>
                      <div className="rounded-xl bg-cream px-3 py-2.5">
                        <p className="text-[11px] font-medium text-muted-ink">
                          Failed Attempts
                        </p>
                        <p
                          className={`mt-1 text-base font-bold ${
                            secret.failed_attempts > 0
                              ? "text-danger"
                              : "text-ink"
                          }`}
                        >
                          {secret.failed_attempts}
                        </p>
                      </div>
                      <div className="rounded-xl bg-cream px-3 py-2.5">
                        <p className="text-[11px] font-medium text-muted-ink">
                          Locked At
                        </p>
                        <p className="mt-1 text-xs font-semibold text-ink">
                          {formatDateTime(secret.locked_at)}
                        </p>
                      </div>
                      <div className="rounded-xl bg-cream px-3 py-2.5">
                        <p className="text-[11px] font-medium text-muted-ink">
                          Verified At
                        </p>
                        <p className="mt-1 text-xs font-semibold text-ink">
                          {formatDateTime(secret.verified_at)}
                        </p>
                      </div>
                    </div>
                  ) : (
                    <p className="mt-3 text-xs text-muted-ink">
                      No delivery PIN record exists for this order yet.
                    </p>
                  )}

                  {/* Proof of Delivery Photo */}
                  <div className="mt-4 border-t border-cream-variant pt-4">
                    <div className="flex items-center justify-between gap-2">
                      <span className="flex items-center gap-1.5 text-xs font-semibold text-ink">
                        <Camera className="h-3.5 w-3.5 text-ember-dark" />
                        Proof-of-Delivery Photo
                      </span>
                      {proofUrl ? (
                        <a
                          href={proofUrl}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="inline-flex items-center gap-1 text-xs font-semibold text-ember-dark hover:text-ember"
                        >
                          Open full photo
                          <ExternalLink className="h-3 w-3" />
                        </a>
                      ) : null}
                    </div>

                    {order.delivery_photo_path === null ? (
                      <p className="mt-2 text-xs text-muted-ink">
                        No proof photo uploaded for this order.
                      </p>
                    ) : proofLoading ? (
                      <div className="mt-2 h-44 animate-pulse rounded-xl bg-cream" />
                    ) : proofError ? (
                      <div className="mt-2">
                        <ErrorBanner message={proofError} />
                      </div>
                    ) : proofUrl ? (
                      <div className="mt-2 overflow-hidden rounded-xl border border-cream-variant bg-cream">
                        <Image
                          src={proofUrl}
                          alt={`Proof of delivery for order ${order.order_code}`}
                          width={640}
                          height={420}
                          unoptimized
                          className="max-h-72 w-full object-contain"
                        />
                      </div>
                    ) : null}
                  </div>
                </section>

                {/* Live Order Chat Panel */}
                <section className="rounded-2xl border border-cream-variant bg-surface p-4 shadow-xs">
                  <div className="flex items-center justify-between gap-2">
                    <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wide text-muted-ink">
                      <MessageSquare className="h-3.5 w-3.5 text-ember-dark" />
                      Order Chat ({messages.length})
                    </div>
                    <StatusBadge
                      value={chatLive ? "live" : "connecting"}
                      label={chatLive ? "Live" : "Syncing"}
                      tone={chatLive ? "success" : "neutral"}
                    />
                  </div>

                  <div className="mt-3 max-h-64 space-y-2.5 overflow-y-auto rounded-xl border border-cream-variant bg-cream/60 p-3">
                    {messages.length === 0 ? (
                      <p className="py-6 text-center text-xs text-muted-ink">
                        No messages exchanged on this order yet.
                      </p>
                    ) : (
                      messages.map((msg) => {
                        const sender = profileById.get(msg.sender_id);
                        const senderName =
                          sender?.full_name?.trim() || msg.sender_role;
                        const isAdminMsg = msg.sender_role === "admin";
                        return (
                          <div
                            key={msg.id}
                            className={`rounded-xl border px-3 py-2 text-xs ${
                              isAdminMsg
                                ? "border-ember/30 bg-ember/10"
                                : "border-cream-variant bg-surface"
                            }`}
                          >
                            <div className="flex flex-wrap items-center justify-between gap-2">
                              <div className="flex items-center gap-1.5">
                                <StatusBadge
                                  value={msg.sender_role}
                                  tone={getSenderRoleTone(msg.sender_role)}
                                />
                                <span className="font-semibold text-ink">
                                  {senderName}
                                </span>
                              </div>
                              <span className="text-[11px] text-muted-ink">
                                {formatDateTime(msg.created_at)}
                              </span>
                            </div>
                            <p className="mt-1.5 whitespace-pre-wrap break-words text-ink">
                              {msg.body}
                            </p>
                          </div>
                        );
                      })
                    )}
                    <div ref={chatEndRef} />
                  </div>

                  {chatWritable ? (
                    <form
                      onSubmit={(event) => void handleSendChatMessage(event)}
                      className="mt-3 space-y-2"
                    >
                      <ErrorBanner
                        message={chatError}
                        onDismiss={() => setChatError(null)}
                      />
                      <div className="flex gap-2">
                        <textarea
                          rows={2}
                          maxLength={1000}
                          value={chatBody}
                          onChange={(event) => {
                            setChatBody(event.target.value);
                            if (chatError) setChatError(null);
                          }}
                          placeholder="Send an admin message to customer & rider..."
                          className="flex-1 resize-none rounded-xl border border-cream-variant bg-cream/40 px-3 py-2 text-xs text-ink placeholder:text-muted-ink focus:border-ember focus:bg-surface focus:outline-none"
                        />
                        <button
                          type="submit"
                          disabled={chatSending || chatBody.trim().length === 0}
                          className="inline-flex shrink-0 items-center justify-center gap-1.5 self-end rounded-xl bg-ember px-3.5 py-2.5 text-xs font-semibold text-white transition-colors hover:bg-ember-dark disabled:cursor-not-allowed disabled:opacity-50"
                        >
                          <Send className="h-3.5 w-3.5" />
                          {chatSending ? "Sending..." : "Send"}
                        </button>
                      </div>
                      <p className="text-right text-[11px] text-muted-ink">
                        {chatBody.trim().length} / 1000 characters
                      </p>
                    </form>
                  ) : (
                    <p className="mt-3 rounded-xl border border-cream-variant bg-cream/60 px-3 py-2 text-xs text-muted-ink">
                      Chat is read-only. Admin replies are enabled only for
                      delivery orders with an assigned rider in{" "}
                      <strong>preparing</strong>,{" "}
                      <strong>ready for pickup</strong>, or{" "}
                      <strong>picked up</strong> status.
                    </p>
                  )}
                </section>

                {/* Order Events Chronological Timeline */}
                <section className="rounded-2xl border border-cream-variant bg-surface p-4 shadow-xs">
                  <div className="flex items-center gap-2 text-xs font-bold uppercase tracking-wide text-muted-ink">
                    <Clock className="h-3.5 w-3.5 text-ember-dark" />
                    Audit Timeline ({bundle.events.length})
                  </div>

                  {bundle.events.length === 0 ? (
                    <p className="mt-3 text-xs text-muted-ink">
                      No audit events recorded yet.
                    </p>
                  ) : (
                    <ol className="mt-3 space-y-3 border-l-2 border-cream-variant pl-4">
                      {bundle.events.map((evt) => {
                        const actor = evt.actor_id
                          ? profileById.get(evt.actor_id)
                          : undefined;
                        const metadataEntries = Object.entries(
                          evt.metadata ?? {},
                        );
                        return (
                          <li key={evt.id} className="relative">
                            <span className="absolute -left-[21px] top-1 h-2.5 w-2.5 rounded-full border-2 border-surface bg-ember" />
                            <div className="flex flex-wrap items-center justify-between gap-2">
                              <div className="flex flex-wrap items-center gap-1.5">
                                <span className="text-xs font-bold text-ink">
                                  {evt.event_type
                                    .replace(/_/g, " ")
                                    .replace(/\b\w/g, (c) => c.toUpperCase())}
                                </span>
                                <StatusBadge
                                  value={evt.actor_role}
                                  tone="neutral"
                                />
                                {actor?.full_name ? (
                                  <span className="text-[11px] text-muted-ink">
                                    by {actor.full_name}
                                  </span>
                                ) : null}
                              </div>
                              <span className="text-[11px] text-muted-ink">
                                {formatDateTime(evt.created_at)}
                              </span>
                            </div>

                            {evt.from_status || evt.to_status ? (
                              <p className="mt-1 text-[11px] text-muted-ink">
                                Status:{" "}
                                <span className="font-mono text-ink">
                                  {evt.from_status ?? "none"}
                                </span>{" "}
                                →{" "}
                                <span className="font-mono font-semibold text-ink">
                                  {evt.to_status ?? "none"}
                                </span>
                              </p>
                            ) : null}

                            {metadataEntries.length > 0 ? (
                              <div className="mt-1.5 flex flex-wrap gap-1.5">
                                {metadataEntries.map(([key, val]) => (
                                  <span
                                    key={key}
                                    className="rounded-md bg-cream px-2 py-0.5 font-mono text-[11px] text-muted-ink"
                                  >
                                    {key}: {formatMetadataValue(val)}
                                  </span>
                                ))}
                              </div>
                            ) : null}
                          </li>
                        );
                      })}
                    </ol>
                  )}
                </section>
              </>
            ) : null}
          </div>
        </aside>
      </div>

      {/* Modal 1: Assign / Unassign Rider */}
      <Modal
        open={activeModal === "assign_rider"}
        title="Assign or Unassign Rider"
        description={
          order
            ? `Select an approved active rider for ${order.order_code}, or unassign the current rider.`
            : undefined
        }
        onClose={() => {
          if (!modalSubmitting) setActiveModal(null);
        }}
        footer={
          <>
            <button
              type="button"
              disabled={modalSubmitting}
              onClick={() => setActiveModal(null)}
              className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink hover:bg-cream disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={modalSubmitting}
              onClick={() => void handleAssignRiderSubmit()}
              className="rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white hover:bg-ember-dark disabled:opacity-50"
            >
              {modalSubmitting ? "Saving..." : "Save Assignment"}
            </button>
          </>
        }
      >
        <div className="space-y-4">
          <ErrorBanner
            message={modalError}
            onDismiss={() => setModalError(null)}
          />

          <div>
            <label
              htmlFor="assign-rider-select"
              className="block text-xs font-semibold text-ink"
            >
              Approved Active Rider
            </label>
            <select
              id="assign-rider-select"
              value={selectedRiderId}
              onChange={(event) => setSelectedRiderId(event.target.value)}
              className="mt-1.5 w-full rounded-xl border border-cream-variant bg-surface px-3 py-2.5 text-sm text-ink focus:border-ember focus:outline-none"
            >
              <option value="">— Unassign Rider (None) —</option>
              {eligibleRiders.map(({ rider, profile }) => (
                <option key={rider.user_id} value={rider.user_id}>
                  {profile.full_name?.trim() || "Unnamed Rider"} (
                  {formatVehicleLabel(rider.vehicle_type)}) •{" "}
                  {rider.is_online ? "Online" : "Offline"} • Cash:{" "}
                  {formatPesewas(rider.cash_on_hand_pesewas)}
                </option>
              ))}
            </select>
            {eligibleRiders.length === 0 ? (
              <p className="mt-1.5 text-xs text-muted-ink">
                No approved active riders are currently available.
              </p>
            ) : null}
          </div>

          <label className="flex items-start gap-2.5 rounded-xl border border-cream-variant bg-cream/50 p-3 text-xs text-ink">
            <input
              type="checkbox"
              checked={forceAssign}
              onChange={(event) => setForceAssign(event.target.checked)}
              className="mt-0.5 h-4 w-4 rounded border-cream-variant accent-ember"
            />
            <span>
              <strong className="block font-semibold">
                Force override active-job / COD limit
              </strong>
              <span className="text-muted-ink">
                Bypass rider single-active-delivery or cash-on-hand limit checks
                (p_force = true).
              </span>
            </span>
          </label>
        </div>
      </Modal>

      {/* Modal 2: Force Confirm Delivery */}
      <Modal
        open={activeModal === "confirm_delivery"}
        title="Force Confirm Delivery"
        description={
          order
            ? `Override PIN verification and finalize delivery for ${order.order_code}. This posts vendor/rider payouts and COD cash ledgers.`
            : undefined
        }
        onClose={() => {
          if (!modalSubmitting) setActiveModal(null);
        }}
        footer={
          <>
            <button
              type="button"
              disabled={modalSubmitting}
              onClick={() => setActiveModal(null)}
              className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink hover:bg-cream disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={modalSubmitting || confirmReason.trim().length === 0}
              onClick={() => void handleConfirmDeliverySubmit()}
              className="rounded-xl bg-success px-4 py-2 text-xs font-semibold text-white hover:opacity-90 disabled:opacity-50"
            >
              {modalSubmitting ? "Confirming..." : "Confirm Delivered"}
            </button>
          </>
        }
      >
        <div className="space-y-3">
          <ErrorBanner
            message={modalError}
            onDismiss={() => setModalError(null)}
          />
          <div>
            <label
              htmlFor="confirm-delivery-reason"
              className="block text-xs font-semibold text-ink"
            >
              Confirmation Reason <span className="text-danger">*</span>
            </label>
            <textarea
              id="confirm-delivery-reason"
              rows={3}
              value={confirmReason}
              onChange={(event) => {
                setConfirmReason(event.target.value);
                if (modalError) setModalError(null);
              }}
              placeholder="e.g. Verified drop-off via phone call with customer and reviewed proof photo after PIN lockout."
              className="mt-1.5 w-full rounded-xl border border-cream-variant bg-surface px-3 py-2 text-sm text-ink placeholder:text-muted-ink focus:border-ember focus:outline-none"
            />
          </div>
        </div>
      </Modal>

      {/* Modal 3: Cancel Order */}
      <Modal
        open={activeModal === "cancel_order"}
        title="Cancel Order"
        description={
          order
            ? `Cancel ${order.order_code}. Paid MoMo orders will automatically transition to refund_pending.`
            : undefined
        }
        onClose={() => {
          if (!modalSubmitting) setActiveModal(null);
        }}
        footer={
          <>
            <button
              type="button"
              disabled={modalSubmitting}
              onClick={() => setActiveModal(null)}
              className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink hover:bg-cream disabled:opacity-50"
            >
              Keep Order
            </button>
            <button
              type="button"
              disabled={modalSubmitting || cancelReason.trim().length === 0}
              onClick={() => void handleCancelOrderSubmit()}
              className="rounded-xl bg-danger px-4 py-2 text-xs font-semibold text-white hover:opacity-90 disabled:opacity-50"
            >
              {modalSubmitting ? "Cancelling..." : "Confirm Cancellation"}
            </button>
          </>
        }
      >
        <div className="space-y-3">
          <ErrorBanner
            message={modalError}
            onDismiss={() => setModalError(null)}
          />
          <div>
            <label
              htmlFor="cancel-order-reason"
              className="block text-xs font-semibold text-ink"
            >
              Cancellation Reason <span className="text-danger">*</span>
            </label>
            <textarea
              id="cancel-order-reason"
              rows={3}
              value={cancelReason}
              onChange={(event) => {
                setCancelReason(event.target.value);
                if (modalError) setModalError(null);
              }}
              placeholder="e.g. Vendor out of stock and customer requested cancellation."
              className="mt-1.5 w-full rounded-xl border border-cream-variant bg-surface px-3 py-2 text-sm text-ink placeholder:text-muted-ink focus:border-ember focus:outline-none"
            />
          </div>
        </div>
      </Modal>

      {/* Modal 4: Mark Refunded */}
      <Modal
        open={activeModal === "mark_refunded"}
        title="Mark Order Refunded"
        description={
          order
            ? `Record the Paystack refund reference for ${order.order_code} (${formatPesewas(order.total_pesewas)}).`
            : undefined
        }
        onClose={() => {
          if (!modalSubmitting) setActiveModal(null);
        }}
        footer={
          <>
            <button
              type="button"
              disabled={modalSubmitting}
              onClick={() => setActiveModal(null)}
              className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink hover:bg-cream disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={modalSubmitting || refundReference.trim().length === 0}
              onClick={() => void handleMarkRefundedSubmit()}
              className="rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white hover:bg-ember-dark disabled:opacity-50"
            >
              {modalSubmitting ? "Recording..." : "Mark Refunded"}
            </button>
          </>
        }
      >
        <div className="space-y-3">
          <ErrorBanner
            message={modalError}
            onDismiss={() => setModalError(null)}
          />
          <div>
            <label
              htmlFor="refund-reference-input"
              className="block text-xs font-semibold text-ink"
            >
              Paystack Refund Reference <span className="text-danger">*</span>
            </label>
            <input
              id="refund-reference-input"
              type="text"
              value={refundReference}
              onChange={(event) => {
                setRefundReference(event.target.value);
                if (modalError) setModalError(null);
              }}
              placeholder="e.g. RF_9482716253_PAYSTACK"
              className="mt-1.5 w-full rounded-xl border border-cream-variant bg-surface px-3 py-2.5 font-mono text-sm text-ink placeholder:text-muted-ink focus:border-ember focus:outline-none"
            />
          </div>
        </div>
      </Modal>
    </>
  );
}
