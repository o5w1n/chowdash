export type UserRole = "customer" | "vendor" | "rider" | "admin";

export type ApprovalStatus = "pending" | "approved" | "rejected";

export type LocationType =
  | "hostel"
  | "hall"
  | "gate"
  | "academic_block"
  | "landmark";

export type VehicleType = "motorbike" | "bicycle" | "foot" | "car";

export type FulfillmentMode = "delivery" | "pickup";

export type PaymentMethod = "momo" | "cod";

export type PaymentStatus =
  | "pending"
  | "paid"
  | "failed"
  | "refund_pending"
  | "refunded";

export type OrderStatus =
  | "pending_payment"
  | "payment_failed"
  | "placed"
  | "accepted"
  | "preparing"
  | "ready_for_pickup"
  | "picked_up"
  | "delivered"
  | "cancelled";

export type OrderMessageSenderRole = "customer" | "rider" | "admin";

export type VendorPayoutEntryType =
  | "order_earning"
  | "payout_settled"
  | "adjustment";

export type RiderPayoutEntryType =
  | "delivery_earning"
  | "payout_settled"
  | "adjustment";

export type RiderCashEntryType =
  | "cod_collected"
  | "cash_remitted"
  | "adjustment";

export interface ProfileRow {
  id: string;
  full_name: string | null;
  phone: string | null;
  avatar_url: string | null;
  role: UserRole;
  default_location_id: number | null;
  is_active: boolean;
  created_at: string;
  updated_at: string;
}

export interface PlatformSettingsRow {
  id: number;
  default_commission_bps: number;
  service_fee_pesewas: number;
  rider_pay_share_bps: number;
  max_cod_order_pesewas: number;
  rider_cash_limit_pesewas: number;
  currency: "GHS";
  updated_at: string;
}

export interface DeliveryZoneRow {
  id: number;
  code: string;
  name: string;
  delivery_fee_pesewas: number;
  sort_order: number;
  is_active: boolean;
  created_at: string;
  updated_at: string;
}

export interface CampusLocationRow {
  id: number;
  zone_id: number;
  name: string;
  location_type: LocationType;
  landmark_notes: string | null;
  lat: number | null;
  lng: number | null;
  is_active: boolean;
  sort_order: number;
  created_at: string;
  updated_at: string;
}

export interface VendorRow {
  id: number;
  name: string;
  slug: string;
  description: string | null;
  category_tags: string[];
  cover_image_url: string | null;
  logo_image_url: string | null;
  campus_location_id: number | null;
  address_notes: string | null;
  lat: number | null;
  lng: number | null;
  min_order_pesewas: number;
  prep_time_min: number;
  prep_time_max: number;
  commission_bps: number | null;
  approval_status: ApprovalStatus;
  reviewed_by: string | null;
  reviewed_at: string | null;
  rejection_reason: string | null;
  is_featured: boolean;
  is_open: boolean;
  is_active: boolean;
  rating_avg: number;
  rating_count: number;
  created_at: string;
  updated_at: string;
}

export interface RiderProfileRow {
  user_id: string;
  vehicle_type: VehicleType;
  plate_number: string | null;
  approval_status: ApprovalStatus;
  is_approved: boolean;
  reviewed_by: string | null;
  reviewed_at: string | null;
  rejection_reason: string | null;
  is_online: boolean;
  current_lat: number | null;
  current_lng: number | null;
  last_location_at: string | null;
  cash_on_hand_pesewas: number;
  created_at: string;
  updated_at: string;
}

export interface OrderRow {
  id: number;
  order_code: string;
  customer_id: string;
  vendor_id: number;
  rider_id: string | null;
  fulfillment_mode: FulfillmentMode;
  payment_method: PaymentMethod;
  payment_status: PaymentStatus;
  status: OrderStatus;
  campus_location_id: number | null;
  delivery_zone_id: number | null;
  delivery_location_name: string | null;
  delivery_notes: string | null;
  delivery_lat: number | null;
  delivery_lng: number | null;
  subtotal_pesewas: number;
  delivery_fee_pesewas: number;
  service_fee_pesewas: number;
  total_pesewas: number;
  commission_bps: number;
  commission_pesewas: number;
  vendor_net_pesewas: number;
  rider_payout_pesewas: number;
  delivery_photo_path: string | null;
  cancel_reason: string | null;
  cancelled_by: string | null;
  placed_at: string | null;
  accepted_at: string | null;
  preparing_at: string | null;
  ready_at: string | null;
  picked_up_at: string | null;
  delivered_at: string | null;
  cancelled_at: string | null;
  created_at: string;
  updated_at: string;
}

export interface OrderSecretRow {
  order_id: number;
  delivery_code: string;
  failed_attempts: number;
  locked_at: string | null;
  verified_at: string | null;
}

export interface OrderItemRow {
  id: number;
  order_id: number;
  menu_item_id: number;
  item_name: string;
  unit_price_pesewas: number;
  quantity: number;
  line_total_pesewas: number;
  special_instructions: string | null;
}

export interface OrderItemOptionRow {
  id: number;
  order_item_id: number;
  option_group_name: string;
  option_name: string;
  price_delta_pesewas: number;
}

export interface OrderEventRow {
  id: number;
  order_id: number;
  actor_id: string | null;
  actor_role: string;
  event_type: string;
  from_status: string | null;
  to_status: string | null;
  metadata: Record<string, unknown>;
  created_at: string;
}

export interface OrderMessageRow {
  id: number;
  order_id: number;
  sender_id: string;
  sender_role: OrderMessageSenderRole;
  body: string;
  created_at: string;
}

export interface VendorPayoutLedgerRow {
  id: number;
  vendor_id: number;
  order_id: number | null;
  entry_type: VendorPayoutEntryType;
  amount_pesewas: number;
  note: string | null;
  recorded_by: string | null;
  created_at: string;
}

export interface RiderPayoutLedgerRow {
  id: number;
  rider_id: string;
  order_id: number | null;
  entry_type: RiderPayoutEntryType;
  amount_pesewas: number;
  note: string | null;
  recorded_by: string | null;
  created_at: string;
}

export interface RiderCashLedgerRow {
  id: number;
  rider_id: string;
  order_id: number | null;
  entry_type: RiderCashEntryType;
  amount_pesewas: number;
  note: string | null;
  recorded_by: string | null;
  created_at: string;
}
