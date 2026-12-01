"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import {
  AlertTriangle,
  ArrowDownLeft,
  ArrowUpRight,
  Banknote,
  Bike,
  CheckCircle2,
  RefreshCw,
  Store,
  Wallet,
  X,
} from "lucide-react";
import { EmptyState } from "@/components/EmptyState";
import { ErrorBanner } from "@/components/ErrorBanner";
import { Modal } from "@/components/Modal";
import { StatusBadge } from "@/components/StatusBadge";
import { mapSupabaseError } from "@/lib/errors";
import {
  groupBalanceByKey,
  summarizeRiderCash,
  summarizeRiderPayouts,
  summarizeVendorPayouts,
  validateSettlementAmount,
} from "@/lib/ledgers";
import {
  formatPesewas,
  formatPesewasAsInput,
  formatSignedPesewas,
  parseCediToPesewas,
} from "@/lib/money";
import {
  fetchAllRiderCashLedger,
  fetchAllRiderPayoutLedger,
  fetchAllVendorPayoutLedger,
  fetchPlatformSettings,
  fetchProfiles,
  fetchRiderProfiles,
  fetchVendors,
  recordCashRemittance,
  recordRiderPayout,
  recordVendorPayout,
} from "@/lib/supabase/admin-api";
import { createBrowserSupabaseClient } from "@/lib/supabase/client";
import type {
  PlatformSettingsRow,
  ProfileRow,
  RiderCashLedgerRow,
  RiderPayoutLedgerRow,
  RiderProfileRow,
  VendorPayoutLedgerRow,
  VendorRow,
} from "@/lib/types";

type FinanceTab = "vendor_payouts" | "rider_payouts" | "cod_remittance";

interface FinanceData {
  vendorLedger: VendorPayoutLedgerRow[];
  riderLedger: RiderPayoutLedgerRow[];
  cashLedger: RiderCashLedgerRow[];
  vendors: VendorRow[];
  riderProfiles: RiderProfileRow[];
  profiles: ProfileRow[];
  platformSettings: PlatformSettingsRow;
}

type SettlementModalState =
  | {
      kind: "vendor_payout";
      vendorId: number;
      entityName: string;
      maxAllowedPesewas: number;
    }
  | {
      kind: "rider_payout";
      riderId: string;
      entityName: string;
      maxAllowedPesewas: number;
    }
  | {
      kind: "cod_remittance";
      riderId: string;
      entityName: string;
      maxAllowedPesewas: number;
    };

function formatDateTime(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("en-GH", {
    month: "short",
    day: "numeric",
    year: "numeric",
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

function formatEntryBadgeTone(entryType: string) {
  if (entryType === "order_earning" || entryType === "delivery_earning") {
    return "success" as const;
  }
  if (entryType === "payout_settled" || entryType === "cash_remitted") {
    return "info" as const;
  }
  if (entryType === "cod_collected") {
    return "warning" as const;
  }
  return "neutral" as const;
}

export function FinanceClient() {
  const [activeTab, setActiveTab] = useState<FinanceTab>("vendor_payouts");
  const [data, setData] = useState<FinanceData | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [lastUpdated, setLastUpdated] = useState<Date | null>(null);

  // Settlement / Remittance modal state
  const [modalState, setModalState] = useState<SettlementModalState | null>(
    null,
  );
  const [amountInput, setAmountInput] = useState("");
  const [noteInput, setNoteInput] = useState("");
  const [modalError, setModalError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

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
        vendorLedger,
        riderLedger,
        cashLedger,
        vendors,
        riderProfiles,
        profiles,
        platformSettings,
      ] = await Promise.all([
        fetchAllVendorPayoutLedger(client),
        fetchAllRiderPayoutLedger(client),
        fetchAllRiderCashLedger(client),
        fetchVendors(client),
        fetchRiderProfiles(client),
        fetchProfiles(client),
        fetchPlatformSettings(client),
      ]);

      setData({
        vendorLedger,
        riderLedger,
        cashLedger,
        vendors,
        riderProfiles,
        profiles,
        platformSettings,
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

    const vendorById = new Map<number, VendorRow>();
    for (const vendor of data.vendors) {
      vendorById.set(vendor.id, vendor);
    }

    const profileById = new Map<string, ProfileRow>();
    for (const profile of data.profiles) {
      profileById.set(profile.id, profile);
    }

    const riderById = new Map<string, RiderProfileRow>();
    for (const rider of data.riderProfiles) {
      riderById.set(rider.user_id, rider);
    }

    // 1. Vendor payouts
    const vendorSummary = summarizeVendorPayouts(data.vendorLedger);
    const vendorBalanceMap = groupBalanceByKey(
      data.vendorLedger,
      (row) => row.vendor_id,
    );
    const vendorEarnedMap = new Map<number, number>();
    const vendorSettledMap = new Map<number, number>();
    for (const row of data.vendorLedger) {
      if (row.entry_type === "order_earning") {
        vendorEarnedMap.set(
          row.vendor_id,
          (vendorEarnedMap.get(row.vendor_id) ?? 0) + row.amount_pesewas,
        );
      } else if (row.entry_type === "payout_settled") {
        vendorSettledMap.set(
          row.vendor_id,
          (vendorSettledMap.get(row.vendor_id) ?? 0) +
            Math.abs(row.amount_pesewas),
        );
      }
    }

    const allVendorIds = new Set<number>([
      ...data.vendors.map((v) => v.id),
      ...vendorBalanceMap.keys(),
    ]);
    const vendorRows = Array.from(allVendorIds)
      .map((vendorId) => {
        const vendor = vendorById.get(vendorId) ?? null;
        return {
          vendorId,
          name: vendor?.name ?? `Vendor #${vendorId}`,
          slug: vendor?.slug ?? null,
          isActive: vendor?.is_active ?? false,
          earnedPesewas: vendorEarnedMap.get(vendorId) ?? 0,
          settledPesewas: vendorSettledMap.get(vendorId) ?? 0,
          balanceOwedPesewas: vendorBalanceMap.get(vendorId) ?? 0,
        };
      })
      .sort(
        (a, b) =>
          b.balanceOwedPesewas - a.balanceOwedPesewas ||
          a.name.localeCompare(b.name),
      );

    // 2. Rider payouts
    const riderSummary = summarizeRiderPayouts(data.riderLedger);
    const riderBalanceMap = groupBalanceByKey(
      data.riderLedger,
      (row) => row.rider_id,
    );
    const riderEarnedMap = new Map<string, number>();
    const riderSettledMap = new Map<string, number>();
    for (const row of data.riderLedger) {
      if (row.entry_type === "delivery_earning") {
        riderEarnedMap.set(
          row.rider_id,
          (riderEarnedMap.get(row.rider_id) ?? 0) + row.amount_pesewas,
        );
      } else if (row.entry_type === "payout_settled") {
        riderSettledMap.set(
          row.rider_id,
          (riderSettledMap.get(row.rider_id) ?? 0) +
            Math.abs(row.amount_pesewas),
        );
      }
    }

    const allRiderIds = new Set<string>([
      ...data.riderProfiles.map((r) => r.user_id),
      ...riderBalanceMap.keys(),
    ]);
    const riderPayoutRows = Array.from(allRiderIds)
      .map((riderId) => {
        const profile = profileById.get(riderId) ?? null;
        const rider = riderById.get(riderId) ?? null;
        return {
          riderId,
          name: profile?.full_name?.trim() || "Unnamed Rider",
          phone: profile?.phone ?? null,
          vehicleType: rider?.vehicle_type ?? null,
          plateNumber: rider?.plate_number ?? null,
          earnedPesewas: riderEarnedMap.get(riderId) ?? 0,
          settledPesewas: riderSettledMap.get(riderId) ?? 0,
          balanceOwedPesewas: riderBalanceMap.get(riderId) ?? 0,
        };
      })
      .sort(
        (a, b) =>
          b.balanceOwedPesewas - a.balanceOwedPesewas ||
          a.name.localeCompare(b.name),
      );

    // 3. COD Cash remittance
    const cashSummary = summarizeRiderCash(data.cashLedger);
    const totalCashOnHandPesewas = data.riderProfiles.reduce(
      (sum, rider) => sum + rider.cash_on_hand_pesewas,
      0,
    );
    const cashLimitPesewas = data.platformSettings.rider_cash_limit_pesewas;
    const ridersAtOrOverLimitCount = data.riderProfiles.filter(
      (r) =>
        cashLimitPesewas > 0 && r.cash_on_hand_pesewas >= cashLimitPesewas,
    ).length;

    const riderCodRows = data.riderProfiles
      .map((rider) => {
        const profile = profileById.get(rider.user_id) ?? null;
        const atOrOverLimit =
          cashLimitPesewas > 0 &&
          rider.cash_on_hand_pesewas >= cashLimitPesewas;
        const ratio =
          cashLimitPesewas > 0
            ? Math.min(100, Math.round((rider.cash_on_hand_pesewas / cashLimitPesewas) * 100))
            : 0;

        return {
          riderId: rider.user_id,
          name: profile?.full_name?.trim() || "Unnamed Rider",
          phone: profile?.phone ?? null,
          vehicleType: rider.vehicle_type,
          plateNumber: rider.plate_number,
          cashOnHandPesewas: rider.cash_on_hand_pesewas,
          atOrOverLimit,
          limitPercent: ratio,
        };
      })
      .sort(
        (a, b) =>
          b.cashOnHandPesewas - a.cashOnHandPesewas ||
          a.name.localeCompare(b.name),
      );

    return {
      vendorById,
      profileById,
      vendorSummary,
      vendorRows,
      riderSummary,
      riderPayoutRows,
      cashSummary,
      totalCashOnHandPesewas,
      cashLimitPesewas,
      ridersAtOrOverLimitCount,
      riderCodRows,
    };
  }, [data]);

  function openSettlementModal(nextState: SettlementModalState) {
    setModalState(nextState);
    setAmountInput("");
    setNoteInput("");
    setModalError(null);
  }

  function closeSettlementModal() {
    if (submitting) return;
    setModalState(null);
    setAmountInput("");
    setNoteInput("");
    setModalError(null);
  }

  const parsedModalPesewas = useMemo(() => {
    if (amountInput.trim().length === 0) return null;
    return parseCediToPesewas(amountInput);
  }, [amountInput]);

  const liveAmountValidationError = useMemo(() => {
    if (!modalState || amountInput.trim().length === 0) return null;
    return validateSettlementAmount(
      parsedModalPesewas,
      modalState.maxAllowedPesewas,
    );
  }, [modalState, amountInput, parsedModalPesewas]);

  async function handleSettlementSubmit(event: React.FormEvent) {
    event.preventDefault();
    if (!modalState) return;

    const parsed = parseCediToPesewas(amountInput);
    const validationError = validateSettlementAmount(
      parsed,
      modalState.maxAllowedPesewas,
    );
    if (validationError || parsed === null) {
      setModalError(validationError ?? "Enter a valid positive amount in GH₵.");
      return;
    }

    setSubmitting(true);
    setModalError(null);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      const note = noteInput.trim().length > 0 ? noteInput.trim() : null;

      if (modalState.kind === "vendor_payout") {
        await recordVendorPayout(
          client,
          modalState.vendorId,
          parsed,
          modalState.maxAllowedPesewas,
          note,
        );
        setFeedback(
          `Recorded ${formatPesewas(parsed)} payout for ${modalState.entityName}.`,
        );
      } else if (modalState.kind === "rider_payout") {
        await recordRiderPayout(
          client,
          modalState.riderId,
          parsed,
          modalState.maxAllowedPesewas,
          note,
        );
        setFeedback(
          `Recorded ${formatPesewas(parsed)} payout for ${modalState.entityName}.`,
        );
      } else {
        await recordCashRemittance(
          client,
          modalState.riderId,
          parsed,
          modalState.maxAllowedPesewas,
          note,
        );
        setFeedback(
          `Recorded ${formatPesewas(parsed)} COD remittance from ${modalState.entityName}.`,
        );
      }

      setModalState(null);
      setAmountInput("");
      setNoteInput("");
      await loadData(true);
    } catch (err) {
      setModalError(mapSupabaseError(err));
    } finally {
      setSubmitting(false);
    }
  }

  function resolveProfileName(userId: string | null): string {
    if (!userId) return "System";
    const profile = computed?.profileById.get(userId);
    return profile?.full_name?.trim() || `${userId.slice(0, 8)}…`;
  }

  const tabs: {
    id: FinanceTab;
    label: string;
    icon: typeof Store;
    badge?: string;
  }[] = [
    {
      id: "vendor_payouts",
      label: "Vendor Payouts",
      icon: Store,
      badge: computed
        ? formatPesewas(computed.vendorSummary.balanceOwedPesewas)
        : undefined,
    },
    {
      id: "rider_payouts",
      label: "Rider Payouts",
      icon: Wallet,
      badge: computed
        ? formatPesewas(computed.riderSummary.balanceOwedPesewas)
        : undefined,
    },
    {
      id: "cod_remittance",
      label: "COD Cash Remittance",
      icon: Banknote,
      badge: computed
        ? formatPesewas(computed.totalCashOnHandPesewas)
        : undefined,
    },
  ];

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-ink">
            Finance &amp; Reconciliation
          </h1>
          <p className="mt-1 text-sm text-muted-ink">
            Settle vendor and rider payout ledgers and reconcile rider COD cash
            on hand.
          </p>
        </div>

        <div className="flex items-center gap-3">
          {lastUpdated ? (
            <span className="text-xs text-muted-ink">
              Updated{" "}
              {lastUpdated.toLocaleTimeString("en-GH", {
                hour: "2-digit",
                minute: "2-digit",
                second: "2-digit",
              })}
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

      {feedback ? (
        <div
          role="status"
          className="flex items-center justify-between gap-3 rounded-xl border border-success/30 bg-success/10 px-4 py-3 text-sm text-success"
        >
          <div className="flex items-center gap-2.5">
            <CheckCircle2 className="h-4 w-4 shrink-0" />
            <p className="font-medium">{feedback}</p>
          </div>
          <button
            type="button"
            onClick={() => setFeedback(null)}
            aria-label="Dismiss notification"
            className="rounded-md p-0.5 text-success/80 transition-colors hover:bg-success/15 hover:text-success"
          >
            <X className="h-4 w-4" />
          </button>
        </div>
      ) : null}

      {/* Tabs */}
      <div className="flex flex-wrap gap-2 rounded-2xl border border-cream-variant bg-surface p-1.5 shadow-xs">
        {tabs.map((tab) => {
          const Icon = tab.icon;
          const isActive = activeTab === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              onClick={() => setActiveTab(tab.id)}
              className={`flex flex-1 min-w-[180px] items-center justify-center gap-2 rounded-xl px-4 py-2.5 text-sm font-semibold transition-colors ${
                isActive
                  ? "bg-ember text-white shadow-xs"
                  : "text-muted-ink hover:bg-cream hover:text-ink"
              }`}
            >
              <Icon className="h-4 w-4 shrink-0" />
              <span>{tab.label}</span>
              {tab.badge ? (
                <span
                  className={`rounded-full px-2 py-0.5 text-xs font-semibold ${
                    isActive
                      ? "bg-white/20 text-white"
                      : "bg-cream-variant text-ink"
                  }`}
                >
                  {tab.badge}
                </span>
              ) : null}
            </button>
          );
        })}
      </div>

      {/* Loading skeleton */}
      {loading && !computed ? (
        <div className="space-y-4">
          <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
            {Array.from({ length: 3 }).map((_, idx) => (
              <div
                key={idx}
                className="h-28 animate-pulse rounded-2xl border border-cream-variant bg-surface p-5"
              />
            ))}
          </div>
          <div className="h-64 animate-pulse rounded-2xl border border-cream-variant bg-surface" />
        </div>
      ) : null}

      {/* TAB 1: VENDOR PAYOUTS */}
      {computed && data && activeTab === "vendor_payouts" ? (
        <div className="space-y-6">
          <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
            <div className="rounded-2xl border border-ember/30 bg-surface p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <p className="text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  Total Balance Owed
                </p>
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-ember/15 text-ember-dark">
                  <Store className="h-4 w-4" />
                </div>
              </div>
              <p className="mt-3 text-2xl font-bold tracking-tight text-ink">
                {formatPesewas(computed.vendorSummary.balanceOwedPesewas)}
              </p>
              <p className="mt-1 text-xs text-muted-ink">
                Outstanding payable across all vendors
              </p>
            </div>

            <div className="rounded-2xl border border-cream-variant bg-surface p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <p className="text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  Total Net Earnings
                </p>
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-success/15 text-success">
                  <ArrowDownLeft className="h-4 w-4" />
                </div>
              </div>
              <p className="mt-3 text-2xl font-bold tracking-tight text-ink">
                {formatPesewas(computed.vendorSummary.totalEarningsPesewas)}
              </p>
              <p className="mt-1 text-xs text-muted-ink">
                Cumulative post-commission order earnings
              </p>
            </div>

            <div className="rounded-2xl border border-cream-variant bg-surface p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <p className="text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  Total Settled
                </p>
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-cream text-muted-ink">
                  <ArrowUpRight className="h-4 w-4" />
                </div>
              </div>
              <p className="mt-3 text-2xl font-bold tracking-tight text-ink">
                {formatPesewas(computed.vendorSummary.totalSettledPesewas)}
              </p>
              <p className="mt-1 text-xs text-muted-ink">
                Total payouts disbursed to vendors
              </p>
            </div>
          </div>

          {/* Per-vendor balances */}
          <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
            <div className="border-b border-cream-variant px-5 py-4">
              <h2 className="text-base font-bold text-ink">
                Per-Vendor Balances
              </h2>
              <p className="text-xs text-muted-ink">
                Payouts are capped strictly at each vendor&apos;s exact owed
                balance.
              </p>
            </div>

            {computed.vendorRows.length === 0 ? (
              <div className="p-5">
                <EmptyState
                  title="No vendors found"
                  description="Vendor payout balances will appear here once vendors are registered."
                />
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="border-b border-cream-variant bg-cream/60 text-xs font-semibold uppercase tracking-wide text-muted-ink">
                    <tr>
                      <th className="px-5 py-3">Vendor</th>
                      <th className="px-5 py-3 text-right">Net Earnings</th>
                      <th className="px-5 py-3 text-right">Settled</th>
                      <th className="px-5 py-3 text-right">Balance Owed</th>
                      <th className="px-5 py-3 text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-cream-variant">
                    {computed.vendorRows.map((row) => (
                      <tr
                        key={row.vendorId}
                        className="transition-colors hover:bg-cream/40"
                      >
                        <td className="px-5 py-3.5">
                          <div className="flex items-center gap-2">
                            <span className="font-semibold text-ink">
                              {row.name}
                            </span>
                            {!row.isActive ? (
                              <StatusBadge
                                value="suspended"
                                label="Inactive"
                                tone="neutral"
                              />
                            ) : null}
                          </div>
                          {row.slug ? (
                            <p className="text-xs text-muted-ink">
                              /{row.slug}
                            </p>
                          ) : null}
                        </td>
                        <td className="px-5 py-3.5 text-right font-mono text-xs text-ink">
                          {formatPesewas(row.earnedPesewas)}
                        </td>
                        <td className="px-5 py-3.5 text-right font-mono text-xs text-muted-ink">
                          {formatPesewas(row.settledPesewas)}
                        </td>
                        <td className="px-5 py-3.5 text-right font-mono text-sm font-bold text-ink">
                          <span
                            className={
                              row.balanceOwedPesewas > 0
                                ? "text-ember-dark"
                                : "text-muted-ink"
                            }
                          >
                            {formatPesewas(row.balanceOwedPesewas)}
                          </span>
                        </td>
                        <td className="px-5 py-3.5 text-right">
                          <button
                            type="button"
                            disabled={row.balanceOwedPesewas <= 0}
                            onClick={() =>
                              openSettlementModal({
                                kind: "vendor_payout",
                                vendorId: row.vendorId,
                                entityName: row.name,
                                maxAllowedPesewas: row.balanceOwedPesewas,
                              })
                            }
                            className="inline-flex items-center gap-1.5 rounded-xl bg-ember px-3 py-1.5 text-xs font-semibold text-white transition-colors hover:bg-ember-dark disabled:cursor-not-allowed disabled:bg-cream-variant disabled:text-muted-ink"
                          >
                            Record Payout
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          {/* Vendor ledger history */}
          <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
            <div className="border-b border-cream-variant px-5 py-4">
              <h2 className="text-base font-bold text-ink">
                Vendor Payout Ledger ({data.vendorLedger.length.toLocaleString()}
                )
              </h2>
              <p className="text-xs text-muted-ink">
                Complete chronological history of vendor earnings and payouts.
              </p>
            </div>

            {data.vendorLedger.length === 0 ? (
              <div className="p-5">
                <EmptyState
                  title="No vendor ledger entries yet"
                  description="Delivered orders and recorded payouts will appear in this ledger."
                />
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="border-b border-cream-variant bg-cream/60 text-xs font-semibold uppercase tracking-wide text-muted-ink">
                    <tr>
                      <th className="px-5 py-3">Date</th>
                      <th className="px-5 py-3">Vendor</th>
                      <th className="px-5 py-3">Type</th>
                      <th className="px-5 py-3">Order</th>
                      <th className="px-5 py-3 text-right">Amount</th>
                      <th className="px-5 py-3">Note</th>
                      <th className="px-5 py-3">Recorded By</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-cream-variant">
                    {data.vendorLedger.map((entry) => {
                      const vendorName =
                        computed.vendorById.get(entry.vendor_id)?.name ??
                        `Vendor #${entry.vendor_id}`;
                      return (
                        <tr
                          key={entry.id}
                          className="transition-colors hover:bg-cream/40"
                        >
                          <td className="px-5 py-3 text-xs whitespace-nowrap text-muted-ink">
                            {formatDateTime(entry.created_at)}
                          </td>
                          <td className="px-5 py-3 font-medium text-ink">
                            {vendorName}
                          </td>
                          <td className="px-5 py-3">
                            <StatusBadge
                              value={entry.entry_type}
                              tone={formatEntryBadgeTone(entry.entry_type)}
                            />
                          </td>
                          <td className="px-5 py-3 font-mono text-xs text-muted-ink">
                            {entry.order_id !== null
                              ? `#${entry.order_id}`
                              : "—"}
                          </td>
                          <td
                            className={`px-5 py-3 text-right font-mono text-xs font-semibold whitespace-nowrap ${
                              entry.amount_pesewas >= 0
                                ? "text-success"
                                : "text-danger"
                            }`}
                          >
                            {formatSignedPesewas(entry.amount_pesewas)}
                          </td>
                          <td className="max-w-xs truncate px-5 py-3 text-xs text-muted-ink">
                            {entry.note ?? "—"}
                          </td>
                          <td className="px-5 py-3 text-xs text-muted-ink">
                            {resolveProfileName(entry.recorded_by)}
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </div>
      ) : null}

      {/* TAB 2: RIDER PAYOUTS */}
      {computed && data && activeTab === "rider_payouts" ? (
        <div className="space-y-6">
          <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
            <div className="rounded-2xl border border-ember/30 bg-surface p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <p className="text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  Total Balance Owed
                </p>
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-ember/15 text-ember-dark">
                  <Wallet className="h-4 w-4" />
                </div>
              </div>
              <p className="mt-3 text-2xl font-bold tracking-tight text-ink">
                {formatPesewas(computed.riderSummary.balanceOwedPesewas)}
              </p>
              <p className="mt-1 text-xs text-muted-ink">
                Outstanding payable across all riders
              </p>
            </div>

            <div className="rounded-2xl border border-cream-variant bg-surface p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <p className="text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  Total Delivery Earnings
                </p>
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-success/15 text-success">
                  <ArrowDownLeft className="h-4 w-4" />
                </div>
              </div>
              <p className="mt-3 text-2xl font-bold tracking-tight text-ink">
                {formatPesewas(computed.riderSummary.totalEarningsPesewas)}
              </p>
              <p className="mt-1 text-xs text-muted-ink">
                Cumulative rider share from completed deliveries
              </p>
            </div>

            <div className="rounded-2xl border border-cream-variant bg-surface p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <p className="text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  Total Settled
                </p>
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-cream text-muted-ink">
                  <ArrowUpRight className="h-4 w-4" />
                </div>
              </div>
              <p className="mt-3 text-2xl font-bold tracking-tight text-ink">
                {formatPesewas(computed.riderSummary.totalSettledPesewas)}
              </p>
              <p className="mt-1 text-xs text-muted-ink">
                Total payouts disbursed to riders
              </p>
            </div>
          </div>

          {/* Per-rider balances */}
          <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
            <div className="border-b border-cream-variant px-5 py-4">
              <h2 className="text-base font-bold text-ink">
                Per-Rider Balances
              </h2>
              <p className="text-xs text-muted-ink">
                Record rider delivery earnings settlements up to each
                rider&apos;s unpaid balance.
              </p>
            </div>

            {computed.riderPayoutRows.length === 0 ? (
              <div className="p-5">
                <EmptyState
                  title="No riders found"
                  description="Rider payout balances will appear here once riders are onboarded."
                />
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="border-b border-cream-variant bg-cream/60 text-xs font-semibold uppercase tracking-wide text-muted-ink">
                    <tr>
                      <th className="px-5 py-3">Rider</th>
                      <th className="px-5 py-3">Vehicle</th>
                      <th className="px-5 py-3 text-right">Earned</th>
                      <th className="px-5 py-3 text-right">Settled</th>
                      <th className="px-5 py-3 text-right">Balance Owed</th>
                      <th className="px-5 py-3 text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-cream-variant">
                    {computed.riderPayoutRows.map((row) => (
                      <tr
                        key={row.riderId}
                        className="transition-colors hover:bg-cream/40"
                      >
                        <td className="px-5 py-3.5">
                          <p className="font-semibold text-ink">{row.name}</p>
                          <p className="text-xs text-muted-ink">
                            {row.phone ?? `${row.riderId.slice(0, 8)}…`}
                          </p>
                        </td>
                        <td className="px-5 py-3.5 text-xs text-muted-ink">
                          {row.vehicleType
                            ? formatVehicleLabel(row.vehicleType)
                            : "—"}
                          {row.plateNumber ? ` • ${row.plateNumber}` : ""}
                        </td>
                        <td className="px-5 py-3.5 text-right font-mono text-xs text-ink">
                          {formatPesewas(row.earnedPesewas)}
                        </td>
                        <td className="px-5 py-3.5 text-right font-mono text-xs text-muted-ink">
                          {formatPesewas(row.settledPesewas)}
                        </td>
                        <td className="px-5 py-3.5 text-right font-mono text-sm font-bold">
                          <span
                            className={
                              row.balanceOwedPesewas > 0
                                ? "text-ember-dark"
                                : "text-muted-ink"
                            }
                          >
                            {formatPesewas(row.balanceOwedPesewas)}
                          </span>
                        </td>
                        <td className="px-5 py-3.5 text-right">
                          <button
                            type="button"
                            disabled={row.balanceOwedPesewas <= 0}
                            onClick={() =>
                              openSettlementModal({
                                kind: "rider_payout",
                                riderId: row.riderId,
                                entityName: row.name,
                                maxAllowedPesewas: row.balanceOwedPesewas,
                              })
                            }
                            className="inline-flex items-center gap-1.5 rounded-xl bg-ember px-3 py-1.5 text-xs font-semibold text-white transition-colors hover:bg-ember-dark disabled:cursor-not-allowed disabled:bg-cream-variant disabled:text-muted-ink"
                          >
                            Record Payout
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          {/* Rider payout ledger history */}
          <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
            <div className="border-b border-cream-variant px-5 py-4">
              <h2 className="text-base font-bold text-ink">
                Rider Payout Ledger ({data.riderLedger.length.toLocaleString()})
              </h2>
              <p className="text-xs text-muted-ink">
                Complete chronological history of rider delivery earnings and
                payouts.
              </p>
            </div>

            {data.riderLedger.length === 0 ? (
              <div className="p-5">
                <EmptyState
                  title="No rider payout entries yet"
                  description="Completed deliveries and rider payouts will appear here."
                />
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="border-b border-cream-variant bg-cream/60 text-xs font-semibold uppercase tracking-wide text-muted-ink">
                    <tr>
                      <th className="px-5 py-3">Date</th>
                      <th className="px-5 py-3">Rider</th>
                      <th className="px-5 py-3">Type</th>
                      <th className="px-5 py-3">Order</th>
                      <th className="px-5 py-3 text-right">Amount</th>
                      <th className="px-5 py-3">Note</th>
                      <th className="px-5 py-3">Recorded By</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-cream-variant">
                    {data.riderLedger.map((entry) => (
                      <tr
                        key={entry.id}
                        className="transition-colors hover:bg-cream/40"
                      >
                        <td className="px-5 py-3 text-xs whitespace-nowrap text-muted-ink">
                          {formatDateTime(entry.created_at)}
                        </td>
                        <td className="px-5 py-3 font-medium text-ink">
                          {resolveProfileName(entry.rider_id)}
                        </td>
                        <td className="px-5 py-3">
                          <StatusBadge
                            value={entry.entry_type}
                            tone={formatEntryBadgeTone(entry.entry_type)}
                          />
                        </td>
                        <td className="px-5 py-3 font-mono text-xs text-muted-ink">
                          {entry.order_id !== null ? `#${entry.order_id}` : "—"}
                        </td>
                        <td
                          className={`px-5 py-3 text-right font-mono text-xs font-semibold whitespace-nowrap ${
                            entry.amount_pesewas >= 0
                              ? "text-success"
                              : "text-danger"
                          }`}
                        >
                          {formatSignedPesewas(entry.amount_pesewas)}
                        </td>
                        <td className="max-w-xs truncate px-5 py-3 text-xs text-muted-ink">
                          {entry.note ?? "—"}
                        </td>
                        <td className="px-5 py-3 text-xs text-muted-ink">
                          {resolveProfileName(entry.recorded_by)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </div>
      ) : null}

      {/* TAB 3: COD CASH REMITTANCE */}
      {computed && data && activeTab === "cod_remittance" ? (
        <div className="space-y-6">
          <div className="grid grid-cols-1 gap-4 md:grid-cols-3">
            <div className="rounded-2xl border border-ember/30 bg-surface p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <p className="text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  Total Cash on Hand
                </p>
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-gold/60 text-ink">
                  <Banknote className="h-4 w-4" />
                </div>
              </div>
              <p className="mt-3 text-2xl font-bold tracking-tight text-ink">
                {formatPesewas(computed.totalCashOnHandPesewas)}
              </p>
              <p className="mt-1 text-xs text-muted-ink">
                {computed.ridersAtOrOverLimitCount > 0
                  ? `${computed.ridersAtOrOverLimitCount} rider(s) at or above ${formatPesewas(computed.cashLimitPesewas)} limit`
                  : `Platform limit: ${formatPesewas(computed.cashLimitPesewas)} per rider`}
              </p>
            </div>

            <div className="rounded-2xl border border-cream-variant bg-surface p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <p className="text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  Total COD Collected
                </p>
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-ember/15 text-ember-dark">
                  <Bike className="h-4 w-4" />
                </div>
              </div>
              <p className="mt-3 text-2xl font-bold tracking-tight text-ink">
                {formatPesewas(computed.cashSummary.totalCollectedPesewas)}
              </p>
              <p className="mt-1 text-xs text-muted-ink">
                Cumulative COD cash collected by riders
              </p>
            </div>

            <div className="rounded-2xl border border-cream-variant bg-surface p-5 shadow-xs">
              <div className="flex items-center justify-between">
                <p className="text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  Total Cash Remitted
                </p>
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-success/15 text-success">
                  <CheckCircle2 className="h-4 w-4" />
                </div>
              </div>
              <p className="mt-3 text-2xl font-bold tracking-tight text-ink">
                {formatPesewas(computed.cashSummary.totalRemittedPesewas)}
              </p>
              <p className="mt-1 text-xs text-muted-ink">
                Verified cash remitted back to ChowDash
              </p>
            </div>
          </div>

          {/* Per-rider COD table */}
          <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
            <div className="border-b border-cream-variant px-5 py-4">
              <h2 className="text-base font-bold text-ink">
                Rider COD Cash Holdings
              </h2>
              <p className="text-xs text-muted-ink">
                Track unremitted cash against the{" "}
                {formatPesewas(computed.cashLimitPesewas)} per-rider COD float
                limit.
              </p>
            </div>

            {computed.riderCodRows.length === 0 ? (
              <div className="p-5">
                <EmptyState
                  title="No riders found"
                  description="Rider COD balances will appear here once riders are onboarded."
                />
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="border-b border-cream-variant bg-cream/60 text-xs font-semibold uppercase tracking-wide text-muted-ink">
                    <tr>
                      <th className="px-5 py-3">Rider</th>
                      <th className="px-5 py-3">Vehicle</th>
                      <th className="px-5 py-3 text-right">Cash on Hand</th>
                      <th className="px-5 py-3">COD Limit Usage</th>
                      <th className="px-5 py-3 text-right">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-cream-variant">
                    {computed.riderCodRows.map((row) => (
                      <tr
                        key={row.riderId}
                        className="transition-colors hover:bg-cream/40"
                      >
                        <td className="px-5 py-3.5">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="font-semibold text-ink">
                              {row.name}
                            </span>
                            {row.atOrOverLimit ? (
                              <StatusBadge
                                value="limit_reached"
                                label="At COD Limit"
                                tone="warning"
                                icon={<AlertTriangle className="h-3 w-3" />}
                              />
                            ) : null}
                          </div>
                          <p className="text-xs text-muted-ink">
                            {row.phone ?? `${row.riderId.slice(0, 8)}…`}
                          </p>
                        </td>
                        <td className="px-5 py-3.5 text-xs text-muted-ink">
                          {formatVehicleLabel(row.vehicleType)}
                          {row.plateNumber ? ` • ${row.plateNumber}` : ""}
                        </td>
                        <td className="px-5 py-3.5 text-right font-mono text-sm font-bold">
                          <span
                            className={
                              row.atOrOverLimit
                                ? "text-danger"
                                : row.cashOnHandPesewas > 0
                                  ? "text-ink"
                                  : "text-muted-ink"
                            }
                          >
                            {formatPesewas(row.cashOnHandPesewas)}
                          </span>
                        </td>
                        <td className="min-w-[200px] px-5 py-3.5">
                          <div className="space-y-1.5">
                            <div className="flex items-center justify-between text-[11px] text-muted-ink">
                              <span>{row.limitPercent}% of limit</span>
                              <span className="font-mono">
                                {formatPesewas(computed.cashLimitPesewas)}
                              </span>
                            </div>
                            <div className="h-2 w-full overflow-hidden rounded-full bg-cream-variant">
                              <div
                                className={`h-full rounded-full transition-all ${
                                  row.atOrOverLimit
                                    ? "bg-amber-500"
                                    : "bg-ember"
                                }`}
                                style={{ width: `${row.limitPercent}%` }}
                              />
                            </div>
                          </div>
                        </td>
                        <td className="px-5 py-3.5 text-right">
                          <button
                            type="button"
                            disabled={row.cashOnHandPesewas <= 0}
                            onClick={() =>
                              openSettlementModal({
                                kind: "cod_remittance",
                                riderId: row.riderId,
                                entityName: row.name,
                                maxAllowedPesewas: row.cashOnHandPesewas,
                              })
                            }
                            className="inline-flex items-center gap-1.5 rounded-xl bg-ember px-3 py-1.5 text-xs font-semibold text-white transition-colors hover:bg-ember-dark disabled:cursor-not-allowed disabled:bg-cream-variant disabled:text-muted-ink"
                          >
                            Record Remittance
                          </button>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          {/* Rider cash ledger history */}
          <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
            <div className="border-b border-cream-variant px-5 py-4">
              <h2 className="text-base font-bold text-ink">
                Rider COD Cash Ledger ({data.cashLedger.length.toLocaleString()}
                )
              </h2>
              <p className="text-xs text-muted-ink">
                Complete chronological history of COD collections and cash
                remittances.
              </p>
            </div>

            {data.cashLedger.length === 0 ? (
              <div className="p-5">
                <EmptyState
                  title="No COD cash ledger entries yet"
                  description="Delivered COD orders and cash remittances will appear here."
                />
              </div>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-sm">
                  <thead className="border-b border-cream-variant bg-cream/60 text-xs font-semibold uppercase tracking-wide text-muted-ink">
                    <tr>
                      <th className="px-5 py-3">Date</th>
                      <th className="px-5 py-3">Rider</th>
                      <th className="px-5 py-3">Type</th>
                      <th className="px-5 py-3">Order</th>
                      <th className="px-5 py-3 text-right">Amount</th>
                      <th className="px-5 py-3">Note</th>
                      <th className="px-5 py-3">Recorded By</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-cream-variant">
                    {data.cashLedger.map((entry) => (
                      <tr
                        key={entry.id}
                        className="transition-colors hover:bg-cream/40"
                      >
                        <td className="px-5 py-3 text-xs whitespace-nowrap text-muted-ink">
                          {formatDateTime(entry.created_at)}
                        </td>
                        <td className="px-5 py-3 font-medium text-ink">
                          {resolveProfileName(entry.rider_id)}
                        </td>
                        <td className="px-5 py-3">
                          <StatusBadge
                            value={entry.entry_type}
                            tone={formatEntryBadgeTone(entry.entry_type)}
                          />
                        </td>
                        <td className="px-5 py-3 font-mono text-xs text-muted-ink">
                          {entry.order_id !== null ? `#${entry.order_id}` : "—"}
                        </td>
                        <td
                          className={`px-5 py-3 text-right font-mono text-xs font-semibold whitespace-nowrap ${
                            entry.amount_pesewas >= 0
                              ? "text-ember-dark"
                              : "text-success"
                          }`}
                        >
                          {formatSignedPesewas(entry.amount_pesewas)}
                        </td>
                        <td className="max-w-xs truncate px-5 py-3 text-xs text-muted-ink">
                          {entry.note ?? "—"}
                        </td>
                        <td className="px-5 py-3 text-xs text-muted-ink">
                          {resolveProfileName(entry.recorded_by)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </div>
      ) : null}

      {/* Settlement / Remittance Modal */}
      <Modal
        open={modalState !== null}
        title={
          modalState?.kind === "cod_remittance"
            ? "Record COD Cash Remittance"
            : modalState?.kind === "rider_payout"
              ? "Record Rider Payout"
              : "Record Vendor Payout"
        }
        description={
          modalState
            ? modalState.kind === "cod_remittance"
              ? `Confirm physical cash remitted by ${modalState.entityName}.`
              : `Record a payout settlement to ${modalState.entityName}.`
            : undefined
        }
        onClose={closeSettlementModal}
      >
        {modalState ? (
          <form onSubmit={handleSettlementSubmit} className="space-y-4">
            <div className="flex items-center justify-between rounded-xl border border-cream-variant bg-cream/60 px-4 py-3">
              <div>
                <p className="text-xs font-medium text-muted-ink">
                  {modalState.kind === "cod_remittance"
                    ? "Cash on Hand"
                    : "Maximum Owed Balance"}
                </p>
                <p className="font-mono text-lg font-bold text-ink">
                  {formatPesewas(modalState.maxAllowedPesewas)}
                </p>
              </div>
              <button
                type="button"
                onClick={() => {
                  setAmountInput(
                    formatPesewasAsInput(modalState.maxAllowedPesewas),
                  );
                  setModalError(null);
                }}
                className="rounded-lg border border-ember/40 bg-surface px-3 py-1.5 text-xs font-semibold text-ember-dark transition-colors hover:bg-ember/10"
              >
                {modalState.kind === "cod_remittance"
                  ? "Fill Full Cash"
                  : "Fill Full Balance"}
              </button>
            </div>

            <ErrorBanner
              message={modalError ?? liveAmountValidationError}
              onDismiss={() => setModalError(null)}
            />

            <div>
              <label
                htmlFor="settlement-amount"
                className="mb-1.5 block text-xs font-semibold uppercase tracking-wide text-muted-ink"
              >
                Amount (GH₵)
              </label>
              <input
                id="settlement-amount"
                type="text"
                inputMode="decimal"
                autoComplete="off"
                placeholder="0.00"
                value={amountInput}
                onChange={(e) => {
                  setAmountInput(e.target.value);
                  setModalError(null);
                }}
                className="w-full rounded-xl border border-cream-variant bg-surface px-3.5 py-2.5 font-mono text-sm text-ink placeholder:text-muted-ink/60 focus:border-ember focus:outline-none"
                required
              />
              <p className="mt-1 text-[11px] text-muted-ink">
                Enter up to 2 decimal places. Overpayments above{" "}
                {formatPesewas(modalState.maxAllowedPesewas)} are blocked.
              </p>
            </div>

            <div>
              <label
                htmlFor="settlement-note"
                className="mb-1.5 block text-xs font-semibold uppercase tracking-wide text-muted-ink"
              >
                Reference / Note (Optional)
              </label>
              <textarea
                id="settlement-note"
                rows={3}
                placeholder="e.g. MoMo transfer ref, bank receipt, or cash desk handover note"
                value={noteInput}
                onChange={(e) => setNoteInput(e.target.value)}
                className="w-full rounded-xl border border-cream-variant bg-surface px-3.5 py-2.5 text-sm text-ink placeholder:text-muted-ink/60 focus:border-ember focus:outline-none"
              />
            </div>

            <div className="flex items-center justify-end gap-2.5 pt-2">
              <button
                type="button"
                onClick={closeSettlementModal}
                disabled={submitting}
                className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink transition-colors hover:bg-cream disabled:opacity-50"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={
                  submitting ||
                  parsedModalPesewas === null ||
                  liveAmountValidationError !== null
                }
                className="rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-ember-dark disabled:cursor-not-allowed disabled:opacity-50"
              >
                {submitting
                  ? "Recording..."
                  : modalState.kind === "cod_remittance"
                    ? "Confirm Remittance"
                    : "Confirm Payout"}
              </button>
            </div>
          </form>
        ) : null}
      </Modal>
    </div>
  );
}
