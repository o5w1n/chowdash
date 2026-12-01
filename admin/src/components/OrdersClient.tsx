"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  AlertTriangle,
  Bike,
  Filter,
  KeyRound,
  Radio,
  RefreshCw,
  RotateCcw,
  Search,
  X,
} from "lucide-react";
import { EmptyState } from "@/components/EmptyState";
import { ErrorBanner } from "@/components/ErrorBanner";
import { OrderDetailDrawer } from "@/components/OrderDetailDrawer";
import { StatusBadge } from "@/components/StatusBadge";
import { mapSupabaseError } from "@/lib/errors";
import { formatPesewas } from "@/lib/money";
import {
  canAdminMarkRefunded,
  isOrderPinLockedAndUnresolved,
} from "@/lib/orders";
import {
  fetchCampusLocations,
  fetchOrders,
  fetchOrderSecrets,
  fetchProfiles,
  fetchRiderProfiles,
  fetchVendors,
} from "@/lib/supabase/admin-api";
import { createBrowserSupabaseClient } from "@/lib/supabase/client";
import type {
  CampusLocationRow,
  FulfillmentMode,
  OrderRow,
  OrderSecretRow,
  OrderStatus,
  PaymentMethod,
  ProfileRow,
  RiderProfileRow,
  VendorRow,
} from "@/lib/types";

interface OrdersClientProps {
  initialOrderId?: number | null;
}

const ORDER_STATUS_OPTIONS: { value: OrderStatus; label: string }[] = [
  { value: "pending_payment", label: "Pending Payment" },
  { value: "payment_failed", label: "Payment Failed" },
  { value: "placed", label: "Placed" },
  { value: "accepted", label: "Accepted" },
  { value: "preparing", label: "Preparing" },
  { value: "ready_for_pickup", label: "Ready for Pickup" },
  { value: "picked_up", label: "Picked Up" },
  { value: "delivered", label: "Delivered" },
  { value: "cancelled", label: "Cancelled" },
];

function formatDateTime(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("en-GH", {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function isUnassignedReadyDelivery(order: OrderRow): boolean {
  return (
    order.fulfillment_mode === "delivery" &&
    order.status === "ready_for_pickup" &&
    order.rider_id === null
  );
}

export function OrdersClient({ initialOrderId = null }: OrdersClientProps) {
  const [orders, setOrders] = useState<OrderRow[]>([]);
  const [secrets, setSecrets] = useState<OrderSecretRow[]>([]);
  const [vendors, setVendors] = useState<VendorRow[]>([]);
  const [riderProfiles, setRiderProfiles] = useState<RiderProfileRow[]>([]);
  const [profiles, setProfiles] = useState<ProfileRow[]>([]);
  const [campusLocations, setCampusLocations] = useState<CampusLocationRow[]>(
    [],
  );

  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [realtimeConnected, setRealtimeConnected] = useState(false);

  // Filters
  const [searchQuery, setSearchQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState<OrderStatus | "all">("all");
  const [paymentMethodFilter, setPaymentMethodFilter] = useState<
    PaymentMethod | "all"
  >("all");
  const [fulfillmentFilter, setFulfillmentFilter] = useState<
    FulfillmentMode | "all"
  >("all");
  const [attentionOnly, setAttentionOnly] = useState(false);

  // Selected order drawer
  const [selectedOrderId, setSelectedOrderId] = useState<number | null>(
    initialOrderId,
  );

  const secretRefreshTimerRef = useRef<ReturnType<typeof setTimeout> | null>(
    null,
  );

  const loadAllData = useCallback(async (isManualRefresh = false) => {
    if (isManualRefresh) {
      setRefreshing(true);
    } else {
      setLoading(true);
    }
    setError(null);

    try {
      const client = createBrowserSupabaseClient();
      const [
        ordersData,
        secretsData,
        vendorsData,
        riderProfilesData,
        profilesData,
        campusLocationsData,
      ] = await Promise.all([
        fetchOrders(client),
        fetchOrderSecrets(client),
        fetchVendors(client),
        fetchRiderProfiles(client),
        fetchProfiles(client),
        fetchCampusLocations(client),
      ]);

      setOrders(ordersData);
      setSecrets(secretsData);
      setVendors(vendorsData);
      setRiderProfiles(riderProfilesData);
      setProfiles(profilesData);
      setCampusLocations(campusLocationsData);
    } catch (err) {
      setError(mapSupabaseError(err));
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  const refreshOrdersAndSecrets = useCallback(async () => {
    try {
      const client = createBrowserSupabaseClient();
      const [ordersData, secretsData, riderProfilesData] = await Promise.all([
        fetchOrders(client),
        fetchOrderSecrets(client),
        fetchRiderProfiles(client),
      ]);
      setOrders(ordersData);
      setSecrets(secretsData);
      setRiderProfiles(riderProfilesData);
    } catch (err) {
      setError(mapSupabaseError(err));
    }
  }, []);

  useEffect(() => {
    void loadAllData(false);
  }, [loadAllData]);

  // Live Supabase Realtime subscription to public.orders
  useEffect(() => {
    const client = createBrowserSupabaseClient();
    const channel = client
      .channel("admin-orders-realtime")
      .on(
        "postgres_changes",
        {
          event: "*",
          schema: "public",
          table: "orders",
        },
        (payload) => {
          if (payload.eventType === "DELETE") {
            const oldRow = payload.old as Partial<OrderRow> | null;
            if (typeof oldRow?.id === "number") {
              setOrders((prev) => prev.filter((o) => o.id !== oldRow.id));
            }
          } else {
            const nextRow = payload.new as OrderRow | null;
            if (nextRow && typeof nextRow.id === "number") {
              setOrders((prev) => {
                const exists = prev.some((o) => o.id === nextRow.id);
                const updated = exists
                  ? prev.map((o) => (o.id === nextRow.id ? nextRow : o))
                  : [nextRow, ...prev];
                return updated.sort(
                  (a, b) =>
                    new Date(b.created_at).getTime() -
                    new Date(a.created_at).getTime(),
                );
              });
            }
          }

          // Debounced sync of order_secrets so PIN-locked state stays accurate
          if (secretRefreshTimerRef.current) {
            clearTimeout(secretRefreshTimerRef.current);
          }
          secretRefreshTimerRef.current = setTimeout(() => {
            void fetchOrderSecrets(client)
              .then((freshSecrets) => setSecrets(freshSecrets))
              .catch(() => {
                // Keep existing secrets snapshot on transient realtime sync error
              });
          }, 400);
        },
      )
      .subscribe((status) => {
        setRealtimeConnected(status === "SUBSCRIBED");
      });

    return () => {
      setRealtimeConnected(false);
      if (secretRefreshTimerRef.current) {
        clearTimeout(secretRefreshTimerRef.current);
        secretRefreshTimerRef.current = null;
      }
      void client.removeChannel(channel);
    };
  }, []);

  const secretByOrderId = useMemo(() => {
    const map = new Map<number, OrderSecretRow>();
    for (const secret of secrets) map.set(secret.order_id, secret);
    return map;
  }, [secrets]);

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

  const attentionCount = useMemo(() => {
    let count = 0;
    for (const order of orders) {
      const secret = secretByOrderId.get(order.id);
      if (
        isOrderPinLockedAndUnresolved(order, secret) ||
        canAdminMarkRefunded(order) ||
        isUnassignedReadyDelivery(order)
      ) {
        count += 1;
      }
    }
    return count;
  }, [orders, secretByOrderId]);

  const filteredOrders = useMemo(() => {
    const query = searchQuery.trim().toLowerCase();

    return orders.filter((order) => {
      if (statusFilter !== "all" && order.status !== statusFilter) {
        return false;
      }
      if (
        paymentMethodFilter !== "all" &&
        order.payment_method !== paymentMethodFilter
      ) {
        return false;
      }
      if (
        fulfillmentFilter !== "all" &&
        order.fulfillment_mode !== fulfillmentFilter
      ) {
        return false;
      }

      const secret = secretByOrderId.get(order.id);
      const isPinLocked = isOrderPinLockedAndUnresolved(order, secret);
      const isRefundPending = canAdminMarkRefunded(order);
      const isUnassignedReady = isUnassignedReadyDelivery(order);

      if (
        attentionOnly &&
        !isPinLocked &&
        !isRefundPending &&
        !isUnassignedReady
      ) {
        return false;
      }

      if (query.length > 0) {
        const customer = profileById.get(order.customer_id);
        const vendor = vendorById.get(order.vendor_id);
        const haystack = [
          order.order_code,
          customer?.full_name ?? "",
          customer?.phone ?? "",
          vendor?.name ?? "",
        ]
          .join(" ")
          .toLowerCase();

        if (!haystack.includes(query)) {
          return false;
        }
      }

      return true;
    });
  }, [
    orders,
    searchQuery,
    statusFilter,
    paymentMethodFilter,
    fulfillmentFilter,
    attentionOnly,
    secretByOrderId,
    profileById,
    vendorById,
  ]);

  const hasActiveFilters =
    searchQuery.trim().length > 0 ||
    statusFilter !== "all" ||
    paymentMethodFilter !== "all" ||
    fulfillmentFilter !== "all" ||
    attentionOnly;

  function resetFilters() {
    setSearchQuery("");
    setStatusFilter("all");
    setPaymentMethodFilter("all");
    setFulfillmentFilter("all");
    setAttentionOnly(false);
  }

  return (
    <div className="space-y-6">
      {/* Page Header */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-ink">
            Live Orders &amp; Dispatch
          </h1>
          <p className="mt-1 text-sm text-muted-ink">
            Monitor campus orders in real time, inspect delivery proofs &amp;
            chat, and apply admin overrides.
          </p>
        </div>

        <div className="flex items-center gap-3">
          <StatusBadge
            value={realtimeConnected ? "live" : "connecting"}
            label={realtimeConnected ? "Realtime Live" : "Connecting..."}
            tone={realtimeConnected ? "success" : "neutral"}
            icon={<Radio className="h-3 w-3" />}
          />
          <button
            type="button"
            onClick={() => void loadAllData(true)}
            disabled={loading || refreshing}
            className="inline-flex items-center gap-2 rounded-xl border border-cream-variant bg-surface px-3.5 py-2 text-xs font-semibold text-ink shadow-xs transition-colors hover:border-ember hover:text-ember-dark disabled:opacity-50"
          >
            <RefreshCw
              className={`h-3.5 w-3.5 ${refreshing ? "animate-spin" : ""}`}
            />
            {refreshing ? "Refreshing..." : "Refresh"}
          </button>
        </div>
      </div>

      <ErrorBanner message={error} onDismiss={() => setError(null)} />

      {/* Filter Bar */}
      <section className="rounded-2xl border border-cream-variant bg-surface p-4 shadow-xs">
        <div className="grid grid-cols-1 gap-3 md:grid-cols-2 xl:grid-cols-12">
          {/* Search */}
          <div className="relative xl:col-span-4">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-ink" />
            <input
              type="search"
              value={searchQuery}
              onChange={(event) => setSearchQuery(event.target.value)}
              placeholder="Search order code, customer, or vendor..."
              aria-label="Search orders"
              className="w-full rounded-xl border border-cream-variant bg-cream/40 py-2 pl-9 pr-3 text-xs text-ink placeholder:text-muted-ink focus:border-ember focus:bg-surface focus:outline-none"
            />
          </div>

          {/* Status Select */}
          <div className="xl:col-span-2">
            <select
              aria-label="Filter by order status"
              value={statusFilter}
              onChange={(event) =>
                setStatusFilter(event.target.value as OrderStatus | "all")
              }
              className="w-full rounded-xl border border-cream-variant bg-cream/40 px-3 py-2 text-xs font-medium text-ink focus:border-ember focus:bg-surface focus:outline-none"
            >
              <option value="all">All Statuses</option>
              {ORDER_STATUS_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>
          </div>

          {/* Payment Method Select */}
          <div className="xl:col-span-2">
            <select
              aria-label="Filter by payment method"
              value={paymentMethodFilter}
              onChange={(event) =>
                setPaymentMethodFilter(
                  event.target.value as PaymentMethod | "all",
                )
              }
              className="w-full rounded-xl border border-cream-variant bg-cream/40 px-3 py-2 text-xs font-medium text-ink focus:border-ember focus:bg-surface focus:outline-none"
            >
              <option value="all">All Payments</option>
              <option value="momo">Mobile Money (MoMo)</option>
              <option value="cod">Cash on Delivery (COD)</option>
            </select>
          </div>

          {/* Fulfillment Mode Select */}
          <div className="xl:col-span-2">
            <select
              aria-label="Filter by fulfillment mode"
              value={fulfillmentFilter}
              onChange={(event) =>
                setFulfillmentFilter(
                  event.target.value as FulfillmentMode | "all",
                )
              }
              className="w-full rounded-xl border border-cream-variant bg-cream/40 px-3 py-2 text-xs font-medium text-ink focus:border-ember focus:bg-surface focus:outline-none"
            >
              <option value="all">All Modes</option>
              <option value="delivery">Delivery</option>
              <option value="pickup">Pickup</option>
            </select>
          </div>

          {/* Attention Only Toggle */}
          <div className="xl:col-span-2">
            <button
              type="button"
              onClick={() => setAttentionOnly((prev) => !prev)}
              aria-pressed={attentionOnly}
              className={`flex w-full items-center justify-center gap-1.5 rounded-xl border px-3 py-2 text-xs font-semibold transition-colors ${
                attentionOnly
                  ? "border-danger bg-danger text-white"
                  : attentionCount > 0
                    ? "border-danger/40 bg-danger/10 text-danger hover:bg-danger/15"
                    : "border-cream-variant bg-cream/40 text-muted-ink hover:border-ember hover:text-ink"
              }`}
            >
              <AlertTriangle className="h-3.5 w-3.5 shrink-0" />
              <span>Attention Only</span>
              <span
                className={`rounded-full px-1.5 py-0.5 text-[10px] font-bold ${
                  attentionOnly
                    ? "bg-white/20 text-white"
                    : "bg-danger/15 text-danger"
                }`}
              >
                {attentionCount}
              </span>
            </button>
          </div>
        </div>

        <div className="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-cream-variant pt-3 text-xs text-muted-ink">
          <div className="flex items-center gap-1.5">
            <Filter className="h-3.5 w-3.5" />
            <span>
              Showing <strong className="text-ink">{filteredOrders.length}</strong>{" "}
              of <strong className="text-ink">{orders.length}</strong> orders
            </span>
          </div>

          {hasActiveFilters ? (
            <button
              type="button"
              onClick={resetFilters}
              className="inline-flex items-center gap-1 font-semibold text-ember-dark hover:text-ember"
            >
              <X className="h-3.5 w-3.5" />
              Clear filters
            </button>
          ) : null}
        </div>
      </section>

      {/* Orders Table */}
      {loading ? (
        <div className="space-y-3 rounded-2xl border border-cream-variant bg-surface p-5">
          {Array.from({ length: 6 }).map((_, idx) => (
            <div
              key={idx}
              className="h-12 animate-pulse rounded-xl bg-cream/70"
            />
          ))}
        </div>
      ) : filteredOrders.length === 0 ? (
        <EmptyState
          title={
            hasActiveFilters
              ? "No orders match your filters"
              : "No orders found yet"
          }
          description={
            hasActiveFilters
              ? "Try adjusting or clearing your search and status filters."
              : "Orders placed on campus will stream in here automatically via Supabase Realtime."
          }
          action={
            hasActiveFilters ? (
              <button
                type="button"
                onClick={resetFilters}
                className="rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white hover:bg-ember-dark"
              >
                Reset Filters
              </button>
            ) : undefined
          }
        />
      ) : (
        <div className="overflow-hidden rounded-2xl border border-cream-variant bg-surface shadow-xs">
          <div className="overflow-x-auto">
            <table className="min-w-full divide-y divide-cream-variant text-left text-xs">
              <thead className="bg-cream/60 text-[11px] font-bold uppercase tracking-wide text-muted-ink">
                <tr>
                  <th className="px-4 py-3">Order</th>
                  <th className="px-4 py-3">Customer</th>
                  <th className="px-4 py-3">Vendor</th>
                  <th className="px-4 py-3">Rider</th>
                  <th className="px-4 py-3">Mode / Payment</th>
                  <th className="px-4 py-3">Status</th>
                  <th className="px-4 py-3 text-right">Total</th>
                  <th className="px-4 py-3 text-right">Placed</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-cream-variant">
                {filteredOrders.map((order) => {
                  const secret = secretByOrderId.get(order.id);
                  const isPinLocked = isOrderPinLockedAndUnresolved(
                    order,
                    secret,
                  );
                  const isRefundPending = canAdminMarkRefunded(order);
                  const isUnassignedReady = isUnassignedReadyDelivery(order);

                  const customer = profileById.get(order.customer_id);
                  const vendor = vendorById.get(order.vendor_id);
                  const rider = order.rider_id
                    ? profileById.get(order.rider_id)
                    : undefined;

                  return (
                    <tr
                      key={order.id}
                      onClick={() => setSelectedOrderId(order.id)}
                      className={`cursor-pointer transition-colors hover:bg-cream/60 ${
                        selectedOrderId === order.id ? "bg-ember/5" : ""
                      }`}
                    >
                      <td className="px-4 py-3.5 align-top">
                        <div className="font-mono text-sm font-bold text-ink">
                          {order.order_code}
                        </div>
                        <div className="mt-1 flex flex-wrap gap-1">
                          {isPinLocked ? (
                            <StatusBadge
                              value="pin_locked"
                              label="PIN Locked"
                              tone="danger"
                              icon={<KeyRound className="h-3 w-3" />}
                            />
                          ) : null}
                          {isRefundPending ? (
                            <StatusBadge
                              value="refund_pending"
                              label="Refund Pending"
                              tone="danger"
                              icon={<RotateCcw className="h-3 w-3" />}
                            />
                          ) : null}
                          {isUnassignedReady ? (
                            <StatusBadge
                              value="unassigned_ready"
                              label="No Rider"
                              tone="warning"
                              icon={<Bike className="h-3 w-3" />}
                            />
                          ) : null}
                        </div>
                      </td>

                      <td className="px-4 py-3.5 align-top">
                        <p className="font-semibold text-ink">
                          {customer?.full_name?.trim() || "Unnamed Customer"}
                        </p>
                        <p className="mt-0.5 text-[11px] text-muted-ink">
                          {customer?.phone || "No phone"}
                        </p>
                      </td>

                      <td className="px-4 py-3.5 align-top">
                        <p className="font-semibold text-ink">
                          {vendor?.name ?? `Vendor #${order.vendor_id}`}
                        </p>
                        <p className="mt-0.5 max-w-[180px] truncate text-[11px] text-muted-ink">
                          {order.delivery_location_name ||
                            (order.fulfillment_mode === "pickup"
                              ? "Counter Pickup"
                              : "Campus Delivery")}
                        </p>
                      </td>

                      <td className="px-4 py-3.5 align-top">
                        {order.fulfillment_mode === "pickup" ? (
                          <span className="text-muted-ink">Pickup</span>
                        ) : order.rider_id ? (
                          <span className="font-medium text-ink">
                            {rider?.full_name?.trim() || "Assigned Rider"}
                          </span>
                        ) : (
                          <span className="font-semibold text-amber-800">
                            Unassigned
                          </span>
                        )}
                      </td>

                      <td className="px-4 py-3.5 align-top">
                        <div className="flex flex-wrap gap-1">
                          <StatusBadge
                            value={order.fulfillment_mode}
                            label={
                              order.fulfillment_mode === "delivery"
                                ? "Delivery"
                                : "Pickup"
                            }
                            tone="neutral"
                          />
                          <StatusBadge
                            value={order.payment_method}
                            label={
                              order.payment_method === "momo" ? "MoMo" : "COD"
                            }
                            tone="neutral"
                          />
                        </div>
                        <div className="mt-1">
                          <StatusBadge value={order.payment_status} />
                        </div>
                      </td>

                      <td className="px-4 py-3.5 align-top">
                        <StatusBadge value={order.status} />
                      </td>

                      <td className="px-4 py-3.5 text-right align-top font-mono text-sm font-bold text-ink">
                        {formatPesewas(order.total_pesewas)}
                      </td>

                      <td className="px-4 py-3.5 text-right align-top text-[11px] text-muted-ink whitespace-nowrap">
                        {formatDateTime(order.created_at)}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Slide-over Order Detail & Override Drawer */}
      <OrderDetailDrawer
        orderId={selectedOrderId}
        onClose={() => setSelectedOrderId(null)}
        vendors={vendors}
        riderProfiles={riderProfiles}
        profiles={profiles}
        campusLocations={campusLocations}
        onOrderUpdated={refreshOrdersAndSecrets}
      />
    </div>
  );
}
