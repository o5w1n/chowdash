"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import {
  Bike,
  Check,
  CheckCircle2,
  MapPin,
  Phone,
  RefreshCw,
  Store,
  X,
} from "lucide-react";
import { EmptyState } from "@/components/EmptyState";
import { ErrorBanner } from "@/components/ErrorBanner";
import { Modal } from "@/components/Modal";
import { StatusBadge } from "@/components/StatusBadge";
import { mapSupabaseError, validateRequiredText } from "@/lib/errors";
import {
  fetchCampusLocations,
  fetchProfiles,
  fetchRiderProfiles,
  fetchVendors,
  reviewRiderApplication,
  reviewVendorApplication,
} from "@/lib/supabase/admin-api";
import { createBrowserSupabaseClient } from "@/lib/supabase/client";
import type {
  ApprovalStatus,
  CampusLocationRow,
  ProfileRow,
  RiderProfileRow,
  VendorRow,
} from "@/lib/types";

type ActiveTab = "vendors" | "riders";
type StatusFilter = ApprovalStatus | "all";

type RejectTarget =
  | { kind: "vendor"; id: number; label: string }
  | { kind: "rider"; userId: string; label: string };

const STATUS_FILTERS: readonly { value: StatusFilter; label: string }[] = [
  { value: "pending", label: "Pending" },
  { value: "approved", label: "Approved" },
  { value: "rejected", label: "Rejected" },
  { value: "all", label: "All" },
];

function formatDate(iso: string | null): string {
  if (!iso) return "—";
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("en-GH", {
    year: "numeric",
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
  });
}

function formatVehicleType(vehicle: RiderProfileRow["vehicle_type"]): string {
  switch (vehicle) {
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

export function ApprovalsClient() {
  const [activeTab, setActiveTab] = useState<ActiveTab>("vendors");
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("pending");

  const [vendors, setVendors] = useState<VendorRow[]>([]);
  const [riders, setRiders] = useState<RiderProfileRow[]>([]);
  const [profiles, setProfiles] = useState<ProfileRow[]>([]);
  const [locations, setLocations] = useState<CampusLocationRow[]>([]);

  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [busyKey, setBusyKey] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);

  const [rejectTarget, setRejectTarget] = useState<RejectTarget | null>(null);
  const [rejectReason, setRejectReason] = useState("");
  const [rejectError, setRejectError] = useState<string | null>(null);
  const [submittingReject, setSubmittingReject] = useState(false);

  const loadData = useCallback(async (isManualRefresh = false) => {
    if (isManualRefresh) {
      setRefreshing(true);
    } else {
      setLoading(true);
    }
    setError(null);

    try {
      const client = createBrowserSupabaseClient();
      const [vendorRows, riderRows, profileRows, locationRows] =
        await Promise.all([
          fetchVendors(client),
          fetchRiderProfiles(client),
          fetchProfiles(client),
          fetchCampusLocations(client),
        ]);

      setVendors(vendorRows);
      setRiders(riderRows);
      setProfiles(profileRows);
      setLocations(locationRows);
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

  const locationById = useMemo(() => {
    const map = new Map<number, CampusLocationRow>();
    for (const loc of locations) {
      map.set(loc.id, loc);
    }
    return map;
  }, [locations]);

  const profileById = useMemo(() => {
    const map = new Map<string, ProfileRow>();
    for (const profile of profiles) {
      map.set(profile.id, profile);
    }
    return map;
  }, [profiles]);

  const pendingVendorCount = useMemo(
    () => vendors.filter((v) => v.approval_status === "pending").length,
    [vendors],
  );

  const pendingRiderCount = useMemo(
    () => riders.filter((r) => r.approval_status === "pending").length,
    [riders],
  );

  const filteredVendors = useMemo(() => {
    if (statusFilter === "all") return vendors;
    return vendors.filter((v) => v.approval_status === statusFilter);
  }, [vendors, statusFilter]);

  const filteredRiders = useMemo(() => {
    if (statusFilter === "all") return riders;
    return riders.filter((r) => r.approval_status === statusFilter);
  }, [riders, statusFilter]);

  const statusCounts = useMemo(() => {
    const source = activeTab === "vendors" ? vendors : riders;
    const counts: Record<StatusFilter, number> = {
      pending: 0,
      approved: 0,
      rejected: 0,
      all: source.length,
    };
    for (const item of source) {
      counts[item.approval_status] += 1;
    }
    return counts;
  }, [activeTab, vendors, riders]);

  async function handleApproveVendor(vendor: VendorRow) {
    setBusyKey(`vendor-${vendor.id}`);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      await reviewVendorApplication(client, vendor.id, "approved");
      setFeedback(`Approved vendor "${vendor.name}".`);
      await loadData(true);
    } catch (err) {
      setError(mapSupabaseError(err));
    } finally {
      setBusyKey(null);
    }
  }

  async function handleApproveRider(rider: RiderProfileRow, riderName: string) {
    setBusyKey(`rider-${rider.user_id}`);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      await reviewRiderApplication(client, rider.user_id, "approved");
      setFeedback(`Approved rider "${riderName}".`);
      await loadData(true);
    } catch (err) {
      setError(mapSupabaseError(err));
    } finally {
      setBusyKey(null);
    }
  }

  function openRejectModal(target: RejectTarget) {
    setRejectTarget(target);
    setRejectReason("");
    setRejectError(null);
  }

  function closeRejectModal() {
    if (submittingReject) return;
    setRejectTarget(null);
    setRejectReason("");
    setRejectError(null);
  }

  async function handleSubmitReject() {
    if (!rejectTarget) return;

    const validationError = validateRequiredText(
      rejectReason,
      "Rejection reason",
    );
    if (validationError) {
      setRejectError(validationError);
      return;
    }

    setSubmittingReject(true);
    setRejectError(null);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      if (rejectTarget.kind === "vendor") {
        await reviewVendorApplication(
          client,
          rejectTarget.id,
          "rejected",
          rejectReason,
        );
        setFeedback(`Rejected vendor "${rejectTarget.label}".`);
      } else {
        await reviewRiderApplication(
          client,
          rejectTarget.userId,
          "rejected",
          rejectReason,
        );
        setFeedback(`Rejected rider "${rejectTarget.label}".`);
      }

      setRejectTarget(null);
      setRejectReason("");
      await loadData(true);
    } catch (err) {
      setRejectError(mapSupabaseError(err));
    } finally {
      setSubmittingReject(false);
    }
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-ink">
            Onboarding Approvals
          </h1>
          <p className="mt-1 text-sm text-muted-ink">
            Review and approve or reject campus vendor and rider applications.
          </p>
        </div>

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
            className="rounded-md p-0.5 text-success/80 hover:bg-success/15 hover:text-success"
          >
            <X className="h-4 w-4" />
          </button>
        </div>
      ) : null}

      {/* Primary Tabs + Status Filters */}
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-2xl border border-cream-variant bg-surface p-3 shadow-xs">
        <div className="flex flex-wrap items-center gap-2" role="tablist">
          <button
            type="button"
            role="tab"
            aria-selected={activeTab === "vendors"}
            onClick={() => setActiveTab("vendors")}
            className={`inline-flex items-center gap-2 rounded-xl px-4 py-2 text-sm font-semibold transition-colors ${
              activeTab === "vendors"
                ? "bg-ember text-white shadow-xs"
                : "text-muted-ink hover:bg-cream hover:text-ink"
            }`}
          >
            <Store className="h-4 w-4" />
            Vendor Applications
            <span
              className={`rounded-full px-2 py-0.5 text-xs font-bold ${
                activeTab === "vendors"
                  ? "bg-white/20 text-white"
                  : pendingVendorCount > 0
                    ? "bg-gold/70 text-ink"
                    : "bg-cream-variant text-muted-ink"
              }`}
            >
              {pendingVendorCount}
            </span>
          </button>

          <button
            type="button"
            role="tab"
            aria-selected={activeTab === "riders"}
            onClick={() => setActiveTab("riders")}
            className={`inline-flex items-center gap-2 rounded-xl px-4 py-2 text-sm font-semibold transition-colors ${
              activeTab === "riders"
                ? "bg-ember text-white shadow-xs"
                : "text-muted-ink hover:bg-cream hover:text-ink"
            }`}
          >
            <Bike className="h-4 w-4" />
            Rider Applications
            <span
              className={`rounded-full px-2 py-0.5 text-xs font-bold ${
                activeTab === "riders"
                  ? "bg-white/20 text-white"
                  : pendingRiderCount > 0
                    ? "bg-gold/70 text-ink"
                    : "bg-cream-variant text-muted-ink"
              }`}
            >
              {pendingRiderCount}
            </span>
          </button>
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          {STATUS_FILTERS.map((filter) => {
            const active = statusFilter === filter.value;
            return (
              <button
                key={filter.value}
                type="button"
                onClick={() => setStatusFilter(filter.value)}
                className={`inline-flex items-center gap-1.5 rounded-full px-3 py-1.5 text-xs font-semibold transition-colors ${
                  active
                    ? "bg-ink text-white"
                    : "bg-cream text-muted-ink hover:bg-cream-variant hover:text-ink"
                }`}
              >
                {filter.label}
                <span
                  className={`rounded-full px-1.5 py-0.25 text-[11px] ${
                    active ? "bg-white/20 text-white" : "bg-surface text-ink"
                  }`}
                >
                  {statusCounts[filter.value]}
                </span>
              </button>
            );
          })}
        </div>
      </div>

      {loading ? (
        <div className="space-y-3">
          {Array.from({ length: 3 }).map((_, idx) => (
            <div
              key={idx}
              className="h-32 animate-pulse rounded-2xl border border-cream-variant bg-surface"
            />
          ))}
        </div>
      ) : activeTab === "vendors" ? (
        filteredVendors.length === 0 ? (
          <EmptyState
            title={`No ${statusFilter === "all" ? "" : statusFilter + " "}vendor applications`}
            description="Vendor onboarding submissions matching this filter will appear here."
            icon={<Store className="h-5 w-5" />}
          />
        ) : (
          <div className="space-y-3">
            {filteredVendors.map((vendor) => {
              const locationName =
                vendor.campus_location_id !== null
                  ? locationById.get(vendor.campus_location_id)?.name ??
                    `Location #${vendor.campus_location_id}`
                  : "No campus location set";
              const isBusy = busyKey === `vendor-${vendor.id}`;

              return (
                <article
                  key={vendor.id}
                  className="rounded-2xl border border-cream-variant bg-surface p-5 shadow-xs"
                >
                  <div className="flex flex-wrap items-start justify-between gap-4">
                    <div className="min-w-0 flex-1 space-y-2">
                      <div className="flex flex-wrap items-center gap-2.5">
                        <h2 className="text-base font-bold text-ink">
                          {vendor.name}
                        </h2>
                        <span className="rounded-md bg-cream px-2 py-0.5 font-mono text-xs text-muted-ink">
                          /{vendor.slug}
                        </span>
                        <StatusBadge value={vendor.approval_status} />
                      </div>

                      {vendor.description ? (
                        <p className="text-sm leading-relaxed text-muted-ink">
                          {vendor.description}
                        </p>
                      ) : null}

                      <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-muted-ink">
                        <span className="inline-flex items-center gap-1">
                          <MapPin className="h-3.5 w-3.5 text-ember-dark" />
                          {locationName}
                        </span>
                        <span>Submitted {formatDate(vendor.created_at)}</span>
                        {vendor.reviewed_at ? (
                          <span>Reviewed {formatDate(vendor.reviewed_at)}</span>
                        ) : null}
                      </div>

                      {vendor.category_tags.length > 0 ? (
                        <div className="flex flex-wrap items-center gap-1.5 pt-1">
                          {vendor.category_tags.map((tag) => (
                            <span
                              key={tag}
                              className="rounded-full bg-cream-variant px-2.5 py-0.5 text-xs font-medium text-ink"
                            >
                              {tag}
                            </span>
                          ))}
                        </div>
                      ) : null}

                      {vendor.approval_status === "rejected" &&
                      vendor.rejection_reason ? (
                        <div className="mt-2 rounded-xl border border-danger/25 bg-danger/5 px-3.5 py-2.5 text-xs text-danger">
                          <span className="font-semibold">
                            Rejection reason:{" "}
                          </span>
                          {vendor.rejection_reason}
                        </div>
                      ) : null}
                    </div>

                    <div className="flex shrink-0 items-center gap-2">
                      {vendor.approval_status !== "approved" ? (
                        <button
                          type="button"
                          onClick={() => void handleApproveVendor(vendor)}
                          disabled={isBusy}
                          className="inline-flex items-center gap-1.5 rounded-xl bg-success px-3.5 py-2 text-xs font-semibold text-white shadow-xs transition-opacity hover:opacity-90 disabled:opacity-50"
                        >
                          <Check className="h-3.5 w-3.5" />
                          {isBusy ? "Approving..." : "Approve"}
                        </button>
                      ) : null}

                      {vendor.approval_status === "pending" ? (
                        <button
                          type="button"
                          onClick={() =>
                            openRejectModal({
                              kind: "vendor",
                              id: vendor.id,
                              label: vendor.name,
                            })
                          }
                          disabled={isBusy}
                          className="inline-flex items-center gap-1.5 rounded-xl border border-danger/40 bg-danger/10 px-3.5 py-2 text-xs font-semibold text-danger transition-colors hover:bg-danger/15 disabled:opacity-50"
                        >
                          <X className="h-3.5 w-3.5" />
                          Reject
                        </button>
                      ) : null}
                    </div>
                  </div>
                </article>
              );
            })}
          </div>
        )
      ) : filteredRiders.length === 0 ? (
        <EmptyState
          title={`No ${statusFilter === "all" ? "" : statusFilter + " "}rider applications`}
          description="Rider onboarding submissions matching this filter will appear here."
          icon={<Bike className="h-5 w-5" />}
        />
      ) : (
        <div className="space-y-3">
          {filteredRiders.map((rider) => {
            const profile = profileById.get(rider.user_id);
            const riderName = profile?.full_name?.trim() || "Unnamed Rider";
            const riderPhone = profile?.phone?.trim() || "No phone on file";
            const isBusy = busyKey === `rider-${rider.user_id}`;

            return (
              <article
                key={rider.user_id}
                className="rounded-2xl border border-cream-variant bg-surface p-5 shadow-xs"
              >
                <div className="flex flex-wrap items-start justify-between gap-4">
                  <div className="min-w-0 flex-1 space-y-2">
                    <div className="flex flex-wrap items-center gap-2.5">
                      <h2 className="text-base font-bold text-ink">
                        {riderName}
                      </h2>
                      <StatusBadge value={rider.approval_status} />
                      {profile && !profile.is_active ? (
                        <StatusBadge value="suspended" label="Profile Suspended" />
                      ) : null}
                    </div>

                    <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-muted-ink">
                      <span className="inline-flex items-center gap-1">
                        <Phone className="h-3.5 w-3.5 text-ember-dark" />
                        {riderPhone}
                      </span>
                      <span className="inline-flex items-center gap-1">
                        <Bike className="h-3.5 w-3.5 text-ember-dark" />
                        {formatVehicleType(rider.vehicle_type)}
                      </span>
                      <span>
                        Plate:{" "}
                        <strong className="font-mono text-ink">
                          {rider.plate_number?.trim() || "None"}
                        </strong>
                      </span>
                      <span>Submitted {formatDate(rider.created_at)}</span>
                      {rider.reviewed_at ? (
                        <span>Reviewed {formatDate(rider.reviewed_at)}</span>
                      ) : null}
                    </div>

                    {rider.approval_status === "rejected" &&
                    rider.rejection_reason ? (
                      <div className="mt-2 rounded-xl border border-danger/25 bg-danger/5 px-3.5 py-2.5 text-xs text-danger">
                        <span className="font-semibold">
                          Rejection reason:{" "}
                        </span>
                        {rider.rejection_reason}
                      </div>
                    ) : null}
                  </div>

                  <div className="flex shrink-0 items-center gap-2">
                    {rider.approval_status !== "approved" ? (
                      <button
                        type="button"
                        onClick={() => void handleApproveRider(rider, riderName)}
                        disabled={isBusy}
                        className="inline-flex items-center gap-1.5 rounded-xl bg-success px-3.5 py-2 text-xs font-semibold text-white shadow-xs transition-opacity hover:opacity-90 disabled:opacity-50"
                      >
                        <Check className="h-3.5 w-3.5" />
                        {isBusy ? "Approving..." : "Approve"}
                      </button>
                    ) : null}

                    {rider.approval_status === "pending" ? (
                      <button
                        type="button"
                        onClick={() =>
                          openRejectModal({
                            kind: "rider",
                            userId: rider.user_id,
                            label: riderName,
                          })
                        }
                        disabled={isBusy}
                        className="inline-flex items-center gap-1.5 rounded-xl border border-danger/40 bg-danger/10 px-3.5 py-2 text-xs font-semibold text-danger transition-colors hover:bg-danger/15 disabled:opacity-50"
                      >
                        <X className="h-3.5 w-3.5" />
                        Reject
                      </button>
                    ) : null}
                  </div>
                </div>
              </article>
            );
          })}
        </div>
      )}

      <Modal
        open={rejectTarget !== null}
        title={
          rejectTarget?.kind === "vendor"
            ? `Reject Vendor: ${rejectTarget.label}`
            : rejectTarget
              ? `Reject Rider: ${rejectTarget.label}`
              : "Reject Application"
        }
        description="Provide a clear reason for rejecting this application. This reason is stored on the record for audit and applicant feedback."
        onClose={closeRejectModal}
        footer={
          <>
            <button
              type="button"
              onClick={closeRejectModal}
              disabled={submittingReject}
              className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink transition-colors hover:bg-cream disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={() => void handleSubmitReject()}
              disabled={submittingReject}
              className="rounded-xl bg-danger px-4 py-2 text-xs font-semibold text-white shadow-xs transition-opacity hover:opacity-90 disabled:opacity-50"
            >
              {submittingReject ? "Rejecting..." : "Confirm Rejection"}
            </button>
          </>
        }
      >
        <div className="space-y-3">
          <ErrorBanner
            message={rejectError}
            onDismiss={() => setRejectError(null)}
          />
          <div>
            <label
              htmlFor="rejection-reason-input"
              className="mb-1.5 block text-xs font-semibold text-ink"
            >
              Rejection Reason <span className="text-danger">*</span>
            </label>
            <textarea
              id="rejection-reason-input"
              rows={4}
              value={rejectReason}
              onChange={(event) => {
                setRejectReason(event.target.value);
                if (rejectError) setRejectError(null);
              }}
              placeholder="e.g., Missing valid campus stall documentation or incomplete vehicle registration."
              className="w-full rounded-xl border border-cream-variant bg-cream/40 px-3.5 py-2.5 text-sm text-ink placeholder:text-muted-ink/70 focus:border-ember focus:bg-surface focus:outline-none"
            />
          </div>
        </div>
      </Modal>
    </div>
  );
}
