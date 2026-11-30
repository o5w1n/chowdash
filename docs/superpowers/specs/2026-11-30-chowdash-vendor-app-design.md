# ChowDash Phase 3 Design Document: Vendor Android App

**Date:** 2026-11-30
**Status:** Ready for User Approval
**Campus Scope:** Academic City University (Haatso, Accra, Ghana) and environs
**Currency:** Ghanaian Cedi (`GHS` / GH₵), stored and computed in integer **pesewas** (`100 pesewas = GH₵ 1.00`)
**Platform Build Order:** Phase 1: Supabase Backend *(Complete @ `80068b1`)* → Phase 2: Customer App *(Complete @ `c7e0455`)* → **Phase 3: Vendor App (this document)** → Phase 4: Rider App → Phase 5: Admin Dashboard

---

## 1. Intent & Scope

Phase 3 adds the **ChowDash Vendor Android App** (`:app-vendor`, `com.chowdash.vendor`) to the existing multi-module `android/` Gradle workspace, reusing `:core:model`, `:core:designsystem`, and `:core:supabase`.

The Vendor App gives campus kitchen owners and staff a complete mobile store console: self-service sign-up & store application with approval-status gating, a live Realtime incoming order queue with kitchen status transitions, 4-digit PIN counter pickup confirmation, menu/category/option-group CRUD with one-tap sold-out toggles and native Photo Picker uploads to Supabase Storage (`public-assets`), store profile & open/closed controls, and a read-only earnings & payout ledger.

---

## 2. Goals, Non-Goals & Anti-Goals

### Goals
- **Seamless multi-module reuse:** Add `:app-vendor` inside `android/` (`settings.gradle.kts`), extending `:core:model` (vendor DTOs + backward-compatible `Order` earnings fields + pure helpers) and `:core:supabase` (`VendorRepository`, `StorageRepository` via `storage-kt`) with zero breaking changes to `:app-customer`.
- **Self-service onboarding & approval gate:** Any authenticated user without an approved store can submit a store application (`apply_as_vendor`), see a clear **Pending Approval** screen with pull-to-refresh, or view an admin **`rejection_reason`** and submit a revised application.
- **Live kitchen order operations:** Subscribe to Realtime Postgres Changes (`INSERT` and `UPDATE`) on `orders` (`vendor_id=eq.<vendor_id>`), filter out unpaid MoMo orders (`pending_payment`, `payment_failed`), support Accept/Reject (`vendor_respond_order`), Preparing/Ready transitions (`vendor_update_order_status`), active-order cancellation with reason (`vendor_cancel_order`), customer phone calling (`get_active_order_contact` → `Intent.ACTION_DIAL`), and Pickup counter handoff (`confirm_delivery` with 4-digit PIN).
- **Menu, options & native photo uploads:** Full CRUD for `menu_categories`, `menu_items` (including an **"Uncategorized"** group when `category_id == null`), `item_option_groups`, and `item_options`; instant `is_available` sold-out switch; native Android Photo Picker (`PickVisualMedia`) uploading compressed JPEGs to `public-assets/vendors/<vendor_id>/...` for store cover, store logo, and dish images.
- **Transparent integer-pesewa earnings:** Display `vendor_payout_ledger` balance owed, cumulative net earnings, settled payouts, and chronological entry history in GH₵.
- **Verified build & JVM tests:** Verify `:core:model`, `:core:supabase`, `:app-customer`, and `:app-vendor` with JVM unit tests and build a clean `app-vendor-debug.apk`.

### Non-Goals
- Multi-staff roster management UI (`vendor_staff` invite/remove screens — explicitly deferred per user).
- Rider App (`:app-rider`, Phase 4) and Admin Web Dashboard (Phase 5).
- Phone OTP authentication (deferred until all core apps work) or Google OAuth.
- FCM background push notifications or thermal receipt printer integrations (Phase 3 uses live Supabase Realtime while open + foreground/resume refresh).
- Vendor-initiated chat with customers (Phase 1 `order_messages` is customer ↔ assigned rider only; vendors call customers via `get_active_order_contact`).

### Anti-Goals
- **Floating-point money input or math:** Never parse `"35.50"` GH₵ inputs through `Double`/`Float` (parse strictly as integer/decimal digits into `Int` pesewas).
- **Showing unpaid MoMo orders in the kitchen queue:** Never display `pending_payment` or `payment_failed` orders in New/Active tabs.
- **Blind HTTP-200 pickup confirmation:** Phase 1 `confirm_delivery` returns HTTP 200 with unchanged `status == ready_for_pickup` on wrong PIN attempts 1–5 so `failed_attempts`/`locked_at` persist without rollback. The Vendor App MUST check `returnedOrder.status == OrderStatus.DELIVERED` before treating pickup handoff as confirmed.
- **Direct updates to admin-protected vendor columns:** Never send any of the 9 `guard_vendor_columns`-protected columns (`approval_status`, `reviewed_by`, `reviewed_at`, `rejection_reason`, `commission_bps`, `is_featured`, `is_active`, `rating_avg`, `rating_count`) in vendor `UPDATE` payloads.
- **Naive `from("vendors").select()` for managed stores:** Because `vendors_select_public` grants `SELECT` on all active/approved campus stores to `authenticated`, querying `vendors` directly would return unrelated stores. Always anchor on `vendor_staff` filtered by `user_id = currentUserId()`.
- **Hardcoded secrets or unguarded cleartext:** Reuse `:core:supabase` `BuildConfig` + debug-only `network_security_config.xml` (`10.0.2.2` / `localhost`); release builds stay strictly HTTPS-only.

---

## 3. Architecture & Module Extensions

### Existing Workspace Reuse (`android/`)
- **Toolchain & SDK:** Same Gradle `8.13`, Kotlin `2.1.20`, AGP `8.9.1`, JDK 17, `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`, manual `VendorAppContainer` DI (no Hilt/KSP), Ember `ChowDashTheme`.
- **Version catalog (`android/gradle/libs.versions.toml`):** Add `supabase-storage = { module = "io.github.jan-tennert.supabase:storage-kt" }` (managed by existing `supabase-kt` BOM `3.1.4`).

### `:core:model` Additions (Non-Breaking)
- **`OrderModels.kt` backward-compatible additions on `Order`:**
  - Add defaulted fields so all existing `:app-customer` callers remain source-compatible:
    - `@SerialName("commission_bps") val commissionBps: Int = 0`
    - `@SerialName("commission_pesewas") val commissionPesewas: Int = 0`
    - `@SerialName("vendor_net_pesewas") val vendorNetPesewas: Int = 0`
    - `@SerialName("rider_payout_pesewas") val riderPayoutPesewas: Int = 0`
    - `@SerialName("cancelled_by") val cancelledBy: String? = null`
- **New `VendorModels.kt`:**
  - `enum class ApprovalStatus { @SerialName("pending") PENDING, @SerialName("approved") APPROVED, @SerialName("rejected") REJECTED }`
  - `enum class VendorLedgerEntryType { @SerialName("order_earning") ORDER_EARNING, @SerialName("payout_settled") PAYOUT_SETTLED, @SerialName("adjustment") ADJUSTMENT }`
  - `ManagedVendor` (full `vendors` row including `approval_status`, `rejection_reason`, `commission_bps`, `reviewed_at`, `created_at`)
  - `VendorStaffMembership` (`vendor_id`, `user_id`, `staff_role`)
  - `ActiveOrderContact` (`order_id`, `first_name: String? = null`, `phone: String? = null`)
  - `VendorPayoutLedgerEntry` (`id`, `vendor_id`, `order_id: Long? = null`, `entry_type: VendorLedgerEntryType`, `amount_pesewas: Int`, `note: String? = null`, `created_at: String`)
  - `VendorEarningsSummary` (`totalEarningsPesewas: Int`, `totalSettledPesewas: Int`, `totalAdjustmentsPesewas: Int`, `balanceOwedPesewas: Int`)
  - **Pure integer & domain utilities:**
    - `parseCediInputToPesewas(raw: String): Int?` — string-based integer parser (`"35.50" -> 3550`, `"12" -> 1200`, `"12.5" -> 1250`, rejects `"-5"`, `"12.345"`, `"abc"`, overflow).
    - `formatPesewasAsCediInput(pesewas: Int): String` (`3550 -> "35.50"`).
    - `generateVendorSlug(storeName: String, suffix: String? = null): String`.
    - `resolvePrimaryManagedVendor(vendors: List<ManagedVendor>): ManagedVendor?` — priority order: `APPROVED && isActive` → `APPROVED && !isActive` → `PENDING` → `REJECTED`, breaking ties by newest (`createdAt` descending, then `id` descending).
    - `VendorOrderTab` (`NEW`, `ACTIVE`, `HISTORY`) + `OrderStatus.toVendorOrderTab(): VendorOrderTab?` (`PLACED -> NEW`; `ACCEPTED`, `PREPARING`, `READY_FOR_PICKUP`, `PICKED_UP -> ACTIVE`; `DELIVERED`, `CANCELLED -> HISTORY`; `PENDING_PAYMENT`, `PAYMENT_FAILED -> null`).
    - `validateOptionGroupDraft(name, isRequired, minSelect, maxSelect)` — enforces non-blank name, Phase 1 CHECK (`minSelect >= 0 && maxSelect >= minSelect && maxSelect >= 1`), and normalizes/validates that when `isRequired == true`, effective `minSelect` is at least `1` (rejecting `isRequired && minSelect < 1` in the form so UI state matches `create_order` explicitly).
    - `calculateVendorEarningsSummary(entries: List<VendorPayoutLedgerEntry>): VendorEarningsSummary` — Phase 1 stores `order_earning` as positive (`+vendor_net_pesewas`) and `payout_settled` as negative (`-p_amount_pesewas`):
      - `totalEarningsPesewas = entries.filter { it.entryType == ORDER_EARNING }.sumOf { it.amountPesewas }`
      - `totalSettledPesewas = entries.filter { it.entryType == PAYOUT_SETTLED }.sumOf { -it.amountPesewas }` *(positive GH₵ magnitude paid out)*
      - `totalAdjustmentsPesewas = entries.filter { it.entryType == ADJUSTMENT }.sumOf { it.amountPesewas }` *(signed)*
      - `balanceOwedPesewas = entries.sumOf { it.amountPesewas }` *(exact net owed to vendor)*.

### `:core:supabase` Additions (Non-Breaking)
- Add `implementation(libs.supabase.storage)` to `:core:supabase/build.gradle.kts` and `install(Storage)` in `SupabaseClientFactory`.
- **SQLSTATE code retention on `AppError`:** Add optional backward-compatible `val code: String? = null` to `AppError.Validation` and `AppError.Unauthorized` in `AppError.kt`, populated by `SupabaseErrorMapper` (which already classifies `23503`, `23505`, `22023`, `42501`), so ViewModels can cleanly differentiate duplicate slug (`23505`), FK-in-use dish deletion (`23503`), and locked PIN (`42501`) without brittle string parsing.
- **PostgREST RPC null-parameter safety:** Because `SupabaseConfig.ChowDashJson` sets `explicitNulls = true, encodeDefaults = false`, RPC parameter DTOs for `apply_as_vendor` (7 params, no SQL defaults) and `vendor_cancel_order` (2 params, no SQL defaults) MUST declare nullable fields **without Kotlin default values** (matching `CreateOrderRpcParams`) so every key serializes explicitly and never triggers `PGRST202`.
- **`StorageRepository` / `SupabaseStorageRepository`:**
  - `suspend fun uploadVendorAsset(vendorId: Long, relativePath: String, bytes: ByteArray, contentType: String = "image/jpeg"): Result<String>` — validates `relativePath` is non-blank, has no leading `/`, and contains no `..`, uploads to `public-assets` at `vendors/$vendorId/$relativePath` (`upsert = false` with UUID-suffixed filenames like `cover_<uuid>.jpg`, `logo_<uuid>.jpg`, `items/<uuid>.jpg` for Coil cache-busting), and returns the public URL.
- **`VendorRepository` / `SupabaseVendorRepository`:**
  - **Onboarding & Store Profile:**
    - `getManagedVendors()`: queries `vendor_staff` filtered by `eq("user_id", currentUserId)` first; if empty returns `emptyList()`, otherwise fetches `vendors` via `isIn("id", vendorIds)`.
    - `applyAsVendor(request)` (`apply_as_vendor` RPC).
    - `updateVendorProfile(vendorId, patch)` (explicit allowlist DTO containing ONLY non-protected vendor columns — never touching any of the 9 `guard_vendor_columns` columns).
    - `setVendorOpen(vendorId, isOpen)`.
  - **Orders & Pickup Handoff:**
    - `getVendorOrders(vendorId)` (`ORDER BY created_at DESC`).
    - `getVendorOrderWithItems(orderId)` (loads order + `order_items` + `order_item_options`).
    - `observeVendorOrders(vendorId): Flow<Order>` — subscribes via base `PostgresAction` (decoding **both** `PostgresAction.Insert` for new COD orders and `PostgresAction.Update` for MoMo `pending_payment -> placed` and rider/customer updates; ignoring `Delete`), paired with pull-to-refresh and foreground `ON_RESUME` refresh for missed background events.
    - `respondToOrder(orderId, accept, reason)` (`vendor_respond_order`).
    - `updateOrderStatus(orderId, nextStatus)` (`vendor_update_order_status`).
    - `cancelOrder(orderId, reason)` (`vendor_cancel_order`).
    - `getActiveOrderContact(orderId)` (`get_active_order_contact`).
    - `confirmPickupOrder(orderId, customerCode)` (`confirm_delivery(p_order_id, p_customer_code, p_photo_path = null)`).
  - **Menu & Option Groups CRUD:**
    - `getVendorMenu(vendorId)` (all categories including inactive & all items including unavailable via staff RLS), `createCategory`, `updateCategory`, `deleteCategory`, `createMenuItem`, `updateMenuItem`, `setMenuItemAvailability(itemId, isAvailable)`, `deleteMenuItem`, `createOptionGroup`, `updateOptionGroup`, `deleteOptionGroup`, `createOption`, `updateOption`, `deleteOption`.
  - **Earnings:** `getVendorPayoutLedger(vendorId)` (`ORDER BY created_at DESC`).

### `:app-vendor` (`com.chowdash.vendor`)
- Single `MainActivity` + `ChowDashVendorApp` + `VendorAppContainer` + `VendorNavHost` + debug-only `network_security_config.xml` (`10.0.2.2` / `localhost`).
- `VendorImageCompressor`: decodes Android Photo Picker (`PickVisualMedia`) `Uri`, downscales to max `1280px` longest edge, and compresses to JPEG (82% quality) before passing `ByteArray` to `StorageRepository.uploadVendorAsset`.

---

## 4. Screen-by-Screen UX & Backend Binding

### 1. Auth & Approval Gate (`VendorAuthScreen`, `VendorGateScreen`)
- **Signed out:** Email & password **Sign In** / **Create Vendor Account** (Full name + Phone saved to `profiles`). If email confirmation is enabled and sign-up completes without an immediate session, show a clear *"Check your email to confirm your account, then sign in"* message instead of silently looping.
- **Signed in:** App fetches `getManagedVendors()` and resolves `resolvePrimaryManagedVendor(...)`:
  - **No store yet:** Routes to `VendorApplicationScreen`.
  - **`approval_status == PENDING`:** Shows **Application Under Review** status screen (store name, campus location, submitted summary, **Refresh status** button, **Sign out**).
  - **`approval_status == REJECTED`:** Shows **Application Not Approved** card displaying admin `rejection_reason`, plus **Submit New Application** CTA (pre-filling previous store details with a fresh unique slug suggestion) and **Sign out**.
  - **`approval_status == APPROVED`:** Enters the 4-tab main Vendor console (**Orders**, **Menu**, **Earnings**, **Store**). If `is_active == false` (admin-deactivated store), displays a prominent read-only warning banner (*"Store suspended by admin — contact support to reactivate"*) at the top of the console and disables the Open/Closed toggle.

### 2. Vendor Application (`VendorApplicationScreen`)
- Collects **Store Name**, auto-generated editable **URL Slug** (`generateVendorSlug`), **Description**, **Category Tags** (quick chips + custom tag input), **Campus Location** (picker from active `campus_locations`), **Address / Stall Notes**, and **Contact Phone** (pre-filled from `profiles.phone`).
- Submits via `apply_as_vendor(...)` RPC; surfaces `23505` duplicate slug errors clearly inline on the slug field; transitions directly to **Pending Approval** on success.

### 3. Live Orders Queue & Order Detail (`VendorOrdersScreen`, `VendorOrderDetailScreen`)
- **Top status strip:** Store name + instant **`Open | Closed`** switch (`setVendorOpen` with optimistic update & rollback on error, disabled if `is_active == false`).
- **Segmented tabs:**
  - **New (`placed`)** — badge count of awaiting orders; quick **Accept** / **Reject** buttons on each card and inside Detail.
  - **Active (`accepted`, `preparing`, `ready_for_pickup`, `picked_up`)** — status pill, fulfillment badge (`Delivery` vs `Pickup`), payment badge (`MoMo Paid` vs `COD`), and primary progression CTA:
    - `accepted` → **Start Preparing** (`vendor_update_order_status(..., "preparing")`)
    - `preparing` → **Mark Ready for Pickup** (`vendor_update_order_status(..., "ready_for_pickup")`)
    - `ready_for_pickup` + `pickup` → **Confirm Counter Pickup (PIN)** dialog
    - `ready_for_pickup` + `delivery` → `"Waiting for rider pickup"` (or `"Rider assigned"` when `rider_id != null`)
    - `picked_up` → `"Rider on the way"`
  - **History (`delivered`, `cancelled`)** — past orders with net earnings (`vendor_net_pesewas`) or cancel reason.
- **Realtime + Resume Sync:** `observeVendorOrders(vendorId)` handles both `INSERT` and `UPDATE` live (filtering out `pending_payment` / `payment_failed`); `ON_RESUME` and pull-to-refresh re-fetch `getVendorOrders(vendorId)` to catch any background-missed changes.
- **Order Detail (`VendorOrderDetailScreen`):**
  - Full line items with selected `order_item_options` and highlighted `special_instructions`.
  - Totals breakdown: `Subtotal`, `Commission` (`commission_pesewas`), **`Your Net Earnings` (`vendor_net_pesewas`)**.
  - **Call Customer** button (active orders only): calls `get_active_order_contact(orderId)` and launches `Intent.ACTION_DIAL` (handling nullable `phone` gracefully).
  - **Reject** (`placed`) or **Cancel Order** (`accepted`/`preparing`) opens a reason dialog (preset kitchen reasons like `"Item out of stock"`, `"Kitchen closing"`, or custom note).
  - **Pickup PIN Confirmation Dialog** (`pickup` + `ready_for_pickup`): 4-digit numeric input calling `confirm_delivery(orderId, code, null)`. Checks `returnedOrder.status == OrderStatus.DELIVERED`: if unchanged, shows inline wrong-PIN error; if `AppError.Unauthorized` (`42501`) after 5 failed tries, informs vendor that PIN confirmation is locked and Admin override is required.

### 4. Menu & Option Groups Manager (`VendorMenuScreen`, `MenuItemEditorScreen`, `OptionGroupsEditorScreen`)
- **Menu Screen:** Category chips + **`+ Category`** / edit / delete category actions; dish rows grouped by category plus an **"Uncategorized"** section for items with `category_id == null` (e.g., after deleting a category). Every row displays thumbnail, name, `formatPesewas(price_pesewas)`, `Popular` badge, and a prominent **Available / Sold out** switch (`setMenuItemAvailability`).
- **Dish Editor (`MenuItemEditorScreen`):** Add or edit dish name, description, GH₵ price input (`parseCediInputToPesewas`), category picker (including Uncategorized), `Popular` toggle, `Available` toggle, and **Photo Picker** button (compresses & uploads to `public-assets/vendors/<vendorId>/items/<uuid>.jpg`). Deleting a dish referenced by past orders (`code == "23503"`) shows *"This item is part of past orders and cannot be deleted — mark it Sold out instead."*
- **Option Groups Editor (`OptionGroupsEditorScreen`):** Manage a dish's `item_option_groups` (`name`, `Required` toggle, `min_select`, `max_select`, `sort_order`) and nested `item_options` (`name`, `+GH₵` delta parsed via `parseCediInputToPesewas`, `Default` toggle, `Available` switch).

### 5. Earnings & Payouts (`VendorEarningsScreen`)
- Summary hero card computed from `vendor_payout_ledger`:
  - **Balance Owed** (`balanceOwedPesewas`)
  - **Total Net Earnings** (`totalEarningsPesewas`)
  - **Settled Payouts** (`totalSettledPesewas`, positive magnitude)
- Scrollable chronological ledger list showing `order_earning`, `payout_settled`, and `adjustment` entries with formatted signed GH₵ amounts, timestamps, and notes, plus pull-to-refresh.

### 6. Store Settings (`VendorStoreSettingsScreen`)
- **Open / Closed** store status switch (disabled if `is_active == false`).
- Cover photo & logo photo pickers (uploading to `public-assets/vendors/<vendorId>/cover_<uuid>.jpg` and `logo_<uuid>.jpg`).
- Editable store name, description, category tags, campus location (`CatalogRepository.getCampusLocations()`), stall/address notes, minimum order (`GH₵` → `min_order_pesewas`), and prep time (`prep_time_min`–`prep_time_max` min).
- Read-only platform info card showing `approval_status`, effective commission rate (`vendor.commission_bps ?: platformSettings.defaultCommissionBps` via `CatalogRepository.getPlatformSettings()`), and store rating (`rating_avg` / `rating_count`), plus **Sign out**.

---

## 5. Verification & Testing Strategy (Exit Gate for Phase 3)

Phase 3 is complete when all of the following pass cleanly:
1. **Pure JVM Domain Unit Tests (`:core:model:test`):**
   - `parseCediInputToPesewas` & `formatPesewasAsCediInput` (exact integer parsing; rejects floats/negatives/>2 decimals).
   - `generateVendorSlug`, `resolvePrimaryManagedVendor` priority (`APPROVED && isActive` > `APPROVED && !isActive` > `PENDING` > `REJECTED`, newest tiebreak), `OrderStatus.toVendorOrderTab` (`PENDING_PAYMENT` / `PAYMENT_FAILED` return `null`), `validateOptionGroupDraft`, and `calculateVendorEarningsSummary` signed ledger math.
   - `Order` JSON decoding with `commission_bps`, `commission_pesewas`, `vendor_net_pesewas` alongside backward-compatible defaults.
2. **Supabase Layer Tests (`:core:supabase:testDebugUnitTest`):**
   - `SupabaseErrorMapperTest` preserving SQLSTATE `code` on `AppError.Validation` (`23503`, `23505`, `22023`) and `AppError.Unauthorized` (`42501`).
   - Vendor RPC param serialization tests confirming `apply_as_vendor` and `vendor_cancel_order` serialize explicit `null` keys under `ChowDashJson` (`encodeDefaults = false`), vendor update patch excludes all 9 `guard_vendor_columns` fields, and `StoragePathBuilder` enforces `vendors/<vendorId>/...` rejecting `..` or leading `/`.
3. **Vendor App ViewModel Tests (`:app-vendor:testDebugUnitTest`):**
   - Onboarding gate routing (`NoStore` / `Pending` / `Rejected` / `Approved` / `ApprovedSuspended`) and `applyAsVendor` `23505` duplicate-slug inline error.
   - Live Orders queue filtering out `pending_payment` / `payment_failed`, Realtime `INSERT` + `UPDATE` handling, Accept/Reject/Preparing/Ready/Cancel transitions, `get_active_order_contact` call action, and Pickup `confirm_delivery` wrong-PIN (`status != DELIVERED` HTTP 200) vs locked (`42501`) vs confirmed (`status == DELIVERED`).
   - Menu & Option Groups CRUD (including Uncategorized dishes), 1-tap `is_available` toggle with rollback on failure, `23503` delete-in-use guidance, photo upload state handling, Earnings summary math, and Store Settings validation (`prepTimeMax >= prepTimeMin`).
4. **Full Android Build & Regression Gate:**
   - `./gradlew :core:model:test :core:designsystem:testDebugUnitTest :core:supabase:testDebugUnitTest :app-customer:testDebugUnitTest :app-vendor:testDebugUnitTest :app-vendor:assembleDebug` exits 0 with 0 failures, 0 warnings, and valid `android/app-vendor/build/outputs/apk/debug/app-vendor-debug.apk`.
