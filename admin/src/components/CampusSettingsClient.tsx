"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import {
  AlertTriangle,
  Building2,
  CheckCircle2,
  Map as MapIcon,
  MapPin,
  Pencil,
  Plus,
  RefreshCw,
  RotateCcw,
  Save,
  Search,
  Settings2,
  Trash2,
  X,
} from "lucide-react";
import { EmptyState } from "@/components/EmptyState";
import { ErrorBanner } from "@/components/ErrorBanner";
import { Modal } from "@/components/Modal";
import { StatusBadge } from "@/components/StatusBadge";
import { mapSupabaseError, validateRequiredText } from "@/lib/errors";
import {
  formatBpsAsPercent,
  formatPesewas,
  formatPesewasAsInput,
  parseCediToPesewas,
  parsePercentToBps,
} from "@/lib/money";
import {
  AdminApiError,
  createCampusLocation,
  createDeliveryZone,
  deleteCampusLocation,
  deleteDeliveryZone,
  fetchCampusLocations,
  fetchDeliveryZones,
  fetchPlatformSettings,
  updateCampusLocation,
  updateDeliveryZone,
  updatePlatformSettings,
} from "@/lib/supabase/admin-api";
import { createBrowserSupabaseClient } from "@/lib/supabase/client";
import type {
  CampusLocationRow,
  DeliveryZoneRow,
  LocationType,
  PlatformSettingsRow,
} from "@/lib/types";

type CampusTab = "settings" | "zones" | "locations";

interface CampusData {
  settings: PlatformSettingsRow;
  zones: DeliveryZoneRow[];
  locations: CampusLocationRow[];
}

interface SettingsFormState {
  defaultCommissionPercent: string;
  serviceFeeCedi: string;
  riderPaySharePercent: string;
  maxCodOrderCedi: string;
  riderCashLimitCedi: string;
}

interface SettingsFieldErrors {
  defaultCommissionPercent?: string;
  serviceFeeCedi?: string;
  riderPaySharePercent?: string;
  maxCodOrderCedi?: string;
  riderCashLimitCedi?: string;
}

interface ZoneFormState {
  code: string;
  name: string;
  deliveryFeeCedi: string;
  sortOrder: string;
  isActive: boolean;
}

interface LocationFormState {
  zoneId: string;
  name: string;
  locationType: LocationType;
  landmarkNotes: string;
  lat: string;
  lng: string;
  sortOrder: string;
  isActive: boolean;
}

const LOCATION_TYPE_OPTIONS: { value: LocationType; label: string }[] = [
  { value: "hostel", label: "Hostel" },
  { value: "hall", label: "Hall" },
  { value: "gate", label: "Gate" },
  { value: "academic_block", label: "Academic Block" },
  { value: "landmark", label: "Landmark" },
];

const INTEGER_RE = /^-?\d+$/;
const MAX_INT4 = 2_147_483_647;
const MIN_INT4 = -2_147_483_648;

function formatBpsInput(bps: number): string {
  const safe = Math.trunc(bps);
  const whole = Math.trunc(safe / 100);
  const frac = Math.abs(safe % 100);
  return `${whole}.${frac.toString().padStart(2, "0")}`;
}

function parseStrictInt(raw: string): number | null {
  const trimmed = raw.trim();
  if (!INTEGER_RE.test(trimmed)) return null;
  const parsed = Number.parseInt(trimmed, 10);
  if (!Number.isSafeInteger(parsed) || parsed < MIN_INT4 || parsed > MAX_INT4) {
    return null;
  }
  return parsed;
}

function parseCoordinate(
  raw: string,
  min: number,
  max: number,
): number | null {
  const trimmed = raw.trim();
  if (trimmed.length === 0) return null;
  const parsed = Number(trimmed);
  if (!Number.isFinite(parsed) || parsed < min || parsed > max) {
    return null;
  }
  return parsed;
}

function formatLocationTypeLabel(type: LocationType): string {
  const found = LOCATION_TYPE_OPTIONS.find((opt) => opt.value === type);
  return found ? found.label : type;
}

function formatTimestamp(iso: string): string {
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

function getSqlStateCode(err: unknown): string | undefined {
  if (err instanceof AdminApiError) {
    return err.code;
  }
  if (
    typeof err === "object" &&
    err !== null &&
    "code" in err &&
    typeof (err as { code?: unknown }).code === "string"
  ) {
    return (err as { code: string }).code;
  }
  return undefined;
}

function settingsToFormState(settings: PlatformSettingsRow): SettingsFormState {
  return {
    defaultCommissionPercent: formatBpsInput(settings.default_commission_bps),
    serviceFeeCedi: formatPesewasAsInput(settings.service_fee_pesewas),
    riderPaySharePercent: formatBpsInput(settings.rider_pay_share_bps),
    maxCodOrderCedi: formatPesewasAsInput(settings.max_cod_order_pesewas),
    riderCashLimitCedi: formatPesewasAsInput(settings.rider_cash_limit_pesewas),
  };
}

export function CampusSettingsClient() {
  const [activeTab, setActiveTab] = useState<CampusTab>("settings");
  const [data, setData] = useState<CampusData | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [lastUpdated, setLastUpdated] = useState<Date | null>(null);

  // Platform settings form
  const [settingsForm, setSettingsForm] = useState<SettingsFormState>({
    defaultCommissionPercent: "",
    serviceFeeCedi: "",
    riderPaySharePercent: "",
    maxCodOrderCedi: "",
    riderCashLimitCedi: "",
  });
  const [settingsErrors, setSettingsErrors] = useState<SettingsFieldErrors>({});
  const [savingSettings, setSavingSettings] = useState(false);

  // Delivery Zones state
  const [busyZoneId, setBusyZoneId] = useState<number | null>(null);
  const [zoneModalOpen, setZoneModalOpen] = useState(false);
  const [editingZone, setEditingZone] = useState<DeliveryZoneRow | null>(null);
  const [zoneForm, setZoneForm] = useState<ZoneFormState>({
    code: "",
    name: "",
    deliveryFeeCedi: "",
    sortOrder: "0",
    isActive: true,
  });
  const [zoneModalError, setZoneModalError] = useState<string | null>(null);
  const [savingZone, setSavingZone] = useState(false);
  const [deletingZone, setDeletingZone] = useState<DeliveryZoneRow | null>(
    null,
  );
  const [deleteZoneError, setDeleteZoneError] = useState<string | null>(null);
  const [isDeletingZone, setIsDeletingZone] = useState(false);

  // Campus Locations state
  const [locationZoneFilter, setLocationZoneFilter] = useState<string>("all");
  const [locationQuery, setLocationQuery] = useState("");
  const [busyLocationId, setBusyLocationId] = useState<number | null>(null);
  const [locationModalOpen, setLocationModalOpen] = useState(false);
  const [editingLocation, setEditingLocation] =
    useState<CampusLocationRow | null>(null);
  const [locationForm, setLocationForm] = useState<LocationFormState>({
    zoneId: "",
    name: "",
    locationType: "hostel",
    landmarkNotes: "",
    lat: "",
    lng: "",
    sortOrder: "0",
    isActive: true,
  });
  const [locationModalError, setLocationModalError] = useState<string | null>(
    null,
  );
  const [savingLocation, setSavingLocation] = useState(false);
  const [deletingLocation, setDeletingLocation] =
    useState<CampusLocationRow | null>(null);
  const [deleteLocationError, setDeleteLocationError] = useState<string | null>(
    null,
  );
  const [isDeletingLocation, setIsDeletingLocation] = useState(false);

  const loadData = useCallback(async (isManualRefresh = false) => {
    if (isManualRefresh) {
      setRefreshing(true);
    } else {
      setLoading(true);
    }
    setError(null);

    try {
      const client = createBrowserSupabaseClient();
      const [settings, zones, locations] = await Promise.all([
        fetchPlatformSettings(client),
        fetchDeliveryZones(client),
        fetchCampusLocations(client),
      ]);

      setData({ settings, zones, locations });
      setSettingsForm(settingsToFormState(settings));
      setSettingsErrors({});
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

  const zoneById = useMemo(() => {
    const map = new Map<number, DeliveryZoneRow>();
    if (data) {
      for (const zone of data.zones) {
        map.set(zone.id, zone);
      }
    }
    return map;
  }, [data]);

  const locationCountByZoneId = useMemo(() => {
    const counts = new Map<number, number>();
    if (data) {
      for (const loc of data.locations) {
        counts.set(loc.zone_id, (counts.get(loc.zone_id) ?? 0) + 1);
      }
    }
    return counts;
  }, [data]);

  const filteredLocations = useMemo(() => {
    if (!data) return [];
    const q = locationQuery.trim().toLowerCase();
    return data.locations.filter((loc) => {
      if (
        locationZoneFilter !== "all" &&
        String(loc.zone_id) !== locationZoneFilter
      ) {
        return false;
      }
      if (!q) return true;
      const zoneName = (zoneById.get(loc.zone_id)?.name ?? "").toLowerCase();
      const landmark = (loc.landmark_notes ?? "").toLowerCase();
      const typeLabel = formatLocationTypeLabel(loc.location_type).toLowerCase();
      return (
        loc.name.toLowerCase().includes(q) ||
        landmark.includes(q) ||
        zoneName.includes(q) ||
        typeLabel.includes(q)
      );
    });
  }, [data, locationZoneFilter, locationQuery, zoneById]);

  // -------------------------------------------------------------------------
  // Tab 1: Platform Settings handlers
  // -------------------------------------------------------------------------

  function handleResetSettingsForm() {
    if (!data) return;
    setSettingsForm(settingsToFormState(data.settings));
    setSettingsErrors({});
  }

  async function handleSaveSettings(event: React.FormEvent) {
    event.preventDefault();
    if (!data) return;

    const fieldErrors: SettingsFieldErrors = {};

    const defaultCommissionBps = parsePercentToBps(
      settingsForm.defaultCommissionPercent,
    );
    if (defaultCommissionBps === null) {
      fieldErrors.defaultCommissionPercent =
        "Enter a valid percentage from 0 to 100 (up to 2 decimal places).";
    }

    const serviceFeePesewas = parseCediToPesewas(settingsForm.serviceFeeCedi);
    if (serviceFeePesewas === null) {
      fieldErrors.serviceFeeCedi =
        "Enter a valid non-negative GH₵ amount (up to 2 decimal places).";
    }

    const riderPayShareBps = parsePercentToBps(
      settingsForm.riderPaySharePercent,
    );
    if (riderPayShareBps === null) {
      fieldErrors.riderPaySharePercent =
        "Enter a valid percentage from 0 to 100 (up to 2 decimal places).";
    }

    const maxCodOrderPesewas = parseCediToPesewas(settingsForm.maxCodOrderCedi);
    if (maxCodOrderPesewas === null) {
      fieldErrors.maxCodOrderCedi =
        "Enter a valid non-negative GH₵ amount (up to 2 decimal places).";
    }

    const riderCashLimitPesewas = parseCediToPesewas(
      settingsForm.riderCashLimitCedi,
    );
    if (riderCashLimitPesewas === null) {
      fieldErrors.riderCashLimitCedi =
        "Enter a valid non-negative GH₵ amount (up to 2 decimal places).";
    }

    setSettingsErrors(fieldErrors);

    if (
      defaultCommissionBps === null ||
      serviceFeePesewas === null ||
      riderPayShareBps === null ||
      maxCodOrderPesewas === null ||
      riderCashLimitPesewas === null
    ) {
      return;
    }

    setSavingSettings(true);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      const updated = await updatePlatformSettings(client, {
        default_commission_bps: defaultCommissionBps,
        service_fee_pesewas: serviceFeePesewas,
        rider_pay_share_bps: riderPayShareBps,
        max_cod_order_pesewas: maxCodOrderPesewas,
        rider_cash_limit_pesewas: riderCashLimitPesewas,
      });

      setData((prev) => (prev ? { ...prev, settings: updated } : prev));
      setSettingsForm(settingsToFormState(updated));
      setLastUpdated(new Date());
      setFeedback("Platform settings saved successfully.");
    } catch (err) {
      setError(mapSupabaseError(err));
    } finally {
      setSavingSettings(false);
    }
  }

  // -------------------------------------------------------------------------
  // Tab 2: Delivery Zones handlers
  // -------------------------------------------------------------------------

  function openAddZoneModal() {
    setEditingZone(null);
    setZoneForm({
      code: "",
      name: "",
      deliveryFeeCedi: "5.00",
      sortOrder: String((data?.zones.length ?? 0) * 10),
      isActive: true,
    });
    setZoneModalError(null);
    setZoneModalOpen(true);
  }

  function openEditZoneModal(zone: DeliveryZoneRow) {
    setEditingZone(zone);
    setZoneForm({
      code: zone.code,
      name: zone.name,
      deliveryFeeCedi: formatPesewasAsInput(zone.delivery_fee_pesewas),
      sortOrder: String(zone.sort_order),
      isActive: zone.is_active,
    });
    setZoneModalError(null);
    setZoneModalOpen(true);
  }

  function closeZoneModal() {
    if (savingZone) return;
    setZoneModalOpen(false);
    setEditingZone(null);
    setZoneModalError(null);
  }

  async function handleSaveZone(event: React.FormEvent) {
    event.preventDefault();

    const codeError = validateRequiredText(zoneForm.code, "Zone code");
    if (codeError) {
      setZoneModalError(codeError);
      return;
    }

    const nameError = validateRequiredText(zoneForm.name, "Zone name");
    if (nameError) {
      setZoneModalError(nameError);
      return;
    }

    const deliveryFeePesewas = parseCediToPesewas(zoneForm.deliveryFeeCedi);
    if (deliveryFeePesewas === null) {
      setZoneModalError(
        "Enter a valid non-negative delivery fee in GH₵ (up to 2 decimal places).",
      );
      return;
    }

    const sortOrder = parseStrictInt(zoneForm.sortOrder);
    if (sortOrder === null) {
      setZoneModalError("Sort order must be a whole integer.");
      return;
    }

    setSavingZone(true);
    setZoneModalError(null);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      if (editingZone) {
        await updateDeliveryZone(client, editingZone.id, {
          code: zoneForm.code.trim(),
          name: zoneForm.name.trim(),
          delivery_fee_pesewas: deliveryFeePesewas,
          sort_order: sortOrder,
          is_active: zoneForm.isActive,
        });
        setFeedback(`Updated delivery zone "${zoneForm.name.trim()}".`);
      } else {
        await createDeliveryZone(client, {
          code: zoneForm.code.trim(),
          name: zoneForm.name.trim(),
          delivery_fee_pesewas: deliveryFeePesewas,
          sort_order: sortOrder,
          is_active: zoneForm.isActive,
        });
        setFeedback(`Created delivery zone "${zoneForm.name.trim()}".`);
      }

      setZoneModalOpen(false);
      setEditingZone(null);
      await loadData(true);
    } catch (err) {
      const code = getSqlStateCode(err);
      if (code === "23505") {
        setZoneModalError(
          "A delivery zone with this code already exists. Please use a unique zone code.",
        );
      } else {
        setZoneModalError(mapSupabaseError(err));
      }
    } finally {
      setSavingZone(false);
    }
  }

  async function handleToggleZoneActive(zone: DeliveryZoneRow) {
    setBusyZoneId(zone.id);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      const nextActive = !zone.is_active;
      await updateDeliveryZone(client, zone.id, { is_active: nextActive });
      setFeedback(
        `Zone "${zone.name}" has been ${nextActive ? "activated" : "deactivated"}.`,
      );
      await loadData(true);
    } catch (err) {
      setError(mapSupabaseError(err));
    } finally {
      setBusyZoneId(null);
    }
  }

  function openDeleteZoneModal(zone: DeliveryZoneRow) {
    setDeletingZone(zone);
    setDeleteZoneError(null);
  }

  function closeDeleteZoneModal() {
    if (isDeletingZone) return;
    setDeletingZone(null);
    setDeleteZoneError(null);
  }

  async function handleConfirmDeleteZone() {
    if (!deletingZone) return;

    setIsDeletingZone(true);
    setDeleteZoneError(null);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      await deleteDeliveryZone(client, deletingZone.id);
      setFeedback(`Deleted delivery zone "${deletingZone.name}".`);
      setDeletingZone(null);
      await loadData(true);
    } catch (err) {
      const code = getSqlStateCode(err);
      if (code === "23503") {
        setDeleteZoneError(
          "Reassign or remove campus locations in this zone before deleting it.",
        );
      } else {
        setDeleteZoneError(mapSupabaseError(err));
      }
    } finally {
      setIsDeletingZone(false);
    }
  }

  // -------------------------------------------------------------------------
  // Tab 3: Campus Locations handlers
  // -------------------------------------------------------------------------

  function openAddLocationModal() {
    const defaultZoneId =
      locationZoneFilter !== "all"
        ? locationZoneFilter
        : data?.zones[0]
          ? String(data.zones[0].id)
          : "";
    setEditingLocation(null);
    setLocationForm({
      zoneId: defaultZoneId,
      name: "",
      locationType: "hostel",
      landmarkNotes: "",
      lat: "",
      lng: "",
      sortOrder: String((data?.locations.length ?? 0) * 10),
      isActive: true,
    });
    setLocationModalError(null);
    setLocationModalOpen(true);
  }

  function openEditLocationModal(loc: CampusLocationRow) {
    setEditingLocation(loc);
    setLocationForm({
      zoneId: String(loc.zone_id),
      name: loc.name,
      locationType: loc.location_type,
      landmarkNotes: loc.landmark_notes ?? "",
      lat: loc.lat !== null ? String(loc.lat) : "",
      lng: loc.lng !== null ? String(loc.lng) : "",
      sortOrder: String(loc.sort_order),
      isActive: loc.is_active,
    });
    setLocationModalError(null);
    setLocationModalOpen(true);
  }

  function closeLocationModal() {
    if (savingLocation) return;
    setLocationModalOpen(false);
    setEditingLocation(null);
    setLocationModalError(null);
  }

  async function handleSaveLocation(event: React.FormEvent) {
    event.preventDefault();

    const zoneId = parseStrictInt(locationForm.zoneId);
    if (zoneId === null || zoneId <= 0) {
      setLocationModalError("Please select a delivery zone.");
      return;
    }

    const nameError = validateRequiredText(locationForm.name, "Location name");
    if (nameError) {
      setLocationModalError(nameError);
      return;
    }

    const sortOrder = parseStrictInt(locationForm.sortOrder);
    if (sortOrder === null) {
      setLocationModalError("Sort order must be a whole integer.");
      return;
    }

    const hasLat = locationForm.lat.trim().length > 0;
    const hasLng = locationForm.lng.trim().length > 0;
    if (hasLat !== hasLng) {
      setLocationModalError(
        "Provide both latitude and longitude, or leave both blank.",
      );
      return;
    }

    let parsedLat: number | null = null;
    let parsedLng: number | null = null;
    if (hasLat && hasLng) {
      parsedLat = parseCoordinate(locationForm.lat, -90, 90);
      if (parsedLat === null) {
        setLocationModalError(
          "Latitude must be a finite number between -90 and 90.",
        );
        return;
      }
      parsedLng = parseCoordinate(locationForm.lng, -180, 180);
      if (parsedLng === null) {
        setLocationModalError(
          "Longitude must be a finite number between -180 and 180.",
        );
        return;
      }
    }

    setSavingLocation(true);
    setLocationModalError(null);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      if (editingLocation) {
        await updateCampusLocation(client, editingLocation.id, {
          zone_id: zoneId,
          name: locationForm.name.trim(),
          location_type: locationForm.locationType,
          landmark_notes: locationForm.landmarkNotes,
          lat: parsedLat,
          lng: parsedLng,
          sort_order: sortOrder,
          is_active: locationForm.isActive,
        });
        setFeedback(`Updated campus location "${locationForm.name.trim()}".`);
      } else {
        await createCampusLocation(client, {
          zone_id: zoneId,
          name: locationForm.name.trim(),
          location_type: locationForm.locationType,
          landmark_notes: locationForm.landmarkNotes,
          lat: parsedLat,
          lng: parsedLng,
          sort_order: sortOrder,
          is_active: locationForm.isActive,
        });
        setFeedback(`Created campus location "${locationForm.name.trim()}".`);
      }

      setLocationModalOpen(false);
      setEditingLocation(null);
      await loadData(true);
    } catch (err) {
      const code = getSqlStateCode(err);
      if (code === "23505") {
        setLocationModalError(
          "A campus location with this name already exists. Please use a unique name.",
        );
      } else {
        setLocationModalError(mapSupabaseError(err));
      }
    } finally {
      setSavingLocation(false);
    }
  }

  async function handleToggleLocationActive(loc: CampusLocationRow) {
    setBusyLocationId(loc.id);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      const nextActive = !loc.is_active;
      await updateCampusLocation(client, loc.id, { is_active: nextActive });
      setFeedback(
        `Location "${loc.name}" has been ${nextActive ? "activated" : "deactivated"}.`,
      );
      await loadData(true);
    } catch (err) {
      setError(mapSupabaseError(err));
    } finally {
      setBusyLocationId(null);
    }
  }

  function openDeleteLocationModal(loc: CampusLocationRow) {
    setDeletingLocation(loc);
    setDeleteLocationError(null);
  }

  function closeDeleteLocationModal() {
    if (isDeletingLocation) return;
    setDeletingLocation(null);
    setDeleteLocationError(null);
  }

  async function handleDeactivateInsteadOfDelete() {
    if (!deletingLocation) return;

    setIsDeletingLocation(true);
    setDeleteLocationError(null);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      await updateCampusLocation(client, deletingLocation.id, {
        is_active: false,
      });
      setFeedback(
        `Deactivated campus location "${deletingLocation.name}" while preserving historical references.`,
      );
      setDeletingLocation(null);
      await loadData(true);
    } catch (err) {
      setDeleteLocationError(mapSupabaseError(err));
    } finally {
      setIsDeletingLocation(false);
    }
  }

  async function handleConfirmDeleteLocation() {
    if (!deletingLocation) return;

    setIsDeletingLocation(true);
    setDeleteLocationError(null);
    setError(null);
    setFeedback(null);

    try {
      const client = createBrowserSupabaseClient();
      await deleteCampusLocation(client, deletingLocation.id);
      setFeedback(`Permanently deleted campus location "${deletingLocation.name}".`);
      setDeletingLocation(null);
      await loadData(true);
    } catch (err) {
      setDeleteLocationError(mapSupabaseError(err));
    } finally {
      setIsDeletingLocation(false);
    }
  }

  const tabs: {
    id: CampusTab;
    label: string;
    icon: typeof Settings2;
    count?: number;
  }[] = [
    {
      id: "settings",
      label: "Platform Settings",
      icon: Settings2,
    },
    {
      id: "zones",
      label: "Delivery Zones",
      icon: MapIcon,
      count: data?.zones.length,
    },
    {
      id: "locations",
      label: "Campus Locations",
      icon: MapPin,
      count: data?.locations.length,
    },
  ];

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-ink">
            Campus &amp; Platform Settings
          </h1>
          <p className="mt-1 text-sm text-muted-ink">
            Configure platform fees, commissions, COD limits, delivery zones,
            and Academic City campus drop-off locations.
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
              className={`flex flex-1 min-w-[160px] items-center justify-center gap-2 rounded-xl px-4 py-2.5 text-sm font-semibold transition-colors ${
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

      {/* TAB 1: PLATFORM SETTINGS */}
      {data && activeTab === "settings" ? (
        <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-cream-variant px-6 py-4">
            <div>
              <h2 className="text-base font-bold text-ink">
                Platform Settings
              </h2>
              <p className="text-xs text-muted-ink">
                Global singleton configuration applied to newly placed orders.
                Last saved {formatTimestamp(data.settings.updated_at)}.
              </p>
            </div>
            <div className="flex items-center gap-2">
              <span className="text-xs font-medium text-muted-ink">
                Currency
              </span>
              <StatusBadge
                value={data.settings.currency}
                label={`${data.settings.currency} (GH₵)`}
                tone="ember"
              />
            </div>
          </div>

          <form onSubmit={handleSaveSettings} className="p-6 space-y-6">
            <div className="grid grid-cols-1 gap-5 md:grid-cols-2">
              {/* Default Commission */}
              <div>
                <label
                  htmlFor="default-commission-bps"
                  className="block text-xs font-semibold text-ink"
                >
                  Default Vendor Commission (%)
                </label>
                <p className="mt-0.5 text-[11px] text-muted-ink">
                  Applied to vendors without a custom commission override.
                  Current:{" "}
                  <span className="font-mono font-semibold text-ink">
                    {formatBpsAsPercent(data.settings.default_commission_bps)}
                  </span>
                </p>
                <div className="relative mt-2">
                  <input
                    id="default-commission-bps"
                    type="text"
                    inputMode="decimal"
                    value={settingsForm.defaultCommissionPercent}
                    onChange={(e) => {
                      setSettingsForm((prev) => ({
                        ...prev,
                        defaultCommissionPercent: e.target.value,
                      }));
                      setSettingsErrors((prev) => ({
                        ...prev,
                        defaultCommissionPercent: undefined,
                      }));
                    }}
                    placeholder="15.00"
                    className={`w-full rounded-xl border bg-cream/30 px-3.5 py-2.5 pr-10 font-mono text-sm text-ink focus:bg-surface focus:outline-none ${
                      settingsErrors.defaultCommissionPercent
                        ? "border-danger focus:border-danger"
                        : "border-cream-variant focus:border-ember"
                    }`}
                  />
                  <span className="pointer-events-none absolute right-3.5 top-1/2 -translate-y-1/2 text-xs font-semibold text-muted-ink">
                    %
                  </span>
                </div>
                {settingsErrors.defaultCommissionPercent ? (
                  <p className="mt-1 text-xs font-medium text-danger">
                    {settingsErrors.defaultCommissionPercent}
                  </p>
                ) : null}
              </div>

              {/* Rider Pay Share */}
              <div>
                <label
                  htmlFor="rider-pay-share-bps"
                  className="block text-xs font-semibold text-ink"
                >
                  Rider Delivery Fee Share (%)
                </label>
                <p className="mt-0.5 text-[11px] text-muted-ink">
                  Percentage of the zone delivery fee paid to the rider.
                  Current:{" "}
                  <span className="font-mono font-semibold text-ink">
                    {formatBpsAsPercent(data.settings.rider_pay_share_bps)}
                  </span>
                </p>
                <div className="relative mt-2">
                  <input
                    id="rider-pay-share-bps"
                    type="text"
                    inputMode="decimal"
                    value={settingsForm.riderPaySharePercent}
                    onChange={(e) => {
                      setSettingsForm((prev) => ({
                        ...prev,
                        riderPaySharePercent: e.target.value,
                      }));
                      setSettingsErrors((prev) => ({
                        ...prev,
                        riderPaySharePercent: undefined,
                      }));
                    }}
                    placeholder="80.00"
                    className={`w-full rounded-xl border bg-cream/30 px-3.5 py-2.5 pr-10 font-mono text-sm text-ink focus:bg-surface focus:outline-none ${
                      settingsErrors.riderPaySharePercent
                        ? "border-danger focus:border-danger"
                        : "border-cream-variant focus:border-ember"
                    }`}
                  />
                  <span className="pointer-events-none absolute right-3.5 top-1/2 -translate-y-1/2 text-xs font-semibold text-muted-ink">
                    %
                  </span>
                </div>
                {settingsErrors.riderPaySharePercent ? (
                  <p className="mt-1 text-xs font-medium text-danger">
                    {settingsErrors.riderPaySharePercent}
                  </p>
                ) : null}
              </div>

              {/* Service Fee */}
              <div>
                <label
                  htmlFor="service-fee-pesewas"
                  className="block text-xs font-semibold text-ink"
                >
                  Platform Service Fee (GH₵)
                </label>
                <p className="mt-0.5 text-[11px] text-muted-ink">
                  Flat customer service fee added per order. Current:{" "}
                  <span className="font-mono font-semibold text-ink">
                    {formatPesewas(data.settings.service_fee_pesewas)}
                  </span>
                </p>
                <div className="relative mt-2">
                  <span className="pointer-events-none absolute left-3.5 top-1/2 -translate-y-1/2 text-xs font-semibold text-muted-ink">
                    GH₵
                  </span>
                  <input
                    id="service-fee-pesewas"
                    type="text"
                    inputMode="decimal"
                    value={settingsForm.serviceFeeCedi}
                    onChange={(e) => {
                      setSettingsForm((prev) => ({
                        ...prev,
                        serviceFeeCedi: e.target.value,
                      }));
                      setSettingsErrors((prev) => ({
                        ...prev,
                        serviceFeeCedi: undefined,
                      }));
                    }}
                    placeholder="2.00"
                    className={`w-full rounded-xl border bg-cream/30 py-2.5 pl-12 pr-3.5 font-mono text-sm text-ink focus:bg-surface focus:outline-none ${
                      settingsErrors.serviceFeeCedi
                        ? "border-danger focus:border-danger"
                        : "border-cream-variant focus:border-ember"
                    }`}
                  />
                </div>
                {settingsErrors.serviceFeeCedi ? (
                  <p className="mt-1 text-xs font-medium text-danger">
                    {settingsErrors.serviceFeeCedi}
                  </p>
                ) : null}
              </div>

              {/* Max COD Order */}
              <div>
                <label
                  htmlFor="max-cod-order-pesewas"
                  className="block text-xs font-semibold text-ink"
                >
                  Max Cash-on-Delivery Order Total (GH₵)
                </label>
                <p className="mt-0.5 text-[11px] text-muted-ink">
                  Maximum order amount eligible for COD checkout. Current:{" "}
                  <span className="font-mono font-semibold text-ink">
                    {formatPesewas(data.settings.max_cod_order_pesewas)}
                  </span>
                </p>
                <div className="relative mt-2">
                  <span className="pointer-events-none absolute left-3.5 top-1/2 -translate-y-1/2 text-xs font-semibold text-muted-ink">
                    GH₵
                  </span>
                  <input
                    id="max-cod-order-pesewas"
                    type="text"
                    inputMode="decimal"
                    value={settingsForm.maxCodOrderCedi}
                    onChange={(e) => {
                      setSettingsForm((prev) => ({
                        ...prev,
                        maxCodOrderCedi: e.target.value,
                      }));
                      setSettingsErrors((prev) => ({
                        ...prev,
                        maxCodOrderCedi: undefined,
                      }));
                    }}
                    placeholder="150.00"
                    className={`w-full rounded-xl border bg-cream/30 py-2.5 pl-12 pr-3.5 font-mono text-sm text-ink focus:bg-surface focus:outline-none ${
                      settingsErrors.maxCodOrderCedi
                        ? "border-danger focus:border-danger"
                        : "border-cream-variant focus:border-ember"
                    }`}
                  />
                </div>
                {settingsErrors.maxCodOrderCedi ? (
                  <p className="mt-1 text-xs font-medium text-danger">
                    {settingsErrors.maxCodOrderCedi}
                  </p>
                ) : null}
              </div>

              {/* Rider Cash Limit */}
              <div className="md:col-span-2">
                <label
                  htmlFor="rider-cash-limit-pesewas"
                  className="block text-xs font-semibold text-ink"
                >
                  Rider COD Cash-on-Hand Limit (GH₵)
                </label>
                <p className="mt-0.5 text-[11px] text-muted-ink">
                  Riders holding cash at or above this threshold cannot accept
                  new COD jobs until they remit cash. Current:{" "}
                  <span className="font-mono font-semibold text-ink">
                    {formatPesewas(data.settings.rider_cash_limit_pesewas)}
                  </span>
                </p>
                <div className="relative mt-2 max-w-md">
                  <span className="pointer-events-none absolute left-3.5 top-1/2 -translate-y-1/2 text-xs font-semibold text-muted-ink">
                    GH₵
                  </span>
                  <input
                    id="rider-cash-limit-pesewas"
                    type="text"
                    inputMode="decimal"
                    value={settingsForm.riderCashLimitCedi}
                    onChange={(e) => {
                      setSettingsForm((prev) => ({
                        ...prev,
                        riderCashLimitCedi: e.target.value,
                      }));
                      setSettingsErrors((prev) => ({
                        ...prev,
                        riderCashLimitCedi: undefined,
                      }));
                    }}
                    placeholder="500.00"
                    className={`w-full rounded-xl border bg-cream/30 py-2.5 pl-12 pr-3.5 font-mono text-sm text-ink focus:bg-surface focus:outline-none ${
                      settingsErrors.riderCashLimitCedi
                        ? "border-danger focus:border-danger"
                        : "border-cream-variant focus:border-ember"
                    }`}
                  />
                </div>
                {settingsErrors.riderCashLimitCedi ? (
                  <p className="mt-1 text-xs font-medium text-danger">
                    {settingsErrors.riderCashLimitCedi}
                  </p>
                ) : null}
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-end gap-2.5 border-t border-cream-variant pt-5">
              <button
                type="button"
                onClick={handleResetSettingsForm}
                disabled={savingSettings}
                className="inline-flex items-center gap-1.5 rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink transition-colors hover:bg-cream disabled:opacity-50"
              >
                <RotateCcw className="h-3.5 w-3.5" />
                Reset
              </button>
              <button
                type="submit"
                disabled={savingSettings}
                className="inline-flex items-center gap-2 rounded-xl bg-ember px-5 py-2 text-xs font-semibold text-white shadow-xs transition-colors hover:bg-ember-dark disabled:opacity-50"
              >
                <Save className="h-3.5 w-3.5" />
                {savingSettings ? "Saving Settings..." : "Save Settings"}
              </button>
            </div>
          </form>
        </section>
      ) : null}

      {/* TAB 2: DELIVERY ZONES */}
      {data && activeTab === "zones" ? (
        <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-cream-variant px-5 py-4">
            <div>
              <h2 className="text-base font-bold text-ink">Delivery Zones</h2>
              <p className="text-xs text-muted-ink">
                Define campus and nearby Haatso delivery pricing tiers.
              </p>
            </div>

            <button
              type="button"
              onClick={openAddZoneModal}
              className="inline-flex items-center gap-1.5 rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white shadow-xs transition-colors hover:bg-ember-dark"
            >
              <Plus className="h-3.5 w-3.5" />
              Add Zone
            </button>
          </div>

          {data.zones.length === 0 ? (
            <div className="p-5">
              <EmptyState
                title="No delivery zones yet"
                description="Create your first delivery zone to organize campus drop-off locations and fees."
                icon={<MapIcon className="h-5 w-5" />}
                action={
                  <button
                    type="button"
                    onClick={openAddZoneModal}
                    className="inline-flex items-center gap-1.5 rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-ember-dark"
                  >
                    <Plus className="h-3.5 w-3.5" />
                    Add Zone
                  </button>
                }
              />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-cream-variant bg-cream/60 text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  <tr>
                    <th className="px-5 py-3">Code</th>
                    <th className="px-5 py-3">Zone Name</th>
                    <th className="px-5 py-3 text-right">Delivery Fee</th>
                    <th className="px-5 py-3 text-center">Sort Order</th>
                    <th className="px-5 py-3 text-center">Locations</th>
                    <th className="px-5 py-3 text-center">Active</th>
                    <th className="px-5 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-cream-variant">
                  {data.zones.map((zone) => {
                    const locationCount =
                      locationCountByZoneId.get(zone.id) ?? 0;
                    const isBusy = busyZoneId === zone.id;

                    return (
                      <tr
                        key={zone.id}
                        className="transition-colors hover:bg-cream/40"
                      >
                        <td className="px-5 py-3.5">
                          <span className="inline-flex rounded-lg bg-cream px-2.5 py-1 font-mono text-xs font-bold text-ink">
                            {zone.code}
                          </span>
                        </td>
                        <td className="px-5 py-3.5 font-semibold text-ink">
                          {zone.name}
                        </td>
                        <td className="px-5 py-3.5 text-right font-mono text-xs font-semibold text-ink">
                          {formatPesewas(zone.delivery_fee_pesewas)}
                        </td>
                        <td className="px-5 py-3.5 text-center font-mono text-xs text-muted-ink">
                          {zone.sort_order}
                        </td>
                        <td className="px-5 py-3.5 text-center">
                          <StatusBadge
                            value={String(locationCount)}
                            label={`${locationCount} ${locationCount === 1 ? "location" : "locations"}`}
                            tone={locationCount > 0 ? "info" : "neutral"}
                          />
                        </td>
                        <td className="px-5 py-3.5 text-center">
                          <button
                            type="button"
                            role="switch"
                            aria-checked={zone.is_active}
                            aria-label={`Toggle active status for ${zone.name}`}
                            disabled={isBusy}
                            onClick={() => void handleToggleZoneActive(zone)}
                            className={`relative inline-flex h-6 w-11 items-center rounded-full transition-colors disabled:opacity-50 ${
                              zone.is_active
                                ? "bg-success"
                                : "bg-cream-variant"
                            }`}
                          >
                            <span
                              className={`inline-block h-4 w-4 transform rounded-full bg-white shadow-xs transition-transform ${
                                zone.is_active
                                  ? "translate-x-6"
                                  : "translate-x-1"
                              }`}
                            />
                          </button>
                          <p className="mt-1 text-[10px] font-medium text-muted-ink">
                            {zone.is_active ? "Active" : "Inactive"}
                          </p>
                        </td>
                        <td className="px-5 py-3.5 text-right">
                          <div className="inline-flex items-center gap-2">
                            <button
                              type="button"
                              onClick={() => openEditZoneModal(zone)}
                              className="inline-flex items-center gap-1 rounded-xl border border-cream-variant bg-surface px-3 py-1.5 text-xs font-semibold text-ink transition-colors hover:border-ember hover:text-ember-dark"
                            >
                              <Pencil className="h-3.5 w-3.5" />
                              Edit
                            </button>
                            <button
                              type="button"
                              onClick={() => openDeleteZoneModal(zone)}
                              className="inline-flex items-center gap-1 rounded-xl border border-danger/30 bg-danger/5 px-3 py-1.5 text-xs font-semibold text-danger transition-colors hover:bg-danger/15"
                            >
                              <Trash2 className="h-3.5 w-3.5" />
                              Delete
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

      {/* TAB 3: CAMPUS LOCATIONS */}
      {data && activeTab === "locations" ? (
        <section className="rounded-2xl border border-cream-variant bg-surface shadow-xs overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-cream-variant px-5 py-4">
            <div>
              <h2 className="text-base font-bold text-ink">Campus Locations</h2>
              <p className="text-xs text-muted-ink">
                Manage hostels, halls, gates, academic blocks, and landmarks for
                customer delivery selection.
              </p>
            </div>

            <div className="flex flex-wrap items-center gap-2.5">
              <select
                aria-label="Filter locations by delivery zone"
                value={locationZoneFilter}
                onChange={(e) => setLocationZoneFilter(e.target.value)}
                className="rounded-xl border border-cream-variant bg-cream/40 px-3 py-2 text-xs font-medium text-ink focus:border-ember focus:bg-surface focus:outline-none"
              >
                <option value="all">All Zones ({data.zones.length})</option>
                {data.zones.map((zone) => (
                  <option key={zone.id} value={String(zone.id)}>
                    {zone.name} ({zone.code})
                  </option>
                ))}
              </select>

              <div className="relative w-full sm:w-64">
                <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-ink" />
                <input
                  type="search"
                  value={locationQuery}
                  onChange={(e) => setLocationQuery(e.target.value)}
                  placeholder="Search name, landmark, type..."
                  className="w-full rounded-xl border border-cream-variant bg-cream/40 py-2 pl-9 pr-3 text-xs text-ink placeholder:text-muted-ink focus:border-ember focus:bg-surface focus:outline-none"
                />
              </div>

              <button
                type="button"
                onClick={openAddLocationModal}
                disabled={data.zones.length === 0}
                title={
                  data.zones.length === 0
                    ? "Create a delivery zone first"
                    : "Add a new campus location"
                }
                className="inline-flex items-center gap-1.5 rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white shadow-xs transition-colors hover:bg-ember-dark disabled:opacity-50"
              >
                <Plus className="h-3.5 w-3.5" />
                Add Location
              </button>
            </div>
          </div>

          {filteredLocations.length === 0 ? (
            <div className="p-5">
              <EmptyState
                title="No matching campus locations"
                description={
                  data.locations.length === 0
                    ? "Add campus drop-off points so customers can select where riders should deliver."
                    : "Try clearing your zone filter or search query."
                }
                icon={<Building2 className="h-5 w-5" />}
              />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead className="border-b border-cream-variant bg-cream/60 text-xs font-semibold uppercase tracking-wide text-muted-ink">
                  <tr>
                    <th className="px-5 py-3">Location</th>
                    <th className="px-5 py-3">Zone</th>
                    <th className="px-5 py-3">Type</th>
                    <th className="px-5 py-3">Landmark Notes</th>
                    <th className="px-5 py-3">Coordinates</th>
                    <th className="px-5 py-3 text-center">Sort</th>
                    <th className="px-5 py-3 text-center">Active</th>
                    <th className="px-5 py-3 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-cream-variant">
                  {filteredLocations.map((loc) => {
                    const zone = zoneById.get(loc.zone_id);
                    const isBusy = busyLocationId === loc.id;
                    const coordsDisplay =
                      loc.lat !== null && loc.lng !== null
                        ? `${loc.lat.toFixed(5)}, ${loc.lng.toFixed(5)}`
                        : "—";

                    return (
                      <tr
                        key={loc.id}
                        className="transition-colors hover:bg-cream/40"
                      >
                        <td className="px-5 py-3.5 font-semibold text-ink">
                          {loc.name}
                        </td>
                        <td className="px-5 py-3.5">
                          <p className="text-xs font-semibold text-ink">
                            {zone?.name ?? `Zone #${loc.zone_id}`}
                          </p>
                          {zone ? (
                            <p className="font-mono text-[11px] text-muted-ink">
                              {zone.code} •{" "}
                              {formatPesewas(zone.delivery_fee_pesewas)}
                            </p>
                          ) : null}
                        </td>
                        <td className="px-5 py-3.5">
                          <StatusBadge
                            value={loc.location_type}
                            label={formatLocationTypeLabel(loc.location_type)}
                            tone="ember"
                          />
                        </td>
                        <td className="max-w-xs px-5 py-3.5 text-xs text-muted-ink">
                          <p className="line-clamp-2">
                            {loc.landmark_notes ?? "—"}
                          </p>
                        </td>
                        <td className="px-5 py-3.5 font-mono text-xs text-muted-ink whitespace-nowrap">
                          {coordsDisplay}
                        </td>
                        <td className="px-5 py-3.5 text-center font-mono text-xs text-muted-ink">
                          {loc.sort_order}
                        </td>
                        <td className="px-5 py-3.5 text-center">
                          <button
                            type="button"
                            role="switch"
                            aria-checked={loc.is_active}
                            aria-label={`Toggle active status for ${loc.name}`}
                            disabled={isBusy}
                            onClick={() => void handleToggleLocationActive(loc)}
                            className={`relative inline-flex h-6 w-11 items-center rounded-full transition-colors disabled:opacity-50 ${
                              loc.is_active
                                ? "bg-success"
                                : "bg-cream-variant"
                            }`}
                          >
                            <span
                              className={`inline-block h-4 w-4 transform rounded-full bg-white shadow-xs transition-transform ${
                                loc.is_active
                                  ? "translate-x-6"
                                  : "translate-x-1"
                              }`}
                            />
                          </button>
                          <p className="mt-1 text-[10px] font-medium text-muted-ink">
                            {loc.is_active ? "Active" : "Inactive"}
                          </p>
                        </td>
                        <td className="px-5 py-3.5 text-right">
                          <div className="inline-flex items-center gap-2">
                            <button
                              type="button"
                              onClick={() => openEditLocationModal(loc)}
                              className="inline-flex items-center gap-1 rounded-xl border border-cream-variant bg-surface px-3 py-1.5 text-xs font-semibold text-ink transition-colors hover:border-ember hover:text-ember-dark"
                            >
                              <Pencil className="h-3.5 w-3.5" />
                              Edit
                            </button>
                            <button
                              type="button"
                              onClick={() => openDeleteLocationModal(loc)}
                              className="inline-flex items-center gap-1 rounded-xl border border-danger/30 bg-danger/5 px-3 py-1.5 text-xs font-semibold text-danger transition-colors hover:bg-danger/15"
                            >
                              <Trash2 className="h-3.5 w-3.5" />
                              Delete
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

      {/* MODAL: ADD / EDIT DELIVERY ZONE */}
      <Modal
        open={zoneModalOpen}
        title={editingZone ? `Edit Zone — ${editingZone.name}` : "Add Delivery Zone"}
        description="Zone codes must be unique. Delivery fees are stored in exact integer pesewas."
        onClose={closeZoneModal}
        footer={
          <>
            <button
              type="button"
              onClick={closeZoneModal}
              disabled={savingZone}
              className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink transition-colors hover:bg-cream disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="submit"
              form="zone-form"
              disabled={savingZone}
              className="rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-ember-dark disabled:opacity-50"
            >
              {savingZone
                ? "Saving..."
                : editingZone
                  ? "Save Changes"
                  : "Create Zone"}
            </button>
          </>
        }
      >
        <form id="zone-form" onSubmit={handleSaveZone} className="space-y-4">
          <ErrorBanner
            message={zoneModalError}
            onDismiss={() => setZoneModalError(null)}
          />

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label
                htmlFor="zone-code"
                className="block text-xs font-semibold text-ink"
              >
                Zone Code
              </label>
              <input
                id="zone-code"
                type="text"
                value={zoneForm.code}
                onChange={(e) =>
                  setZoneForm((prev) => ({ ...prev, code: e.target.value }))
                }
                placeholder="e.g. CAMPUS_CORE"
                className="mt-1.5 w-full rounded-xl border border-cream-variant bg-cream/30 px-3 py-2 font-mono text-xs text-ink focus:border-ember focus:bg-surface focus:outline-none"
              />
            </div>

            <div>
              <label
                htmlFor="zone-sort-order"
                className="block text-xs font-semibold text-ink"
              >
                Sort Order
              </label>
              <input
                id="zone-sort-order"
                type="text"
                inputMode="numeric"
                value={zoneForm.sortOrder}
                onChange={(e) =>
                  setZoneForm((prev) => ({
                    ...prev,
                    sortOrder: e.target.value,
                  }))
                }
                placeholder="0"
                className="mt-1.5 w-full rounded-xl border border-cream-variant bg-cream/30 px-3 py-2 font-mono text-xs text-ink focus:border-ember focus:bg-surface focus:outline-none"
              />
            </div>
          </div>

          <div>
            <label
              htmlFor="zone-name"
              className="block text-xs font-semibold text-ink"
            >
              Zone Name
            </label>
            <input
              id="zone-name"
              type="text"
              value={zoneForm.name}
              onChange={(e) =>
                setZoneForm((prev) => ({ ...prev, name: e.target.value }))
              }
              placeholder="e.g. Academic City Core Campus"
              className="mt-1.5 w-full rounded-xl border border-cream-variant bg-cream/30 px-3 py-2 text-sm text-ink focus:border-ember focus:bg-surface focus:outline-none"
            />
          </div>

          <div>
            <label
              htmlFor="zone-fee"
              className="block text-xs font-semibold text-ink"
            >
              Delivery Fee (GH₵)
            </label>
            <div className="relative mt-1.5">
              <span className="pointer-events-none absolute left-3 top-1/2 -translate-y-1/2 text-xs font-semibold text-muted-ink">
                GH₵
              </span>
              <input
                id="zone-fee"
                type="text"
                inputMode="decimal"
                value={zoneForm.deliveryFeeCedi}
                onChange={(e) =>
                  setZoneForm((prev) => ({
                    ...prev,
                    deliveryFeeCedi: e.target.value,
                  }))
                }
                placeholder="5.00"
                className="w-full rounded-xl border border-cream-variant bg-cream/30 py-2 pl-11 pr-3 font-mono text-sm text-ink focus:border-ember focus:bg-surface focus:outline-none"
              />
            </div>
          </div>

          <label className="flex items-center gap-2.5 pt-1 text-xs font-semibold text-ink">
            <input
              type="checkbox"
              checked={zoneForm.isActive}
              onChange={(e) =>
                setZoneForm((prev) => ({
                  ...prev,
                  isActive: e.target.checked,
                }))
              }
              className="h-4 w-4 rounded border-cream-variant accent-ember"
            />
            Zone is active and available for deliveries
          </label>
        </form>
      </Modal>

      {/* MODAL: DELETE DELIVERY ZONE */}
      <Modal
        open={deletingZone !== null}
        title="Delete Delivery Zone"
        description={
          deletingZone
            ? `Permanently delete "${deletingZone.name}" (${deletingZone.code})?`
            : undefined
        }
        onClose={closeDeleteZoneModal}
        footer={
          <>
            <button
              type="button"
              onClick={closeDeleteZoneModal}
              disabled={isDeletingZone}
              className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink transition-colors hover:bg-cream disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={() => void handleConfirmDeleteZone()}
              disabled={isDeletingZone}
              className="rounded-xl bg-danger px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-danger/90 disabled:opacity-50"
            >
              {isDeletingZone ? "Deleting..." : "Delete Zone"}
            </button>
          </>
        }
      >
        <div className="space-y-4">
          <ErrorBanner
            message={deleteZoneError}
            onDismiss={() => setDeleteZoneError(null)}
          />

          {deletingZone ? (
            <div className="rounded-xl border border-cream-variant bg-cream/50 p-4 text-xs text-ink space-y-2">
              <p>
                Zones that still contain campus locations cannot be deleted due
                to foreign-key constraints.
              </p>
              {(locationCountByZoneId.get(deletingZone.id) ?? 0) > 0 ? (
                <div className="flex items-start gap-2 rounded-lg border border-amber-300 bg-amber-50 p-2.5 text-amber-900">
                  <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-600" />
                  <p className="font-medium">
                    This zone currently has{" "}
                    {locationCountByZoneId.get(deletingZone.id)}{" "}
                    {locationCountByZoneId.get(deletingZone.id) === 1
                      ? "campus location"
                      : "campus locations"}
                    . Reassign or remove them before deleting, or deactivate the
                    zone instead.
                  </p>
                </div>
              ) : null}
            </div>
          ) : null}
        </div>
      </Modal>

      {/* MODAL: ADD / EDIT CAMPUS LOCATION */}
      <Modal
        open={locationModalOpen}
        title={
          editingLocation
            ? `Edit Location — ${editingLocation.name}`
            : "Add Campus Location"
        }
        description="Assign this drop-off point to a delivery zone and add optional landmark guidance."
        onClose={closeLocationModal}
        footer={
          <>
            <button
              type="button"
              onClick={closeLocationModal}
              disabled={savingLocation}
              className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink transition-colors hover:bg-cream disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="submit"
              form="location-form"
              disabled={savingLocation}
              className="rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-ember-dark disabled:opacity-50"
            >
              {savingLocation
                ? "Saving..."
                : editingLocation
                  ? "Save Changes"
                  : "Create Location"}
            </button>
          </>
        }
      >
        <form
          id="location-form"
          onSubmit={handleSaveLocation}
          className="space-y-4"
        >
          <ErrorBanner
            message={locationModalError}
            onDismiss={() => setLocationModalError(null)}
          />

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label
                htmlFor="location-zone"
                className="block text-xs font-semibold text-ink"
              >
                Delivery Zone
              </label>
              <select
                id="location-zone"
                value={locationForm.zoneId}
                onChange={(e) =>
                  setLocationForm((prev) => ({
                    ...prev,
                    zoneId: e.target.value,
                  }))
                }
                className="mt-1.5 w-full rounded-xl border border-cream-variant bg-cream/30 px-3 py-2 text-xs font-medium text-ink focus:border-ember focus:bg-surface focus:outline-none"
              >
                <option value="" disabled>
                  Select a zone...
                </option>
                {(data?.zones ?? []).map((zone) => (
                  <option key={zone.id} value={String(zone.id)}>
                    {zone.name} ({zone.code})
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label
                htmlFor="location-type"
                className="block text-xs font-semibold text-ink"
              >
                Location Type
              </label>
              <select
                id="location-type"
                value={locationForm.locationType}
                onChange={(e) =>
                  setLocationForm((prev) => ({
                    ...prev,
                    locationType: e.target.value as LocationType,
                  }))
                }
                className="mt-1.5 w-full rounded-xl border border-cream-variant bg-cream/30 px-3 py-2 text-xs font-medium text-ink focus:border-ember focus:bg-surface focus:outline-none"
              >
                {LOCATION_TYPE_OPTIONS.map((opt) => (
                  <option key={opt.value} value={opt.value}>
                    {opt.label}
                  </option>
                ))}
              </select>
            </div>
          </div>

          <div>
            <label
              htmlFor="location-name"
              className="block text-xs font-semibold text-ink"
            >
              Location Name
            </label>
            <input
              id="location-name"
              type="text"
              value={locationForm.name}
              onChange={(e) =>
                setLocationForm((prev) => ({ ...prev, name: e.target.value }))
              }
              placeholder="e.g. ACity Hostel Block A"
              className="mt-1.5 w-full rounded-xl border border-cream-variant bg-cream/30 px-3 py-2 text-sm text-ink focus:border-ember focus:bg-surface focus:outline-none"
            />
          </div>

          <div>
            <label
              htmlFor="location-landmark"
              className="block text-xs font-semibold text-ink"
            >
              Landmark Notes{" "}
              <span className="font-normal text-muted-ink">(optional)</span>
            </label>
            <textarea
              id="location-landmark"
              rows={2}
              value={locationForm.landmarkNotes}
              onChange={(e) =>
                setLocationForm((prev) => ({
                  ...prev,
                  landmarkNotes: e.target.value,
                }))
              }
              placeholder="e.g. Beside main security post, ask for reception"
              className="mt-1.5 w-full rounded-xl border border-cream-variant bg-cream/30 px-3 py-2 text-xs text-ink focus:border-ember focus:bg-surface focus:outline-none"
            />
          </div>

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-3">
            <div>
              <label
                htmlFor="location-lat"
                className="block text-xs font-semibold text-ink"
              >
                Latitude{" "}
                <span className="font-normal text-muted-ink">(opt.)</span>
              </label>
              <input
                id="location-lat"
                type="text"
                inputMode="decimal"
                value={locationForm.lat}
                onChange={(e) =>
                  setLocationForm((prev) => ({ ...prev, lat: e.target.value }))
                }
                placeholder="5.68920"
                className="mt-1.5 w-full rounded-xl border border-cream-variant bg-cream/30 px-3 py-2 font-mono text-xs text-ink focus:border-ember focus:bg-surface focus:outline-none"
              />
            </div>

            <div>
              <label
                htmlFor="location-lng"
                className="block text-xs font-semibold text-ink"
              >
                Longitude{" "}
                <span className="font-normal text-muted-ink">(opt.)</span>
              </label>
              <input
                id="location-lng"
                type="text"
                inputMode="decimal"
                value={locationForm.lng}
                onChange={(e) =>
                  setLocationForm((prev) => ({ ...prev, lng: e.target.value }))
                }
                placeholder="-0.20740"
                className="mt-1.5 w-full rounded-xl border border-cream-variant bg-cream/30 px-3 py-2 font-mono text-xs text-ink focus:border-ember focus:bg-surface focus:outline-none"
              />
            </div>

            <div>
              <label
                htmlFor="location-sort-order"
                className="block text-xs font-semibold text-ink"
              >
                Sort Order
              </label>
              <input
                id="location-sort-order"
                type="text"
                inputMode="numeric"
                value={locationForm.sortOrder}
                onChange={(e) =>
                  setLocationForm((prev) => ({
                    ...prev,
                    sortOrder: e.target.value,
                  }))
                }
                placeholder="0"
                className="mt-1.5 w-full rounded-xl border border-cream-variant bg-cream/30 px-3 py-2 font-mono text-xs text-ink focus:border-ember focus:bg-surface focus:outline-none"
              />
            </div>
          </div>

          <label className="flex items-center gap-2.5 pt-1 text-xs font-semibold text-ink">
            <input
              type="checkbox"
              checked={locationForm.isActive}
              onChange={(e) =>
                setLocationForm((prev) => ({
                  ...prev,
                  isActive: e.target.checked,
                }))
              }
              className="h-4 w-4 rounded border-cream-variant accent-ember"
            />
            Location is active and selectable at checkout
          </label>
        </form>
      </Modal>

      {/* MODAL: DELETE CAMPUS LOCATION */}
      <Modal
        open={deletingLocation !== null}
        title="Delete Campus Location"
        description={
          deletingLocation
            ? `Are you sure you want to permanently delete "${deletingLocation.name}"?`
            : undefined
        }
        onClose={closeDeleteLocationModal}
        footer={
          <>
            <button
              type="button"
              onClick={closeDeleteLocationModal}
              disabled={isDeletingLocation}
              className="rounded-xl border border-cream-variant bg-surface px-4 py-2 text-xs font-semibold text-ink transition-colors hover:bg-cream disabled:opacity-50"
            >
              Cancel
            </button>
            {deletingLocation?.is_active ? (
              <button
                type="button"
                onClick={() => void handleDeactivateInsteadOfDelete()}
                disabled={isDeletingLocation}
                className="rounded-xl bg-ember px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-ember-dark disabled:opacity-50"
              >
                {isDeletingLocation ? "Updating..." : "Deactivate Instead"}
              </button>
            ) : null}
            <button
              type="button"
              onClick={() => void handleConfirmDeleteLocation()}
              disabled={isDeletingLocation}
              className="rounded-xl bg-danger px-4 py-2 text-xs font-semibold text-white transition-colors hover:bg-danger/90 disabled:opacity-50"
            >
              {isDeletingLocation ? "Deleting..." : "Delete Permanently"}
            </button>
          </>
        }
      >
        <div className="space-y-4">
          <ErrorBanner
            message={deleteLocationError}
            onDismiss={() => setDeleteLocationError(null)}
          />

          <div className="flex items-start gap-2.5 rounded-xl border border-amber-300 bg-amber-50 p-4 text-xs text-amber-950">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-600" />
            <div className="space-y-1.5">
              <p className="font-bold">
                Deactivating is strongly recommended over permanent deletion.
              </p>
              <p className="leading-relaxed">
                Deleting a campus location sets historical references on orders,
                user default locations, and vendor profiles to{" "}
                <code className="rounded bg-amber-100 px-1 py-0.5 font-mono text-[11px]">
                  NULL
                </code>{" "}
                (<code className="font-mono text-[11px]">ON DELETE SET NULL</code>
                ). Deactivating hides it from checkout while keeping all
                references intact.
              </p>
            </div>
          </div>
        </div>
      </Modal>
    </div>
  );
}
