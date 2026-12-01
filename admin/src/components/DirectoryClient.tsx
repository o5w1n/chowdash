"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import {
  AlertTriangle,
  Bike,
  CheckCircle2,
  Percent,
  RefreshCw,
  Search,
  ShieldAlert,
  Star,
  Store,
  UserCog,
  Users,
  X,
} from "lucide-react";
import { EmptyState } from "@/components/EmptyState";
import { ErrorBanner } from "@/components/ErrorBanner";
import { Modal } from "@/components/Modal";
import { StatusBadge } from "@/components/StatusBadge";
import { mapSupabaseError } from "@/lib/errors";
import {
  formatBpsAsPercent,
  formatPesewas,
  parsePercentToBps,
} from "@/lib/money";
import { canManageUser } from "@/lib/orders";
import {
  fetchPlatformSettings,
  fetchProfiles,
  fetchRiderProfiles,
  fetchVendors,
  setUserActive,
  setUserRole,
  updateVendorAdminFields,
} from "@/lib/supabase/admin-api";
import { createBrowserSupabaseClient } from "@/lib/supabase/client";
import type {
  PlatformSettingsRow,
  ProfileRow,
  RiderProfileRow,
  UserRole,
  VendorRow,
} from "@/lib/types";

type DirectoryTab = "vendors" | "riders" | "users";
type RoleFilter = "all" | UserRole;

interface DirectoryData {
  vendors: VendorRow[];
  riderProfiles: RiderProfileRow[];
  profiles: ProfileRow[];
  platformSettings: PlatformSettingsRow;
}

interface DirectoryClientProps {
  currentAdminId: string;
}

function formatDate(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleDateString("en-GH", {
    month: "short",
    day: "numeric",
    year: "numeric",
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

function formatBpsInput(bps: number): string {
  const whole = Math.trunc(bps / 100);
  const frac = Math.abs(bps % 100);
  return `${whole}.${frac.toString().padStart(2, "0")}`;
}

export function DirectoryClient({ currentAdminId }: DirectoryClientProps) {
  const [activeTab, setActiveTab] = useState<DirectoryTab>("vendors");
  const [data, setData] = useState<DirectoryData | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [lastUpdated, setLastUpdated] = useState<Date | null>(null);

  // Filters
  const [vendorQuery, setVendorQuery] = useState("");
  const [riderQuery, setRiderQuery] = useState("");
  const [userQuery, setUserQuery] = useState("");
  const [roleFilter, setRoleFilter] = useState<RoleFilter>("all");

  // Busy row states
  const [busyVendorId, setBusyVendorId] = useState<number | null>(null);
  const [busyUserId, setBusyUserId] = useState<string | null>(null);

  // Edit Commission modal
  const [commissionVendor, setCommissionVendor] = useState<VendorRow | null>(
    null,
  );
  const [commissionInput, setCommissionInput] = useState("");
  const [commissionError, setCommissionError] = useState<string | null>(null);
  const [savingCommission, setSavingCommission] = useState(false);

  // Change Role modal
  const [roleTargetUser, setRoleTargetUser] = useState<ProfileRow | null>(null);
  const [nextRole, setNextRole] = useState<UserRole>("customer");
  const [selectedVendorId, setSelectedVendorId] = useState<string>("");
  const [roleModalError, setRoleModalError] = useState<string | null>(null);
  const [savingRole, setSavingRole] = useState(false);

  const loadData = useCallback(async (isManualRefresh = false) => {
    if (isManualRefresh) {
      setRefreshing(true);
    } else {
      setLoading(true);
    }
    setError(null);

    try {
      const client = createBrowserSupabaseClient();
      const [vendors, riderProfiles, profiles, platformSettings] =
        await Promise.all([
          fetchVendors(client),
          fetchRiderProfiles(client),
          fetchProfiles(client),
          fetchPlatformSettings(client),
        ]);

      setData({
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

  const profileById = useMemo(() => {
    const map = new Map<string, ProfileRow>();
    if (data) {
      for (const profile of data.profiles) {
        map.set(profile.id, profile);
      }
    }
    return map;
  }, [data]);

  const filteredVendors = useMemo(() => {
    if (!data) return [];
    const q = vendorQuery.trim().toLowerCase();
    if (!q) return data.vendors;
    return data.vendors.filter(
      (v) =>
        v.name.toLowerCase().includes(q) || v.slug.toLowerCase().includes(q),
    );
  }, [data, vendorQuery]);

  const filteredRiders = useMemo(() => {
    if (!data) return [];
    const q = riderQuery.trim().toLowerCase();
    if (!q) return data.riderProfiles;
    return data.riderProfiles.filter((r) => {
      const profile = profileById.get(r.user_id);
      const name = (profile?.full_name ?? "").toLowerCase();
      const phone = (profile?.phone ?? "").toLowerCase();
      const plate = (r.plate_number ?? "").toLowerCase();
      return name.includes(q) || phone.includes(q) || plate.includes(q);
    });
  }, [data, riderQuery, profileById]);

  const filteredUsers = useMemo(() => {
    if (!data) return [];
    const q = userQuery.trim().toLowerCase();
    return data.profiles.filter((u) => {
      if (roleFilter !== "all" && u.role !== roleFilter) {
        return false;
      }
      if (!q) return true;
      const name = (u.full_name ?? "").toLowerCase();
      const phone = (u.phone ?? "").toLowerCase();
      const id = u.id.toLowerCase();
      return name.includes(q) || phone.includes(q) || id.includes(q);
    });
  }, [data, userQuery, roleFilter]);

  async function handleToggleVendorField(
    vendor: VendorRow,
    field: "is_active" | "is_featured",
  ) {
    setBusyVendorId(vendor.id);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      const nextValue = !vendor[field];
      await updateVendorAdminFields(client, vendor.id, { [field]: nextValue });
      setFeedback(
        field === "is_active"
          ? `${vendor.name} has been ${nextValue ? "activated" : "suspended"}.`
          : `${vendor.name} has been ${nextValue ? "marked as featured" : "removed from featured"}.`,
      );
      await loadData(true);
    } catch (err) {
      setError(mapSupabaseError(err));
    } finally {
      setBusyVendorId(null);
    }
  }

  function openCommissionModal(vendor: VendorRow) {
    setCommissionVendor(vendor);
    setCommissionInput(
      vendor.commission_bps !== null
        ? formatBpsInput(vendor.commission_bps)
        : "",
    );
    setCommissionError(null);
  }

  function closeCommissionModal() {
    if (savingCommission) return;
    setCommissionVendor(null);
    setCommissionInput("");
    setCommissionError(null);
  }

  async function handleSaveCustomCommission(event: React.FormEvent) {
    event.preventDefault();
    if (!commissionVendor) return;

    const parsedBps = parsePercentToBps(commissionInput);
    if (parsedBps === null) {
      setCommissionError(
        "Enter a valid percentage between 0 and 100 (up to 2 decimal places).",
      );
      return;
    }

    setSavingCommission(true);
    setCommissionError(null);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      await updateVendorAdminFields(client, commissionVendor.id, {
        commission_bps: parsedBps,
      });
      setFeedback(
        `Updated commission rate for ${commissionVendor.name} to ${formatBpsAsPercent(parsedBps)}.`,
      );
      setCommissionVendor(null);
      await loadData(true);
    } catch (err) {
      setCommissionError(mapSupabaseError(err));
    } finally {
      setSavingCommission(false);
    }
  }

  async function handleResetCommissionToDefault() {
    if (!commissionVendor) return;

    setSavingCommission(true);
    setCommissionError(null);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      await updateVendorAdminFields(client, commissionVendor.id, {
        commission_bps: null,
      });
      setFeedback(
        `Reset ${commissionVendor.name} commission to the platform default.`,
      );
      setCommissionVendor(null);
      await loadData(true);
    } catch (err) {
      setCommissionError(mapSupabaseError(err));
    } finally {
      setSavingCommission(false);
    }
  }

  async function handleToggleUserActive(user: ProfileRow) {
    // Review Focus #5 Self-Lockout Guard
    if (!canManageUser(user.id, currentAdminId)) {
      return;
    }

    setBusyUserId(user.id);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      const nextActive = !user.is_active;
      await setUserActive(client, user.id, nextActive);
      const displayName = user.full_name?.trim() || user.id.slice(0, 8);
      setFeedback(
        `${displayName} has been ${nextActive ? "reactivated" : "suspended"}.`,
      );
      await loadData(true);
    } catch (err) {
      setError(mapSupabaseError(err));
    } finally {
      setBusyUserId(null);
    }
  }

  function openChangeRoleModal(user: ProfileRow) {
    // Review Focus #5 Self-Lockout Guard
    if (!canManageUser(user.id, currentAdminId)) {
      return;
    }

    setRoleTargetUser(user);
    setNextRole(user.role);
    setSelectedVendorId("");
    setRoleModalError(null);
  }

  function closeChangeRoleModal() {
    if (savingRole) return;
    setRoleTargetUser(null);
    setSelectedVendorId("");
    setRoleModalError(null);
  }

  async function handleSaveUserRole(event: React.FormEvent) {
    event.preventDefault();
    if (!roleTargetUser) return;

    // Review Focus #5 Self-Lockout Guard
    if (!canManageUser(roleTargetUser.id, currentAdminId)) {
      setRoleModalError("You cannot change your own admin role.");
      return;
    }

    setSavingRole(true);
    setRoleModalError(null);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      const parsedVendorId =
        nextRole === "vendor" && selectedVendorId.trim().length > 0
          ? Number.parseInt(selectedVendorId, 10)
          : null;

      await setUserRole(
        client,
        roleTargetUser.id,
        nextRole,
        parsedVendorId !== null && Number.isInteger(parsedVendorId)
          ? parsedVendorId
          : null,
      );

      const displayName =
        roleTargetUser.full_name?.trim() || roleTargetUser.id.slice(0, 8);
      setFeedback(`Updated role for ${displayName} to ${nextRole}.`);
      setRoleTargetUser(null);
      await loadData(true);
    } catch (err) {
      setRoleModalError(mapSupabaseError(err));
    } finally {
      setSavingRole(false);
    }
  }

  const tabs: {
    id: DirectoryTab;
    label: string;
    icon: typeof Store;
    count?: number;
  }[] = [
    {
      id: "vendors",
      label: "Vendors",
      icon: Store,
      count: data?.vendors.length,
    },
    {
      id: "riders",
      label: "Riders",
      icon: Bike,
      count: data?.riderProfiles.length,
    },
    {
      id: "users",
      label: "Users",
      icon: Users,
      count: data?.profiles.length,
    },
  ];

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-ink">
            Directory Management
          </h1>
          <p className="mt-1 text-sm text-muted-ink">
            Manage vendor visibility &amp; commission overrides, inspect rider
            status, and administer user roles.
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
              className={`flex flex-1 min-w-[150px] items-center justify-center gap-2 rounded-xl px-4 py-2.5 text-sm font-semibold transition-colors ${
                isActive
                  ? "bg-ember text-white shadow-xs"
                  : "text-muted-ink hover:bg-cream hover:text-ink"
              }`}
            >
              <Icon className="h-4 w-4 shrink-0" />
              <span>{tab.label}</span>
              {tab.count !== undefined ? (
                <span
                  className={`rounded-full px-2 py-0.5 text-xs font-semibold ${
                    isActive
                      ? "bg-white/20 text-white"
                      : "bg-cream-variant text-ink"
                  }`}
                >
                  {tab.count}
                </span>
              ) : null}
            </button>
          );
        })}
      </div>

      {loading && !data ? (
        <div className="h-72 animate-pulse rounded-2xl border border-cream-variant bg-surface" />
      ) : null}

      {/* TAB 1: VENDORS */}
      {data && activeTab === "vendors" ? (
        <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-cream-variant px-5 py-4">
            <div>
              <h2 className="text-base font-bold text-ink">Vendors</h2>
              <p className="text-xs text-muted-ink">
                Platform default commission:{" "}
                <span className="font-semibold text-ink">
                  {formatBpsAsPercent(
                    data.platformSettings.default_commission_bps,
                  )}
                </span>
              </p>
            </div>

            <div className="relative w-full sm:w-72">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-ink" />
              <input
                type="search"
                value={vendorQuery}
                onChange={(e) => setVendorQuery(e.target.value)}
                placeholder="Search vendor name or slug..."
                className="w-full rounded-xl border border-cream-variant bg-cream/40 py-2 pl-9 pr-3 text-xs text-ink placeholder:text-muted-ink focus:border-ember focus:bg-surface focus:outline-none"
              />
            </div>
          </div>

          {filteredVendors.length === 0 ? (
            <div className="p-5">
              <EmptyState
                title="No matching vendors"
                description="Try clearing your search filter or wait for new vendor onboarding."
              />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-cream-variant bg-cream/60 text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  <tr>
                    <th className="px-5 py-3">Vendor</th>
                    <th className="px-5 py-3">Approval</th>
                    <th className="px-5 py-3">Store</th>
                    <th className="px-5 py-3">Rating</th>
                    <th className="px-5 py-3">Commission</th>
                    <th className="px-5 py-3 text-center">Active</th>
                    <th className="px-5 py-3 text-center">Featured</th>
                    <th className="px-5 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-cream-variant">
                  {filteredVendors.map((vendor) => {
                    const effectiveBps =
                      vendor.commission_bps ??
                      data.platformSettings.default_commission_bps;
                    const isCustomCommission = vendor.commission_bps !== null;
                    const isBusy = busyVendorId === vendor.id;

                    return (
                      <tr
                        key={vendor.id}
                        className="transition-colors hover:bg-cream/40"
                      >
                        <td className="px-5 py-3.5">
                          <p className="font-semibold text-ink">
                            {vendor.name}
                          </p>
                          <p className="text-xs text-muted-ink">
                            /{vendor.slug}
                          </p>
                        </td>
                        <td className="px-5 py-3.5">
                          <StatusBadge value={vendor.approval_status} />
                        </td>
                        <td className="px-5 py-3.5">
                          <StatusBadge
                            value={vendor.is_open ? "open" : "closed"}
                            label={vendor.is_open ? "Open" : "Closed"}
                            tone={vendor.is_open ? "success" : "neutral"}
                          />
                        </td>
                        <td className="px-5 py-3.5">
                          <div className="inline-flex items-center gap-1 text-xs font-semibold text-ink">
                            <Star className="h-3.5 w-3.5 fill-amber-400 text-amber-500" />
                            <span>{vendor.rating_avg.toFixed(1)}</span>
                            <span className="font-normal text-muted-ink">
                              ({vendor.rating_count})
                            </span>
                          </div>
                        </td>
                        <td className="px-5 py-3.5">
                          <p className="font-mono text-xs font-semibold text-ink">
                            {formatBpsAsPercent(effectiveBps)}
                          </p>
                          <p
                            className={`text-[11px] ${
                              isCustomCommission
                                ? "font-semibold text-ember-dark"
                                : "text-muted-ink"
                            }`}
                          >
                            {isCustomCommission ? "Custom" : "Platform default"}
                          </p>
                        </td>
                        <td className="px-5 py-3.5 text-center">
                          <button
                            type="button"
                            role="switch"
                            aria-checked={vendor.is_active}
                            aria-label={`Toggle active status for ${vendor.name}`}
                            disabled={isBusy}
                            onClick={() =>
                              void handleToggleVendorField(vendor, "is_active")
                            }
                            className={`relative inline-flex h-6 w-11 items-center rounded-full transition-colors disabled:opacity-50 ${
                              vendor.is_active
                                ? "bg-success"
                                : "bg-cream-variant"
                            }`}
                          >
                            <span
                              className={`inline-block h-4 w-4 transform rounded-full bg-white shadow-xs transition-transform ${
                                vendor.is_active
                                  ? "translate-x-6"
                                  : "translate-x-1"
                              }`}
                            />
                          </button>
                          <p className="mt-1 text-[10px] font-medium text-muted-ink">
                            {vendor.is_active ? "Active" : "Suspended"}
                          </p>
                        </td>
                        <td className="px-5 py-3.5 text-center">
                          <button
                            type="button"
                            role="switch"
                            aria-checked={vendor.is_featured}
                            aria-label={`Toggle featured status for ${vendor.name}`}
                            disabled={isBusy}
                            onClick={() =>
                              void handleToggleVendorField(
                                vendor,
                                "is_featured",
                              )
                            }
                            className={`relative inline-flex h-6 w-11 items-center rounded-full transition-colors disabled:opacity-50 ${
                              vendor.is_featured
                                ? "bg-ember"
                                : "bg-cream-variant"
                            }`}
                          >
                            <span
                              className={`inline-block h-4 w-4 transform rounded-full bg-white shadow-xs transition-transform ${
                                vendor.is_featured
                                  ? "translate-x-6"
                                  : "translate-x-1"
                              }`}
                            />
                          </button>
                        </td>
                        <td className="px-5 py-3.5 text-right">
                          <button
                            type="button"
                            onClick={() => openCommissionModal(vendor)}
                            className="inline-flex items-center gap-1.5 rounded-xl border border-cream-variant bg-surface px-3 py-1.5 text-xs font-semibold text-ink transition-colors hover:border-ember hover:text-ember-dark"
                          >
                            <Percent className="h-3.5 w-3.5" />
                            Edit Commission
                          </button>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </section>
      ) : null}

      {/* TAB 2: RIDERS */}
      {data && activeTab === "riders" ? (
        <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-cream-variant px-5 py-4">
            <div>
              <h2 className="text-base font-bold text-ink">Riders</h2>
              <p className="text-xs text-muted-ink">
                Inspect rider fleet details, online/suspended status, and COD
                cash holdings.
              </p>
            </div>

            <div className="relative w-full sm:w-72">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-ink" />
              <input
                type="search"
                value={riderQuery}
                onChange={(e) => setRiderQuery(e.target.value)}
                placeholder="Search name, phone, or plate..."
                className="w-full rounded-xl border border-cream-variant bg-cream/40 py-2 pl-9 pr-3 text-xs text-ink placeholder:text-muted-ink focus:border-ember focus:bg-surface focus:outline-none"
              />
            </div>
          </div>

          {filteredRiders.length === 0 ? (
            <div className="p-5">
              <EmptyState
                title="No matching riders"
                description="Try adjusting your search query."
              />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-cream-variant bg-cream/60 text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  <tr>
                    <th className="px-5 py-3">Rider</th>
                    <th className="px-5 py-3">Vehicle &amp; Plate</th>
                    <th className="px-5 py-3">Approval</th>
                    <th className="px-5 py-3">Availability &amp; Account</th>
                    <th className="px-5 py-3 text-right">
                      COD Cash vs Limit
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-cream-variant">
                  {filteredRiders.map((rider) => {
                    const profile = profileById.get(rider.user_id) ?? null;
                    const riderName =
                      profile?.full_name?.trim() || "Unnamed Rider";
                    const isProfileSuspended = profile?.is_active === false;
                    const cashLimit =
                      data.platformSettings.rider_cash_limit_pesewas;
                    const atOrOverLimit =
                      cashLimit > 0 && rider.cash_on_hand_pesewas >= cashLimit;

                    return (
                      <tr
                        key={rider.user_id}
                        className="transition-colors hover:bg-cream/40"
                      >
                        <td className="px-5 py-3.5">
                          <p className="font-semibold text-ink">{riderName}</p>
                          <p className="text-xs text-muted-ink">
                            {profile?.phone ?? `${rider.user_id.slice(0, 8)}…`}
                          </p>
                        </td>
                        <td className="px-5 py-3.5">
                          <p className="text-xs font-semibold text-ink">
                            {formatVehicleLabel(rider.vehicle_type)}
                          </p>
                          <p className="font-mono text-xs text-muted-ink">
                            {rider.plate_number ?? "No plate"}
                          </p>
                        </td>
                        <td className="px-5 py-3.5">
                          <StatusBadge value={rider.approval_status} />
                        </td>
                        <td className="px-5 py-3.5">
                          <div className="flex flex-wrap items-center gap-1.5">
                            <StatusBadge
                              value={rider.is_online ? "online" : "offline"}
                              label={rider.is_online ? "Online" : "Offline"}
                            />
                            {isProfileSuspended ? (
                              <StatusBadge
                                value="suspended"
                                label="Suspended"
                                tone="danger"
                                icon={<ShieldAlert className="h-3 w-3" />}
                              />
                            ) : null}
                          </div>
                        </td>
                        <td className="px-5 py-3.5 text-right">
                          <div className="inline-flex flex-col items-end gap-1">
                            <div className="flex items-center gap-1.5">
                              {atOrOverLimit ? (
                                <StatusBadge
                                  value="limit"
                                  label="Limit Reached"
                                  tone="warning"
                                  icon={<AlertTriangle className="h-3 w-3" />}
                                />
                              ) : null}
                              <span
                                className={`font-mono text-xs font-bold ${
                                  atOrOverLimit ? "text-danger" : "text-ink"
                                }`}
                              >
                                {formatPesewas(rider.cash_on_hand_pesewas)}
                              </span>
                            </div>
                            <span className="font-mono text-[11px] text-muted-ink">
                              Limit: {formatPesewas(cashLimit)}
                            </span>
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </section>
      ) : null}

      {/* TAB 3: USERS */}
      {data && activeTab === "users" ? (
        <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-cream-variant px-5 py-4">
            <div>
              <h2 className="text-base font-bold text-ink">Users</h2>
              <p className="text-xs text-muted-ink">
                Search accounts by name, phone, or UUID to manage roles and
                suspensions.
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-2.5">
              <select
                aria-label="Filter by role"
                value={roleFilter}
                onChange={(e) => setRoleFilter(e.target.value as RoleFilter)}
                className="rounded-xl border border-cream-variant bg-cream/40 px-3 py-2 text-xs font-semibold text-ink focus:border-ember focus:bg-surface focus:outline-none"
              >
                <option value="all">All Roles</option>
                <option value="customer">Customer</option>
                <option value="vendor">Vendor</option>
                <option value="rider">Rider</option>
                <option value="admin">Admin</option>
              </select>

              <div className="relative w-full sm:w-72">
                <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-ink" />
                <input
                  type="search"
                  value={userQuery}
                  onChange={(e) => setUserQuery(e.target.value)}
                  placeholder="Search name, phone, or UUID..."
                  className="w-full rounded-xl border border-cream-variant bg-cream/40 py-2 pl-9 pr-3 text-xs text-ink placeholder:text-muted-ink focus:border-ember focus:bg-surface focus:outline-none"
                />
              </div>
            </div>
          </div>

          {filteredUsers.length === 0 ? (
            <div className="p-5">
              <EmptyState
                title="No matching users"
                description="Try clearing your search query or changing the role filter."
              />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-cream-variant bg-cream/60 text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  <tr>
                    <th className="px-5 py-3">User</th>
                    <th className="px-5 py-3">Role</th>
                    <th className="px-5 py-3">Status</th>
                    <th className="px-5 py-3">Joined</th>
                    <th className="px-5 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-cream-variant">
                  {filteredUsers.map((user) => {
                    const manageable = canManageUser(user.id, currentAdminId);
                    const isBusy = busyUserId === user.id;

                    return (
                      <tr
                        key={user.id}
                        className="transition-colors hover:bg-cream/40"
                      >
                        <td className="px-5 py-3.5">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="font-semibold text-ink">
                              {user.full_name?.trim() || "Unnamed User"}
                            </span>
                            {!manageable ? (
                              <StatusBadge
                                value="you"
                                label="You"
                                tone="ember"
                              />
                            ) : null}
                          </div>
                          <p className="text-xs text-muted-ink">
                            {user.phone ?? "No phone"} •{" "}
                            <span className="font-mono text-[11px]">
                              {user.id}
                            </span>
                          </p>
                        </td>
                        <td className="px-5 py-3.5">
                          <StatusBadge
                            value={user.role}
                            tone={
                              user.role === "admin"
                                ? "ember"
                                : user.role === "vendor"
                                  ? "info"
                                  : user.role === "rider"
                                    ? "warning"
                                    : "neutral"
                            }
                          />
                        </td>
                        <td className="px-5 py-3.5">
                          <StatusBadge
                            value={user.is_active ? "active" : "suspended"}
                            label={user.is_active ? "Active" : "Suspended"}
                          />
                        </td>
                        <td className="px-5 py-3.5 text-xs whitespace-nowrap text-muted-ink">
                          {formatDate(user.created_at)}
                        </td>
                        <td className="px-5 py-3.5 text-right">
                          <div className="inline-flex items-center gap-2">
                            <button
                              type="button"
                              disabled={!manageable || isBusy}
                              title={
                                !manageable
                                  ? "You cannot suspend your own admin account."
                                  : undefined
                              }
                              onClick={() => void handleToggleUserActive(user)}
                              className={`rounded-xl border px-3 py-1.5 text-xs font-semibold transition-colors disabled:cursor-not-allowed disabled:opacity-45 ${
                                user.is_active
                                  ? "border-danger/30 bg-danger/10 text-danger hover:bg-danger/15"
                                  : "border-success/30 bg-success/10 text-success hover:bg-success/15"
                              }`}
                            >
                              {isBusy
                                ? "Updating..."
                                : user.is_active
                                  ? "Suspend"
                                  : "Reactivate"}
                            </button>

                            <button
                              type="button"
                              disabled={!manageable || isBusy}
                              title={
                                !manageable
                                  ? "You cannot change your own admin role."
                                  : undefined
                              }
                              onClick={() => openChangeRoleModal(user)}
                              className="inline-flex items-center gap-1.5 rounded-xl border border-cream-variant bg-surface px-3 py-1.5 text-xs font-semibold text-ink transition-colors hover:border-ember hover:text-ember-dark disabled:cursor-not-allowed disabled:opacity-45"
                            >
                              <UserCog className="h-3.5 w-3.5" />
                              Change Role
                            </button>
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </section>
      ) : null}

      {/* Edit Commission Modal */}
      <Modal
        open={commissionVendor !== null}
        title="Edit Vendor Commission"
        description={
          commissionVendor
            ? `Configure commission override for ${commissionVendor.name}.`
            : undefined
        }
        onClose={closeCommissionModal}
      >
        {commissionVendor && data ? (
          <form onSubmit={handleSaveCustomCommission} className="space-y-4">
            <div className="rounded-xl border border-cream-variant bg-cream/60 px-4 py-3 text-xs text-muted-ink">
              Platform default commission is{" "}
              <span className="font-mono font-bold text-ink">
                {formatBpsAsPercent(
                  data.platformSettings.default_commission_bps,
                )}
              </span>
              . Leave as platform default or set a custom rate between 0% and
              100%.
            </div>

            <ErrorBanner
              message={commissionError}
              onDismiss={() => setCommissionError(null)}
            />

            <div>
              <label
                htmlFor="vendor-commission-pct"
                className="mb-1.5 block text-xs font-semibold uppercase tracking-wide text-muted-ink"
              >
                Custom Commission (%)
              </label>
              <input
                id="vendor-commission-pct"
                type="text"
                inputMode="decimal"
                autoComplete="off"
                placeholder="e.g. 12.50"
                value={commissionInput}
                onChange={(e) => {
                  setCommissionInput(e.target.value);
                  setCommissionError(null);
                }}
                className="w-full rounded-xl border border-cream-variant bg-surface px-3.5 py-2.5 font-mono text-sm text-ink placeholder:text-muted-ink/60 focus:border-ember focus:outline-none"
                required
              />
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2 pt-2">
              <button
                type="button"
                disabled={savingCommission}
                onClick={() => void handleResetCommissionToDefault()}
                className="rounded-xl border border-cream-variant bg-cream px-3.5 py-2 text-xs font-semibold text-ink transition-colors hover:border-ember hover:text-ember-dark disabled:opacity-50"
              >
                Reset to Platform Default
              </button>

              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={closeCommissionModal}
                  disabled={savingCommission}
                  className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink transition-colors hover:bg-cream disabled:opacity-50"
                >
                  Cancel
                </button>
                <button
                  type="submit"
                  disabled={savingCommission}
                  className="rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-ember-dark disabled:opacity-50"
                >
                  {savingCommission ? "Saving..." : "Save Custom Rate"}
                </button>
              </div>
            </div>
          </form>
        ) : null}
      </Modal>

      {/* Change User Role Modal */}
      <Modal
        open={roleTargetUser !== null}
        title="Change User Role"
        description={
          roleTargetUser
            ? `Update platform role for ${roleTargetUser.full_name?.trim() || roleTargetUser.id}.`
            : undefined
        }
        onClose={closeChangeRoleModal}
      >
        {roleTargetUser && data ? (
          <form onSubmit={handleSaveUserRole} className="space-y-4">
            <ErrorBanner
              message={roleModalError}
              onDismiss={() => setRoleModalError(null)}
            />

            <div>
              <label
                htmlFor="user-role-select"
                className="mb-1.5 block text-xs font-semibold uppercase tracking-wide text-muted-ink"
              >
                Role
              </label>
              <select
                id="user-role-select"
                value={nextRole}
                onChange={(e) => {
                  const value = e.target.value as UserRole;
                  setNextRole(value);
                  if (value !== "vendor") {
                    setSelectedVendorId("");
                  }
                }}
                className="w-full rounded-xl border border-cream-variant bg-surface px-3.5 py-2.5 text-sm font-medium text-ink focus:border-ember focus:outline-none"
              >
                <option value="customer">Customer</option>
                <option value="vendor">Vendor</option>
                <option value="rider">Rider</option>
                <option value="admin">Admin</option>
              </select>
            </div>

            {nextRole === "vendor" ? (
              <div>
                <label
                  htmlFor="user-role-vendor"
                  className="mb-1.5 block text-xs font-semibold uppercase tracking-wide text-muted-ink"
                >
                  Attach to Vendor (Optional)
                </label>
                <select
                  id="user-role-vendor"
                  value={selectedVendorId}
                  onChange={(e) => setSelectedVendorId(e.target.value)}
                  className="w-full rounded-xl border border-cream-variant bg-surface px-3.5 py-2.5 text-sm text-ink focus:border-ember focus:outline-none"
                >
                  <option value="">No vendor attachment</option>
                  {data.vendors.map((v) => (
                    <option key={v.id} value={String(v.id)}>
                      {v.name} (/{v.slug})
                    </option>
                  ))}
                </select>
                <p className="mt-1 text-[11px] text-muted-ink">
                  Optionally link this user as staff on an existing vendor
                  store.
                </p>
              </div>
            ) : null}

            <div className="flex items-center justify-end gap-2.5 pt-2">
              <button
                type="button"
                onClick={closeChangeRoleModal}
                disabled={savingRole}
                className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink transition-colors hover:bg-cream disabled:opacity-50"
              >
                Cancel
              </button>
              <button
                type="submit"
                disabled={
                  savingRole || !canManageUser(roleTargetUser.id, currentAdminId)
                }
                className="rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-ember-dark disabled:opacity-50"
              >
                {savingRole ? "Updating..." : "Save Role"}
              </button>
            </div>
          </form>
        ) : null}
      </Modal>
    </div>
  );
}
