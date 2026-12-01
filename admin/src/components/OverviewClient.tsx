"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import {
  AlertTriangle,
  ArrowRight,
  Banknote,
  Bike,
  CheckCircle2,
  ClipboardCheck,
  KeyRound,
  RefreshCw,
  RotateCcw,
  ShoppingBag,
  Store,
  Truck,
  Wallet,
} from "lucide-react";
import { EmptyState } from "@/components/EmptyState";
import { ErrorBanner } from "@/components/ErrorBanner";
import { StatusBadge } from "@/components/StatusBadge";
import { mapSupabaseError } from "@/lib/errors";
import { summarizeRiderPayouts, summarizeVendorPayouts } from "@/lib/ledgers";
import { formatPesewas } from "@/lib/money";
import {
  canAdminMarkRefunded,
  isOrderPinLockedAndUnresolved,
} from "@/lib/orders";
import {
  fetchAllRiderPayoutLedger,
  fetchAllVendorPayoutLedger,
  fetchOrders,
  fetchOrderSecrets,
  fetchProfiles,
  fetchRiderProfiles,
  fetchVendors,
} from "@/lib/supabase/admin-api";
import { createBrowserSupabaseClient } from "@/lib/supabase/client";
import type {
  OrderRow,
  OrderSecretRow,
  OrderStatus,
  ProfileRow,
  RiderPayoutLedgerRow,
  RiderProfileRow,
  VendorPayoutLedgerRow,
  VendorRow,
} from "@/lib/types";

const ACTIVE_DELIVERY_STATUSES: ReadonlySet<OrderStatus> = new Set([
  "placed",
  "accepted",
  "preparing",
  "ready_for_pickup",
  "picked_up",
]);

interface OverviewData {
  orders: OrderRow[];
  secrets: OrderSecretRow[];
  vendors: VendorRow[];
  riderProfiles: RiderProfileRow[];
  profiles: ProfileRow[];
  vendorLedger: VendorPayoutLedgerRow[];
  riderLedger: RiderPayoutLedgerRow[];
}

interface AttentionItem {
  order: OrderRow;
  isPinLocked: boolean;
  isRefundPending: boolean;
  isUnassignedReady: boolean;
}

function isSameLocalDay(isoDate: string, reference: Date): boolean {
  const parsed = new Date(isoDate);
  if (Number.isNaN(parsed.getTime())) return false;
  return (
    parsed.getFullYear() === reference.getFullYear() &&
    parsed.getMonth() === reference.getMonth() &&
    parsed.getDate() === reference.getDate()
  );
}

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

function formatVehicleLabel(vehicleType: RiderProfileRow["vehicle_type"]): string {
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

export function OverviewClient() {
  const [data, setData] = useState<OverviewData | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [lastUpdated, setLastUpdated] = useState<Date | null>(null);

  const loadData = useCallback(async (isManualRefresh = false) => {
    if (isManualRefresh) {
      setRefreshing(true);
    } else {
      setLoading(true);
    }
    setError(null);

    try {
      const client = createBrowserSupabaseClient();
      const [
        orders,
        secrets,
        vendors,
        riderProfiles,
        profiles,
        vendorLedger,
        riderLedger,
      ] = await Promise.all([
        fetchOrders(client),
        fetchOrderSecrets(client),
        fetchVendors(client),
        fetchRiderProfiles(client),
        fetchProfiles(client),
        fetchAllVendorPayoutLedger(client),
        fetchAllRiderPayoutLedger(client),
      ]);

      setData({
        orders,
        secrets,
        vendors,
        riderProfiles,
        profiles,
        vendorLedger,
        riderLedger,
      });
      setLastUpdated(new Date());
    } catch (err) {
      setError(mapSupabaseError(err));
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    void loadData(false);
  }, [loadData]);

  const computed = useMemo(() => {
    if (!data) return null;

    const now = new Date();
    const secretByOrderId = new Map<number, OrderSecretRow>();
    for (const secret of data.secrets) {
      secretByOrderId.set(secret.order_id, secret);
    }

    const vendorById = new Map<number, VendorRow>();
    for (const vendor of data.vendors) {
      vendorById.set(vendor.id, vendor);
    }

    const profileById = new Map<string, ProfileRow>();
    for (const profile of data.profiles) {
      profileById.set(profile.id, profile);
    }

    let todaysOrdersCount = 0;
    let activeDeliveriesCount = 0;
    let pinLockedUnresolvedCount = 0;
    let refundPendingCount = 0;
    const attentionItems: AttentionItem[] = [];

    for (const order of data.orders) {
      if (isSameLocalDay(order.created_at, now)) {
        todaysOrdersCount += 1;
      }
      if (
        order.fulfillment_mode === "delivery" &&
        ACTIVE_DELIVERY_STATUSES.has(order.status)
      ) {
        activeDeliveriesCount += 1;
      }

      const isPinLocked = isOrderPinLockedAndUnresolved(
        order,
        secretByOrderId.get(order.id),
      );
      const isRefundPending = canAdminMarkRefunded(order);
      const isUnassignedReady =
        order.fulfillment_mode === "delivery" &&
        order.status === "ready_for_pickup" &&
        order.rider_id === null;

      if (isPinLocked) {
        pinLockedUnresolvedCount += 1;
      }
      if (isRefundPending) {
        refundPendingCount += 1;
      }

      if (isPinLocked || isRefundPending || isUnassignedReady) {
        attentionItems.push({
          order,
          isPinLocked,
          isRefundPending,
          isUnassignedReady,
        });
      }
    }

    const pendingVendors = data.vendors.filter(
      (v) => v.approval_status === "pending",
    );
    const pendingRiders = data.riderProfiles.filter(
      (r) => r.approval_status === "pending",
    );
    const pendingApprovalsCount = pendingVendors.length + pendingRiders.length;

    const vendorPayoutsOwedPesewas = summarizeVendorPayouts(
      data.vendorLedger,
    ).balanceOwedPesewas;
    const riderPayoutsOwedPesewas = summarizeRiderPayouts(
      data.riderLedger,
    ).balanceOwedPesewas;
    const riderCashOnHandPesewas = data.riderProfiles.reduce(
      (sum, rider) => sum + rider.cash_on_hand_pesewas,
      0,
    );

    return {
      todaysOrdersCount,
      activeDeliveriesCount,
      pendingApprovalsCount,
      pinLockedUnresolvedCount,
      refundPendingCount,
      vendorPayoutsOwedPesewas,
      riderPayoutsOwedPesewas,
      riderCashOnHandPesewas,
      attentionItems,
      pendingVendors,
      pendingRiders,
      vendorById,
      profileById,
    };
  }, [data]);

  const kpiCards = computed
    ? [
        {
          label: "Today's Orders",
          value: computed.todaysOrdersCount.toLocaleString(),
          sublabel: "Placed since midnight",
          icon: ShoppingBag,
          tone: "ember" as const,
          href: "/orders",
        },
        {
          label: "Active Deliveries",
          value: computed.activeDeliveriesCount.toLocaleString(),
          sublabel: "In-flight delivery orders",
          icon: Truck,
          tone: "ember" as const,
          href: "/orders",
        },
        {
          label: "Pending Approvals",
          value: computed.pendingApprovalsCount.toLocaleString(),
          sublabel: `${computed.pendingVendors.length} vendor • ${computed.pendingRiders.length} rider`,
          icon: ClipboardCheck,
          tone:
            computed.pendingApprovalsCount > 0
              ? ("warning" as const)
              : ("neutral" as const),
          href: "/approvals",
        },
        {
          label: "PIN-Locked Unresolved",
          value: computed.pinLockedUnresolvedCount.toLocaleString(),
          sublabel: "Requires admin override",
          icon: KeyRound,
          tone:
            computed.pinLockedUnresolvedCount > 0
              ? ("danger" as const)
              : ("neutral" as const),
          href: "/orders",
        },
        {
          label: "Refund-Pending MoMo",
          value: computed.refundPendingCount.toLocaleString(),
          sublabel: "Awaiting Paystack refund ref",
          icon: RotateCcw,
          tone:
            computed.refundPendingCount > 0
              ? ("danger" as const)
              : ("neutral" as const),
          href: "/orders",
        },
        {
          label: "Vendor Payouts Owed",
          value: formatPesewas(computed.vendorPayoutsOwedPesewas),
          sublabel: "Net unpaid vendor ledger",
          icon: Store,
          tone: "neutral" as const,
          href: "/finance",
        },
        {
          label: "Rider Payouts Owed",
          value: formatPesewas(computed.riderPayoutsOwedPesewas),
          sublabel: "Net unpaid rider ledger",
          icon: Wallet,
          tone: "neutral" as const,
          href: "/finance",
        },
        {
          label: "Rider COD Cash on Hand",
          value: formatPesewas(computed.riderCashOnHandPesewas),
          sublabel: "Unremitted COD float",
          icon: Banknote,
          tone:
            computed.riderCashOnHandPesewas > 0
              ? ("warning" as const)
              : ("neutral" as const),
          href: "/finance",
        },
      ]
    : [];

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-ink">
            Operations Overview
          </h1>
          <p className="mt-1 text-sm text-muted-ink">
            Live campus order metrics, dispatch alerts, onboarding queues, and
            payout balances.
          </p>
        </div>

        <div className="flex items-center gap-3">
          {lastUpdated ? (
            <span className="text-xs text-muted-ink">
              Updated {lastUpdated.toLocaleTimeString("en-GH", { hour: "2-digit", minute: "2-digit", second: "2-digit" })}
            </span>
          ) : null}
          <button
            type="button"
            onClick={() => void loadData(true)}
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

      {loading && !computed ? (
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
          {Array.from({ length: 8 }).map((_, idx) => (
            <div
              key={idx}
              className="h-28 animate-pulse rounded-2xl border border-cream-variant bg-surface p-5"
            />
          ))}
        </div>
      ) : null}

      {computed ? (
        <>
          <section aria-label="Key performance indicators">
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
              {kpiCards.map((card) => {
                const Icon = card.icon;
                const iconClasses =
                  card.tone === "danger"
                    ? "bg-danger/15 text-danger"
                    : card.tone === "warning"
                      ? "bg-gold/60 text-ink"
                      : card.tone === "ember"
                        ? "bg-ember/15 text-ember-dark"
                        : "bg-cream text-muted-ink";
                const borderClasses =
                  card.tone === "danger"
                    ? "border-danger/30"
                    : "border-cream-variant";

                return (
                  <Link
                    key={card.label}
                    href={card.href}
                    className={`group flex flex-col justify-between rounded-2xl border ${borderClasses} bg-surface p-5 shadow-xs transition-all hover:border-ember/60 hover:shadow-sm`}
                  >
                    <div className="flex items-start justify-between gap-3">
                      <p className="text-xs font-semibold uppercase tracking-wide text-muted-ink">
                        {card.label}
                      </p>
                      <div
                        className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl ${iconClasses}`}
                      >
                        <Icon className="h-4 w-4" />
                      </div>
                    </div>
                    <div className="mt-3">
                      <p className="text-2xl font-bold tracking-tight text-ink">
                        {card.value}
                      </p>
                      <p className="mt-1 text-xs text-muted-ink">
                        {card.sublabel}
                      </p>
                    </div>
                  </Link>
                );
              })}
            </div>
          </section>

          <div className="grid grid-cols-1 gap-6 xl:grid-cols-3">
            {/* Attention Needed Queue */}
            <section className="xl:col-span-2 rounded-2xl border border-cream-variant bg-surface p-5 shadow-xs">
              <div className="mb-4 flex items-center justify-between gap-3">
                <div className="flex items-center gap-2.5">
                  <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-danger/15 text-danger">
                    <AlertTriangle className="h-4 w-4" />
                  </div>
                  <div>
                    <h2 className="text-base font-bold text-ink">
                      Attention Needed
                    </h2>
                    <p className="text-xs text-muted-ink">
                      PIN-locked unresolved orders, pending MoMo refunds, and
                      unassigned ready deliveries.
                    </p>
                  </div>
                </div>
                <Link
                  href="/orders"
                  className="inline-flex items-center gap-1 text-xs font-semibold text-ember-dark hover:text-ember"
                >
                  All Orders
                  <ArrowRight className="h-3.5 w-3.5" />
                </Link>
              </div>

              {computed.attentionItems.length === 0 ? (
                <EmptyState
                  title="All clear — no urgent order escalations"
                  description="No PIN-locked unresolved orders, refund-pending MoMo payments, or unassigned ready deliveries right now."
                  icon={<CheckCircle2 className="h-5 w-5 text-success" />}
                />
              ) : (
                <div className="divide-y divide-cream-variant rounded-xl border border-cream-variant">
                  {computed.attentionItems.map(
                    ({
                      order,
                      isPinLocked,
                      isRefundPending,
                      isUnassignedReady,
                    }) => {
                      const vendorName =
                        computed.vendorById.get(order.vendor_id)?.name ??
                        `Vendor #${order.vendor_id}`;

                      return (
                        <Link
                          key={order.id}
                          href={`/orders?orderId=${order.id}`}
                          className="flex flex-wrap items-center justify-between gap-3 px-4 py-3.5 transition-colors hover:bg-cream/60"
                        >
                          <div className="min-w-0 space-y-1">
                            <div className="flex flex-wrap items-center gap-2">
                              <span className="font-mono text-sm font-bold text-ink">
                                {order.order_code}
                              </span>
                              <StatusBadge value={order.status} />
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
                                  label="No Rider Assigned"
                                  tone="warning"
                                  icon={<Bike className="h-3 w-3" />}
                                />
                              ) : null}
                            </div>
                            <p className="truncate text-xs text-muted-ink">
                              {vendorName} •{" "}
                              {order.delivery_location_name ??
                                (order.fulfillment_mode === "pickup"
                                  ? "Pickup"
                                  : "Campus Delivery")}{" "}
                              • {formatDateTime(order.created_at)}
                            </p>
                          </div>

                          <div className="flex items-center gap-3">
                            <div className="text-right">
                              <p className="text-sm font-bold text-ink">
                                {formatPesewas(order.total_pesewas)}
                              </p>
                              <p className="text-[11px] uppercase tracking-wide text-muted-ink">
                                {order.payment_method}
                              </p>
                            </div>
                            <ArrowRight className="h-4 w-4 text-muted-ink" />
                          </div>
                        </Link>
                      );
                    },
                  )}
                </div>
              )}
            </section>

            {/* Pending Approvals Queue */}
            <section className="rounded-2xl border border-cream-variant bg-surface p-5 shadow-xs">
              <div className="mb-4 flex items-center justify-between gap-3">
                <div className="flex items-center gap-2.5">
                  <div className="flex h-8 w-8 items-center justify-center rounded-lg bg-ember/15 text-ember-dark">
                    <ClipboardCheck className="h-4 w-4" />
                  </div>
                  <div>
                    <h2 className="text-base font-bold text-ink">
                      Pending Approvals
                    </h2>
                    <p className="text-xs text-muted-ink">
                      New vendor &amp; rider applications.
                    </p>
                  </div>
                </div>
                <Link
                  href="/approvals"
                  className="inline-flex items-center gap-1 text-xs font-semibold text-ember-dark hover:text-ember"
                >
                  Review All
                  <ArrowRight className="h-3.5 w-3.5" />
                </Link>
              </div>

              {computed.pendingApprovalsCount === 0 ? (
                <EmptyState
                  title="No pending applications"
                  description="All vendor and rider onboarding submissions have been reviewed."
                  icon={<CheckCircle2 className="h-5 w-5 text-success" />}
                />
              ) : (
                <div className="space-y-2.5">
                  {computed.pendingVendors.slice(0, 5).map((vendor) => (
                    <Link
                      key={`vendor-${vendor.id}`}
                      href="/approvals"
                      className="flex items-center justify-between gap-3 rounded-xl border border-cream-variant px-3.5 py-3 transition-colors hover:border-ember/50 hover:bg-cream/50"
                    >
                      <div className="flex min-w-0 items-center gap-3">
                        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-cream text-ember-dark">
                          <Store className="h-4 w-4" />
                        </div>
                        <div className="min-w-0">
                          <p className="truncate text-sm font-semibold text-ink">
                            {vendor.name}
                          </p>
                          <p className="truncate text-xs text-muted-ink">
                            Vendor • {formatDateTime(vendor.created_at)}
                          </p>
                        </div>
                      </div>
                      <StatusBadge value="pending" />
                    </Link>
                  ))}

                  {computed.pendingRiders.slice(0, 5).map((rider) => {
                    const profile = computed.profileById.get(rider.user_id);
                    const riderName =
                      profile?.full_name?.trim() || "Unnamed Rider";

                    return (
                      <Link
                        key={`rider-${rider.user_id}`}
                        href="/approvals"
                        className="flex items-center justify-between gap-3 rounded-xl border border-cream-variant px-3.5 py-3 transition-colors hover:border-ember/50 hover:bg-cream/50"
                      >
                        <div className="flex min-w-0 items-center gap-3">
                          <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-cream text-ember-dark">
                            <Bike className="h-4 w-4" />
                          </div>
                          <div className="min-w-0">
                            <p className="truncate text-sm font-semibold text-ink">
                              {riderName}
                            </p>
                            <p className="truncate text-xs text-muted-ink">
                              Rider ({formatVehicleLabel(rider.vehicle_type)}) •{" "}
                              {formatDateTime(rider.created_at)}
                            </p>
                          </div>
                        </div>
                        <StatusBadge value="pending" />
                      </Link>
                    );
                  })}

                  {computed.pendingVendors.length > 5 ||
                  computed.pendingRiders.length > 5 ? (
                    <Link
                      href="/approvals"
                      className="block pt-1 text-center text-xs font-semibold text-ember-dark hover:text-ember"
                    >
                      View all {computed.pendingApprovalsCount} pending
                      applications
                    </Link>
                  ) : null}
                </div>
              )}
            </section>
          </div>
        </>
      ) : null}
    </div>
  );
}
