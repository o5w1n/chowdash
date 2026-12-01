# ChowDash Phase 5 Design Document: Admin Web Dashboard

**Date:** 2026-12-01
**Status:** Ready for User Approval
**Campus Scope:** Academic City University (Haatso, Accra, Ghana) and environs
**Currency:** Ghanaian Cedi (`GHS` / GH₵), stored and computed in integer **pesewas** (`100 pesewas = GH₵ 1.00`)
**Platform Build Order:** Phase 1: Supabase Backend *(Complete @ `80068b1`)* → Phase 2: Customer App *(Complete @ `c7e0455`)* → Phase 3: Vendor App *(Complete @ `67c2849`)* → Phase 4: Rider App *(Complete @ `1355ba2`)* → **Phase 5: Admin Dashboard (this document)**

---

## 1. Intent & Scope

Phase 5 adds the **ChowDash Admin Web Dashboard** (`admin/`) as a **Next.js App Router + TypeScript + Tailwind CSS** web application backed directly by the Phase 1 Supabase backend using authenticated Admin JWTs (`@supabase/supabase-js` + `@supabase/ssr` — **zero `service_role` key in client or server code**).

The Admin Dashboard gives ChowDash campus operations staff a clean, high-density Ember-themed web console for:
1. **Admin Auth & Access Gate:** Email/password login verifying `profiles.role === 'admin' && profiles.is_active === true`.
2. **Operations Overview:** Live KPIs (today's orders, active deliveries, pending vendor/rider applications, PIN-locked orders, refund-pending MoMo orders, total vendor/rider payouts owed, and total rider COD cash on hand) with quick-jump queues.
3. **Applications & Onboarding Approvals:** Review and approve/reject pending vendor applications (`admin_review_vendor_application`) and rider applications (`admin_review_rider_application`) with mandatory rejection reasons.
4. **Live Orders, Dispatch & Overrides:** Filterable live order table (Realtime-updated via `public.orders`) + Order Detail Drawer showing line items, `order_events` timeline, `order_secrets` (`delivery_code`, `failed_attempts`, `locked_at`), private `delivery-proofs` signed photo preview, `order_messages` chat (readable + admin-sendable via `send_order_message`), plus admin actions: **Assign/Unassign Rider** (`admin_assign_rider` with optional `p_force`), **Force Confirm Delivery** (`admin_confirm_delivery` for PIN-locked/disputed orders), **Cancel Order** (`admin_cancel_order`), and **Mark Refunded** (`admin_mark_order_refunded` for `refund_pending` MoMo orders).
5. **Finance: Payouts & COD Cash Reconciliation:** Vendor Payouts (`vendor_payout_ledger` + `admin_record_vendor_payout` with overpayment guard), Rider Payouts (`rider_payout_ledger` + `admin_record_rider_payout` with overpayment guard), and Rider COD Cash Remittance (`rider_cash_ledger` + `admin_record_cash_remittance` capped at `cash_on_hand_pesewas`).
6. **Vendors, Riders & Users Management:** Toggle vendor `is_active` / `is_featured` / per-vendor `commission_bps` override; inspect riders & online status; manage user `role` (`admin_set_user_role` with optional `p_vendor_id` staff attachment) and account suspension (`profiles.is_active`).
7. **Campus Zones, Locations & Platform Settings:** Full CRUD for `delivery_zones` and `campus_locations` (handling `23503` FK restrictions cleanly) and editing the `platform_settings` singleton (`default_commission_bps`, `service_fee_pesewas`, `rider_pay_share_bps`, `max_cod_order_pesewas`, `rider_cash_limit_pesewas`).

---

## 2. Goals, Non-Goals & Anti-Goals

### Goals
- **Zero `service_role` exposure:** Every read, mutation, RPC, and signed-URL request runs through the signed-in admin's Supabase JWT (`NEXT_PUBLIC_SUPABASE_URL` + `NEXT_PUBLIC_SUPABASE_ANON_KEY`) enforced by Phase 1 RLS and `SECURITY DEFINER` RPCs.
- **Exact integer money & basis-point math:** Parse GH₵ inputs strictly as integer pesewas (`parseCediToPesewas`, zero `parseFloat`/`Number` rounding bugs) and percentage inputs strictly as integer basis points (`parsePercentToBps`, `15.00% -> 1500` bps, `0..10000`).
- **Ember design language consistency:** Match the warm Ember & Cream visual identity from the 3 Android apps (`#D95F28` Ember Primary, `#B94816` Ember Dark, `#FAF3EB` Cream Background, `#F3E7D9` Cream Surface Variant, `#FFFFFF` Card Surface, `#1F1712` Ink, `#6E5D52` Muted Ink, `#2E7D32` Success, `#C62828` Danger) with crisp operational tables, status badges, and high contrast.
- **Verified build & automated tests:** Unit tests (`Vitest`) covering all integer money/bps parsers, ledger balance & overpayment guards, RPC payload/validation helpers, and admin access/override rules, plus clean `npm run lint`, `npx tsc --noEmit`, and `npm run build` (`next build`).

### Non-Goals
- Server-side `service_role` user creation/deletion or reading `auth.users` emails (Phase 1 `profiles` does not store email; admin identifies users by `full_name`, `phone`, and UUID).
- Promo codes or external audit-log tables (neither `promo_codes` nor `audit_logs` exists in Phase 1; `order_events`, `reviewed_by`/`reviewed_at`, and ledger `recorded_by` provide the audit trail).
- Ledger `'adjustment'` RPCs (none exist in Phase 1).
- Editing vendor menu items inside Admin (vendors manage their own menus in `:app-vendor`).

### Anti-Goals
- **Bundling or referencing `SUPABASE_SERVICE_ROLE_KEY`:** Never require or embed a service role key anywhere in `admin/`.
- **Calling `private.is_admin()` via `supabase.rpc()`:** The `private` schema is not exposed over PostgREST; always verify admin status by querying `public.profiles` for `id = user.id` (`role === 'admin' && is_active === true`).
- **Using wrong RPC names:** Use exact Phase 1 names: `admin_confirm_delivery` (not `admin_force_confirm_delivery`), `admin_record_cash_remittance` (not `admin_record_rider_cash_remittance`), `admin_record_vendor_payout` (not `admin_settle_vendor_payout`).
- **Allowing accidental over-payouts:** Because `admin_record_vendor_payout` and `admin_record_rider_payout` do not enforce a balance cap in SQL, the UI MUST compute exact owed balance (`SUM(amount_pesewas)`) and block recording a payout exceeding the owed balance (unless zero/negative is prevented outright).
- **Direct writes to revoked tables:** Never issue `.insert()`/`.update()`/`.delete()` against `orders`, `order_secrets`, `order_items`, `order_events`, `order_messages`, `payments`, `vendor_payout_ledger`, `rider_payout_ledger`, or `rider_cash_ledger` — always use the Phase 1 RPCs.
- **Violating `rider_profiles` CHECK constraints:** Always use `admin_review_rider_application` for approvals/rejections rather than raw `UPDATE`s that could violate `is_approved = (approval_status = 'approved')` or `NOT is_online OR is_approved`.

---

## 3. Architecture & Directory Layout (`admin/`)

### Tech Stack
- **Framework:** Next.js 15 (App Router, React 19, TypeScript strict mode)
- **Styling:** Tailwind CSS v4 + `lucide-react` icons
- **Backend Client:** `@supabase/supabase-js` + `@supabase/ssr` (browser client + Next.js middleware/cookie session refresh)
- **Testing:** `vitest` (fast pure-TS unit tests for domain math, validation, error mapping, and repository/service payload builders)
- **Package Manager:** `npm` (per workspace standard)

### Route Structure (`admin/src/app/`)
- `/login` — Admin Email & Password Sign-In (shows clear *"Admin access required"* screen with Sign Out if an authenticated non-admin or suspended user logs in; `middleware.ts` refreshes cookies via `supabase.auth.getUser()` and NEVER redirects non-admin/suspended users away from `/login` to prevent redirect loops).
- `/(dashboard)/layout.tsx` — Persistent left sidebar (`Overview`, `Approvals`, `Orders`, `Finance`, `Directory`, `Campus & Settings`) + top bar (admin name, live status badge, Sign Out) guarded by `requireAdminSession()` (using Next.js 15 `await cookies()` and `try/catch` around `setAll` in Server Components).
- `/(dashboard)/page.tsx` — **Overview:** KPI cards + Pending Approvals queue + Attention Needed queue (PIN-locked orders filtered strictly by `locked_at IS NOT NULL && verified_at IS NULL && status NOT IN ('delivered', 'cancelled')`, `refund_pending` orders, unassigned `ready_for_pickup` deliveries).
- `/(dashboard)/approvals/page.tsx` — **Approvals:** Tabbed **Vendor Applications** & **Rider Applications** (`pending` / `approved` / `rejected` filter), one-click **Approve**, and **Reject** modal requiring a non-empty reason.
- `/(dashboard)/orders/page.tsx` — **Live Orders & Dispatch:** Status/payment/fulfillment/attention filters, live Supabase Realtime updates on `public.orders`, and a slide-over **Order Detail & Override Drawer** (items, `order_events`, `order_secrets` PIN/lockout status, private `delivery-proofs` signed URL viewer, `order_messages` live chat + admin reply when `isChatWritable` with `maxLength={1000}`, **Assign/Unassign Rider** modal with `p_force` toggle, **Force Confirm Delivery** modal requiring non-empty reason and assigned rider for delivery orders, **Cancel Order** modal requiring non-empty reason, and **Mark Refunded** modal requiring non-empty Paystack refund reference).
- `/(dashboard)/finance/page.tsx` — **Finance:** Three tabs (all ledger fetches paginate via `.range(from, to)` until exhausted to bypass PostgREST's 1,000-row default cap):
  1. **Vendor Payouts:** Per-vendor balance owed (`SUM(amount_pesewas)`), total net earnings, total settled, **Record Payout** modal (`admin_record_vendor_payout`, positive pesewas `<= balanceOwed`), and ledger history.
  2. **Rider Payouts:** Per-rider balance owed, total delivery earnings, total settled, **Record Payout** modal (`admin_record_rider_payout`, positive pesewas `<= balanceOwed`), and ledger history.
  3. **COD Cash Remittance:** Per-rider `cash_on_hand_pesewas` vs `rider_cash_limit_pesewas` progress bar, **Record Cash Remittance** modal (`admin_record_cash_remittance`, positive pesewas `<= cashOnHand`), and `rider_cash_ledger` history.
- `/(dashboard)/directory/page.tsx` — **Vendors, Riders & Users:** Three tabs:
  1. **Vendors:** Active/Suspended switch (`is_active`), Featured switch (`is_featured`), per-vendor commission override editor (`commission_bps` nullable = platform default, or `0..10000` bps), store rating & status.
  2. **Riders:** Vehicle type, plate, online status (alongside profile suspended badge if `profiles.is_active === false`), approval status, cash on hand, and link to profile suspension.
  3. **Users:** Search by name/phone/UUID, suspend/reactivate (`profiles.is_active`), and **Change Role** modal (`admin_set_user_role` with optional vendor selector when promoting to `vendor`); **self-lockout guard** disables role-change and suspend controls when `user.id === currentAdminId`.
- `/(dashboard)/campus/page.tsx` — **Campus & Platform Settings:**
  1. **Platform Settings** (`id = 1` singleton): Edit `default_commission_bps`, `service_fee_pesewas`, `rider_pay_share_bps`, `max_cod_order_pesewas`, `rider_cash_limit_pesewas` with strict integer validation.
  2. **Delivery Zones** (`delivery_zones` CRUD): Code, name, fee in GH₵, sort order, active toggle; friendly `23503` guidance if a zone still has campus locations (*"Reassign or remove campus locations in this zone before deleting it"*) and `23505` duplicate-code handling.
  3. **Campus Locations** (`campus_locations` CRUD): Zone selector, name, type (`hostel` | `hall` | `gate` | `academic_block` | `landmark`), landmark notes, optional lat/lng, sort order, active toggle; `23505` duplicate-name handling and confirmation warning before deletion (recommending Deactivate since `ON DELETE SET NULL` clears location refs).

### Pure Domain Layer (`admin/src/lib/`)
- `money.ts`:
  - `formatPesewas(pesewas: number): string` (`"GH₵ 35.50"`, signed variant `formatSignedPesewas`).
  - `parseCediToPesewas(raw: string): number | null` (string-based integer parser, zero `parseFloat`, rejects negative, >2 decimals, non-digits, and caps at Postgres `int4` max `2_147_483_647` = GH₵ 21,474,836.47).
  - `formatBpsAsPercent(bps: number): string` (`1500 -> "15.00%"` / `"15%"`).
  - `parsePercentToBps(raw: string): number | null` (string-based integer parser, `0..10000` bps, max 2 decimal places, zero `parseFloat`).
- `ledgers.ts`:
  - `summarizeVendorPayouts(entries)` / `summarizeRiderPayouts(entries)` / `summarizeRiderCash(entries)` — exact integer sums matching Phase 1 sign conventions.
  - `validateSettlementAmount(pesewas: number | null, maxAllowedPesewas: number): string | null` — rejects `<= 0` and `> maxAllowedPesewas` (preventing overpayment on vendor/rider payouts and COD remittance).
- `orders.ts`:
  - `isOrderPinLockedAndUnresolved(order, secret)` (`secret?.locked_at != null && secret?.verified_at == null && order.status !== 'delivered' && order.status !== 'cancelled'`).
  - `isOrderChatWritable(order)` (`fulfillment_mode === 'delivery' && rider_id !== null && ['preparing', 'ready_for_pickup', 'picked_up'].includes(status)`).
  - `canAdminConfirmDelivery(order)` (rejects `delivered`, `cancelled`, `pending_payment`, `payment_failed`; requires `rider_id !== null` when `fulfillment_mode === 'delivery'`).
  - `canAdminAssignRider(order)` (`fulfillment_mode === 'delivery'` and `['placed', 'accepted', 'preparing', 'ready_for_pickup', 'picked_up'].includes(status)`).
  - `canAdminMarkRefunded(order)` (`payment_status === 'refund_pending'`).
- `errors.ts`:
  - Maps Postgres SQLSTATE codes (`23503`, `23505`, `22023`, `42501`, `P0002`) into clean operator-friendly messages.
- `supabase/`:
  - `client.ts` (browser `createBrowserClient`), `server.ts` (server `createServerClient` with async `cookies()` + `try/catch` `setAll`), `admin-api.ts` (typed wrappers for all 11 admin RPCs, separate lookup maps / explicit FK hints to avoid `PGRST201` ambiguous embeds, paginated ledger fetchers, and `delivery-proofs` signed URLs).

---

## 4. Verification & Testing Strategy (Exit Gate for Phase 5)

Phase 5 is complete when all of the following pass cleanly inside `admin/`:
1. **Unit Tests (`npm test` / Vitest):**
   - `money.test.ts`: `parseCediToPesewas`, `formatPesewas`, `formatSignedPesewas`, `parsePercentToBps`, `formatBpsAsPercent` (exact integer boundaries, rejects floats/negatives/>2 decimals/`> 100%`).
   - `ledgers.test.ts`: vendor payout summary, rider payout summary, rider COD cash summary, and `validateSettlementAmount` overpayment/zero/negative guards.
   - `orders.test.ts`: `isOrderChatWritable`, `canAdminConfirmDelivery` (including requiring `rider_id` for delivery orders while allowing pickup orders without rider), `canAdminAssignRider`, `canAdminMarkRefunded`, and `isAdminProfile` (`role === 'admin' && is_active === true`).
   - `errors.test.ts`: SQLSTATE mapping (`23503`, `23505`, `22023`, `42501`, `P0002`) and RPC payload validation (mandatory non-empty `p_reason` / `p_refund_reference`).
2. **Type Check, Lint & Production Build:**
   - `npx tsc --noEmit` exits 0 with 0 errors.
   - `npm run lint` exits 0 with 0 errors/warnings.
   - `npm run build` (`next build`) exits 0 cleanly with zero `SUPABASE_SERVICE_ROLE_KEY` references anywhere in `admin/src/`.
