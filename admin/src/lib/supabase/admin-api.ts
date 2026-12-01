import type { SupabaseClient } from "@supabase/supabase-js";
import { mapSupabaseError, validateChatBody, validateRequiredText } from "../errors";
import { validateSettlementAmount } from "../ledgers";
import type {
  CampusLocationRow,
  DeliveryZoneRow,
  LocationType,
  OrderEventRow,
  OrderItemOptionRow,
  OrderItemRow,
  OrderMessageRow,
  OrderRow,
  OrderSecretRow,
  PlatformSettingsRow,
  ProfileRow,
  RiderCashLedgerRow,
  RiderPayoutLedgerRow,
  RiderProfileRow,
  UserRole,
  VendorPayoutLedgerRow,
  VendorRow,
} from "../types";

export const DEFAULT_PAGE_SIZE = 1000;

export interface OrderDetailBundle {
  order: OrderRow;
  secret: OrderSecretRow | null;
  items: OrderItemRow[];
  itemOptions: OrderItemOptionRow[];
  events: OrderEventRow[];
  messages: OrderMessageRow[];
}

export interface PlatformSettingsPatch {
  default_commission_bps?: number;
  service_fee_pesewas?: number;
  rider_pay_share_bps?: number;
  max_cod_order_pesewas?: number;
  rider_cash_limit_pesewas?: number;
}

export interface DeliveryZoneInput {
  code: string;
  name: string;
  delivery_fee_pesewas: number;
  sort_order?: number;
  is_active?: boolean;
}

export interface DeliveryZonePatch {
  code?: string;
  name?: string;
  delivery_fee_pesewas?: number;
  sort_order?: number;
  is_active?: boolean;
}

export interface CampusLocationInput {
  zone_id: number;
  name: string;
  location_type: LocationType;
  landmark_notes?: string | null;
  lat?: number | null;
  lng?: number | null;
  sort_order?: number;
  is_active?: boolean;
}

export interface CampusLocationPatch {
  zone_id?: number;
  name?: string;
  location_type?: LocationType;
  landmark_notes?: string | null;
  lat?: number | null;
  lng?: number | null;
  sort_order?: number;
  is_active?: boolean;
}

export interface VendorAdminFieldsPatch {
  is_active?: boolean;
  is_featured?: boolean;
  commission_bps?: number | null;
}

export class AdminApiError extends Error {
  code?: string;

  constructor(message: string, code?: string) {
    super(message);
    this.name = "AdminApiError";
    this.code = code;
  }
}

function throwMappedError(error: unknown): never {
  const code =
    typeof error === "object" &&
    error !== null &&
    "code" in error &&
    typeof (error as { code?: unknown }).code === "string"
      ? (error as { code: string }).code
      : undefined;
  throw new AdminApiError(mapSupabaseError(error), code);
}

function normalizeOptionalText(raw?: string | null): string | null {
  if (raw == null) return null;
  const trimmed = raw.trim();
  return trimmed.length > 0 ? trimmed : null;
}

/**
 * Paginates a PostgREST `.range(from, to)` query until a page returns fewer
 * than `pageSize` rows, bypassing PostgREST's 1,000-row default response cap.
 */
export async function fetchAllPages<T>(
  fetchPage: (from: number, to: number) => Promise<T[]>,
  pageSize = DEFAULT_PAGE_SIZE,
): Promise<T[]> {
  if (!Number.isInteger(pageSize) || pageSize <= 0) {
    throw new Error("pageSize must be a positive integer.");
  }

  const all: T[] = [];
  let from = 0;

  while (true) {
    const to = from + pageSize - 1;
    const page = await fetchPage(from, to);
    all.push(...page);
    if (page.length < pageSize) {
      break;
    }
    from += pageSize;
  }

  return all;
}

// ---------------------------------------------------------------------------
// 11 Phase 1 Admin RPC Wrappers (exact SQL function & parameter names)
// ---------------------------------------------------------------------------

export async function reviewVendorApplication(
  client: SupabaseClient,
  vendorId: number,
  decision: "approved" | "rejected",
  reason?: string | null,
): Promise<VendorRow> {
  if (decision === "rejected") {
    const reasonError = validateRequiredText(reason ?? "", "Rejection reason");
    if (reasonError) {
      throw new Error(reasonError);
    }
  }

  const { data, error } = await client.rpc("admin_review_vendor_application", {
    p_vendor_id: vendorId,
    p_decision: decision,
    p_reason: normalizeOptionalText(reason),
  });

  if (error) throwMappedError(error);
  return data as VendorRow;
}

export async function reviewRiderApplication(
  client: SupabaseClient,
  riderId: string,
  decision: "approved" | "rejected",
  reason?: string | null,
): Promise<RiderProfileRow> {
  if (decision === "rejected") {
    const reasonError = validateRequiredText(reason ?? "", "Rejection reason");
    if (reasonError) {
      throw new Error(reasonError);
    }
  }

  const { data, error } = await client.rpc("admin_review_rider_application", {
    p_rider_id: riderId,
    p_decision: decision,
    p_reason: normalizeOptionalText(reason),
  });

  if (error) throwMappedError(error);
  return data as RiderProfileRow;
}

export async function setUserRole(
  client: SupabaseClient,
  userId: string,
  role: UserRole,
  vendorId?: number | null,
): Promise<ProfileRow> {
  const { data, error } = await client.rpc("admin_set_user_role", {
    p_user_id: userId,
    p_role: role,
    p_vendor_id: vendorId ?? null,
  });

  if (error) throwMappedError(error);
  return data as ProfileRow;
}

export async function assignRider(
  client: SupabaseClient,
  orderId: number,
  riderId: string | null,
  force = false,
): Promise<OrderRow> {
  const { data, error } = await client.rpc("admin_assign_rider", {
    p_order_id: orderId,
    p_rider_id: riderId,
    p_force: force,
  });

  if (error) throwMappedError(error);
  return data as OrderRow;
}

export async function cancelOrder(
  client: SupabaseClient,
  orderId: number,
  reason: string,
): Promise<OrderRow> {
  const reasonError = validateRequiredText(reason, "Cancellation reason");
  if (reasonError) {
    throw new Error(reasonError);
  }

  const { data, error } = await client.rpc("admin_cancel_order", {
    p_order_id: orderId,
    p_reason: reason.trim(),
  });

  if (error) throwMappedError(error);
  return data as OrderRow;
}

export async function confirmDelivery(
  client: SupabaseClient,
  orderId: number,
  reason: string,
): Promise<OrderRow> {
  const reasonError = validateRequiredText(reason, "Confirmation reason");
  if (reasonError) {
    throw new Error(reasonError);
  }

  const { data, error } = await client.rpc("admin_confirm_delivery", {
    p_order_id: orderId,
    p_reason: reason.trim(),
  });

  if (error) throwMappedError(error);
  return data as OrderRow;
}

export async function markOrderRefunded(
  client: SupabaseClient,
  orderId: number,
  refundReference: string,
): Promise<OrderRow> {
  const refError = validateRequiredText(refundReference, "Refund reference");
  if (refError) {
    throw new Error(refError);
  }

  const { data, error } = await client.rpc("admin_mark_order_refunded", {
    p_order_id: orderId,
    p_refund_reference: refundReference.trim(),
  });

  if (error) throwMappedError(error);
  return data as OrderRow;
}

export async function recordVendorPayout(
  client: SupabaseClient,
  vendorId: number,
  amountPesewas: number,
  maxOwedPesewas: number,
  note?: string | null,
): Promise<VendorPayoutLedgerRow> {
  const amountError = validateSettlementAmount(amountPesewas, maxOwedPesewas);
  if (amountError) {
    throw new Error(amountError);
  }

  const { data, error } = await client.rpc("admin_record_vendor_payout", {
    p_vendor_id: vendorId,
    p_amount_pesewas: amountPesewas,
    p_note: normalizeOptionalText(note),
  });

  if (error) throwMappedError(error);
  return data as VendorPayoutLedgerRow;
}

export async function recordRiderPayout(
  client: SupabaseClient,
  riderId: string,
  amountPesewas: number,
  maxOwedPesewas: number,
  note?: string | null,
): Promise<RiderPayoutLedgerRow> {
  const amountError = validateSettlementAmount(amountPesewas, maxOwedPesewas);
  if (amountError) {
    throw new Error(amountError);
  }

  const { data, error } = await client.rpc("admin_record_rider_payout", {
    p_rider_id: riderId,
    p_amount_pesewas: amountPesewas,
    p_note: normalizeOptionalText(note),
  });

  if (error) throwMappedError(error);
  return data as RiderPayoutLedgerRow;
}

export async function recordCashRemittance(
  client: SupabaseClient,
  riderId: string,
  amountPesewas: number,
  cashOnHandPesewas: number,
  note?: string | null,
): Promise<RiderCashLedgerRow> {
  const amountError = validateSettlementAmount(amountPesewas, cashOnHandPesewas);
  if (amountError) {
    throw new Error(amountError);
  }

  const { data, error } = await client.rpc("admin_record_cash_remittance", {
    p_rider_id: riderId,
    p_amount_pesewas: amountPesewas,
    p_note: normalizeOptionalText(note),
  });

  if (error) throwMappedError(error);
  return data as RiderCashLedgerRow;
}

export async function sendAdminOrderMessage(
  client: SupabaseClient,
  orderId: number,
  body: string,
): Promise<OrderMessageRow> {
  const bodyError = validateChatBody(body);
  if (bodyError) {
    throw new Error(bodyError);
  }

  const { data, error } = await client.rpc("send_order_message", {
    p_order_id: orderId,
    p_body: body.trim(),
  });

  if (error) throwMappedError(error);
  return data as OrderMessageRow;
}

// ---------------------------------------------------------------------------
// Private Storage Signed URL Helper
// ---------------------------------------------------------------------------

export async function createDeliveryProofSignedUrl(
  client: SupabaseClient,
  photoPath: string,
  expiresInSeconds = 3600,
): Promise<string> {
  const { data, error } = await client.storage
    .from("delivery-proofs")
    .createSignedUrl(photoPath, expiresInSeconds);

  if (error || !data?.signedUrl) {
    throwMappedError(error ?? new Error("Failed to generate delivery proof URL."));
  }

  return data.signedUrl;
}

// ---------------------------------------------------------------------------
// Paginated Ledger Fetchers (bypass PostgREST 1,000-row cap)
// ---------------------------------------------------------------------------

export async function fetchAllVendorPayoutLedger(
  client: SupabaseClient,
): Promise<VendorPayoutLedgerRow[]> {
  return fetchAllPages<VendorPayoutLedgerRow>(async (from, to) => {
    const { data, error } = await client
      .from("vendor_payout_ledger")
      .select("*")
      .order("created_at", { ascending: false })
      .order("id", { ascending: false })
      .range(from, to);

    if (error) throwMappedError(error);
    return (data ?? []) as VendorPayoutLedgerRow[];
  });
}

export async function fetchAllRiderPayoutLedger(
  client: SupabaseClient,
): Promise<RiderPayoutLedgerRow[]> {
  return fetchAllPages<RiderPayoutLedgerRow>(async (from, to) => {
    const { data, error } = await client
      .from("rider_payout_ledger")
      .select("*")
      .order("created_at", { ascending: false })
      .order("id", { ascending: false })
      .range(from, to);

    if (error) throwMappedError(error);
    return (data ?? []) as RiderPayoutLedgerRow[];
  });
}

export async function fetchAllRiderCashLedger(
  client: SupabaseClient,
): Promise<RiderCashLedgerRow[]> {
  return fetchAllPages<RiderCashLedgerRow>(async (from, to) => {
    const { data, error } = await client
      .from("rider_cash_ledger")
      .select("*")
      .order("created_at", { ascending: false })
      .order("id", { ascending: false })
      .range(from, to);

    if (error) throwMappedError(error);
    return (data ?? []) as RiderCashLedgerRow[];
  });
}

// ---------------------------------------------------------------------------
// FK-Safe Table Fetchers (separate queries, zero ambiguous PGRST201 embeds)
// ---------------------------------------------------------------------------

export async function fetchVendors(client: SupabaseClient): Promise<VendorRow[]> {
  const { data, error } = await client
    .from("vendors")
    .select("*")
    .order("created_at", { ascending: false });

  if (error) throwMappedError(error);
  return (data ?? []) as VendorRow[];
}

export async function fetchRiderProfiles(
  client: SupabaseClient,
): Promise<RiderProfileRow[]> {
  const { data, error } = await client
    .from("rider_profiles")
    .select("*")
    .order("created_at", { ascending: false });

  if (error) throwMappedError(error);
  return (data ?? []) as RiderProfileRow[];
}

export async function fetchProfiles(client: SupabaseClient): Promise<ProfileRow[]> {
  return fetchAllPages<ProfileRow>(async (from, to) => {
    const { data, error } = await client
      .from("profiles")
      .select("*")
      .order("created_at", { ascending: false })
      .order("id", { ascending: false })
      .range(from, to);

    if (error) throwMappedError(error);
    return (data ?? []) as ProfileRow[];
  });
}

export async function fetchOrders(
  client: SupabaseClient,
  limit = 500,
): Promise<OrderRow[]> {
  const { data, error } = await client
    .from("orders")
    .select("*")
    .order("created_at", { ascending: false })
    .limit(limit);

  if (error) throwMappedError(error);
  return (data ?? []) as OrderRow[];
}

export async function fetchOrderSecrets(
  client: SupabaseClient,
): Promise<OrderSecretRow[]> {
  return fetchAllPages<OrderSecretRow>(async (from, to) => {
    const { data, error } = await client
      .from("order_secrets")
      .select("*")
      .order("order_id", { ascending: false })
      .range(from, to);

    if (error) throwMappedError(error);
    return (data ?? []) as OrderSecretRow[];
  });
}

export async function fetchOrderDetail(
  client: SupabaseClient,
  orderId: number,
): Promise<OrderDetailBundle> {
  const [orderRes, secretRes, itemsRes, eventsRes, messagesRes] =
    await Promise.all([
      client.from("orders").select("*").eq("id", orderId).single(),
      client
        .from("order_secrets")
        .select("*")
        .eq("order_id", orderId)
        .maybeSingle(),
      client
        .from("order_items")
        .select("*")
        .eq("order_id", orderId)
        .order("id", { ascending: true }),
      client
        .from("order_events")
        .select("*")
        .eq("order_id", orderId)
        .order("created_at", { ascending: true })
        .order("id", { ascending: true }),
      client
        .from("order_messages")
        .select("*")
        .eq("order_id", orderId)
        .order("created_at", { ascending: true })
        .order("id", { ascending: true }),
    ]);

  if (orderRes.error) throwMappedError(orderRes.error);
  if (secretRes.error) throwMappedError(secretRes.error);
  if (itemsRes.error) throwMappedError(itemsRes.error);
  if (eventsRes.error) throwMappedError(eventsRes.error);
  if (messagesRes.error) throwMappedError(messagesRes.error);

  const items = (itemsRes.data ?? []) as OrderItemRow[];
  let itemOptions: OrderItemOptionRow[] = [];

  if (items.length > 0) {
    const itemIds = items.map((item) => item.id);
    const { data: optionsData, error: optionsError } = await client
      .from("order_item_options")
      .select("*")
      .in("order_item_id", itemIds)
      .order("id", { ascending: true });

    if (optionsError) throwMappedError(optionsError);
    itemOptions = (optionsData ?? []) as OrderItemOptionRow[];
  }

  return {
    order: orderRes.data as OrderRow,
    secret: (secretRes.data as OrderSecretRow | null) ?? null,
    items,
    itemOptions,
    events: (eventsRes.data ?? []) as OrderEventRow[],
    messages: (messagesRes.data ?? []) as OrderMessageRow[],
  };
}

// ---------------------------------------------------------------------------
// Platform Settings, Delivery Zones, Campus Locations & Directory Admin Writes
// ---------------------------------------------------------------------------

export async function fetchPlatformSettings(
  client: SupabaseClient,
): Promise<PlatformSettingsRow> {
  const { data, error } = await client
    .from("platform_settings")
    .select("*")
    .eq("id", 1)
    .single();

  if (error) throwMappedError(error);
  return data as PlatformSettingsRow;
}

export async function updatePlatformSettings(
  client: SupabaseClient,
  patch: PlatformSettingsPatch,
): Promise<PlatformSettingsRow> {
  const { data, error } = await client
    .from("platform_settings")
    .update(patch)
    .eq("id", 1)
    .select("*")
    .single();

  if (error) throwMappedError(error);
  return data as PlatformSettingsRow;
}

export async function fetchDeliveryZones(
  client: SupabaseClient,
): Promise<DeliveryZoneRow[]> {
  const { data, error } = await client
    .from("delivery_zones")
    .select("*")
    .order("sort_order", { ascending: true })
    .order("id", { ascending: true });

  if (error) throwMappedError(error);
  return (data ?? []) as DeliveryZoneRow[];
}

export async function createDeliveryZone(
  client: SupabaseClient,
  payload: DeliveryZoneInput,
): Promise<DeliveryZoneRow> {
  const { data, error } = await client
    .from("delivery_zones")
    .insert({
      code: payload.code.trim(),
      name: payload.name.trim(),
      delivery_fee_pesewas: payload.delivery_fee_pesewas,
      sort_order: payload.sort_order ?? 0,
      is_active: payload.is_active ?? true,
    })
    .select("*")
    .single();

  if (error) throwMappedError(error);
  return data as DeliveryZoneRow;
}

export async function updateDeliveryZone(
  client: SupabaseClient,
  zoneId: number,
  patch: DeliveryZonePatch,
): Promise<DeliveryZoneRow> {
  const updateBody: DeliveryZonePatch = {
    ...patch,
    ...(patch.code !== undefined ? { code: patch.code.trim() } : {}),
    ...(patch.name !== undefined ? { name: patch.name.trim() } : {}),
  };

  const { data, error } = await client
    .from("delivery_zones")
    .update(updateBody)
    .eq("id", zoneId)
    .select("*")
    .single();

  if (error) throwMappedError(error);
  return data as DeliveryZoneRow;
}

export async function deleteDeliveryZone(
  client: SupabaseClient,
  zoneId: number,
): Promise<void> {
  const { error } = await client
    .from("delivery_zones")
    .delete()
    .eq("id", zoneId);

  if (error) throwMappedError(error);
}

export async function fetchCampusLocations(
  client: SupabaseClient,
): Promise<CampusLocationRow[]> {
  const { data, error } = await client
    .from("campus_locations")
    .select("*")
    .order("sort_order", { ascending: true })
    .order("name", { ascending: true });

  if (error) throwMappedError(error);
  return (data ?? []) as CampusLocationRow[];
}

export async function createCampusLocation(
  client: SupabaseClient,
  payload: CampusLocationInput,
): Promise<CampusLocationRow> {
  const { data, error } = await client
    .from("campus_locations")
    .insert({
      zone_id: payload.zone_id,
      name: payload.name.trim(),
      location_type: payload.location_type,
      landmark_notes: normalizeOptionalText(payload.landmark_notes),
      lat: payload.lat ?? null,
      lng: payload.lng ?? null,
      sort_order: payload.sort_order ?? 0,
      is_active: payload.is_active ?? true,
    })
    .select("*")
    .single();

  if (error) throwMappedError(error);
  return data as CampusLocationRow;
}

export async function updateCampusLocation(
  client: SupabaseClient,
  locationId: number,
  patch: CampusLocationPatch,
): Promise<CampusLocationRow> {
  const updateBody: CampusLocationPatch = {
    ...patch,
    ...(patch.name !== undefined ? { name: patch.name.trim() } : {}),
    ...(patch.landmark_notes !== undefined
      ? { landmark_notes: normalizeOptionalText(patch.landmark_notes) }
      : {}),
  };

  const { data, error } = await client
    .from("campus_locations")
    .update(updateBody)
    .eq("id", locationId)
    .select("*")
    .single();

  if (error) throwMappedError(error);
  return data as CampusLocationRow;
}

export async function deleteCampusLocation(
  client: SupabaseClient,
  locationId: number,
): Promise<void> {
  const { error } = await client
    .from("campus_locations")
    .delete()
    .eq("id", locationId);

  if (error) throwMappedError(error);
}

export async function updateVendorAdminFields(
  client: SupabaseClient,
  vendorId: number,
  patch: VendorAdminFieldsPatch,
): Promise<VendorRow> {
  const { data, error } = await client
    .from("vendors")
    .update(patch)
    .eq("id", vendorId)
    .select("*")
    .single();

  if (error) throwMappedError(error);
  return data as VendorRow;
}

export async function setUserActive(
  client: SupabaseClient,
  userId: string,
  isActive: boolean,
): Promise<ProfileRow> {
  const { data, error } = await client
    .from("profiles")
    .update({ is_active: isActive })
    .eq("id", userId)
    .select("*")
    .single();

  if (error) throwMappedError(error);
  return data as ProfileRow;
}
