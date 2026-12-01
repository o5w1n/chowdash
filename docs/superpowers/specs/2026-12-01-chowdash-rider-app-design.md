# ChowDash Phase 4 Design Document: Rider Android App

**Date:** 2026-12-01
**Status:** Ready for User Approval
**Campus Scope:** Academic City University (Haatso, Accra, Ghana) and environs (`5.6919, -0.2070`)
**Currency:** Ghanaian Cedi (`GHS` / GH₵), stored and computed in integer **pesewas** (`100 pesewas = GH₵ 1.00`)
**Platform Build Order:** Phase 1: Supabase Backend *(Complete @ `80068b1`)* → Phase 2: Customer App *(Complete @ `c7e0455`)* → Phase 3: Vendor App *(Complete @ `67c2849`)* → **Phase 4: Rider App (this document)** → Phase 5: Admin Dashboard

---

## 1. Intent & Scope

Phase 4 adds the **ChowDash Rider Android App** (`:app-rider`, `com.chowdash.rider`) to the existing multi-module `android/` Gradle workspace, reusing `:core:model`, `:core:designsystem`, and `:core:supabase` (including existing `AuthRepository`, `CatalogRepository`, `OrderRepository`, `ChatRepository`, and `StorageRepository`).

The Rider App gives campus delivery riders a complete mobile dispatch and fulfillment console: self-service onboarding & approval gating (`apply_as_rider`), an Online/Offline availability switch, a live Realtime open-delivery job pool with COD cash-limit enforcement, single-active-job fulfillment with embedded MapLibre/OSM campus route visualization, foreground GPS + Realtime Broadcast location streaming (`order-tracking:<orderId>` with a debug-only emulator move simulator), customer calling & in-app order chat, strict Proof-of-Delivery photo capture (`TakePicture` + `PickVisualMedia` fallback to private bucket `delivery-proofs`) paired with 4-digit Customer PIN verification (`confirm_delivery`), and transparent Earnings (`rider_payout_ledger`) & Cash-on-Hand (`rider_cash_ledger`) ledgers.

---

## 2. Goals, Non-Goals & Anti-Goals

### Goals
- **Seamless multi-module reuse:** Add `:app-rider` inside `android/` (`settings.gradle.kts`), extending `:core:model` (rider DTOs & pure helpers) and `:core:supabase` (`RiderRepository`, `StorageRepository.uploadDeliveryProof`) with zero breaking changes to `:app-customer` or `:app-vendor`.
- **Self-service onboarding & approval gate:** Any authenticated user without an approved rider profile can apply (`apply_as_rider`), see a clear **Pending Approval** screen with refresh, or view an admin **`rejection_reason`** and resubmit (via `apply_as_rider` upsert).
- **Live open-pool dispatch & single-active-job cap:** While `is_online == true`, show open delivery jobs (`fulfillment_mode = 'delivery'`, `rider_id IS NULL`, `status IN ('preparing', 'ready_for_pickup')`) via `orders_select_rider` RLS + Realtime updates. Enforce the single-active-job cap (all 5 non-terminal statuses: `placed`, `accepted`, `preparing`, `ready_for_pickup`, `picked_up`) and surface the **COD cash limit** (`cash_on_hand_pesewas >= platform_settings.rider_cash_limit_pesewas`, default GH₵ 300.00) clearly on COD jobs.
- **Active delivery fulfillment with live map & GPS:**
  - Claim (`claim_delivery_job`), Unclaim before pickup (`rider_unclaim_delivery`), Mark Picked Up (`rider_mark_picked_up`), Call Customer (`get_active_order_contact` → `Intent.ACTION_DIAL`), and Chat with Customer (`ChatRepository`, reusing Phase 2's `order_messages` Realtime flow).
  - Embedded **MapLibre/OSM** campus map plotting vendor pickup pin, campus drop-off pin, live rider marker, and route polyline (reusing Phase 2's MapLibre `11.13.0` + OSM setup with zero Google Maps key).
  - Foreground GPS streaming (`LocationManager` with runtime `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` permission) broadcasting `RiderLocationEvent` to `"order-tracking:<orderId>"` (`event = "rider_location"`) and throttling DB snapshots to `rider_profiles` (`current_lat`, `current_lng`, `last_location_at`), plus a **`BuildConfig.DEBUG`-only** emulator step simulator for testing without GPX files.
- **Strict Proof-of-Delivery + 4-digit PIN handoff:**
  - Only enabled once `order.status == PICKED_UP` (matching `delivery-proofs` RLS).
  - Capture photo via native camera (`ActivityResultContracts.TakePicture` + `FileProvider`) OR choose via Photo Picker fallback (`ActivityResultContracts.PickVisualMedia`), compress to JPEG (`max 1280px`, `82%`), upload to private bucket `delivery-proofs` at `<orderId>/<uuid>.jpg`, and submit `confirm_delivery(orderId, customerCode, photoPath)`.
  - Handle HTTP 200 wrong-PIN responses (`returnedOrder.status != DELIVERED` on attempts 1–5) vs `42501` lockout (attempt 6+) cleanly without ever marking an unverified delivery complete.
- **Transparent Earnings & COD Cash Ledgers:** Display `rider_payout_ledger` (Balance Owed, Total Delivery Earnings, Settled Payouts) and `rider_cash_ledger` (Cash on Hand vs COD Limit progress bar, COD Collected, Cash Remitted) strictly in integer pesewas / GH₵.
- **Verified build & JVM tests:** Verify `:core:model`, `:core:designsystem`, `:core:supabase`, `:app-customer`, `:app-vendor`, and `:app-rider` with JVM unit tests and build a clean `app-rider-debug.apk`.

### Non-Goals
- Background `ForegroundService` GPS tracking when the app is killed (Phase 4 streams live GPS while the active-delivery screen is foregrounded; background service + FCM push notifications are post-MVP).
- Turn-by-turn voice navigation (riders can tap **Open in Maps** `geo:` intent for external turn-by-turn if needed).
- Rider ID/license document upload (Phase 1 has no rider document storage bucket; onboarding collects vehicle type, optional plate number, and contact phone).
- Admin Web Dashboard (Phase 5) or Phone OTP auth.

### Anti-Goals
- **Direct `UPDATE` of guarded `rider_profiles` columns:** Never send any of the 7 `guard_rider_profile_columns`-protected columns (`user_id`, `approval_status`, `is_approved`, `reviewed_by`, `reviewed_at`, `rejection_reason`, `cash_on_hand_pesewas`) in any rider `UPDATE` payload. Always use separate minimal allowlisted patches (`RiderOnlinePatch`, `RiderLocationPatch`, `RiderVehiclePatch`).
- **Toggling `is_online = true` when unapproved, suspended, or role-mismatched:** Guard in UI + ViewModel (`approval_status == APPROVED && is_approved && userProfile.isActive && userProfile.role == "rider"`), matching `guard_rider_profile_columns` (`42501`) and `private.is_approved_rider()`.
- **Uploading proof photo before `PICKED_UP`:** `delivery-proofs` RLS strictly requires `o.status = 'picked_up'`; never upload proof photos in `preparing` or `ready_for_pickup`.
- **Blind HTTP-200 delivery confirmation:** Never treat `confirm_delivery` HTTP 200 as delivered unless `returnedOrder.status == OrderStatus.DELIVERED`.
- **Floating-point money math:** Keep all earnings, COD cash-on-hand, and limit math strictly in integer `Int` pesewas.
- **Hardcoded secrets or release cleartext:** Debug-only `network_security_config.xml` (`10.0.2.2` / `localhost`); release builds stay HTTPS-only.

---

## 3. Architecture & Module Extensions

### Existing Workspace Reuse (`android/`)
- **Toolchain & SDK:** Same Gradle `8.13`, Kotlin `2.1.20`, AGP `8.9.1`, JDK 17, `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`, manual `RiderAppContainer` DI (no Hilt/KSP), Ember `ChowDashTheme`, MapLibre `11.13.0` (`libs.maplibre.android` already in `libs.versions.toml`).

### `:core:model` Additions (Non-Breaking)
- **New `RiderModels.kt`:**
  - `enum class VehicleType { @SerialName("motorbike") MOTORBIKE, @SerialName("bicycle") BICYCLE, @SerialName("foot") FOOT, @SerialName("car") CAR }`
  - `enum class RiderPayoutEntryType { @SerialName("delivery_earning") DELIVERY_EARNING, @SerialName("payout_settled") PAYOUT_SETTLED, @SerialName("adjustment") ADJUSTMENT }`
  - `enum class RiderCashEntryType { @SerialName("cod_collected") COD_COLLECTED, @SerialName("cash_remitted") CASH_REMITTED, @SerialName("adjustment") ADJUSTMENT }`
  - `@Serializable data class RiderProfile(...)` matching all 15 columns of `public.rider_profiles` (`user_id`, `vehicle_type`, `plate_number`, `approval_status: ApprovalStatus`, `is_approved`, `reviewed_by`, `reviewed_at`, `rejection_reason`, `is_online`, `current_lat`, `current_lng`, `last_location_at`, `cash_on_hand_pesewas`, `created_at`, `updated_at`).
  - `@Serializable data class RiderPayoutLedgerEntry(...)` matching `public.rider_payout_ledger`.
  - `@Serializable data class RiderCashLedgerEntry(...)` matching `public.rider_cash_ledger`.
  - `data class RiderEarningsSummary(val totalEarningsPesewas: Int, val totalSettledPesewas: Int, val totalAdjustmentsPesewas: Int, val balanceOwedPesewas: Int)`
  - `data class RiderCashSummary(val totalCodCollectedPesewas: Int, val totalRemittedPesewas: Int, val totalAdjustmentsPesewas: Int, val netCashOnHandPesewas: Int)`
  - **Pure domain utilities:**
    - `isCodLimitReached(cashOnHandPesewas: Int, riderCashLimitPesewas: Int): Boolean` (`cashOnHandPesewas >= riderCashLimitPesewas`, matching Phase 1 `claim_delivery_job:502-507`).
    - `OrderStatus.isRiderActiveStatus(): Boolean` (`true` for `PLACED`, `ACCEPTED`, `PREPARING`, `READY_FOR_PICKUP`, `PICKED_UP`; `false` for `PENDING_PAYMENT`, `PAYMENT_FAILED`, `DELIVERED`, `CANCELLED`).
    - `Order.isClaimableOpenDelivery(): Boolean` (`fulfillmentMode == FulfillmentMode.DELIVERY && riderId == null && (status == OrderStatus.PREPARING || status == OrderStatus.READY_FOR_PICKUP)`).
    - `calculateRiderEarningsSummary(entries: List<RiderPayoutLedgerEntry>): RiderEarningsSummary` (`delivery_earning` positive, `payout_settled` negative → positive `totalSettledPesewas`, `balanceOwedPesewas = sum(amountPesewas)`).
    - `calculateRiderCashSummary(entries: List<RiderCashLedgerEntry>): RiderCashSummary` (`cod_collected` positive, `cash_remitted` negative → positive `totalRemittedPesewas`, `netCashOnHandPesewas = sum(amountPesewas)`).

### `:core:supabase` Additions (Non-Breaking)
- **`AuthRepository` addition:** Add defaulted `suspend fun currentUserEmail(): String? = null` (implemented in `SupabaseAuthRepository` via `auth.currentUserOrNull()?.email`) so `RiderProfileScreen` can display account email without breaking `:app-customer` or `:app-vendor` fakes.
- **`StoragePathBuilder` & `StorageRepository` additions:**
  - `StoragePathBuilder.buildDeliveryProofPath(orderId: Long, fileName: String): String` — validates `orderId > 0`, `fileName` non-blank, no `/`, `\`, or `..`, returning `"$orderId/$fileName"` (matching `delivery-proofs` RLS regex `^[0-9]+/.+` and `confirm_delivery` check `LIKE (order_id::text || '/_%')`).
  - `StorageRepository.uploadDeliveryProof(orderId: Long, fileName: String, bytes: ByteArray, contentType: String = "image/jpeg"): Result<String>` — uploads to private bucket `"delivery-proofs"` with `upsert = false` and returns the **storage path** (`"$orderId/$fileName"`), NOT a public URL, because `confirm_delivery(p_order_id, p_customer_code, p_photo_path)` expects the object path! *(Update `FakeStorageRepository` in `:app-vendor` tests in the same commit so `:app-vendor:testDebugUnitTest` stays 100% green.)*
- **`RiderRepository` / `SupabaseRiderRepository`:**
  - **Onboarding & Profile:**
    - `suspend fun getOwnRiderProfile(): Result<RiderProfile?>` (`from("rider_profiles").select { filter { eq("user_id", uid) } }.decodeSingleOrNull()`).
    - `suspend fun applyAsRider(request: ApplyAsRiderRequest): Result<RiderProfile>` (`apply_as_rider(p_vehicle_type, p_plate_number, p_phone)` — **no Kotlin `= null` defaults** on `ApplyAsRiderRpcParams` so all 3 keys serialize explicitly under `ChowDashJson`).
    - `suspend fun setRiderOnline(isOnline: Boolean): Result<RiderProfile>` (updates ONLY `is_online` via `RiderOnlinePatch`).
    - `suspend fun updateRiderVehicle(vehicleType: VehicleType, plateNumber: String?): Result<RiderProfile>` (trims & normalizes blank `plateNumber` to `null` matching `apply_as_rider`, and updates ONLY `vehicle_type`, `plate_number` via `RiderVehiclePatch` with no `= null` default so clearing plate serializes explicit `null`).
    - `suspend fun updateRiderLocationSnapshot(lat: Double, lng: Double, lastLocationAtIso: String): Result<Unit>` (updates ONLY `current_lat`, `current_lng`, `last_location_at` via `RiderLocationPatch`).
  - **Live Location Broadcast (matches Customer `OrderRepository.observeRiderLocation`):**
    - `suspend fun broadcastRiderLocation(orderId: Long, event: RiderLocationEvent): Result<Unit>` — guards channel creation/subscription with a `Mutex` and awaits `subscribe(blockUntilSubscribed = true)` before broadcasting event `"rider_location"` on public Realtime channel `"order-tracking:$orderId"` (`isPrivate = false`), caching the active channel per `orderId` (with `stopBroadcastingLocation(orderId)` cleanup).
  - **Dispatch & Active Delivery:**
    - `suspend fun getOpenDeliveryJobs(): Result<List<Order>>` (`fulfillment_mode = 'delivery'`, `rider_id IS NULL`, `status IN ('preparing', 'ready_for_pickup')`, ordered by `ready_at ASC NULLS LAST, created_at ASC`).
    - `suspend fun getActiveAssignedOrder(): Result<Order?>` (`rider_id = uid`, `status IN ('placed', 'accepted', 'preparing', 'ready_for_pickup', 'picked_up')`, ordered by `created_at DESC`, limit 1).
    - `suspend fun getCompletedDeliveries(): Result<List<Order>>` (`rider_id = uid`, `status = 'delivered'`, ordered by `created_at DESC, id DESC` — note vendor/admin cancellations clear `rider_id = NULL` in Phase 1).
    - `fun observeRiderOrders(): Flow<Order>` — subscribes to `public.orders` via base `PostgresAction` (decoding `Insert` and `Update`, ignoring `Delete`). **RLS Realtime Caveat:** Because Supabase Realtime filters `UPDATE` against `SELECT` RLS on the *new* row, a rider will NOT receive Realtime updates when another rider claims an open job (`rider_id` becomes another user) or when a vendor/admin cancels their active order (`rider_id` cleared to `NULL`). Therefore `RiderJobsScreen` and `ActiveDeliveryScreen` pair Realtime with `ON_RESUME` refresh, pull-to-refresh, periodic foreground reconciliation (~15s), and immediate `getActiveAssignedOrder()` re-fetch on `42501`/`22023` action errors!
    - `suspend fun claimDeliveryJob(orderId: Long): Result<Order>` (`claim_delivery_job(p_order_id)`).
    - `suspend fun unclaimDelivery(orderId: Long, reason: String? = null): Result<Order>` (`rider_unclaim_delivery(p_order_id, p_reason)` — no `= null` default on RPC DTO).
    - `suspend fun markPickedUp(orderId: Long): Result<Order>` (`rider_mark_picked_up(p_order_id)`).
    - `suspend fun confirmDeliveryWithProof(orderId: Long, customerCode: String, photoPath: String): Result<Order>` (`confirm_delivery(p_order_id, p_customer_code, p_photo_path)`).
    - `suspend fun getActiveOrderContact(orderId: Long): Result<ActiveOrderContact>` (`get_active_order_contact(p_order_id)`).
  - **Ledgers:**
    - `suspend fun getRiderPayoutLedger(): Result<List<RiderPayoutLedgerEntry>>` (explicitly filtered `eq("rider_id", uid)`, `ORDER BY created_at DESC, id DESC`, nullable `orderId`/`note`/`recordedBy`).
    - `suspend fun getRiderCashLedger(): Result<List<RiderCashLedgerEntry>>` (explicitly filtered `eq("rider_id", uid)`, `ORDER BY created_at DESC, id DESC`, nullable `orderId`/`note`/`recordedBy`).

### `:app-rider` (`com.chowdash.rider`)
- Single `MainActivity` + `ChowDashRiderApp` + `RiderAppContainer` + `RiderNavHost` + debug-only `network_security_config.xml` (`10.0.2.2` / `localhost`) + `FileProvider` (`com.chowdash.rider.fileprovider`, `cache-path` `delivery_proofs/`) for native `TakePicture` camera capture.
- `RiderImageCompressor` (`ImageCompressor` interface + Android implementation, max `1280px`, JPEG `82%`).
- `RiderLocationTracker` (`LocationTracker` interface + Android `LocationManager` foreground implementation with permission-safe updates, plus debug-only campus waypoint simulator when `BuildConfig.DEBUG` is true).
- `RiderDeliveryMap`: MapLibre `11.13.0` + OSM raster tiles (reusing Phase 2's `HttpRequestUtil` user-agent and lifecycle observer pattern without duplicate `onStart`/`onResume` calls), rendering vendor pickup pin, campus drop-off pin, live rider marker, and Ember route polyline.

---

## 4. Screen-by-Screen UX & Backend Binding

### 1. Auth & Approval Gate (`RiderAuthScreen`, `RiderGateScreen`)
- **Signed out:** Email & password **Sign In** / **Create Rider Account** (Full Name + Phone). Handles email-confirmation-required sign-up cleanly without looping.
- **Signed in:** Fetches `authRepository.getProfile()` + `riderRepository.getOwnRiderProfile()`:
  - **No `rider_profiles` row:** Routes to `RiderApplicationScreen`.
  - **`approval_status == PENDING`:** **Application Under Review** screen (vehicle type, plate number, **Refresh status**, **Sign out**).
  - **`approval_status == REJECTED`:** **Application Not Approved** card displaying `rejection_reason`, **Update & Resubmit Application** CTA (pre-filled), and **Sign out**.
  - **`approval_status == APPROVED` && `is_approved == true`:** Enters the 4-tab main Rider console (**Jobs**, **Active**, **Earnings**, **Profile**). If `userProfile.isActive == false` or `userProfile.role != "rider"`, displays a prominent read-only warning banner (*"Account suspended or not active as a rider — contact ChowDash support"*) and disables the Online switch.

### 2. Rider Application (`RiderApplicationScreen`)
- Collects **Vehicle Type** selector (`Motorbike`, `Bicycle`, `On Foot`, `Car`), optional **Plate Number** (suggested for Motorbike/Car, hidden or optional for Foot/Bicycle), and **Contact Phone** (pre-filled from `profiles.phone`).
- Submits via `apply_as_rider(p_vehicle_type, p_plate_number, p_phone)` (supports both first-time application and rejected-application resubmission via SQL upsert) and navigates to **Pending Approval**.

### 3. Available Jobs Pool (`RiderJobsScreen`)
- **Top status strip:** Prominent **`Online | Offline`** switch (`setRiderOnline` with optimistic update & rollback; disabled if suspended or while an active delivery is in progress only if desired — note riders *can* go offline after claiming to stop seeing new jobs without dropping their active job!).
- **COD Cash Limit banner:** Shows current `cash_on_hand_pesewas` vs `platform_settings.rider_cash_limit_pesewas`. When `isCodLimitReached(...)` is `true`, shows an amber warning banner (*"COD cash limit reached (GH₵ X / GH₵ Y) — remit cash to admin before claiming COD jobs; MoMo jobs remain available"*) and disables **Claim Job** on COD cards while keeping MoMo cards claimable!
- **Active-job banner:** If the rider already has an active assigned order, displays a pinned **"Active delivery in progress → Open"** card and disables claiming a second job (matching Phase 1's single-active-job cap).
- **Offline state:** Explains *"Go Online to see open campus deliveries"* with a 1-tap **Go Online** button.
- **Open Job Cards (when Online):** Hydrated by cross-referencing `CatalogRepository.getVendors()` (`VendorSummary.name`, `campusLocationId`, `addressNotes`, `lat`, `lng`) and `CatalogRepository.getCampusLocations()` (`name`, `landmarkNotes`) so each card shows vendor name + campus pickup zone, drop-off hostel/hall/gate name, payment badge (`MoMo Paid` vs `COD — Collect GH₵ X`), estimated rider payout (`formatPesewas(order.riderPayoutPesewas)`), status pill (`Preparing` vs `Ready for Pickup`), and **Claim Job** button (`claim_delivery_job`). Pull-to-refresh and `ON_RESUME` refresh reconcile jobs claimed by other riders; race-condition `22023` displays *"Another rider just claimed this delivery"* and immediately refreshes the pool.

### 4. Active Delivery Console, Map, Chat & Proof-of-Delivery (`ActiveDeliveryScreen`, `RiderOrderChatScreen`)
- **Empty state:** *"No active delivery"* with quick button to jump to **Jobs**.
- **Active Delivery View:**
  - **Embedded MapLibre/OSM Map (`RiderDeliveryMap`):** Shows vendor pickup point, customer campus location pin, live rider GPS dot, and Ember route polyline, plus an **Open in Maps** button (`geo:` intent).
  - **Live GPS Indicator + Debug Simulator:** When `status` is active (`preparing`, `ready_for_pickup`, `picked_up`), streams foreground GPS (requesting `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` cleanly, with graceful fallback if denied) → broadcasts `RiderLocationEvent` to `"order-tracking:<orderId>"` + throttled `updateRiderLocationSnapshot`. In `BuildConfig.DEBUG` builds only, shows a compact **"Simulate Move (Debug)"** button to step along campus coordinates toward the drop-off pin for emulator testing.
  - **Pickup & Drop-off Details:** Hydrated from `OrderRepository.getOrderWithItems(orderId)` (line items + fallback vendor coords/name) cross-referenced with `CatalogRepository.getVendors()` (stall notes `addressNotes`) and `CatalogRepository.getCampusLocations()` (drop-off name & `landmarkNotes`), handling `null` gracefully if a vendor is deactivated mid-delivery; highlights exact **`Collect GH₵ X Cash`** banner for COD orders.
  - **Quick Communication:** **Call Customer** (`get_active_order_contact` → `Intent.ACTION_DIAL`) and **Chat with Customer** (`RiderOrderChatScreen` reusing `ChatRepository` + Realtime `order_messages`, with sending gated by `order.status.isChatWritable()` so admin pre-assigned `placed`/`accepted` orders show a read-only notice until `preparing`).
  - **Stage Progression CTAs:**
    - `placed` / `accepted`: *"Waiting for vendor to finish preparing..."* (admin pre-assigned order; unclaim disabled in SQL for `placed`/`accepted`).
    - `preparing`: *"Vendor is preparing order"* + secondary **Unclaim Delivery** button (`rider_unclaim_delivery` with optional reason dialog).
    - `ready_for_pickup`: Primary **Mark Picked Up** (`rider_mark_picked_up`) + secondary **Unclaim Delivery**.
    - `picked_up`: **Complete Delivery** card:
      1. **Proof-of-Delivery Photo** (required): **Take Photo** (`TakePicture` via `FileProvider`) + **Choose Photo** (`PickVisualMedia` fallback) → compresses & uploads to private `delivery-proofs/<orderId>/<uuid>.jpg`, displaying local preview + uploaded checkmark.
      2. **4-Digit Customer PIN Input** + **Confirm Delivery** button (`confirm_delivery(orderId, code, photoPath)`):
         - Verifies `returnedOrder.status == OrderStatus.DELIVERED`: if unchanged (HTTP 200 wrong PIN attempts 1–5), keeps screen active and shows inline wrong-PIN error; if `AppError.Unauthorized(code = "42501")` with `message.contains("locked", ignoreCase = true)` (locked after 5 failed tries), locks input and displays *"Delivery PIN is locked — contact ChowDash Admin for override"* (other `42501` errors surface as auth/reassignment errors and trigger an active-order refresh); on `DELIVERED`, immediately refreshes `getOwnRiderProfile()` (updating `cash_on_hand_pesewas` and COD limit banner), shows completion summary, and clears active job.
  - **Graceful cancellation/reassignment handling:** Because `vendor_cancel_order` and `admin_cancel_order` clear `rider_id = NULL` (preventing Realtime `UPDATE` delivery under `orders_select_rider` RLS), `ActiveDeliveryViewModel` reconciles on `ON_RESUME`, pull-to-refresh, and RPC `42501`/`22023` errors: if `getActiveAssignedOrder()` returns `null` while an active order was loaded, it displays *"This order was cancelled or reassigned"* and clears the active job cleanly.

### 5. Earnings & COD Cash Ledger (`RiderEarningsScreen`)
- **Segmented toggle:** **Payouts** (`rider_payout_ledger`) | **Cash on Hand** (`rider_cash_ledger`).
- **Payouts Tab:** Hero summary card (**Balance Owed**, **Total Delivery Earnings**, **Settled Payouts** positive magnitude) + chronological list of `delivery_earning`, `payout_settled`, `adjustment` rows + recent completed deliveries count.
- **Cash on Hand Tab:** Hero card showing **Cash on Hand** (`riderProfile.cashOnHandPesewas`) vs **COD Limit** (`platformSettings.riderCashLimitPesewas`) with progress indicator + **Total COD Collected** / **Total Remitted** + chronological `cod_collected`, `cash_remitted`, `adjustment` rows.

### 6. Rider Profile & Settings (`RiderProfileScreen`)
- **Online / Offline** status switch (synced with `Jobs` tab).
- **Vehicle & Plate Editor:** Edit `vehicle_type` and `plate_number` (`updateRiderVehicle`, strictly allowlisted patch) + save confirmation.
- **Account Info Card:** Name, email, phone, `approval_status`, current Cash on Hand / COD limit, and **Sign out** button.

---

## 5. Verification & Testing Strategy (Exit Gate for Phase 4)

Phase 4 is complete when all of the following pass cleanly:
1. **Pure JVM Domain Unit Tests (`:core:model:test`):**
   - `RiderProfile`, `RiderPayoutLedgerEntry`, `RiderCashLedgerEntry`, `VehicleType` snake_case JSON decoding.
   - `isCodLimitReached` (`<` false, `==` true, `>` true), `OrderStatus.isRiderActiveStatus()` (all 9 statuses), `Order.isClaimableOpenDelivery()`, `calculateRiderEarningsSummary`, `calculateRiderCashSummary`.
2. **Supabase Layer Tests (`:core:supabase:testDebugUnitTest`):**
   - `StoragePathBuilderTest` for `buildDeliveryProofPath(orderId, fileName)` (`"42/proof.jpg"`, rejecting `orderId <= 0`, blank, `/`, `\`, `..`).
   - `RiderRepositoryPayloadTest`:
     - `ApplyAsRiderRpcParams` and `RiderUnclaimRpcParams` serialize explicit `null` keys under `SupabaseConfig.ChowDashJson` (`encodeDefaults = false`).
     - `RiderOnlinePatch`, `RiderLocationPatch`, and `RiderVehiclePatch` NEVER serialize any of the 7 `guard_rider_profile_columns` fields (`user_id`, `approval_status`, `is_approved`, `reviewed_by`, `reviewed_at`, `rejection_reason`, `cash_on_hand_pesewas`).
3. **Rider App ViewModel Tests (`:app-rider:testDebugUnitTest`):**
   - Auth (sign in, sign up with/without session, validation) & Gate routing (`NoProfile` / `Pending` / `Rejected` with reason / `Approved` / `ApprovedSuspended`) + `RiderApplicationViewModel` (`apply_as_rider` & pre-fill).
   - `RiderJobsViewModel`: offline hides pool, online loads claimable jobs, Realtime `INSERT`/`UPDATE` updates pool, single-active-job blocks claiming a second job, COD limit (`cashOnHand >= limit`) disables COD claims while allowing MoMo claims, race-condition `22023` error handling.
   - `ActiveDeliveryViewModel`: handles all 5 active statuses (`placed`/`accepted`/`preparing`/`ready_for_pickup`/`picked_up`), `unclaim` in `preparing`/`ready_for_pickup`, `markPickedUp` in `ready_for_pickup`, proof photo upload strictly gated to `PICKED_UP` and uploads to `<orderId>/<uuid>.jpg`, `confirmDelivery` requires both uploaded photo + 4-digit PIN, distinguishes HTTP 200 wrong PIN (`status != DELIVERED`) vs `42501` lockout vs `DELIVERED`, Call Customer (`DialPhone`), GPS broadcast + snapshot throttling, and graceful vendor/admin cancellation handling.
   - `RiderOrderChatViewModel`: loads & sends `order_messages`, appends Realtime messages without duplicates.
   - `RiderEarningsViewModel` & `RiderProfileViewModel`: payout & cash summaries, COD limit display, vehicle/plate update, online toggle rollback, and sign out.
4. **Full Android Build & Regression Gate:**
   - `.\gradlew.bat :core:model:test :core:designsystem:testDebugUnitTest :core:supabase:testDebugUnitTest :app-customer:testDebugUnitTest :app-vendor:testDebugUnitTest :app-rider:testDebugUnitTest :app-rider:assembleDebug --console=plain` exits 0 with 0 failures, 0 errors, 0 skipped, 0 compiler warnings, and valid `android/app-rider/build/outputs/apk/debug/app-rider-debug.apk`.
