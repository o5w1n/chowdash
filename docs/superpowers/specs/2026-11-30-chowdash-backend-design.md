# ChowDash Backend Design Document (Phase 1 of 5)

**Date:** 2026-11-30
**Status:** Ready for User Approval
**Campus Scope:** Academic City University (Haatso, Accra, Ghana) and environs
**Currency:** Ghanaian Cedi (`GHS` / GH₵), stored and computed in integer **pesewas** (`100 pesewas = GH₵ 1.00`)
**Platform Build Order:** **Phase 1: Backend (this document)** → Phase 2: Customer App (Kotlin Android) → Phase 3: Vendor App (Kotlin Android) → Phase 4: Rider App (Kotlin Android) → Phase 5: Admin Dashboard (Web)

---

## 1. Intent & Scope

ChowDash is a single-campus food ordering and delivery platform modeled on the Uber Eats ordering flow, tailored to **Academic City University** and its surrounding environs. Instead of street-address geocoding, orders target named campus locations (hostels, halls, gates, academic blocks) mapped to pricing zones, and checkout supports **MTN MoMo via Paystack** or **Cash on Delivery (COD)**.

The cloned reference repository (`food-delivery/`) is a client-side Firestore prototype across five flat collections (`user`, `restaurants`, `dishes`, `orders`, `orderDishes`) with hardcoded credentials, no server-side validation, no option groups, no payments, and no dispatch safety. Phase 1 replaces that prototype entirely with a server-authoritative **Supabase** backend serving all four future clients:
- **Customer App** (Kotlin Android via `supabase-kt`)
- **Vendor App** (Kotlin Android via `supabase-kt`)
- **Rider App** (Kotlin Android via `supabase-kt`)
- **Admin Dashboard** (Web app via `@supabase/supabase-js`)

Phase 1 must be fully implemented and verified against an automated local test suite before Phase 2 begins.

---

## 2. Goals, Non-Goals & Anti-Goals

### Goals
- **Role-isolated data access:** Postgres Row-Level Security (RLS) isolates `customer`, `vendor`, `rider`, and `admin` data at the database layer.
- **Server-authoritative pricing & validation:** All subtotals, option deltas, delivery fees, service fees, commissions, rider payouts, vendor net earnings, and COD caps are computed and enforced on the server in integer pesewas.
- **Configurable business rules:** Pricing, fees, commission rate, rider pay share, and COD caps live in `platform_settings` and `delivery_zones` so admins can adjust them without redeploying apps or migrations.
- **Reliable payments:** Paystack MTN MoMo checkout initialization and idempotent, HMAC-SHA512-verified webhook confirmation, plus COD capped at GH₵ 100 and tracked per rider.
- **Race-free dispatch:** Atomic open-pool job claiming (`FOR UPDATE SKIP LOCKED`), single active job per rider in MVP, and admin manual override.
- **Dual delivery confirmation:** Delivery orders require **both** the customer's 4-digit delivery code and a proof-of-delivery photo stored privately before payout ledgers are credited; pickup orders confirm via customer code at the vendor counter.
- **Self-service onboarding with admin approval:** Prospective vendors and riders sign up and submit applications inside their apps, staying `pending` until reviewed and approved by an admin.
- **Real-time tracking & order chat:** Live order status updates via Supabase Realtime Postgres Changes, ephemeral rider GPS pings via Realtime Broadcast, and in-app customer–rider order chat (`order_messages`).
- **Local automated verification:** Full `pgTAP` database/RLS/RPC suite and Deno Edge Function tests executable locally via Docker Supabase.

### Non-Goals
- Multi-campus or multi-currency support.
- Student ID or `.edu`/school email verification (explicitly **not** required to order).
- Phone OTP authentication in Phase 1 (deferred until after all core apps are built and working; Phase 1 uses email/password only).
- Promo codes, loyalty points, in-app customer wallets, split payments, or scheduled future orders.
- Automated Paystack Transfers / payouts to vendors or riders (earnings and cash-on-hand are recorded in immutable ledgers; settlements are executed out-of-band and logged by an admin).
- Sequential timed rider offer queues / push-to-single-rider auctioning.
- Offline-first order mutation queuing.

### Anti-Goals
- **Client-trusted math or state:** Never accept client-submitted totals, fees, payment status, or arbitrary status strings.
- **Privilege escalation vectors:** Never store or check authorization roles in `auth.users.raw_user_meta_data` (`user_metadata`), never use deprecated `auth.role()`, and never allow users to edit their own `role` or `is_active` column.
- **Secret or PII leakage:** Never expose `delivery_code` to riders or vendors in `SELECT` queries, never expose `delivery-proofs` publicly, and never hardcode Paystack or Supabase secret keys.
- **Double-claimed deliveries or double-credited ledgers:** Never rely on read-then-write updates for rider claiming, webhook payment confirmation, or delivery completion.

---

## 3. Approaches Considered & Selected

| Approach | Summary | Tradeoffs | Decision |
|---|---|---|---|
| **1. Postgres-First Supabase + Thin Edge Functions** | Postgres + RLS + `SECURITY INVOKER`/`DEFINER` RPCs handle auth isolation, server pricing, order state machine, atomic `SKIP LOCKED` dispatch, and delivery verification. Thin Deno Edge Functions handle only Paystack API calls and HMAC webhooks. Clients talk directly via `supabase-kt` / `supabase-js`. | Fastest to build, zero extra hosting, atomic DB transactions prevent race conditions, and all business/RLS rules are directly testable via local `pgTAP`. Core order rules live in SQL/PLpgSQL rather than TypeScript. | **Selected** |
| **2. Edge-Functions-Heavy Supabase** | Postgres + RLS used for reads; all writes (order creation, status updates, claiming, confirmation) routed through TypeScript Edge Functions. | Keeps logic in TypeScript, but adds cold-start latency to every write and still requires SQL transactions/locks underneath to avoid races. | Rejected |
| **3. Dedicated API Server on Supabase Postgres** | Custom NestJS/Node API server owns all business logic, using Supabase only for Postgres/Auth/Storage. | Maximum flexibility for custom background workers, but adds a separate server to host, secure, monitor, and deploy—overkill for a single-campus MVP. | Rejected |

---

## 4. Confirmed Decisions & Defaults

### User-Decided Constraints
- **Campus:** Academic City University and environs (real list of hostels, halls, and gates will be provided by the user later; schema and seed files must keep campus locations cleanly data-driven and replaceable).
- **Currency:** `GHS` (GH₵), stored in integer **pesewas** (`100 pesewas = GH₵ 1.00`).
- **Backend stack:** Supabase (Approach 1: Postgres-First + Thin Edge Functions).
- **Student ID / school email required:** **No** — standard signup without school-domain gating.
- **Auth (Phase 1):** **Email & password only** for now (collecting phone number on `profiles` for delivery calls); Phone OTP will be added after everything is built and working.
- **Vendor & rider onboarding:** **Self-service in-app applications** — users sign up normally and submit a vendor or rider application inside their respective apps, waiting in a `pending` state for admin approval.
- **Order communication:** **In-app order chat** between customer and assigned rider (backed by Postgres + Supabase Realtime) alongside phone numbers for voice calls.
- **Delivery confirmation:** **Both** a 4-digit customer delivery code **and** a proof-of-delivery photo (for delivery orders; pickup orders confirm with the customer code at the counter).
- **Max Cash on Delivery order value:** **GH₵ 100** (`10000` pesewas).
- **Payment methods:** MTN MoMo via Paystack, or Cash on Delivery (`cod`).
- **Branding:** Placeholder ember palette for UI phases; backend stores vendor cover/logo/item image paths cleanly in Storage.

### Agent-Proposed Defaults (Accepted by User; Configurable in DB)
- **Vendor commission:** **15%** (`1500` basis points) of item subtotal, with optional per-vendor override (`vendors.commission_bps`). *(Configurable in `platform_settings`)*
- **Zone delivery fees:**
  - `on_campus` (On-Campus Hostels & Halls): **GH₵ 5.00** (`500` pesewas)
  - `near_environs` (Near Environs / Gates): **GH₵ 10.00** (`1000` pesewas)
  - `outer_environs` (Outer Environs): **GH₵ 15.00** (`1500` pesewas)
- **Service fee:** **GH₵ 2.00** (`200` pesewas) flat per order. *(Configurable in `platform_settings`)*
- **Rider base pay:** **80%** (`8000` basis points) of the order's delivery fee. *(Configurable in `platform_settings`)*
- **Rider COD hand-in policy:** Riders hand in collected cash **daily (end of day)** or immediately upon reaching **`cash_on_hand_pesewas >= 30000` (GH₵ 300.00)**. Exceeding/reaching the cap blocks the rider from claiming new `cod` jobs (while still allowing paid `momo` jobs) until an admin records a cash remittance. *(Configurable in `platform_settings`)*
- **Fulfillment modes:** Both `delivery` and `pickup` (matching the customer home toggle). `pickup` orders always have `delivery_fee_pesewas = 0`, `rider_payout_pesewas = 0`, `campus_location_id = NULL`, and skip rider dispatch. *(Agent call)*
- **Dispatch model:** Open claim pool for approved, online riders using atomic `FOR UPDATE SKIP LOCKED`, capped at **1 active delivery at a time** per rider in MVP, with admin manual assign/reassign override. *(Agent call)*
- **Client platforms:** Customer, Vendor, and Rider apps in Kotlin (Android); Admin dashboard as a web app. *(Agent call)*

---

## 5. Data Model & Schema Architecture

### Conventions
- **Primary keys:**
  - `profiles.id` (`uuid`, PK referencing `auth.users(id) ON DELETE CASCADE`)
  - `rider_profiles.user_id` (`uuid`, PK referencing `profiles(id) ON DELETE CASCADE`)
  - Domain tables use `bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY` (per Postgres best practices for sequential locality).
  - `orders` additionally exposes a unique human-readable `order_code` (`text`, e.g., `CD-000001`, generated from a sequence/trigger) for customer, vendor, and rider UI display.
- **Money representation:** All monetary columns are `integer` (or `bigint` on cumulative ledgers) in **pesewas** (`>= 0`, except signed ledger adjustment rows where explicitly noted).
- **Timestamps:** `timestamptz NOT NULL DEFAULT now()`, with a shared `set_updated_at()` trigger on mutable tables.

### Tables (`public` schema)

1. **`platform_settings`** *(singleton config row `id = 1 CHECK (id = 1)`)*
   - `default_commission_bps` (`integer NOT NULL DEFAULT 1500`)
   - `service_fee_pesewas` (`integer NOT NULL DEFAULT 200`)
   - `rider_pay_share_bps` (`integer NOT NULL DEFAULT 8000`)
   - `max_cod_order_pesewas` (`integer NOT NULL DEFAULT 10000`)
   - `rider_cash_limit_pesewas` (`integer NOT NULL DEFAULT 30000`)
   - `currency` (`text NOT NULL DEFAULT 'GHS' CHECK (currency = 'GHS')`)
   - `updated_at` (`timestamptz`)

2. **`delivery_zones`**
   - `id` (`bigint PK`), `code` (`text UNIQUE` e.g. `'on_campus'`, `'near_environs'`, `'outer_environs'`), `name`, `delivery_fee_pesewas` (`integer >= 0`), `sort_order`, `is_active` (`boolean DEFAULT true`).

3. **`campus_locations`**
   - `id` (`bigint PK`), `zone_id` (`bigint REFERENCES delivery_zones(id)`), `name` (`text UNIQUE`), `location_type` (`text CHECK (location_type IN ('hostel', 'hall', 'gate', 'academic_block', 'landmark'))`), `landmark_notes` (`text`), `lat` (`double precision`), `lng` (`double precision`), `is_active` (`boolean DEFAULT true`), `sort_order`.
   - Seeded with clearly marked placeholder Academic City locations in Phase 1; replaced with the user's real hostel/hall/gate list before production launch.

4. **`profiles`**
   - `id` (`uuid PK REFERENCES auth.users(id) ON DELETE CASCADE`), `full_name` (`text`), `phone` (`text`), `avatar_url` (`text`), `role` (`text NOT NULL DEFAULT 'customer' CHECK (role IN ('customer', 'vendor', 'rider', 'admin'))`), `default_location_id` (`bigint REFERENCES campus_locations(id) ON DELETE SET NULL`), `is_active` (`boolean NOT NULL DEFAULT true`), `created_at`, `updated_at`.
   - **Auto-provisioning trigger:** `AFTER INSERT ON auth.users` creates the `profiles` row with `role = 'customer'` (ignoring any client-supplied `user_metadata.role`).
   - **Column protection:** `BEFORE UPDATE` trigger blocks non-admin updates to `role` and `is_active` even when `profiles` allows self-update of `full_name`, `phone`, `avatar_url`, and `default_location_id`.

5. **`vendors`**
   - `id` (`bigint PK`), `name`, `slug` (`text UNIQUE`), `description`, `category_tags` (`text[]`), `cover_image_url`, `logo_image_url`, `campus_location_id` (`bigint REFERENCES campus_locations(id)`), `address_notes`, `lat`, `lng`, `min_order_pesewas` (`integer DEFAULT 0`), `prep_time_min` (`integer DEFAULT 15`), `prep_time_max` (`integer DEFAULT 30`), `commission_bps` (`integer NULL` — overrides `platform_settings` when set), `approval_status` (`text NOT NULL DEFAULT 'pending' CHECK (approval_status IN ('pending', 'approved', 'rejected'))`), `reviewed_by` (`uuid NULL REFERENCES profiles(id)`), `reviewed_at` (`timestamptz`), `rejection_reason` (`text`), `is_featured` (`boolean DEFAULT false`), `is_open` (`boolean DEFAULT false`), `is_active` (`boolean DEFAULT false` — flips to `true` on admin approval), `rating_avg` (`numeric(3,2) DEFAULT 0`), `rating_count` (`integer DEFAULT 0`), `created_at`, `updated_at`.
   - `BEFORE UPDATE` trigger prevents vendor staff from modifying `approval_status`, `reviewed_by`, `reviewed_at`, `rejection_reason`, `commission_bps`, `is_featured`, or `is_active` directly.

6. **`vendor_staff`**
   - `vendor_id` (`bigint REFERENCES vendors(id) ON DELETE CASCADE`), `user_id` (`uuid REFERENCES profiles(id) ON DELETE CASCADE`), `staff_role` (`text CHECK (staff_role IN ('owner', 'manager', 'staff'))`), `created_at`, `PRIMARY KEY (vendor_id, user_id)`.
   - Allows a vendor account (or multiple staff members) to manage a store's menu and orders.

7. **`menu_categories`**
   - `id` (`bigint PK`), `vendor_id` (`bigint REFERENCES vendors(id) ON DELETE CASCADE`), `name`, `sort_order` (`integer DEFAULT 0`), `is_active` (`boolean DEFAULT true`).

8. **`menu_items`**
   - `id` (`bigint PK`), `vendor_id` (`bigint REFERENCES vendors(id) ON DELETE CASCADE`), `category_id` (`bigint REFERENCES menu_categories(id) ON DELETE SET NULL`), `name`, `description`, `image_url`, `price_pesewas` (`integer NOT NULL CHECK (price_pesewas >= 0)`), `is_popular` (`boolean DEFAULT false`), `is_available` (`boolean DEFAULT true`), `sort_order` (`integer DEFAULT 0`), `created_at`, `updated_at`.

9. **`item_option_groups`** *(supports mockup's "Choose your protein (Required)" & "Extras (Optional)")*
   - `id` (`bigint PK`), `menu_item_id` (`bigint REFERENCES menu_items(id) ON DELETE CASCADE`), `name`, `is_required` (`boolean DEFAULT false`), `min_select` (`integer DEFAULT 0`), `max_select` (`integer DEFAULT 1`), `sort_order` (`integer DEFAULT 0`), `CHECK (min_select >= 0 AND max_select >= min_select AND max_select >= 1)`.

10. **`item_options`**
    - `id` (`bigint PK`), `option_group_id` (`bigint REFERENCES item_option_groups(id) ON DELETE CASCADE`), `name`, `price_delta_pesewas` (`integer NOT NULL DEFAULT 0 CHECK (price_delta_pesewas >= 0)`), `is_default` (`boolean DEFAULT false`), `is_available` (`boolean DEFAULT true`), `sort_order` (`integer DEFAULT 0`).

11. **`rider_profiles`**
    - `user_id` (`uuid PK REFERENCES profiles(id) ON DELETE CASCADE`), `vehicle_type` (`text CHECK (vehicle_type IN ('motorbike', 'bicycle', 'foot', 'car'))`), `plate_number` (`text`), `approval_status` (`text NOT NULL DEFAULT 'pending' CHECK (approval_status IN ('pending', 'approved', 'rejected'))`), `is_approved` (`boolean NOT NULL DEFAULT false` — kept in sync with `approval_status = 'approved'`), `reviewed_by` (`uuid NULL REFERENCES profiles(id)`), `reviewed_at` (`timestamptz`), `rejection_reason` (`text`), `is_online` (`boolean NOT NULL DEFAULT false`), `current_lat` (`double precision`), `current_lng` (`double precision`), `last_location_at` (`timestamptz`), `cash_on_hand_pesewas` (`integer NOT NULL DEFAULT 0 CHECK (cash_on_hand_pesewas >= 0)`), `created_at`, `updated_at`.
    - `BEFORE UPDATE` trigger prevents riders from editing `approval_status`, `is_approved`, `reviewed_by`, `reviewed_at`, `rejection_reason`, or `cash_on_hand_pesewas`; only admins/RPCs modify them. Unapproved riders cannot set `is_online = true`.

12. **`orders`**
    - `id` (`bigint PK`), `order_code` (`text UNIQUE NOT NULL`), `customer_id` (`uuid NOT NULL REFERENCES profiles(id)`), `vendor_id` (`bigint NOT NULL REFERENCES vendors(id)`), `rider_id` (`uuid NULL REFERENCES profiles(id)`), `fulfillment_mode` (`text NOT NULL CHECK (fulfillment_mode IN ('delivery', 'pickup'))`), `payment_method` (`text NOT NULL CHECK (payment_method IN ('momo', 'cod'))`), `payment_status` (`text NOT NULL CHECK (payment_status IN ('pending', 'paid', 'failed', 'refund_pending', 'refunded'))`), `status` (`text NOT NULL CHECK (status IN ('pending_payment', 'payment_failed', 'placed', 'accepted', 'preparing', 'ready_for_pickup', 'picked_up', 'delivered', 'cancelled'))`).
    - **Location snapshot:** `campus_location_id` (`bigint NULL REFERENCES campus_locations(id)`), `delivery_zone_id` (`bigint NULL REFERENCES delivery_zones(id)`), `delivery_location_name` (`text`), `delivery_notes` (`text` — e.g., room/block number), `delivery_lat` (`double precision`), `delivery_lng` (`double precision`).
    - **Frozen financial snapshot (all integer pesewas >= 0):** `subtotal_pesewas`, `delivery_fee_pesewas`, `service_fee_pesewas`, `total_pesewas`, `commission_bps`, `commission_pesewas`, `vendor_net_pesewas`, `rider_payout_pesewas`.
    - **Verification & lifecycle timestamps:** `delivery_photo_path` (`text`), `cancel_reason` (`text`), `cancelled_by` (`uuid REFERENCES profiles(id)`), `placed_at`, `accepted_at`, `preparing_at`, `ready_at`, `picked_up_at`, `delivered_at`, `cancelled_at`, `created_at`, `updated_at`.

13. **`order_secrets`** *(strictly separated from `orders`)*
    - `order_id` (`bigint PK REFERENCES orders(id) ON DELETE CASCADE`)
    - `delivery_code` (`text NOT NULL` — 4-digit numeric PIN `'0000'`..`'9999'`)
    - `failed_attempts` (`smallint NOT NULL DEFAULT 0`)
    - `locked_at` (`timestamptz`)
    - `verified_at` (`timestamptz`)
    - **Why separate:** Postgres RLS filters rows, not columns. Isolating `delivery_code` into `order_secrets` ensures riders and vendors can read `orders` without ever being able to `SELECT` the customer's confirmation PIN. Only the owning customer and admins can read `order_secrets`; verification happens inside `confirm_delivery(...)`.

14. **`order_items`** & **`order_item_options`**
    - `order_items`: `id`, `order_id` (`REFERENCES orders(id) ON DELETE CASCADE`), `menu_item_id`, `item_name` (snapshot), `unit_price_pesewas` (base + options), `quantity` (`integer CHECK (quantity > 0)`), `line_total_pesewas`, `special_instructions` (`text`).
    - `order_item_options`: `id`, `order_item_id` (`REFERENCES order_items(id) ON DELETE CASCADE`), `option_group_name`, `option_name`, `price_delta_pesewas`.

15. **`order_events`** *(append-only audit trail)*
    - `id` (`bigint PK`), `order_id` (`REFERENCES orders(id) ON DELETE CASCADE`), `actor_id` (`uuid REFERENCES profiles(id)`), `actor_role` (`text`), `event_type` (`text`), `from_status`, `to_status`, `metadata` (`jsonb DEFAULT '{}'`), `created_at`.

16. **`payments`**
    - `id` (`bigint PK`), `order_id` (`bigint NOT NULL REFERENCES orders(id) ON DELETE CASCADE`), `customer_id` (`uuid NOT NULL REFERENCES profiles(id)`), `provider` (`text NOT NULL DEFAULT 'paystack'`), `channel` (`text NOT NULL DEFAULT 'mobile_money'`), `reference` (`text UNIQUE NOT NULL`), `amount_pesewas` (`integer NOT NULL CHECK (amount_pesewas > 0)`), `currency` (`text NOT NULL DEFAULT 'GHS'`), `status` (`text NOT NULL CHECK (status IN ('initialized', 'success', 'failed', 'abandoned'))`), `authorization_url` (`text`), `access_code` (`text`), `provider_payload` (`jsonb`), `paid_at` (`timestamptz`), `created_at`, `updated_at`.

17. **Financial Ledgers** *(append-only)*
    - `rider_cash_ledger`: `id`, `rider_id` (`uuid REFERENCES profiles(id)`), `order_id` (`bigint NULL REFERENCES orders(id)`), `entry_type` (`'cod_collected' | 'cash_remitted' | 'adjustment'`), `amount_pesewas` (`integer` — positive on collection, negative on remittance), `note`, `recorded_by` (`uuid REFERENCES profiles(id)`), `created_at`.
    - `vendor_payout_ledger`: `id`, `vendor_id` (`bigint REFERENCES vendors(id)`), `order_id` (`bigint NULL REFERENCES orders(id)`), `entry_type` (`'order_earning' | 'payout_settled' | 'adjustment'`), `amount_pesewas` (`integer`), `note`, `recorded_by`, `created_at`.
    - `rider_payout_ledger`: `id`, `rider_id` (`uuid REFERENCES profiles(id)`), `order_id` (`bigint NULL REFERENCES orders(id)`), `entry_type` (`'delivery_earning' | 'payout_settled' | 'adjustment'`), `amount_pesewas` (`integer`), `note`, `recorded_by`, `created_at`.

18. **`favorites`** & **`reviews`**
    - `favorites`: `customer_id`, `vendor_id`, `created_at`, `PRIMARY KEY (customer_id, vendor_id)`.
    - `reviews`: `id`, `order_id` (`UNIQUE REFERENCES orders(id)`), `customer_id`, `vendor_id`, `rating` (`smallint CHECK (rating BETWEEN 1 AND 5)`), `comment`, `created_at`. Trigger recalculates `vendors.rating_avg` and `rating_count`.

19. **`order_messages`** *(in-app customer–rider order chat)*
    - `id` (`bigint GENERATED ALWAYS AS IDENTITY PK`)
    - `order_id` (`bigint NOT NULL REFERENCES orders(id) ON DELETE CASCADE`)
    - `sender_id` (`uuid NOT NULL REFERENCES profiles(id)`)
    - `sender_role` (`text NOT NULL CHECK (sender_role IN ('customer', 'rider', 'admin'))`)
    - `body` (`text NOT NULL CHECK (char_length(trim(body)) BETWEEN 1 AND 1000)`)
    - `created_at` (`timestamptz NOT NULL DEFAULT now()`)

### Indexing Strategy
- Index every foreign key (`customer_id`, `vendor_id`, `rider_id`, `category_id`, `menu_item_id`, `option_group_id`, `order_id`, `order_item_id`, `campus_location_id`, `delivery_zone_id`).
- Composite indexes for common queries: `orders (customer_id, created_at DESC)`, `orders (vendor_id, status, created_at DESC)`, `orders (rider_id, status)`, `order_messages (order_id, created_at ASC)`.
- **Partial index for open dispatch pool:**
  `CREATE INDEX orders_open_dispatch_idx ON orders (ready_at, created_at) WHERE fulfillment_mode = 'delivery' AND rider_id IS NULL AND status IN ('preparing', 'ready_for_pickup');`
- **Partial indexes for admin review queues:**
  `CREATE INDEX vendors_pending_approval_idx ON vendors (created_at) WHERE approval_status = 'pending';` and `CREATE INDEX rider_profiles_pending_approval_idx ON rider_profiles (created_at) WHERE approval_status = 'pending';`

---

## 6. Security & RLS Isolation Model

### Core Supabase Security Rules
- **RLS enabled on all `public` tables** (`ALTER TABLE ... ENABLE ROW LEVEL SECURITY`).
- **No `user_metadata` claims** for authorization; role checks read from `public.profiles` (owned/guarded in DB) via `private` schema helpers.
- **No `auth.role()`**; policies explicitly target `TO authenticated` or `TO anon`, wrapping `auth.uid()` as `(select auth.uid())` for per-query caching.
- **Private helper schema:** Create unexposed schema `private` (excluded from PostgREST `db_schemas`). Helper functions (`private.is_admin()`, `private.is_vendor_staff(bigint)`, `private.is_approved_rider()`, `private.current_user_role()`) are `SECURITY DEFINER SET search_path = ''`, check `(select auth.uid())` explicitly, and have `EXECUTE` revoked from `PUBLIC` and `anon` (granted only to `authenticated` so RLS policies can call them without exposing them over REST).
- **UPDATE policies** always specify both `USING` and `WITH CHECK` alongside a matching `SELECT` policy.
- **Views** (if any are added for reporting) use `WITH (security_invoker = true)`.

### Per-Role Access Matrix

| Table / Resource | Customer (`authenticated`) | Vendor Staff (`authenticated`) | Rider (`authenticated`) | Admin (`authenticated`) | `anon` |
|---|---|---|---|---|---|
| `platform_settings` | `SELECT` | `SELECT` | `SELECT` | `SELECT`, `UPDATE` | `SELECT` |
| `delivery_zones`, `campus_locations` | `SELECT` (active) | `SELECT` (active) | `SELECT` (active) | Full CRUD | `SELECT` (active) |
| `vendors`, `menu_*`, `item_option*` | `SELECT` (`is_active = true AND approval_status = 'approved'`) | `SELECT` own `vendor_id` (even while `pending`); `INSERT/UPDATE/DELETE` own store/menu drafts (guarded columns locked); create via `apply_as_vendor` RPC | `SELECT` (active & approved) | Full CRUD | `SELECT` (active & approved) |
| `vendor_staff` | None | `SELECT` own `vendor_id`; `owner` can `INSERT/UPDATE/DELETE` `manager`/`staff` on own `vendor_id` *(Agent call)* | None | Full CRUD | None |
| `profiles` | `SELECT`/`UPDATE` own (non-role fields) | `SELECT`/`UPDATE` own (non-role fields) | `SELECT`/`UPDATE` own (non-role fields) | `SELECT` all; role updates via RPC | None |
| `rider_profiles` | None (tracking uses minimal RPC/order view) | None | `SELECT` own (including `pending`/`rejected`); apply via `apply_as_rider` RPC; `UPDATE` own (`is_online` when approved, `current_lat`, `current_lng`, `last_location_at` only) | `SELECT`, `UPDATE` approval/limits | None |
| `orders` | `SELECT` own; mutations via RPC only | `SELECT` own `vendor_id` (approved stores only); mutations via RPC only | `SELECT` assigned `rider_id = uid` OR open pool (`fulfillment_mode = 'delivery' AND rider_id IS NULL AND status IN ('preparing', 'ready_for_pickup')` when approved+online); mutations via RPC | `SELECT` all; mutations via RPC | None |
| `order_secrets` | `SELECT` own `order_id` (`delivery_code`) | **None** | **None** | `SELECT` all | None |
| `order_items`, `order_item_options`, `order_events` | `SELECT` for own orders | `SELECT` for own vendor's orders | `SELECT` for assigned/open-pool orders | `SELECT` all | None |
| `order_messages` | `SELECT` for own orders; send via `send_order_message` RPC | **None** | `SELECT` for assigned `rider_id = uid` only (never open pool); send via `send_order_message` RPC | `SELECT` all; send via `send_order_message` RPC | None |
| `payments` | `SELECT` own | None | None | `SELECT` all | None |
| `rider_cash_ledger`, `rider_payout_ledger` | None | None | `SELECT` own | `SELECT` all; writes via RPC | None |
| `vendor_payout_ledger` | None | `SELECT` own `vendor_id` | None | `SELECT` all; writes via RPC | None |
| `favorites`, `reviews` | Full own (`favorites`); `SELECT` all + `INSERT` own delivered `reviews` | `SELECT` `reviews` | `SELECT` `reviews` | Full | `SELECT` `reviews` |

> **Note:** Direct client `INSERT`, `UPDATE`, and `DELETE` are revoked/blocked by RLS on `orders`, `order_secrets`, `order_items`, `order_item_options`, `order_events`, `order_messages`, `payments`, and all three ledger tables, as well as `INSERT` on `vendors` and `rider_profiles` (applications go through `apply_as_vendor` / `apply_as_rider` RPCs so approval fields cannot be spoofed).

---

## 7. Order State Machine, Pricing Rules & Postgres RPCs

### Order Lifecycle State Machine

```text
[MoMo] ──create_order──▶ pending_payment ──(Paystack webhook/verify success)──▶ placed
                               │                                                  │
                        (webhook failed)                                    (customer cancel)
                               ▼                                                  ▼
                         payment_failed ──(retry paystack-initialize)──▶       cancelled

[COD]  ──create_order──────────────────────────────────────────────────────────▶ placed

placed ──(vendor reject / admin cancel / customer cancel)──────────────────────▶ cancelled
  │
(vendor accept)
  ▼
accepted ──▶ preparing ──▶ ready_for_pickup
  │             │            │            │
  │             │ [pickup + customer code] │ [delivery: rider claims in preparing/ready_for_pickup,
  ▼             ▼            ▼            │  then picks up when ready_for_pickup]
cancelled ◀──(vendor_cancel / admin_cancel) ▼
                         delivered ◀── picked_up
                                    (customer code + photo)
```

- **Customer UI Stepper Mapping** (matching the Order Tracking mockup):
  - `placed` → **Placed**
  - `accepted` → **Accepted**
  - `preparing`, `ready_for_pickup` → **Preparing**
  - `picked_up` → **On the way**
  - `delivered` → **Delivered**

### Server-Side Pricing & Validation Rules (`create_order`)
1. Caller must be authenticated (`auth.uid()` — any active account regardless of `role` may place an order as a customer *(Agent call)*); `vendor` must be `is_active = true AND is_open = true`; and the customer must have a non-empty `phone` on `profiles` (or pass `p_contact_phone`, which saves to `profiles.phone`) *(Agent call)*.
2. If `fulfillment_mode = 'delivery'`: `campus_location_id` is required and active; `delivery_fee_pesewas` comes from its `delivery_zones.delivery_fee_pesewas`. If `'pickup'`: `delivery_fee_pesewas = 0`, `rider_payout_pesewas = 0`.
3. Every item in `items[]` must belong to the target `vendor_id` and have `is_available = true`, with `quantity >= 1`.
4. Every option group on each item is validated against `min_select` / `max_select` (and `is_required`); every selected option must belong to that item's option groups and have `is_available = true`.
5. `subtotal_pesewas = SUM((menu_items.price_pesewas + SUM(option.price_delta_pesewas)) * quantity)`. Enforce `subtotal_pesewas >= vendors.min_order_pesewas`.
6. `service_fee_pesewas = platform_settings.service_fee_pesewas`.
7. `total_pesewas = subtotal_pesewas + delivery_fee_pesewas + service_fee_pesewas`.
8. If `payment_method = 'cod'`: enforce `total_pesewas <= platform_settings.max_cod_order_pesewas` (`10000` pesewas = GH₵ 100). Set `status = 'placed'`, `payment_status = 'pending'`.
9. If `payment_method = 'momo'`: set `status = 'pending_payment'`, `payment_status = 'pending'`.
10. Financial splits frozen on the order row:
    - `commission_bps = COALESCE(vendors.commission_bps, platform_settings.default_commission_bps)`
    - `commission_pesewas = ROUND(subtotal_pesewas * commission_bps / 10000.0)::integer` *(Agent call: rounded to nearest pesewa)*
    - `vendor_net_pesewas = subtotal_pesewas - commission_pesewas`
    - `rider_payout_pesewas = CASE WHEN fulfillment_mode = 'delivery' THEN ROUND(delivery_fee_pesewas * platform_settings.rider_pay_share_bps / 10000.0)::integer ELSE 0 END`
11. Generate a 4-digit random `delivery_code` (`LPAD(floor(random() * 10000)::int::text, 4, '0')`) and insert into `order_secrets`. *(Note: Use `pgcrypto` `gen_random_bytes` or `floor(random() * 10000)` inside RPC.)*

### Postgres RPC Contracts

All RPCs validate `auth.uid()` and caller role, execute atomically in a transaction, append to `order_events` (for order lifecycle mutations), and raise structured Postgres error codes/messages on invalid transitions.

1. **Onboarding RPCs:**
   - **`apply_as_rider(p_vehicle_type, p_plate_number, p_phone)`** *(Any authenticated user)*
     - Creates (or resets from `'rejected'`) a `rider_profiles` row with `approval_status = 'pending'`, `is_approved = false`, `is_online = false`, and updates `profiles.phone` if provided. Does **not** elevate `profiles.role` until admin approval.
   - **`apply_as_vendor(p_name, p_slug, p_description, p_category_tags, p_campus_location_id, p_address_notes, p_phone)`** *(Any authenticated user)*
     - Creates a `vendors` row with `approval_status = 'pending'`, `is_active = false`, `is_open = false`, inserts the caller as `'owner'` in `vendor_staff`, and updates `profiles.phone` if provided. Does **not** elevate `profiles.role` until admin approval.
2. **`create_order(p_vendor_id, p_fulfillment_mode, p_payment_method, p_campus_location_id, p_delivery_notes, p_contact_phone, p_items jsonb)`** *(Any authenticated user)*
   - Ensures caller has a `profiles.phone` (updates it if `p_contact_phone` is passed). Returns `{ order_id, order_code, total_pesewas, status, payment_method }`.
3. **`customer_cancel_order(p_order_id, p_reason text)`** *(Customer)*
   - Allowed only while `status IN ('pending_payment', 'payment_failed', 'placed')`. If `payment_method = 'momo' AND payment_status = 'paid'`, sets `payment_status = 'refund_pending'`. Once a vendor accepts (`accepted` or later), only vendor/admin cancellation is permitted.
4. **`vendor_respond_order(p_order_id, p_accept boolean, p_reason text)`** *(Vendor staff)*
   - Transitions `placed -> accepted` (or `placed -> cancelled`). If `payment_method = 'momo' AND payment_status = 'paid'` on rejection, sets `payment_status = 'refund_pending'`.
5. **`vendor_update_order_status(p_order_id, p_next_status text)`** *(Vendor staff)*
   - Allows `accepted -> preparing` and `preparing -> ready_for_pickup`.
6. **`vendor_cancel_order(p_order_id, p_reason text)`** *(Vendor staff — Agent call)*
   - Allowed while `status IN ('accepted', 'preparing')` (before `ready_for_pickup`/`picked_up`). Unassigns any claimed `rider_id` (`NULL`), sets `status = 'cancelled'`, and if `payment_method = 'momo' AND payment_status = 'paid'`, sets `payment_status = 'refund_pending'`.
7. **`claim_delivery_job(p_order_id)`** *(Approved, online Rider)*
   - Locks the rider's `rider_profiles` row and the target `orders` row with `FOR UPDATE SKIP LOCKED`.
   - Fails if: rider not approved/online; rider already has an active delivery (`status IN ('accepted', 'preparing', 'ready_for_pickup', 'picked_up')`); order is `pickup`, already has a `rider_id`, or `status NOT IN ('preparing', 'ready_for_pickup')`; OR (`order.payment_method = 'cod' AND rider_profiles.cash_on_hand_pesewas >= platform_settings.rider_cash_limit_pesewas`).
   - Atomically sets `orders.rider_id = auth.uid()`.
8. **`rider_unclaim_delivery(p_order_id, p_reason text)`** *(Assigned Rider — Agent call)*
   - Allowed only when `rider_id = auth.uid()` AND `status IN ('preparing', 'ready_for_pickup')` (before `picked_up`). Resets `orders.rider_id = NULL` so another rider can claim it, and logs `order_events`.
9. **`rider_mark_picked_up(p_order_id)`** *(Assigned Rider)*
   - Requires `rider_id = auth.uid()` and `status = 'ready_for_pickup'`. Transitions to `picked_up`, sets `picked_up_at = now()`.
10. **`confirm_delivery(p_order_id, p_customer_code text, p_photo_path text)`** *(Assigned Rider for `delivery`; Vendor staff for `pickup`)*
    - Locks `orders` + `order_secrets`; rejects if `order_secrets.locked_at IS NOT NULL`.
    - Verifies `p_customer_code = order_secrets.delivery_code`. On wrong code: increments `order_secrets.failed_attempts`, and on the 5th failure sets `order_secrets.locked_at = now()` so an admin must resolve via `admin_confirm_delivery` *(Agent call)*.
    - For `delivery`: requires `status = 'picked_up'`, `rider_id = auth.uid()`, `p_photo_path` non-empty matching pattern `<order_id>/%`, **and** verifies the object exists in `storage.objects` (`bucket_id = 'delivery-proofs' AND name = p_photo_path AND owner = auth.uid()`).
    - For `pickup`: requires `status = 'ready_for_pickup'` and caller is `vendor_staff` for `order.vendor_id`. (`p_photo_path` is `NULL`).
    - Sets `status = 'delivered'`, `delivered_at = now()`, `delivery_photo_path = p_photo_path`, `order_secrets.verified_at = now()`.
    - Writes `vendor_payout_ledger` (`+vendor_net_pesewas`).
    - If `delivery`: writes `rider_payout_ledger` (`+rider_payout_pesewas`).
    - If `payment_method = 'cod'`: sets `payment_status = 'paid'`, appends `rider_cash_ledger` (`+total_pesewas`, `'cod_collected'`), and increments `rider_profiles.cash_on_hand_pesewas += total_pesewas`.
11. **`get_order_tracking_details(p_order_id)`** *(Customer/Admin)*
    - Returns safe rider summary (`first_name`, `phone`, `vehicle_type`, `current_lat`, `current_lng`, `last_location_at`) for the customer's active order without exposing `profiles` or `rider_profiles` broadly via RLS.
12. **`get_active_order_contact(p_order_id)`** *(Assigned Rider / Order's Vendor Staff — Agent call)*
    - Returns customer `first_name` and `phone` ONLY when the caller is `vendor_staff` for `order.vendor_id` (`status IN ('placed', 'accepted', 'preparing', 'ready_for_pickup', 'picked_up')`) OR the assigned `rider_id = auth.uid()` (never open-pool riders).
13. **`send_order_message(p_order_id, p_body text)`** *(Order's Customer, Assigned Rider, or Admin)*
    - Validates `fulfillment_mode = 'delivery'`, `rider_id IS NOT NULL`, and `status IN ('preparing', 'ready_for_pickup', 'picked_up')` *(Agent call: order chat becomes read-only once `delivered` or `cancelled`)*. Trims `p_body` (`1..1000` chars), derives `sender_role` server-side, and inserts into `order_messages`.
14. **Admin RPCs** *(Admin only — enforced via `private.is_admin()`)*:
    - `admin_review_vendor_application(p_vendor_id, p_decision text, p_reason text NULL)` — atomically sets `approval_status` (`'approved'` | `'rejected'`), sets `is_active = (p_decision = 'approved')`, records `reviewed_by`/`reviewed_at`/`rejection_reason`, and promotes the store owner's `profiles.role = 'vendor'` when approved.
    - `admin_review_rider_application(p_rider_id, p_decision text, p_reason text NULL)` — atomically sets `approval_status` (`'approved'` | `'rejected'`), `is_approved = (p_decision = 'approved')`, forces `is_online = false` on rejection/revocation, records `reviewed_by`/`reviewed_at`/`rejection_reason`, and promotes `profiles.role = 'rider'` when approved.
    - `admin_assign_rider(p_order_id, p_rider_id NULL, p_force boolean DEFAULT false)` — assigns, reassigns, or unassigns (`NULL`) a rider on active `delivery` orders (`placed..picked_up`); enforces active-job and COD cash limits unless `p_force = true`. *(Agent call)*
    - `admin_cancel_order(p_order_id, p_reason)` — cancels any non-delivered order; sets `payment_status = 'refund_pending'` if paid MoMo. Does not credit delivery/vendor earnings on cancellation. *(Agent call)*
    - `admin_confirm_delivery(p_order_id, p_reason)` — resolves PIN lockouts or photo disputes and posts the same ledger entries as `confirm_delivery`. *(Agent call)*
    - `admin_mark_order_refunded(p_order_id, p_refund_reference)` — transitions `payment_status` from `'refund_pending'` → `'refunded'` after out-of-band/Paystack refund. *(Agent call)*
    - `admin_record_cash_remittance(p_rider_id, p_amount_pesewas, p_note)` (inserts negative `rider_cash_ledger` row and decrements `rider_profiles.cash_on_hand_pesewas` atomically)
    - `admin_record_vendor_payout(p_vendor_id, p_amount_pesewas, p_note)`
    - `admin_record_rider_payout(p_rider_id, p_amount_pesewas, p_note)`
    - `admin_set_user_role(p_user_id, p_role, p_vendor_id NULL)`

---

## 8. Payments (Paystack MTN MoMo) & Thin Edge Functions

All Paystack communication uses `PAYSTACK_SECRET_KEY` stored exclusively in Supabase Edge Function secrets.

### 1. `paystack-initialize` *(JWT verified)*
- **Input:** `{ order_id }`
- **Flow:**
  1. Verify caller owns `order_id`, `payment_method = 'momo'`, and `status IN ('pending_payment', 'payment_failed')`.
  2. Generate unique attempt reference `CHOW-<order_id>-<timestamp_or_seq>`.
  3. Insert row into `payments` (`status = 'initialized'`, `amount_pesewas = order.total_pesewas`, `currency = 'GHS'`).
  4. Call Paystack `POST https://api.paystack.co/transaction/initialize` with `{ email, amount: order.total_pesewas, currency: "GHS", reference, channels: ["mobile_money"], metadata: { order_id, order_code } }`.
  5. Save `authorization_url` / `access_code` on `payments` and return `{ authorization_url, access_code, reference }` to the Android client.
- **Note on email:** Paystack requires an `email` field. Phase 1 uses the authenticated user's email from `auth.users` directly (since Phase 1 is email/password auth only; phone OTP fallback is deferred).

### 2. `paystack-webhook` *(`verify_jwt = false`, HMAC-SHA512 verified)*
- **Flow:**
  1. Read raw request body; compute HMAC-SHA512 using `PAYSTACK_SECRET_KEY` and compare in constant time against `x-paystack-signature`. Reject non-matching requests with `401`.
  2. Parse event.
  3. On `charge.success`:
     - Extract `reference`, `amount`, `currency`.
     - Look up `payments` by `reference` using `service_role`.
     - Verify `currency === 'GHS'` and `amount === payment.amount_pesewas`. If mismatched, log anomaly and reject/flag without marking paid.
     - Invoke internal DB RPC `private_confirm_momo_payment(p_reference, p_payload)` which atomically (idempotently) transitions `payments.status = 'success'` (`WHERE status != 'success'`), sets `orders.payment_status = 'paid'`, transitions `orders.status` from `pending_payment` / `payment_failed` → `placed` (`placed_at = now()`), and records `order_events`. Duplicate webhook deliveries return `200 OK` with zero side effects.
  4. On `charge.failed`: idempotently mark `payments.status = 'failed'` and `orders.status = 'payment_failed'`, `orders.payment_status = 'failed'`.

### 3. `paystack-verify` *(JWT verified)*
- **Input:** `{ reference }`
- **Flow:** Fallback endpoint called by the customer app after returning from Paystack checkout in case the webhook is delayed. Verifies caller owns the payment, queries Paystack `GET /transaction/verify/:reference`, validates `status === 'success'`, `currency === 'GHS'`, and exact `amount`, then calls the same idempotent `private_confirm_momo_payment` RPC.

### Post-Payment Cancellation / Refunds
- If a paid MoMo order is rejected by a vendor or cancelled by an admin, `orders.payment_status` becomes `'refund_pending'` and an `order_events` entry is recorded for admin refund settlement in Phase 5.

---

## 9. Storage & Realtime

### Storage Buckets & Policies
1. **`public-assets`** *(Public read)*
   - Stores vendor logos/covers (`vendors/<vendor_id>/...`), menu item photos (`vendors/<vendor_id>/items/...`), and user avatars (`avatars/<user_id>/...`).
   - Public `SELECT` on bucket; `INSERT`/`SELECT`/`UPDATE`/`DELETE` restricted to matching `private.is_vendor_staff(<vendor_id>)`, owning user for `avatars/<uid>/...`, or `private.is_admin()`.
2. **`delivery-proofs`** *(Private)*
   - Stores rider delivery confirmation photos at `<order_id>/<uuid>.jpg`.
   - `INSERT` + `SELECT` + `UPDATE` (upsert requires all three) allowed for the rider assigned to `<order_id>` while `orders.status = 'picked_up'`.
   - `SELECT` allowed for the order's `customer_id` and `private.is_admin()`.

### Realtime Channels
- **Postgres Changes (RLS-enforced):**
  - Publish `orders` and `order_messages` (and `order_events` if needed) to `supabase_realtime`.
  - Customer listens to `orders` (`id=eq.<order_id>`) for instant tracking stepper updates and `order_messages` (`order_id=eq.<order_id>`) for live rider chat.
  - Vendor listens to `orders` (`vendor_id=eq.<vendor_id>`) for incoming orders.
  - Approved online Riders listen to `orders` for open-pool deliveries (`rider_id=is.null`) and their assigned order, plus `order_messages` (`order_id=eq.<order_id>`) for live customer chat.
- **Realtime Broadcast (ephemeral GPS):**
  - Channel `order-tracking:<order_id>` broadcasts `{ lat, lng, heading, timestamp }` every few seconds while `status = 'picked_up'`, avoiding high-frequency DB writes on every GPS tick.
  - Rider app also persists `rider_profiles.current_lat` / `current_lng` / `last_location_at` on a slower cadence (e.g., every 20–30 seconds) via standard authenticated `UPDATE`.

---

## 10. Verification & Testing Strategy (Exit Gate for Phase 1)

Phase 1 is **not complete** until all automated checks run and pass against a clean local Supabase stack (Docker):

1. **Database & Migration Cleanliness:**
   - `supabase db reset` applies all migrations and seed data cleanly from scratch with zero errors.
   - `supabase db advisors` (or equivalent lint/security checks) passes with zero critical/high security issues (no unindexed RLS columns, no exposed `SECURITY DEFINER` in `public`, RLS enabled on every `public` table).

2. **`pgTAP` Automated Test Suite (`supabase/tests/`):**
   - **RLS Isolation:**
     - `anon` can browse active vendors/menus/campus locations, cannot read profiles/orders/payments/ledgers.
     - `customer` cannot read other customers' orders, cannot read `vendor_payout_ledger` / `rider_cash_ledger`, cannot escalate own `role`, cannot `INSERT`/`UPDATE` `orders` directly.
     - `vendor` can edit only own store's menu, see only own store's orders, cannot read `order_secrets.delivery_code`.
     - `rider` sees only assigned orders or open-pool delivery orders when `is_approved = true AND is_online = true`; cannot read `order_secrets.delivery_code`; cannot approve self or alter `cash_on_hand_pesewas`.
     - `admin` has full administrative access via verified `private.is_admin()`.
   - **Self-Service Onboarding & Chat Isolation:**
     - `apply_as_vendor` / `apply_as_rider` create `'pending'` records without elevating `profiles.role`; pending vendors are hidden from customers/`anon` and cannot receive orders; pending riders cannot set `is_online = true` or claim delivery jobs until `admin_review_*_application` approves them.
     - `send_order_message` and `order_messages` `SELECT` succeed only for the order's customer, assigned rider, and admin while active (`preparing..picked_up`); open-pool riders and unrelated users are blocked, and chat becomes read-only once `delivered` or `cancelled`.
   - **Pricing & Validation:**
     - Server ignores client prices; option `min_select`/`max_select` enforced; vendor `min_order_pesewas` enforced; `pickup` forces `delivery_fee_pesewas = 0`; `cod` rejects totals `> 10000` pesewas.
   - **Dispatch Concurrency & COD Caps:**
     - Concurrent `claim_delivery_job` calls let only one rider claim an order; second rider gets clean conflict failure.
     - Rider with active delivery cannot claim a second job.
     - Rider with `cash_on_hand_pesewas >= 30000` is blocked from claiming `cod` orders but can still claim paid `momo` orders.
   - **Dual Confirmation & Ledgers:**
     - `confirm_delivery` rejects wrong PIN, rejects missing/unowned Storage proof photo on `delivery`, succeeds when both match, credits `vendor_payout_ledger` + `rider_payout_ledger`, and for `cod` updates `payment_status = 'paid'`, `rider_cash_ledger`, and `rider_profiles.cash_on_hand_pesewas`.
     - Pickup orders confirm with PIN only and create no rider payouts.

3. **Edge Function Tests (Deno):**
   - Rejects `paystack-webhook` with invalid/missing `x-paystack-signature`.
   - Rejects `charge.success` with mismatched `currency` or `amount_pesewas`.
   - Verifies duplicate `charge.success` webhooks are strictly idempotent.
   - Verifies `paystack-initialize` rejects unauthorized callers or non-`pending_payment` orders.

---

## 11. What's Left to the Builder

- Installing/verifying local Supabase CLI workflow (`npx supabase` via Node or Scoop/binary) alongside existing Docker Desktop.
- Structuring imperative SQL migration files (`supabase/migrations/...`) and replaceable Academic City placeholder seed data (`supabase/seed.sql`).
- Implementing Deno modules under `supabase/functions/` (`_shared/paystack.ts`, `paystack-initialize`, `paystack-webhook`, `paystack-verify`) and `supabase/config.toml` JWT settings.
- Writing the `pgTAP` and Deno test suites and verifying every item in Section 10.
