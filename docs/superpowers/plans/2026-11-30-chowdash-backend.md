# ChowDash Phase 1 Backend Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build and locally verify the complete Supabase backend for ChowDash (Academic City University campus food delivery): Postgres schema, 4-role RLS isolation, server-computed GH₵ pricing, Paystack MTN MoMo Edge Functions, atomic rider dispatch, dual delivery confirmation, and in-app order chat.

**Architecture:** Postgres-first Supabase backend where tables, Row-Level Security (RLS) policies, private `SECURITY DEFINER` helpers, and transactional PL/pgSQL RPCs enforce all role boundaries, pricing calculations, COD caps, atomic `FOR UPDATE SKIP LOCKED` dispatch, and financial ledgers. Three thin Deno Edge Functions handle only Paystack MTN MoMo initialization, HMAC-SHA512 webhook verification, and fallback transaction verification via `service_role`-restricted RPCs.

**Tech Stack:** Supabase CLI (local Docker Postgres 15+, GoTrue Auth, PostgREST, Realtime, Storage), PL/pgSQL, `pgTAP`, Deno / TypeScript (Supabase Edge Functions), Paystack GHS Mobile Money API, `npm` (Windows PowerShell).

**Spec:** `docs/superpowers/specs/2026-11-30-chowdash-backend-design.md`

---

## Global Constraints

- Currency is `GHS` (GH₵) only; all monetary values are integer pesewas (`100 pesewas = GH₵ 1.00`, `>= 0` except signed ledger entries).
- Default `platform_settings` (singleton row `id = 1`): `default_commission_bps = 1500`, `service_fee_pesewas = 200`, `rider_pay_share_bps = 8000`, `max_cod_order_pesewas = 10000`, `rider_cash_limit_pesewas = 30000`, `currency = 'GHS'`.
- Default `delivery_zones`: `on_campus` (`500`), `near_environs` (`1000`), `outer_environs` (`1500`).
- Phase 1 auth is email/password only (no school email or student ID gating; Phone OTP deferred).
- RLS enabled on every `public` table; never use `user_metadata` or deprecated `auth.role()`; wrap `auth.uid()` in `(select auth.uid())`; target `TO authenticated` / `TO anon`; all `UPDATE` policies include both `USING` and `WITH CHECK` plus a matching `SELECT` policy.
- Private `SECURITY DEFINER` helpers live exclusively in unexposed schema `private` (excluded from PostgREST `db_schemas`), use `SET search_path = ''`, check `(select auth.uid())`, and revoke `EXECUTE` from `PUBLIC` and `anon`.
- Direct client `INSERT`/`UPDATE`/`DELETE` are blocked on `orders`, `order_secrets`, `order_items`, `order_item_options`, `order_events`, `order_messages`, `payments`, and all 3 ledger tables; direct client `INSERT` is blocked on `vendors` and `rider_profiles`.
- Domain table PKs use `bigint GENERATED ALWAYS AS IDENTITY`; `profiles.id` and `rider_profiles.user_id` use `uuid` referencing `auth.users(id)` / `profiles(id)`.
- `food-delivery/` remains untouched and git-ignored as a read-only reference folder; all ChowDash code lives at the repo root (`supabase/`, `docs/`, etc.).

---

## Review Focus

1. **Role self-escalation via Auth metadata or profile update:** Signing up with `raw_user_meta_data = '{"role":"admin"}'` or updating `profiles.role`/`is_active` must leave the user as `'customer'` and fail on privileged update (pinned in Task 2).
2. **Cross-vendor / foreign-item option injection at checkout:** Submitting an `option_id` belonging to another menu item or an unavailable/unapproved vendor's item must be rejected by `create_order` (pinned in Task 5).
3. **COD cap & exact boundary precision:** COD orders of `10000` pesewas succeed while `10001` pesewas fail; MoMo orders over `10000` pesewas succeed (pinned in Task 5).
4. **Forged delivery proof path & negative cash-on-hand remittance:** `confirm_delivery` must reject a `p_photo_path` owned by another user or under a different `<order_id>/` prefix, and `admin_record_cash_remittance` must reject amounts exceeding `rider_profiles.cash_on_hand_pesewas` (pinned in Task 6).
5. **Post-unclaim / post-reassignment chat & contact leakage:** Once a rider unclaims or is reassigned off an order, they must immediately lose `SELECT`/`send_order_message` access to `order_messages` and `get_active_order_contact` for that order (pinned in Task 7).

---

## File Structure

| File | Responsibility |
|---|---|
| `.gitignore` | Ignores `food-delivery/`, `.env*`, `node_modules/`, `supabase/.temp/` |
| `package.json`, `package-lock.json` | Pins `supabase` CLI devDependency and defines `db:*` / `test:*` npm scripts |
| `supabase/config.toml` | Local Supabase config (`db_schemas`, email auth, `verify_jwt = false` on `paystack-webhook`) |
| `supabase/migrations/20261130000100_init_private_schema_and_helpers.sql` | `private` schema, `pgcrypto` extension, shared `private.set_updated_at()` trigger |
| `supabase/migrations/20261130000200_core_settings_zones_profiles.sql` | `platform_settings`, `delivery_zones`, `campus_locations`, `profiles`, auth triggers, role helpers, RLS |
| `supabase/migrations/20261130000300_vendors_riders_onboarding.sql` | `vendors`, `vendor_staff`, `rider_profiles`, onboarding & review RPCs, RLS |
| `supabase/migrations/20261130000400_catalog_and_favorites.sql` | `menu_categories`, `menu_items`, `item_option_groups`, `item_options`, `favorites`, RLS |
| `supabase/migrations/20261130000500_orders_pricing_lifecycle.sql` | `orders`, `order_secrets`, `order_items`, `order_item_options`, `order_events`, `payments`, `reviews`, pricing/lifecycle/payment RPCs, RLS |
| `supabase/migrations/20261130000600_dispatch_ledgers_storage_confirmation.sql` | 3 ledger tables, Storage buckets & policies, atomic dispatch, dual confirmation & admin settlement RPCs |
| `supabase/migrations/20261130000700_order_chat_and_realtime.sql` | `order_messages`, `send_order_message`, `supabase_realtime` publication |
| `supabase/tests/00_smoke.test.sql` .. `06_order_chat_realtime.test.sql` | `pgTAP` suites verifying schema, RLS isolation, concurrency, pricing, ledgers, and chat |
| `supabase/functions/_shared/paystack.ts` | Paystack HTTP client, HMAC-SHA512 signature verifier, and payload validators |
| `supabase/functions/paystack-initialize/index.ts` | JWT-authenticated Paystack MTN MoMo checkout initialization endpoint |
| `supabase/functions/paystack-webhook/index.ts` | HMAC-verified webhook handler for `charge.success` / `charge.failed` |
| `supabase/functions/paystack-verify/index.ts` | JWT-authenticated fallback verification endpoint calling Paystack `/transaction/verify` |
| `supabase/functions/_shared/paystack_test.ts`, `supabase/functions/paystack_handlers_test.ts` | Deno unit & handler tests with mocked Paystack/Supabase clients |
| `supabase/seed.sql` | Replaceable Academic City University placeholder locations, 3 sample stores/menus, and local dev users |

---

### Task 1: Repo Initialization, Local Supabase Workspace & Helper Schema

**Files:**
- Create: `.gitignore`
- Create: `package.json`
- Create: `supabase/config.toml`
- Create: `supabase/migrations/20261130000100_init_private_schema_and_helpers.sql`
- Test: `supabase/tests/00_smoke.test.sql`

**Interfaces:**
- Consumes: Docker Desktop engine running locally; Node/npm.
- Produces: `private` schema, `extensions.pgcrypto`, `private.set_updated_at() RETURNS trigger`, `supabase/tests/` `pgTAP` runner.

- [ ] **Step 1: Initialize git, `.gitignore`, and npm workspace with pinned Supabase CLI**
  Initialize git (`git init -b main`) if `.git` does not exist at repo root. Create `.gitignore` ignoring `food-delivery/`, `node_modules/`, `.env`, `.env.*`, `supabase/.temp/`, `supabase/.branches/`. Create `package.json` with scripts (`"supa": "supabase"`, `"db:reset": "supabase db reset"`, `"db:test": "supabase test db"`, `"db:advisors": "supabase db advisors"`) and install `supabase` devDependency (`npm install --save-dev supabase --save-exact`).

- [ ] **Step 2: Initialize Supabase config and set Phase 1 settings**
  Run `npx supabase init`. Edit `supabase/config.toml` to ensure:
  - `[api] schemas = ["public", "graphql_public"]` (`private` is NOT exposed)
  - `[auth] enable_signup = true`
  - `[auth.email] enable_signup = true`, `enable_confirmations = false` (local dev/MVP frictionless email+password)
  - `[auth.sms] enable_signup = false`
  - `[functions.paystack-webhook] verify_jwt = false`
  - `[functions.paystack-initialize] verify_jwt = true`
  - `[functions.paystack-verify] verify_jwt = true`

- [ ] **Step 3: Write the failing smoke test in `supabase/tests/00_smoke.test.sql`**

```sql
BEGIN;
SELECT plan(3);
SELECT has_schema('private', 'private schema exists');
SELECT has_extension('pgcrypto', 'pgcrypto extension installed');
SELECT has_function('private', 'set_updated_at', 'shared updated_at trigger exists');
SELECT * FROM finish();
ROLLBACK;
```

- [ ] **Step 4: Start local Supabase and run smoke test to verify it fails**
  Prerequisite: ensure Docker Desktop is running (`docker info`).
  Run: `npx supabase start` then `npx supabase test db`
  Expected: FAIL on `00_smoke.test.sql` (`private` schema / `set_updated_at` missing).

- [ ] **Step 5: Implement `supabase/migrations/20261130000100_init_private_schema_and_helpers.sql`**
  Create schema `private` (revoke all on schema `private` from `PUBLIC`, `anon`), ensure `CREATE EXTENSION IF NOT EXISTS pgcrypto WITH SCHEMA extensions;`, and create `private.set_updated_at()` setting `NEW.updated_at = now(); RETURN NEW;` (`SECURITY INVOKER SET search_path = ''`).

- [ ] **Step 6: Apply migration and verify smoke test passes**
  Run: `npx supabase db reset` then `npx supabase test db`
  Expected: PASS (3/3 assertions).

- [ ] **Step 7: Commit**
  ```powershell
  git add .gitignore package.json package-lock.json supabase/config.toml supabase/migrations/20261130000100_init_private_schema_and_helpers.sql supabase/tests/00_smoke.test.sql
  git commit -m "chore: initialize supabase workspace and private helper schema"
  ```

---

### Task 2: Platform Settings, Delivery Zones, Campus Locations & Profiles + Role RLS

**Files:**
- Create: `supabase/migrations/20261130000200_core_settings_zones_profiles.sql`
- Test: `supabase/tests/01_core_profiles_rls.test.sql`

**Interfaces:**
- Consumes: `private` schema and `private.set_updated_at()` from Task 1.
- Produces:
  - Tables: `public.platform_settings`, `public.delivery_zones`, `public.campus_locations`, `public.profiles`
  - Functions: `private.current_user_role() RETURNS text`, `private.is_admin() RETURNS boolean`, `private.is_approved_rider() RETURNS boolean` (all `SECURITY DEFINER SET search_path = ''`, granted to `authenticated`, revoked from `PUBLIC` & `anon`)

- [ ] **Step 1: Write the failing test `supabase/tests/01_core_profiles_rls.test.sql`**
  Include `pgTAP` assertions testing:
  - `platform_settings` singleton row `id = 1` defaults (`1500`, `200`, `8000`, `10000`, `30000`, `'GHS'`) and `delivery_zones` (`on_campus = 500`, `near_environs = 1000`, `outer_environs = 1500`).
  - **Review Focus #1 (Role self-escalation):** inserting into `auth.users` with `raw_user_meta_data = '{"role":"admin"}'` creates `profiles` with `role = 'customer'`; `authenticated` user updating own `profiles.role` to `'admin'` or `is_active` to `false` raises `42501` / permission error, while updating `full_name`, `phone`, `default_location_id` succeeds.
  - `anon` can `SELECT` active `delivery_zones` and `campus_locations` but gets 0 rows / denied on `profiles`; `authenticated` user cannot `SELECT` another user's `profiles` row; `admin` can `SELECT` all `profiles` and `UPDATE` `platform_settings`.

- [ ] **Step 2: Run test to verify it fails**
  Run: `npx supabase test db`
  Expected: FAIL (`relation "public.platform_settings" does not exist`).

- [ ] **Step 3: Implement `supabase/migrations/20261130000200_core_settings_zones_profiles.sql`**
  - Create `platform_settings` (`id integer PRIMARY KEY DEFAULT 1 CHECK (id = 1)` + spec defaults), `delivery_zones`, `campus_locations` (`location_type IN ('hostel', 'hall', 'gate', 'academic_block', 'landmark')`), and `profiles` (`role IN ('customer', 'vendor', 'rider', 'admin') DEFAULT 'customer'`).
  - Insert default singleton `platform_settings` row and the 3 default `delivery_zones` rows inside the migration so pricing RPCs always have valid configuration even on an unseeded DB.
  - Add `handle_new_user()` trigger (`AFTER INSERT ON auth.users`, `SECURITY DEFINER SET search_path = ''`) inserting `profiles(id, full_name, role)` with `role = 'customer'` always.
  - Add `guard_profile_columns()` `BEFORE UPDATE` trigger blocking changes to `role` or `is_active` unless `current_user = 'postgres'` or `private.is_admin()` (using `current_setting('role', true)` / session checks so `pgTAP` admin tests and `postgres` migrations work cleanly).
  - Add `private.current_user_role()`, `private.is_admin()`, `private.is_approved_rider()` (note: `is_approved_rider` can check `profiles.role = 'rider'` initially and be tightened with `rider_profiles.is_approved` in Task 3).
  - Enable RLS on all 4 tables, add `TO anon` / `TO authenticated` policies wrapping `(select auth.uid())`, and index `campus_locations(zone_id)` and `profiles(default_location_id)`.

- [ ] **Step 4: Apply migration and verify test passes**
  Run: `npx supabase db reset` then `npx supabase test db`
  Expected: PASS on `00_smoke.test.sql` and `01_core_profiles_rls.test.sql`.

- [ ] **Step 5: Commit**
  ```powershell
  git add supabase/migrations/20261130000200_core_settings_zones_profiles.sql supabase/tests/01_core_profiles_rls.test.sql
  git commit -m "feat: add platform settings, campus zones/locations, profiles, and role RLS"
  ```

---

### Task 3: Vendors, Staff, Rider Profiles & Self-Service Onboarding RPCs

**Files:**
- Create: `supabase/migrations/20261130000300_vendors_riders_onboarding.sql`
- Test: `supabase/tests/02_onboarding_rls.test.sql`

**Interfaces:**
- Consumes: `public.profiles`, `public.campus_locations`, `private.is_admin()`, `private.set_updated_at()` from Task 2.
- Produces:
  - Tables: `public.vendors`, `public.vendor_staff`, `public.rider_profiles`
  - Functions: `private.is_vendor_staff(p_vendor_id bigint)`, `private.is_vendor_owner(p_vendor_id bigint)`
  - RPCs:
    - `public.apply_as_rider(p_vehicle_type text, p_plate_number text, p_phone text) RETURNS public.rider_profiles`
    - `public.apply_as_vendor(p_name text, p_slug text, p_description text, p_category_tags text[], p_campus_location_id bigint, p_address_notes text, p_phone text) RETURNS public.vendors`
    - `public.admin_review_rider_application(p_rider_id uuid, p_decision text, p_reason text DEFAULT NULL) RETURNS public.rider_profiles`
    - `public.admin_review_vendor_application(p_vendor_id bigint, p_decision text, p_reason text DEFAULT NULL) RETURNS public.vendors`
    - `public.admin_set_user_role(p_user_id uuid, p_role text, p_vendor_id bigint DEFAULT NULL) RETURNS public.profiles`

- [ ] **Step 1: Write the failing test `supabase/tests/02_onboarding_rls.test.sql`**
  Assert:
  - Direct `INSERT` into `vendors` or `rider_profiles` by an authenticated customer is blocked by RLS.
  - `apply_as_rider('motorbike', 'GR-1234-26', '0240000001')` creates `rider_profiles` with `approval_status = 'pending'`, `is_approved = false`, leaves `profiles.role = 'customer'`, and fails if the user tries to set `is_online = true` or `is_approved = true` or `cash_on_hand_pesewas = 5000`.
  - `apply_as_vendor(...)` creates `vendors` with `approval_status = 'pending'`, `is_active = false`, inserts caller as `'owner'` in `vendor_staff`, leaves `profiles.role = 'customer'`, and hides the pending vendor from `anon` and other customers while allowing the owner to `SELECT` it.
  - `admin_review_rider_application` (`'approved'`) flips `is_approved = true` and `profiles.role = 'rider'`, allowing `is_online = true`; `'rejected'` flips `is_online = false` and allows resubmission via `apply_as_rider`.
  - `admin_review_vendor_application` (`'approved'`) flips `is_active = true` and promotes the owner's `profiles.role = 'vendor'`.
  - Vendor `'owner'` can add/remove `'manager'`/`'staff'` in `vendor_staff` for their own store, while `'staff'` cannot add/remove co-workers or touch another vendor's staff.

- [ ] **Step 2: Run test to verify it fails**
  Run: `npx supabase test db`
  Expected: FAIL (`relation "public.vendors" does not exist`).

- [ ] **Step 3: Implement `supabase/migrations/20261130000300_vendors_riders_onboarding.sql`**
  - Create `vendors`, `vendor_staff`, `rider_profiles` with partial pending indexes (`vendors_pending_approval_idx`, `rider_profiles_pending_approval_idx`) and FK indexes.
  - Add `BEFORE UPDATE` guard triggers on `vendors` (locks `approval_status`, `reviewed_by`, `reviewed_at`, `rejection_reason`, `commission_bps`, `is_featured`, `is_active`, `rating_avg`, `rating_count` from non-admins) and `rider_profiles` (locks `approval_status`, `is_approved`, `reviewed_by`, `reviewed_at`, `rejection_reason`, `cash_on_hand_pesewas` from non-admins, and rejects `is_online = true` when `is_approved = false`).
  - Update `private.is_approved_rider()` to verify `profiles.role = 'rider' AND rider_profiles.is_approved = true`. Add `private.is_vendor_staff(bigint)` and `private.is_vendor_owner(bigint)`.
  - Implement RLS policies and all 5 onboarding/admin RPCs (`SECURITY DEFINER SET search_path = ''`, explicit `(select auth.uid())` & role guards).

- [ ] **Step 4: Apply migration and verify test passes**
  Run: `npx supabase db reset` then `npx supabase test db`
  Expected: PASS on `00..02` test suites.

- [ ] **Step 5: Commit**
  ```powershell
  git add supabase/migrations/20261130000300_vendors_riders_onboarding.sql supabase/tests/02_onboarding_rls.test.sql
  git commit -m "feat: add vendors, staff, rider profiles, and self-service onboarding RPCs"
  ```

---

### Task 4: Menu Catalog, Option Groups & Customer Favorites

**Files:**
- Create: `supabase/migrations/20261130000400_catalog_and_favorites.sql`
- Test: `supabase/tests/03_catalog_rls.test.sql`

**Interfaces:**
- Consumes: `public.vendors`, `public.profiles`, `private.is_admin()`, `private.is_vendor_staff(bigint)`, `private.set_updated_at()` from Tasks 1–3.
- Produces: Tables `public.menu_categories`, `public.menu_items`, `public.item_option_groups`, `public.item_options`, `public.favorites`.

- [ ] **Step 1: Write the failing test `supabase/tests/03_catalog_rls.test.sql`**
  Assert:
  - Staff of a `'pending'` vendor can create `menu_categories`, `menu_items`, `item_option_groups`, and `item_options` for their own store, while `anon` and customers cannot `SELECT` any items belonging to a `'pending'` or inactive vendor.
  - Once approved and `is_active = true`, `anon` and customers can `SELECT` the store's catalog; a second vendor's staff cannot `INSERT`/`UPDATE`/`DELETE` the first vendor's menu items or option groups.
  - `item_option_groups` rejects `max_select < min_select` or `max_select < 1`; `menu_items` rejects negative `price_pesewas`.
  - Customers can `INSERT`/`SELECT`/`DELETE` only their own `favorites`.

- [ ] **Step 2: Run test to verify it fails**
  Run: `npx supabase test db`
  Expected: FAIL (`relation "public.menu_categories" does not exist`).

- [ ] **Step 3: Implement `supabase/migrations/20261130000400_catalog_and_favorites.sql`**
  Create the 5 tables with FK indexes (`menu_categories(vendor_id)`, `menu_items(vendor_id, category_id)`, `item_option_groups(menu_item_id)`, `item_options(option_group_id)`), `set_updated_at` trigger on `menu_items`, and RLS policies scoped via `private.is_vendor_staff(...)` and `vendors.is_active = true AND vendors.approval_status = 'approved'`.

- [ ] **Step 4: Apply migration and verify test passes**
  Run: `npx supabase db reset` then `npx supabase test db`
  Expected: PASS on `00..03` test suites.

- [ ] **Step 5: Commit**
  ```powershell
  git add supabase/migrations/20261130000400_catalog_and_favorites.sql supabase/tests/03_catalog_rls.test.sql
  git commit -m "feat: add menu catalog, option groups, and favorites with RLS"
  ```

---

### Task 5: Orders, `order_secrets`, Reviews, Pricing Engine & Lifecycle RPCs

**Files:**
- Create: `supabase/migrations/20261130000500_orders_pricing_lifecycle.sql`
- Test: `supabase/tests/04_orders_pricing_lifecycle.test.sql`

**Interfaces:**
- Consumes: `platform_settings`, `delivery_zones`, `campus_locations`, `vendors`, `menu_items`, `item_option_groups`, `item_options`, `rider_profiles`, `private.*` helpers.
- Produces:
  - Tables: `public.orders`, `public.order_secrets`, `public.order_items`, `public.order_item_options`, `public.order_events`, `public.payments`, `public.reviews`
  - Customer/Vendor/Tracking RPCs:
    - `public.create_order(p_vendor_id bigint, p_fulfillment_mode text, p_payment_method text, p_campus_location_id bigint, p_delivery_notes text, p_contact_phone text, p_items jsonb) RETURNS jsonb`
    - `public.customer_cancel_order(p_order_id bigint, p_reason text DEFAULT NULL) RETURNS public.orders`
    - `public.vendor_respond_order(p_order_id bigint, p_accept boolean, p_reason text DEFAULT NULL) RETURNS public.orders`
    - `public.vendor_update_order_status(p_order_id bigint, p_next_status text) RETURNS public.orders`
    - `public.vendor_cancel_order(p_order_id bigint, p_reason text) RETURNS public.orders`
    - `public.get_order_tracking_details(p_order_id bigint) RETURNS jsonb`
    - `public.get_active_order_contact(p_order_id bigint) RETURNS jsonb`
  - Service-role-only Payment RPCs (callable by Edge Functions via `service_role`, revoked from `PUBLIC`, `anon`, `authenticated`):
    - `public.internal_confirm_momo_payment(p_reference text, p_payload jsonb) RETURNS public.orders`
    - `public.internal_fail_momo_payment(p_reference text, p_payload jsonb) RETURNS public.orders`

- [ ] **Step 1: Write the failing test `supabase/tests/04_orders_pricing_lifecycle.test.sql`**
  Assert:
  - **Server pricing & option validation:** `create_order` ignores client prices, sums `price_pesewas + option deltas`, enforces `min_select`/`max_select` and `vendors.min_order_pesewas`, sets `delivery_fee_pesewas = 0` & `rider_payout_pesewas = 0` on `'pickup'`, and computes `commission_pesewas = ROUND(subtotal * 0.15)` and `rider_payout_pesewas = ROUND(delivery_fee * 0.80)`.
  - **Review Focus #2 (Cross-vendor / foreign option injection):** passing an `option_id` belonging to another item or ordering from an unapproved/closed vendor raises an exception.
  - **Review Focus #3 (COD boundary precision):** COD order totaling `10000` pesewas succeeds with `status = 'placed'`; COD order totaling `10001` pesewas fails; MoMo order totaling `15000` pesewas succeeds with `status = 'pending_payment'`.
  - **Contact & secret isolation:** `create_order` rejects missing `p_contact_phone` when `profiles.phone` is blank; customer can read `order_secrets.delivery_code` for own order; vendor staff and riders get permission denied / 0 rows on `order_secrets`; `get_active_order_contact` succeeds for vendor staff on active order and fails for unrelated riders/users.
  - **Lifecycle & payment RPCs:** `internal_confirm_momo_payment` is idempotent (`pending_payment -> placed`, `payment_status = 'paid'`); `customer_cancel_order` on paid `placed` MoMo order sets `payment_status = 'refund_pending'` and fails once `accepted`; `vendor_respond_order` and `vendor_update_order_status` enforce valid transitions; `vendor_cancel_order` works in `accepted`/`preparing` and fails in `ready_for_pickup`.
  - **Direct client writes blocked:** direct `INSERT`/`UPDATE`/`DELETE` by authenticated users on `orders`, `order_secrets`, `order_items`, `order_events`, `payments` fail under RLS.
  - **Reviews:** customer can review only own `delivered` order once; trigger updates `vendors.rating_avg` and `rating_count`.

- [ ] **Step 2: Run test to verify it fails**
  Run: `npx supabase test db`
  Expected: FAIL (`relation "public.orders" does not exist`).

- [ ] **Step 3: Implement `supabase/migrations/20261130000500_orders_pricing_lifecycle.sql`**
  - Create sequence `order_code_seq` + `orders` (`CD-000001` format), `order_secrets`, `order_items`, `order_item_options`, `order_events`, `payments`, `reviews`.
  - Add all FK indexes, composite indexes (`orders_customer_created_idx`, `orders_vendor_status_created_idx`, `orders_rider_status_idx`), and partial open-dispatch index `orders_open_dispatch_idx`.
  - Enable RLS on all 7 tables with `SELECT`-only policies matching the spec's access matrix (no `SELECT` for vendors/riders on `order_secrets`; riders see open-pool `delivery` orders only when `private.is_approved_rider()` and `rider_profiles.is_online = true`).
  - Implement all 9 RPCs (`SECURITY DEFINER SET search_path = ''`); revoke `EXECUTE` on `internal_*` from `PUBLIC`, `anon`, `authenticated` and grant to `service_role`.

- [ ] **Step 4: Apply migration and verify test passes**
  Run: `npx supabase db reset` then `npx supabase test db`
  Expected: PASS on `00..04` test suites.

- [ ] **Step 5: Commit**
  ```powershell
  git add supabase/migrations/20261130000500_orders_pricing_lifecycle.sql supabase/tests/04_orders_pricing_lifecycle.test.sql
  git commit -m "feat: add orders, secrets, pricing engine, lifecycle RPCs, and reviews"
  ```

---

### Task 6: Financial Ledgers, Storage Proof Policies, Atomic Dispatch & Dual Confirmation

**Files:**
- Create: `supabase/migrations/20261130000600_dispatch_ledgers_storage_confirmation.sql`
- Test: `supabase/tests/05_dispatch_confirmation_ledgers.test.sql`

**Interfaces:**
- Consumes: `orders`, `order_secrets`, `order_events`, `rider_profiles`, `platform_settings`, `private.*` helpers from Tasks 2–5.
- Produces:
  - Tables: `public.rider_cash_ledger`, `public.vendor_payout_ledger`, `public.rider_payout_ledger`
  - Storage buckets & policies: `public-assets` (public read), `delivery-proofs` (private)
  - Rider & Admin RPCs:
    - `public.claim_delivery_job(p_order_id bigint) RETURNS public.orders`
    - `public.rider_unclaim_delivery(p_order_id bigint, p_reason text DEFAULT NULL) RETURNS public.orders`
    - `public.rider_mark_picked_up(p_order_id bigint) RETURNS public.orders`
    - `public.confirm_delivery(p_order_id bigint, p_customer_code text, p_photo_path text DEFAULT NULL) RETURNS public.orders`
    - `public.admin_assign_rider(p_order_id bigint, p_rider_id uuid DEFAULT NULL, p_force boolean DEFAULT false) RETURNS public.orders`
    - `public.admin_cancel_order(p_order_id bigint, p_reason text) RETURNS public.orders`
    - `public.admin_confirm_delivery(p_order_id bigint, p_reason text) RETURNS public.orders`
    - `public.admin_mark_order_refunded(p_order_id bigint, p_refund_reference text) RETURNS public.orders`
    - `public.admin_record_cash_remittance(p_rider_id uuid, p_amount_pesewas integer, p_note text DEFAULT NULL) RETURNS public.rider_cash_ledger`
    - `public.admin_record_vendor_payout(p_vendor_id bigint, p_amount_pesewas integer, p_note text DEFAULT NULL) RETURNS public.vendor_payout_ledger`
    - `public.admin_record_rider_payout(p_rider_id uuid, p_amount_pesewas integer, p_note text DEFAULT NULL) RETURNS public.rider_payout_ledger`

- [ ] **Step 1: Write the failing test `supabase/tests/05_dispatch_confirmation_ledgers.test.sql`**
  Assert:
  - **Atomic claim & active-job cap:** `claim_delivery_job` succeeds in `preparing`/`ready_for_pickup`; claiming an already-claimed order or claiming a second order while holding one fails; `rider_unclaim_delivery` releases `rider_id = NULL` in `ready_for_pickup` and fails once `picked_up`.
  - **COD cash limit:** Rider with `cash_on_hand_pesewas = 30000` is blocked from claiming a `cod` job via `claim_delivery_job`, yet can still claim a paid `momo` job.
  - **Dual confirmation & Review Focus #4:**
    - `confirm_delivery` rejects wrong PIN and locks `order_secrets.locked_at` on the 5th wrong attempt; `admin_confirm_delivery` resolves the lockout and credits ledgers.
    - `confirm_delivery` on `delivery` rejects missing `p_photo_path`, rejects a path outside `<order_id>/%`, and rejects a `storage.objects` row owned by a different user; succeeds when valid Storage proof object + PIN match, posting `+vendor_net_pesewas` to `vendor_payout_ledger`, `+rider_payout_pesewas` to `rider_payout_ledger`, and (for COD) setting `payment_status = 'paid'`, inserting `+total_pesewas` into `rider_cash_ledger`, and incrementing `rider_profiles.cash_on_hand_pesewas`.
    - `confirm_delivery` on `pickup` by vendor staff requires PIN only (`p_photo_path IS NULL`), credits `vendor_payout_ledger`, and writes no rider ledger row.
  - **Admin remittances & overrides (Review Focus #4):** `admin_record_cash_remittance` rejects `p_amount_pesewas <= 0` or `> cash_on_hand_pesewas`, and properly decrements `cash_on_hand_pesewas` when valid; `admin_assign_rider(..., NULL)` unassigns and `admin_mark_order_refunded` moves `refund_pending -> refunded`.
  - **Storage RLS:** `delivery-proofs` allows `INSERT`/`SELECT`/`UPDATE` for assigned rider on `<order_id>/...` when `picked_up`, allows `SELECT` for customer & admin, and blocks unrelated users.

- [ ] **Step 2: Run test to verify it fails**
  Run: `npx supabase test db`
  Expected: FAIL (`relation "public.rider_cash_ledger" does not exist`).

- [ ] **Step 3: Implement `supabase/migrations/20261130000600_dispatch_ledgers_storage_confirmation.sql`**
  - Create the 3 ledger tables with indexes and `SELECT`-only RLS (rider own, vendor own, admin all).
  - Insert buckets `'public-assets'` (`public = true`) and `'delivery-proofs'` (`public = false`) into `storage.buckets` (`ON CONFLICT DO NOTHING`) and create `storage.objects` RLS policies (`INSERT` + `SELECT` + `UPDATE` on `delivery-proofs` for assigned rider; `SELECT` for customer & admin; `public-assets` scoped to `vendors/<vendor_id>/...` and `avatars/<uid>/...`).
  - Note: Verify `storage.objects` ownership column (`owner` vs `owner_id`) against local Docker Postgres during Step 4 so `confirm_delivery` checks ownership accurately.
  - Implement all 11 dispatch, confirmation, and admin RPCs (`FOR UPDATE SKIP LOCKED` inside `claim_delivery_job`).

- [ ] **Step 4: Apply migration and verify test passes**
  Run: `npx supabase db reset` then `npx supabase test db`
  Expected: PASS on `00..05` test suites.

- [ ] **Step 5: Commit**
  ```powershell
  git add supabase/migrations/20261130000600_dispatch_ledgers_storage_confirmation.sql supabase/tests/05_dispatch_confirmation_ledgers.test.sql
  git commit -m "feat: add financial ledgers, storage proofs, atomic dispatch, and dual confirmation"
  ```

---

### Task 7: In-App Order Chat (`order_messages`) & Realtime Publication

**Files:**
- Create: `supabase/migrations/20261130000700_order_chat_and_realtime.sql`
- Test: `supabase/tests/06_order_chat_realtime.test.sql`

**Interfaces:**
- Consumes: `orders`, `profiles`, `private.is_admin()` from Tasks 2 & 5.
- Produces: Table `public.order_messages`, RPC `public.send_order_message(p_order_id bigint, p_body text) RETURNS public.order_messages`, `supabase_realtime` publication entries for `orders` & `order_messages`.

- [ ] **Step 1: Write the failing test `supabase/tests/06_order_chat_realtime.test.sql`**
  Assert:
  - Customer and assigned rider can send (`send_order_message`) and `SELECT` messages while `fulfillment_mode = 'delivery'`, `rider_id IS NOT NULL`, and `status IN ('preparing', 'ready_for_pickup', 'picked_up')`.
  - Vendor staff, unrelated customers, and un-assigned open-pool riders cannot `SELECT` or send messages on the order.
  - **Review Focus #5:** After `rider_unclaim_delivery` or `admin_assign_rider` reassigns the order to a second rider, the first rider immediately loses both `SELECT` access on `order_messages` and `send_order_message` / `get_active_order_contact` access.
  - Once the order transitions to `delivered` or `cancelled`, `send_order_message` fails (read-only), while customer/assigned rider/admin can still `SELECT` message history.
  - Both `public.orders` and `public.order_messages` are present in `pg_publication_tables` for `supabase_realtime`.

- [ ] **Step 2: Run test to verify it fails**
  Run: `npx supabase test db`
  Expected: FAIL (`relation "public.order_messages" does not exist`).

- [ ] **Step 3: Implement `supabase/migrations/20261130000700_order_chat_and_realtime.sql`**
  Create `order_messages`, composite index `order_messages_order_created_idx`, RLS `SELECT` policies (customer own, assigned `rider_id = (select auth.uid())`, admin all; direct client writes blocked), `send_order_message` RPC (`SECURITY DEFINER SET search_path = ''`), and `ALTER PUBLICATION supabase_realtime ADD TABLE public.orders, public.order_messages;`.

- [ ] **Step 4: Apply migration and verify test passes**
  Run: `npx supabase db reset` then `npx supabase test db`
  Expected: PASS on `00..06` test suites.

- [ ] **Step 5: Commit**
  ```powershell
  git add supabase/migrations/20261130000700_order_chat_and_realtime.sql supabase/tests/06_order_chat_realtime.test.sql
  git commit -m "feat: add in-app order chat and supabase_realtime publication"
  ```

---

### Task 8: Paystack MTN MoMo Edge Functions & Deno Test Suite

**Files:**
- Create: `supabase/functions/_shared/paystack.ts`
- Create: `supabase/functions/paystack-initialize/index.ts`
- Create: `supabase/functions/paystack-webhook/index.ts`
- Create: `supabase/functions/paystack-verify/index.ts`
- Test: `supabase/functions/_shared/paystack_test.ts`
- Test: `supabase/functions/paystack_handlers_test.ts`

**Interfaces:**
- Consumes: `orders`, `payments`, `public.internal_confirm_momo_payment(text, jsonb)`, `public.internal_fail_momo_payment(text, jsonb)` from Task 5; env vars `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `SUPABASE_SERVICE_ROLE_KEY`, `PAYSTACK_SECRET_KEY`.
- Produces: HTTP Edge Functions `paystack-initialize`, `paystack-webhook`, `paystack-verify`.

- [ ] **Step 1: Check Deno availability and write failing unit/handler tests**
  Check `deno --version` (if missing locally on Windows, install Deno or run tests via official Deno binary / `winget install DenoLand.Deno`).
  Create `supabase/functions/_shared/paystack_test.ts` and `supabase/functions/paystack_handlers_test.ts` testing:
  - Constant-time HMAC-SHA512 signature verification (`verifyPaystackSignature`): valid signature returns `true`, tampered body or missing/wrong signature returns `false`.
  - Amount & currency guard (`validatePaystackCharge`): rejects `currency !== 'GHS'` and `amount !== expectedPesewas`.
  - `handleWebhook` returns `401` on invalid signature, invokes `internal_confirm_momo_payment` on valid `charge.success`, invokes `internal_fail_momo_payment` on `charge.failed`, and returns `200` on duplicate/ignored events.
  - `handleInitialize` rejects unauthenticated calls (`401`), non-owner / non-`momo` / non-pending orders (`400`/`403`), and initializes Paystack with `currency: 'GHS'`, `channels: ['mobile_money']`, exact `amount: order.total_pesewas`.
  - `handleVerify` rejects unowned references and calls `internal_confirm_momo_payment` only when Paystack returns `status === 'success'`, `currency === 'GHS'`, and exact amount match.

- [ ] **Step 2: Run Deno tests to verify they fail**
  Run: `deno test --allow-env supabase/functions/`
  Expected: FAIL (`Module not found`).

- [ ] **Step 3: Implement `_shared/paystack.ts` and the 3 Edge Functions**
  Structure each function with an exported pure `createHandler(deps)` factory so tests inject mocked Supabase/fetch dependencies cleanly while `Deno.serve(...)` wires live env vars in production:
  - `supabase/functions/_shared/paystack.ts`: HMAC-SHA512 helper using Web Crypto API (`crypto.subtle`), constant-time byte comparison, `validatePaystackCharge`, and Paystack REST helpers (`/transaction/initialize`, `/transaction/verify/:reference`).
  - `supabase/functions/paystack-initialize/index.ts`: verifies user JWT via `supabaseUser.auth.getUser()`, checks order ownership & `momo` + `pending_payment`/`payment_failed`, creates `CHOW-<order_id>-<timestamp>` row in `payments` via `service_role`, calls Paystack, updates `authorization_url`/`access_code`, returns `{ authorization_url, access_code, reference }`.
  - `supabase/functions/paystack-webhook/index.ts`: reads raw text body, verifies `x-paystack-signature`, validates `GHS` + exact `payment.amount_pesewas`, calls `supabaseAdmin.rpc('internal_confirm_momo_payment', ...)` or `internal_fail_momo_payment`.
  - `supabase/functions/paystack-verify/index.ts`: verifies user JWT & payment ownership, queries Paystack `/transaction/verify/:reference`, validates `success` + `GHS` + exact amount, calls `internal_confirm_momo_payment`.

- [ ] **Step 4: Run Deno tests to verify they pass**
  Run: `deno test --allow-env supabase/functions/`
  Expected: PASS (all unit and handler tests green).

- [ ] **Step 5: Commit**
  ```powershell
  git add supabase/functions/
  git commit -m "feat: add Paystack MTN MoMo Edge Functions and Deno test suite"
  ```

---

### Task 9: Academic City University Placeholder Seed Data & Phase 1 Exit Verification

**Files:**
- Create: `supabase/seed.sql`

**Interfaces:**
- Consumes: All migrations `000100..000700` and Edge Functions from Tasks 1–8.
- Produces: Replaceable placeholder campus data + 4 local dev accounts for Phase 2–5 client development, and full Phase 1 exit verification.

- [ ] **Step 1: Author `supabase/seed.sql` with clearly marked replaceable campus data**
  Include a top-of-file banner warning that campus locations are Academic City University (Haatso, Accra) placeholders ready to swap for the user's final list:
  - Placeholder `campus_locations` mapped across `on_campus`, `near_environs`, and `outer_environs` (`hostel`, `hall`, `gate`, `academic_block`, `landmark`).
  - 4 local dev `auth.users` + `profiles` (`customer@chowdash.local`, `vendor@chowdash.local`, `rider@chowdash.local`, `admin@chowdash.local`) and approved `rider_profiles` + `vendors`.
  - 3 sample stores inspired by the customer app mockup (**Mama Efua's Kitchen**, **Campus Grill**, **Sweet Corner**) with categories (`Popular`, `Rice`, `Chicken`, `Snacks`, `Drinks`), dishes in pesewas (`Jollof with chicken` 3500, `Waakye` 2500, `Fried rice with beef` 4000, etc.), and `item_option_groups` (`Choose your protein` required `1..1`, `Extras` optional `0..2`).

- [ ] **Step 2: Run full database reset, `pgTAP` suite, Deno suite, and Supabase security advisors**
  Run:
  ```powershell
  npx supabase db reset
  npx supabase test db
  deno test --allow-env supabase/functions/
  npx supabase db advisors
  ```
  Expected:
  - `supabase db reset` exits 0 with seed data loaded cleanly.
  - All `00..06` `pgTAP` test suites pass 100%.
  - All Deno Edge Function tests pass 100%.
  - `supabase db advisors` reports zero critical/high security warnings (fix any reported lint/advisor issue before completing).

- [ ] **Step 3: Commit**
  ```powershell
  git add supabase/seed.sql
  git commit -m "feat: add replaceable Academic City placeholder seed data and verify Phase 1 backend"
  ```
