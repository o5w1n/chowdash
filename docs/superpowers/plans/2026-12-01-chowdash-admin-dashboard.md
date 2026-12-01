# ChowDash Phase 5 (Admin Web Dashboard) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the ChowDash Admin Web Dashboard (`admin/`) using Next.js 15 App Router, TypeScript, Tailwind CSS v4, `@supabase/ssr`, and Vitest, backed directly by Phase 1 Supabase RLS & 11 Admin RPCs (zero `service_role` key) with Ember styling, integer pesewa/bps math, live order dispatch overrides, finance reconciliation, directory management, and campus settings.

**Architecture:** Standalone Next.js 15 App Router workspace at `admin/` with `@supabase/ssr` cookie-based session refresh (`middleware.ts`), Server Component admin gate (`requireAdminSession()`), pure TypeScript domain layer (`src/lib/{money,ledgers,orders,errors}.ts`) verified by Vitest, typed `src/lib/supabase/admin-api.ts` wrapping all 11 admin RPCs + paginated ledger fetchers + signed `delivery-proofs` URLs, and 6 Ember-themed operational routes.

**Tech Stack:** Next.js `15.x` (App Router, React 19), TypeScript `5.x` (strict), Tailwind CSS `4.x`, `lucide-react`, `@supabase/supabase-js` `2.x`, `@supabase/ssr`, `vitest`, ESLint (`eslint-config-next`), `npm`.

**Spec:** `docs/superpowers/specs/2026-12-01-chowdash-admin-dashboard-design.md`

---

## Global Constraints

- **Zero `service_role` key:** Only `NEXT_PUBLIC_SUPABASE_URL` and `NEXT_PUBLIC_SUPABASE_ANON_KEY` (documented in `admin/.env.example`, never committing `.env.local` or secrets).
- **Admin access verification:** Never call `private.is_admin()` via `supabase.rpc()`; verify via `public.profiles` (`id = user.id`, `role === 'admin' && is_active === true`). In `middleware.ts`, use `supabase.auth.getUser()` (not `getSession()`) and NEVER blindly redirect authenticated non-admin/suspended users away from `/login` to `/`.
- **Exact Phase 1 RPC names:** `admin_review_vendor_application`, `admin_review_rider_application`, `admin_set_user_role`, `admin_assign_rider`, `admin_cancel_order`, `admin_confirm_delivery`, `admin_mark_order_refunded`, `admin_record_vendor_payout`, `admin_record_rider_payout`, `admin_record_cash_remittance`, `send_order_message`.
- **Integer money & basis points:** Parse GH₵ via `parseCediToPesewas` (capped at Postgres `int4` max `2_147_483_647`, zero `parseFloat`) and percentages via `parsePercentToBps` (`0..10000`, zero `parseFloat`).
- **No direct writes to revoked tables:** Never `.insert()`/`.update()`/`.delete()` on `orders`, `order_secrets`, `order_items`, `order_events`, `order_messages`, `payments`, `vendor_payout_ledger`, `rider_payout_ledger`, or `rider_cash_ledger`.
- **Paginated ledger balances & overpayment guards:** Paginate ledger queries via `.range(from, to)` until exhausted (bypassing PostgREST's 1,000-row cap) and enforce `0 < amount <= balanceOwed` (or `cashOnHand`) before calling settlement RPCs.
- **No `PGRST201` ambiguous embeds:** Use explicit FK hints or separate lookup maps whenever joining `profiles` on `orders`, `rider_profiles`, `rider_payout_ledger`, or `rider_cash_ledger`.
- **Windows / npm execution:** Package manager is `npm` inside `admin/`. Remember sandbox rules (run `npm install` with `BypassSandbox: true` if network blocked; keep `npm test`, `tsc`, `lint`, `build` sandboxed first).

## Review Focus

1. **PIN-locked attention queue false positives:** `finalize_delivery_and_post_ledgers` and `admin_cancel_order` leave `order_secrets.locked_at` intact; `isOrderPinLockedAndUnresolved(order, secret)` MUST require `secret?.locked_at != null && secret?.verified_at == null && order.status !== 'delivered' && order.status !== 'cancelled'`. *(Pinned in Task 1 `orders.test.ts` & Task 3 Overview)*
2. **Overpayment guard & 1,000-row pagination on Finance ledgers:** `admin_record_vendor_payout` and `admin_record_rider_payout` have no SQL balance cap; `validateSettlementAmount` MUST reject `<= 0` and `> balanceOwed`, and `fetchAllPages` MUST paginate `.range(from, to)` until exhausted. *(Pinned in Task 1 `ledgers.test.ts` & Task 2 `admin-api.test.ts`)*
3. **Middleware redirect loop & Next.js 15 async `cookies()`:** `middleware.ts` refreshes auth cookies via `getUser()` and NEVER redirects authenticated non-admin/suspended users away from `/login` (preventing `/login <-> /` infinite loops); `server.ts` awaits `cookies()` and wraps `setAll` in `try/catch`. *(Pinned in Task 2 `auth-gate.test.ts`)*
4. **Postgres `int4` overflow & `admin_confirm_delivery` rider requirement:** `parseCediToPesewas` caps at `2_147_483_647` (rejecting `"21474836.48"`); `canAdminConfirmDelivery` requires `rider_id != null` for `delivery` orders while allowing `pickup` orders with `rider_id == null`. *(Pinned in Task 1 `money.test.ts` & `orders.test.ts`)*
5. **Self-lockout protection & mandatory non-empty RPC reasons:** Users tab disables role-change and suspend controls when `user.id === currentAdminId`; `admin_cancel_order`, `admin_confirm_delivery`, `admin_mark_order_refunded`, and rejection modals reject blank/whitespace-only strings before calling RPCs; `send_order_message` enforces `isOrderChatWritable` and `1..1000` trimmed chars. *(Pinned in Task 1 `orders.test.ts` / `errors.test.ts`, Task 4 & Task 5)*

---

## File Structure

```
admin/
├── package.json, tsconfig.json, next.config.ts, postcss.config.mjs, eslint.config.mjs, vitest.config.ts
├── .env.example, .gitignore
└── src/
    ├── middleware.ts                                 # @supabase/ssr session refresh (no non-admin /login loop)
    ├── lib/
    │   ├── types.ts                                  # Exact Phase 1 DB row & RPC parameter types
    │   ├── money.ts                                  # formatPesewas, parseCediToPesewas (int4 cap), bps parsers
    │   ├── ledgers.ts                                # Vendor/rider payout & COD cash summaries + settlement guard
    │   ├── orders.ts                                 # PIN-locked unresolved, chat writable, confirm/assign/refund guards, isAdminProfile
    │   ├── errors.ts                                 # SQLSTATE mapper (23503, 23505, 22023, 42501, P0002) & reason validation
    │   ├── supabase/
    │   │   ├── client.ts                             # Browser createBrowserClient
    │   │   ├── server.ts                             # Server createServerClient (await cookies(), try/catch setAll)
    │   │   ├── auth.ts                               # requireAdminSession()
    │   │   └── admin-api.ts                          # All 11 admin RPCs, paginated fetchAllPages, FK-safe lookups, signed URLs
    │   └── __tests__/
    │       ├── money.test.ts
    │       ├── ledgers.test.ts
    │       ├── orders.test.ts
    │       ├── errors.test.ts
    │       └── admin-api.test.ts
    ├── components/
    │   ├── Sidebar.tsx, TopBar.tsx, StatusBadge.tsx, EmptyState.tsx, ErrorBanner.tsx, Modal.tsx
    └── app/
        ├── globals.css, layout.tsx
        ├── login/page.tsx
        └── (dashboard)/
            ├── layout.tsx                            # Admin-gated Ember console shell
            ├── page.tsx                              # Overview KPIs + Pending Approvals + Attention Queue
            ├── approvals/page.tsx                    # Vendor & Rider application review
            ├── orders/page.tsx                       # Live Realtime orders table + Order Detail & Override Drawer
            ├── finance/page.tsx                      # Vendor Payouts, Rider Payouts, COD Cash Remittance
            ├── directory/page.tsx                    # Vendors, Riders, Users (with self-lockout guard)
            └── campus/page.tsx                       # Platform Settings, Delivery Zones, Campus Locations
```

---

## Tasks

### Task 1: `admin/` Project Scaffold, Ember Theme & Pure Domain Layer (`money`, `ledgers`, `orders`, `errors`)

**Files:**
- Create: `admin/package.json`, `admin/tsconfig.json`, `admin/next.config.ts`, `admin/postcss.config.mjs`, `admin/eslint.config.mjs`, `admin/vitest.config.ts`, `admin/.env.example`, `admin/.gitignore`
- Create: `admin/src/app/globals.css`, `admin/src/app/layout.tsx`
- Create: `admin/src/lib/types.ts`
- Create: `admin/src/lib/money.ts`
- Create: `admin/src/lib/ledgers.ts`
- Create: `admin/src/lib/orders.ts`
- Create: `admin/src/lib/errors.ts`
- Test: `admin/src/lib/__tests__/{money,ledgers,orders,errors}.test.ts`

**Interfaces:**
- Produces:
  - `src/lib/types.ts`: `ProfileRow`, `PlatformSettingsRow`, `DeliveryZoneRow`, `CampusLocationRow`, `VendorRow`, `RiderProfileRow`, `OrderRow`, `OrderSecretRow`, `OrderItemRow`, `OrderEventRow`, `OrderMessageRow`, `VendorPayoutLedgerRow`, `RiderPayoutLedgerRow`, `RiderCashLedgerRow`.
  - `src/lib/money.ts`: `MAX_INT4_PESEWAS = 2_147_483_647`, `formatPesewas`, `formatSignedPesewas`, `formatPesewasAsInput`, `parseCediToPesewas`, `formatBpsAsPercent`, `parsePercentToBps`.
  - `src/lib/ledgers.ts`: `summarizeVendorPayouts`, `summarizeRiderPayouts`, `summarizeRiderCash`, `groupBalanceByKey`, `validateSettlementAmount`.
  - `src/lib/orders.ts`: `isAdminProfile`, `isOrderPinLockedAndUnresolved`, `isOrderChatWritable`, `canAdminConfirmDelivery`, `canAdminAssignRider`, `canAdminMarkRefunded`, `canManageUser`.
  - `src/lib/errors.ts`: `mapSupabaseError`, `validateRequiredText`, `validateChatBody`.

- [ ] **Step 1: Initialize `admin/` config files, install npm dependencies, and write failing Vitest unit tests (`money.test.ts`, `ledgers.test.ts`, `orders.test.ts`, `errors.test.ts`)**

Assert *(Review Focus #1, #2, #4, #5)*:
- `money.test.ts`: `parseCediToPesewas` (`"35.50" -> 3550`, `"0" -> 0`, `"0.05" -> 5`, `"12.5" -> 1250`, `"21474836.47" -> 2147483647`; rejects `""`, `"-1"`, `"1.234"`, `"21474836.48"`, `"abc"`); `parsePercentToBps` (`"15" -> 1500`, `"12.5" -> 1250`, `"0" -> 0`, `"100" -> 10000`; rejects `"-1"`, `"100.01"`, `"12.345"`).
- `ledgers.test.ts`: vendor payout, rider payout, and rider COD cash integer summaries; `validateSettlementAmount` rejects `null`, `0`, `-100`, and `amount > maxAllowed`, accepts `1..maxAllowed`.
- `orders.test.ts`: `isAdminProfile` (`role === 'admin' && is_active === true`); `isOrderPinLockedAndUnresolved` returns `false` when `status` is `delivered`/`cancelled` or `verified_at != null` even if `locked_at != null`; `canAdminConfirmDelivery` requires `rider_id != null` for `delivery` orders and allows `rider_id == null` for `pickup`; `isOrderChatWritable` enforces `delivery && rider_id != null && status in preparing/ready_for_pickup/picked_up`; `canManageUser` returns `false` when `targetId === currentAdminId`.
- `errors.test.ts`: maps `23503`, `23505`, `22023`, `42501`, `P0002`; `validateRequiredText` rejects blank; `validateChatBody` enforces trimmed `1..1000` chars.

- [ ] **Step 2: Run `npm test` inside `admin/` to verify RED**

Run: `npm test`
Expected: FAIL with missing module imports.

- [ ] **Step 3: Implement `types.ts`, `money.ts`, `ledgers.ts`, `orders.ts`, `errors.ts`, `globals.css` (Ember tokens), and root `layout.tsx`**

- [ ] **Step 4: Run `npm test` and `npx tsc --noEmit` to verify GREEN**

Run: `npm test` & `npx tsc --noEmit`
Expected: PASS (0 failures, 0 type errors).

- [ ] **Step 5: Commit**

```bash
git add admin/
git commit -m "feat(admin): scaffold Next.js 15 admin app, Ember theme, and pure integer domain utilities"
```

---

### Task 2: Supabase SSR Client, Middleware, Typed `admin-api.ts`, `/login` & Dashboard Shell

**Files:**
- Create: `admin/src/lib/supabase/client.ts`
- Create: `admin/src/lib/supabase/server.ts`
- Create: `admin/src/lib/supabase/auth.ts`
- Create: `admin/src/lib/supabase/admin-api.ts`
- Create: `admin/src/middleware.ts`
- Create: `admin/src/components/{Sidebar,TopBar,StatusBadge,EmptyState,ErrorBanner,Modal}.tsx`
- Create: `admin/src/app/login/page.tsx`
- Create: `admin/src/app/(dashboard)/layout.tsx`
- Test: `admin/src/lib/__tests__/admin-api.test.ts`

**Interfaces:**
- Consumes: Task 1 (`types.ts`, `orders.ts`, `ledgers.ts`, `errors.ts`).
- Produces:
  - `createBrowserSupabaseClient()`, `createServerSupabaseClient()` (Next.js 15 `await cookies()` + `try/catch` `setAll`), `requireAdminSession()` (uses `auth.getUser()` + `profiles` check `isAdminProfile`).
  - `fetchAllPages<T>(fetchPage: (from: number, to: number) => Promise<T[]>, pageSize = 1000): Promise<T[]>` (paginates until a page returns `< pageSize`).
  - Typed `admin-api.ts` wrappers for all 11 Phase 1 RPCs (`reviewVendorApplication`, `reviewRiderApplication`, `setUserRole`, `assignRider`, `cancelOrder`, `confirmDelivery`, `markOrderRefunded`, `recordVendorPayout`, `recordRiderPayout`, `recordCashRemittance`, `sendAdminOrderMessage`), `createDeliveryProofSignedUrl(photoPath)`, and FK-safe table fetchers (no `PGRST201` ambiguous embeds).
  - `/login` page (email/password sign-in + "Admin access required" state with Sign Out for authenticated non-admin/suspended users) and `/(dashboard)/layout.tsx` Ember shell.

- [ ] **Step 1: Write failing unit tests in `admin/src/lib/__tests__/admin-api.test.ts`**

Assert *(Review Focus #2, #3, #5)*:
- `fetchAllPages` stitches multiple 1000-row pages (`1000 + 1000 + 250 -> 2250` rows) and terminates on `< pageSize`.
- `resolveMiddlewareRedirect(pathname, hasUser)`: unauthenticated on `/orders` -> `/login`; authenticated on `/login` -> `null` (NEVER redirects authenticated users away from `/login` in middleware, preventing non-admin/suspended redirect loops!).
- RPC wrapper validation: `cancelOrder` rejects blank reason; `confirmDelivery` rejects blank reason; `markOrderRefunded` rejects blank refund reference; `recordVendorPayout` / `recordRiderPayout` / `recordCashRemittance` reject non-positive amounts and amounts exceeding balance cap; exact RPC names (`admin_confirm_delivery`, `admin_record_cash_remittance`, `admin_record_vendor_payout`, `admin_record_rider_payout`, etc.) are invoked.

- [ ] **Step 2: Run `npm test` to verify RED**

- [ ] **Step 3: Implement `supabase/{client,server,auth,admin-api}.ts`, `middleware.ts`, shared UI components, `/login`, and `/(dashboard)/layout.tsx`**

- [ ] **Step 4: Run `npm test` and `npx tsc --noEmit` to verify GREEN**

- [ ] **Step 5: Commit**

```bash
git add admin/
git commit -m "feat(admin): add Supabase SSR auth gate, paginated admin-api wrappers, login, and dashboard shell"
```

---

### Task 3: Overview Dashboard (`/`) & Onboarding Approvals (`/approvals`)

**Files:**
- Create: `admin/src/app/(dashboard)/page.tsx` + `admin/src/components/OverviewClient.tsx`
- Create: `admin/src/app/(dashboard)/approvals/page.tsx` + `admin/src/components/ApprovalsClient.tsx`

**Interfaces:**
- Consumes: `admin-api.ts` (orders + `order_secrets` + paginated ledgers + vendors + rider profiles + profiles), `money.ts`, `ledgers.ts`, `orders.ts` (`isOrderPinLockedAndUnresolved`).
- Produces:
  - `/` Overview: KPI grid (Today's Orders, Active Deliveries, Pending Approvals, PIN-Locked Unresolved, Refund-Pending MoMo, Vendor Payouts Owed, Rider Payouts Owed, Total Rider COD Cash on Hand) + Pending Approvals quick list + Attention Needed queue linking directly to `/orders?orderId=<id>` or `/approvals`.
  - `/approvals`: Tabbed **Vendor Applications** & **Rider Applications** (`pending` / `approved` / `rejected` filter), **Approve** button, and **Reject** modal requiring non-empty reason calling `admin_review_vendor_application` / `admin_review_rider_application`, refetching cleanly after every mutation.

- [ ] **Step 1: Implement Overview (`/` + `OverviewClient.tsx`) and Approvals (`/approvals` + `ApprovalsClient.tsx`)**
- [ ] **Step 2: Run `npm test` and `npx tsc --noEmit` to verify GREEN**
- [ ] **Step 3: Commit**

```bash
git add admin/
git commit -m "feat(admin): add operations overview dashboard and vendor/rider approvals console"
```

---

### Task 4: Live Orders & Dispatch (`/orders`) with Realtime, Proof Viewer, Admin Chat & Overrides

**Files:**
- Create: `admin/src/app/(dashboard)/orders/page.tsx`
- Create: `admin/src/components/OrdersClient.tsx`
- Create: `admin/src/components/OrderDetailDrawer.tsx`

**Interfaces:**
- Consumes: `admin-api.ts` (`assignRider`, `cancelOrder`, `confirmDelivery`, `markOrderRefunded`, `sendAdminOrderMessage`, `createDeliveryProofSignedUrl`), Supabase Realtime (`public.orders` and `public.order_messages`), `orders.ts` (`isOrderPinLockedAndUnresolved`, `isOrderChatWritable`, `canAdminConfirmDelivery`, `canAdminAssignRider`, `canAdminMarkRefunded`).
- Produces:
  - `/orders`: Filter bar (status, payment method, fulfillment mode, attention-only toggle for PIN-locked / `refund_pending` / unassigned ready deliveries, search by order code), live Realtime updates on `public.orders`, and slide-over `OrderDetailDrawer`:
    - Line items + selected options + totals breakdown (`Subtotal`, `Delivery Fee`, `Service Fee`, `Commission`, `Vendor Net`, `Rider Payout`, `Total`).
    - `order_secrets` panel (`delivery_code`, `failed_attempts`, `locked_at`, `verified_at`) + private `delivery-proofs` signed photo viewer when `delivery_photo_path != null`.
    - `order_events` chronological audit timeline.
    - `order_messages` live chat panel + admin reply box (`maxLength={1000}`, gated by `isOrderChatWritable(order)`).
    - Override modals: **Assign/Unassign Rider** (approved riders list + `Force override active-job / COD limit` checkbox), **Force Confirm Delivery** (requires non-empty reason; prompts to assign a rider first if delivery order is unassigned), **Cancel Order** (non-empty reason), **Mark Refunded** (non-empty Paystack refund reference when `payment_status === 'refund_pending'`).

- [ ] **Step 1: Implement `/orders`, `OrdersClient.tsx`, and `OrderDetailDrawer.tsx`**
- [ ] **Step 2: Run `npm test` and `npx tsc --noEmit` to verify GREEN**
- [ ] **Step 3: Commit**

```bash
git add admin/
git commit -m "feat(admin): add live Realtime orders table, detail drawer, proof viewer, chat, and dispatch overrides"
```

---

### Task 5: Finance Reconciliation (`/finance`) & Directory Management (`/directory`)

**Files:**
- Create: `admin/src/app/(dashboard)/finance/page.tsx` + `admin/src/components/FinanceClient.tsx`
- Create: `admin/src/app/(dashboard)/directory/page.tsx` + `admin/src/components/DirectoryClient.tsx`

**Interfaces:**
- Consumes: `admin-api.ts` (paginated `vendor_payout_ledger`, `rider_payout_ledger`, `rider_cash_ledger`, `recordVendorPayout`, `recordRiderPayout`, `recordCashRemittance`, `updateVendorAdminFields`, `setUserRole`, `setUserActive`), `money.ts`, `ledgers.ts`, `orders.ts` (`canManageUser`).
- Produces:
  - `/finance`: 3 tabs (**Vendor Payouts**, **Rider Payouts**, **COD Cash Remittance**) with summary hero totals, per-entity balance tables, **Record Payout / Remittance** modals parsing GH₵ strictly via `parseCediToPesewas` and enforcing `validateSettlementAmount(amount, maxAllowed)` (preventing over-payouts), and full chronological ledger tables.
  - `/directory`: 3 tabs (**Vendors**: `is_active`, `is_featured`, nullable `commission_bps` override editor using `parsePercentToBps`; **Riders**: vehicle, plate, online + profile-suspended badge, cash on hand; **Users**: search by name/phone/UUID, suspend/reactivate + **Change Role** modal with optional vendor attachment, disabling controls when `user.id === currentAdminId`).

- [ ] **Step 1: Implement `/finance` (`FinanceClient.tsx`) and `/directory` (`DirectoryClient.tsx`)**
- [ ] **Step 2: Run `npm test` and `npx tsc --noEmit` to verify GREEN**
- [ ] **Step 3: Commit**

```bash
git add admin/
git commit -m "feat(admin): add finance payout/COD reconciliation and vendors/riders/users directory"
```

---

### Task 6: Campus Zones, Locations & Platform Settings (`/campus`) & Phase 5 Exit Gate

**Files:**
- Create: `admin/src/app/(dashboard)/campus/page.tsx` + `admin/src/components/CampusSettingsClient.tsx`

**Interfaces:**
- Consumes: `admin-api.ts` (`updatePlatformSettings`, `createDeliveryZone`, `updateDeliveryZone`, `deleteDeliveryZone`, `createCampusLocation`, `updateCampusLocation`, `deleteCampusLocation`), `money.ts` (`parseCediToPesewas`, `parsePercentToBps`), `errors.ts` (`23503`, `23505`).
- Produces:
  - `/campus`:
    - **Platform Settings (`id = 1`):** Form for `default_commission_bps`, `service_fee_pesewas`, `rider_pay_share_bps`, `max_cod_order_pesewas`, `rider_cash_limit_pesewas` using integer parsers with validation.
    - **Delivery Zones CRUD:** Add/edit/toggle active/delete (`23503` friendly guidance when locations exist; `23505` duplicate code error).
    - **Campus Locations CRUD:** Add/edit/toggle active/delete (zone picker, `hostel`/`hall`/`gate`/`academic_block`/`landmark` type selector, landmark notes, optional lat/lng, confirmation warning before delete recommending Deactivate; `23505` duplicate name error).

- [ ] **Step 1: Implement `/campus` and `CampusSettingsClient.tsx`**
- [ ] **Step 2: Run complete Phase 5 Exit Gate inside `admin/`**

Run:
```powershell
npm test
npx tsc --noEmit
npm run lint
npm run build
```
And verify zero `SUPABASE_SERVICE_ROLE_KEY` references in `admin/src/`.
Expected: ALL Vitest tests PASS, 0 TypeScript errors, 0 ESLint errors/warnings, clean `next build`.

- [ ] **Step 3: Commit**

```bash
git add admin/
git commit -m "feat(admin): add campus zones, locations, and platform settings management"
```
