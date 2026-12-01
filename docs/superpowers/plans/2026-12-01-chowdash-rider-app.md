# ChowDash Phase 4 (Rider Android App) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add the ChowDash Rider Android App (`:app-rider`, `com.chowdash.rider`) to `android/`, extending `:core:model` and `:core:supabase` to deliver rider onboarding & approval gating, live open-delivery job dispatch with COD cash-limit protection, single-active-job fulfillment with MapLibre/OSM campus map + foreground GPS broadcast (+ debug move simulator), customer calling & chat, Proof-of-Delivery photo (`TakePicture` + `PickVisualMedia`) + 4-digit PIN handoff, and Earnings/Cash-on-Hand ledgers while keeping `:app-customer` and `:app-vendor` 100% green.

**Architecture:** Reuses the existing multi-module `android/` Gradle workspace (`:core:model`, `:core:designsystem`, `:core:supabase`, `:app-customer`, `:app-vendor`) by adding `:app-rider` with manual `RiderAppContainer` DI, Ember `ChowDashTheme`, MapLibre `11.13.0` + OSM raster tiles, Coil 3, `FileProvider` + `TakePicture` / `PickVisualMedia`, Android `LocationManager`, and `supabase-kt` 3.1.4 (`Auth`, `Postgrest`, `Realtime`, `Storage`).

**Tech Stack:** Kotlin `2.1.20`, AGP `8.9.1`, Gradle `8.13`, JDK 17, `compileSdk = 35` / `targetSdk = 35` / `minSdk = 26`, Jetpack Compose BOM `2025.02.00`, Navigation Compose `2.8.9`, `supabase-kt` BOM `3.1.4`, Ktor OkHttp `3.0.3`, `kotlinx-serialization-json` `1.7.3`, `kotlinx-coroutines` `1.9.0`, MapLibre Android `11.13.0`, Coil 3 (`3.2.0`), JUnit 4 + `kotlinx-coroutines-test`.

**Spec:** `docs/superpowers/specs/2026-12-01-chowdash-rider-app-design.md`

---

## Global Constraints

- **Workspace & toolchain:** Same `android/` workspace, Gradle `8.13`, Kotlin `2.1.20`, AGP `8.9.1`, JDK 17, `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`, manual `RiderAppContainer` DI (no Hilt/KSP), Ember `ChowDashTheme`.
- **Zero breaking changes to `:app-customer` and `:app-vendor`:** Every `:core:model` and `:core:supabase` addition uses new files/types or backward-compatible defaults (`AuthRepository.currentUserEmail(): String? = null`; update `VendorFakes.FakeStorageRepository` if adding `uploadDeliveryProof` to `StorageRepository`), keeping both `:app-customer:testDebugUnitTest` and `:app-vendor:testDebugUnitTest` 100% green.
- **Money math:** Integer pesewas (`Int`) everywhere (`100 pesewas = GH₵ 1.00`, formatted via `formatPesewas`). Zero `Float`/`Double` money math.
- **Auth & security:** Email & password only. Debug builds use `src/debug/res/xml/network_security_config.xml` permitting cleartext strictly for `10.0.2.2` and `localhost`; release builds remain HTTPS-only. Never commit keys or secrets.
- **Guarded `rider_profiles` columns:** Never send any of the 7 `guard_rider_profile_columns` fields (`user_id`, `approval_status`, `is_approved`, `reviewed_by`, `reviewed_at`, `rejection_reason`, `cash_on_hand_pesewas`) in any rider `UPDATE` payload. Always use separate minimal allowlisted patch DTOs (`RiderOnlinePatch`, `RiderLocationPatch`, `RiderVehiclePatch`).
- **PostgREST RPC null-key safety:** Under `SupabaseConfig.ChowDashJson` (`explicitNulls = true, encodeDefaults = false`), `ApplyAsRiderRpcParams`, `RiderUnclaimRpcParams`, and `RiderVehiclePatch` MUST omit Kotlin `= null` defaults so nullable keys serialize explicitly and never trigger `PGRST202` or silent no-ops.
- **Proof-of-Delivery upload window & path:** Upload to private bucket `"delivery-proofs"` strictly when `order.status == OrderStatus.PICKED_UP`, at `"$orderId/<uuid>.jpg"` (`upsert = false`), returning the storage path (NOT a public URL).
- **Strict PIN confirmation & `42501` differentiation:** `confirm_delivery` returns HTTP 200 with unchanged `status == PICKED_UP` on wrong PIN attempts 1–5; confirm ONLY when `returnedOrder.status == OrderStatus.DELIVERED`. Enter PIN-locked UI ONLY when `error.code == "42501" && error.message.contains("locked", ignoreCase = true)`; treat other `42501` errors as auth/reassignment failures and refresh active order.
- **Realtime RLS reconciliation:** Because Supabase Realtime filters `UPDATE` against `SELECT` RLS on the *new* row, vendor/admin cancellations (`rider_id = NULL`) and competing claims (`rider_id = other_uid`) will NOT arrive via Realtime; pair `observeRiderOrders()` with `ON_RESUME`, pull-to-refresh, periodic foreground reconciliation, and action-error recovery.
- **Windows Gradle execution:** Use `.\gradlew.bat` in `android/`. Subagents run sandboxed; parent controller runs Gradle commands when cache/network requires it.

## Review Focus

1. **Proof-of-Delivery `PICKED_UP` gate, wrong-PIN HTTP 200 vs `42501` locked vs reassignment:** Proof upload is blocked unless `status == PICKED_UP`; `confirmDelivery` requires both uploaded photo path and 4-digit PIN; HTTP 200 with `status != DELIVERED` shows inline wrong-PIN error without completing; `42501` enters PIN-locked state ONLY when `message.contains("locked", ignoreCase = true)`, while other `42501` errors trigger active-order reconciliation. *(Pinned in Task 6 `ActiveDeliveryViewModelTest`)*
2. **Realtime RLS blind spots (cancellation & competing claim):** Disappearance of a previously active order from `getActiveAssignedOrder()` surfaces *"This order was cancelled or reassigned"* and clears active state cleanly; `22023` race-condition errors on `claimDeliveryJob` surface *"Another rider just claimed this delivery"* and immediately refresh the open pool. *(Pinned in Task 5 `RiderJobsViewModelTest` & Task 6 `ActiveDeliveryViewModelTest`)*
3. **COD cash-limit (`>=`) & single-active-job cap:** When `cashOnHandPesewas >= riderCashLimitPesewas`, COD jobs are disabled with a warning banner while MoMo jobs remain claimable; when an active assigned order exists (any of the 5 non-terminal statuses `placed`/`accepted`/`preparing`/`ready_for_pickup`/`picked_up`), claiming a second job is disabled. *(Pinned in Task 1 `RiderModelsTest` & Task 5 `RiderJobsViewModelTest`)*
4. **7 guarded `rider_profiles` columns & PostgREST explicit nulls:** `RiderOnlinePatch`, `RiderLocationPatch`, and `RiderVehiclePatch` never serialize any of the 7 `guard_rider_profile_columns` fields; `ApplyAsRiderRpcParams`, `RiderUnclaimRpcParams`, and `RiderVehiclePatch` serialize explicit `null` keys under `ChowDashJson` (`encodeDefaults = false`). *(Pinned in Task 2 `RiderRepositoryPayloadTest`)*
5. **Approved-but-suspended / role-mismatched rider & chat writable gate:** Gate/Online guards check `approvalStatus == APPROVED && isApproved && userProfile.isActive && userProfile.role == "rider"`, disabling Online toggle when suspended/role-mismatched; `ActiveDeliveryScreen` / `RiderOrderChatScreen` gate sending on `order.status.isChatWritable()` (`placed`/`accepted` are read-only). *(Pinned in Task 4 `RiderGateViewModelTest`, Task 5 `RiderJobsViewModelTest`, Task 6 `ActiveDeliveryViewModelTest` & `RiderOrderChatViewModelTest`)*

---

## File Structure

```
android/
├── settings.gradle.kts                                       # Add include(":app-rider")
├── core/
│   ├── model/src/
│   │   ├── main/kotlin/com/chowdash/core/model/
│   │   │   └── RiderModels.kt                                # RiderProfile, VehicleType, Ledgers, pure helpers
│   │   └── test/kotlin/com/chowdash/core/model/
│   │       └── RiderModelsTest.kt
│   └── supabase/src/
│       ├── main/kotlin/com/chowdash/core/supabase/
│       │   ├── AuthRepository.kt / SupabaseAuthRepository.kt # Add defaulted currentUserEmail(): String? = null
│       │   ├── StorageRepository.kt / SupabaseStorageRepository.kt # Add buildDeliveryProofPath & uploadDeliveryProof
│       │   └── RiderRepository.kt / SupabaseRiderRepository.kt
│       └── test/kotlin/com/chowdash/core/supabase/
│           ├── StoragePathBuilderTest.kt                     # Add buildDeliveryProofPath tests
│           └── RiderRepositoryPayloadTest.kt
├── app-vendor/src/test/kotlin/com/chowdash/vendor/fakes/
│   └── VendorFakes.kt                                        # Implement uploadDeliveryProof on FakeStorageRepository
└── app-rider/
    ├── build.gradle.kts                                      # Application com.chowdash.rider (+ MapLibre, Coil 3)
    └── src/
        ├── debug/
        │   ├── AndroidManifest.xml                           # Wire networkSecurityConfig
        │   └── res/xml/network_security_config.xml           # Cleartext strictly for 10.0.2.2 & localhost
        ├── main/
        │   ├── AndroidManifest.xml                           # INTERNET, ACCESS_FINE/COARSE_LOCATION, FileProvider
        │   ├── res/{drawable,mipmap-anydpi-v26,values,xml/file_paths.xml}
        │   └── kotlin/com/chowdash/rider/
        │       ├── ChowDashRiderApp.kt
        │       ├── MainActivity.kt
        │       ├── di/RiderAppContainer.kt
        │       ├── location/RiderLocationTracker.kt
        │       ├── media/RiderImageCompressor.kt
        │       ├── map/RiderDeliveryMap.kt
        │       ├── navigation/{RiderRoutes,RiderNavHost}.kt
        │       └── feature/
        │           ├── auth/{RiderAuthViewModel,RiderAuthScreen}.kt
        │           ├── onboarding/{RiderGateViewModel,RiderGateScreen,RiderApplicationViewModel,RiderApplicationScreen}.kt
        │           ├── jobs/{RiderJobsViewModel,RiderJobsScreen}.kt
        │           ├── delivery/{ActiveDeliveryViewModel,ActiveDeliveryScreen,RiderOrderChatViewModel,RiderOrderChatScreen}.kt
        │           ├── earnings/{RiderEarningsViewModel,RiderEarningsScreen}.kt
        │           └── profile/{RiderProfileViewModel,RiderProfileScreen}.kt
        └── test/kotlin/com/chowdash/rider/
            ├── fakes/RiderFakes.kt
            └── feature/{auth,onboarding,jobs,delivery,earnings,profile}/*Test.kt
```

---

## Tasks

### Task 1: `:core:model` Rider Domain Models, COD Limit, Dispatch & Ledger Helpers

**Files:**
- Create: `android/core/model/src/main/kotlin/com/chowdash/core/model/RiderModels.kt`
- Test: `android/core/model/src/test/kotlin/com/chowdash/core/model/RiderModelsTest.kt`

**Interfaces:**
- Consumes: `kotlinx.serialization`, existing `ApprovalStatus`, `Order`, `OrderStatus`, `FulfillmentMode` in `com.chowdash.core.model`.
- Produces (`com.chowdash.core.model`):
  - `enum class VehicleType` (`MOTORBIKE`, `BICYCLE`, `FOOT`, `CAR` with `@SerialName("motorbike" | "bicycle" | "foot" | "car")`)
  - `enum class RiderPayoutEntryType` (`DELIVERY_EARNING`, `PAYOUT_SETTLED`, `ADJUSTMENT`)
  - `enum class RiderCashEntryType` (`COD_COLLECTED`, `CASH_REMITTED`, `ADJUSTMENT`)
  - `@Serializable data class RiderProfile(...)` matching all 15 columns of `public.rider_profiles`
  - `@Serializable data class RiderPayoutLedgerEntry(...)` matching `public.rider_payout_ledger` (`orderId: Long? = null`, `note: String? = null`, `recordedBy: String? = null`)
  - `@Serializable data class RiderCashLedgerEntry(...)` matching `public.rider_cash_ledger` (`orderId: Long? = null`, `note: String? = null`, `recordedBy: String? = null`)
  - `data class RiderEarningsSummary(val totalEarningsPesewas: Int, val totalSettledPesewas: Int, val totalAdjustmentsPesewas: Int, val balanceOwedPesewas: Int)`
  - `data class RiderCashSummary(val totalCodCollectedPesewas: Int, val totalRemittedPesewas: Int, val totalAdjustmentsPesewas: Int, val netCashOnHandPesewas: Int)`
  - Pure functions:
    - `isCodLimitReached(cashOnHandPesewas: Int, riderCashLimitPesewas: Int): Boolean` (`cashOnHandPesewas >= riderCashLimitPesewas`)
    - `OrderStatus.isRiderActiveStatus(): Boolean` (`true` for `PLACED`, `ACCEPTED`, `PREPARING`, `READY_FOR_PICKUP`, `PICKED_UP`; `false` otherwise)
    - `Order.isClaimableOpenDelivery(): Boolean` (`fulfillmentMode == FulfillmentMode.DELIVERY && riderId == null && (status == OrderStatus.PREPARING || status == OrderStatus.READY_FOR_PICKUP)`)
    - `calculateRiderEarningsSummary(entries: List<RiderPayoutLedgerEntry>): RiderEarningsSummary`
    - `calculateRiderCashSummary(entries: List<RiderCashLedgerEntry>): RiderCashSummary`

- [ ] **Step 1: Write failing unit tests in `RiderModelsTest.kt`**

Assert:
- `isCodLimitReached` *(Review Focus #3)*: `(29999, 30000) == false`, `(30000, 30000) == true`, `(35000, 30000) == true`.
- `OrderStatus.isRiderActiveStatus()` *(Review Focus #3)*: all 9 `OrderStatus` values (`PLACED`, `ACCEPTED`, `PREPARING`, `READY_FOR_PICKUP`, `PICKED_UP` -> `true`; `PENDING_PAYMENT`, `PAYMENT_FAILED`, `DELIVERED`, `CANCELLED` -> `false`).
- `Order.isClaimableOpenDelivery()`: `DELIVERY` + `riderId == null` + `PREPARING`/`READY_FOR_PICKUP` -> `true`; rejects `PICKUP`, non-null `riderId`, `PLACED`, `PICKED_UP`, `DELIVERED`, `CANCELLED`.
- `calculateRiderEarningsSummary`: `+800`, `+1200` (`delivery_earning`), `-1500` (`payout_settled`), `+100` (`adjustment`) -> `totalEarningsPesewas = 2000`, `totalSettledPesewas = 1500`, `totalAdjustmentsPesewas = 100`, `balanceOwedPesewas = 600`.
- `calculateRiderCashSummary`: `+4500`, `+3000` (`cod_collected`), `-5000` (`cash_remitted`), `-200` (`adjustment`) -> `totalCodCollectedPesewas = 7500`, `totalRemittedPesewas = 5000`, `totalAdjustmentsPesewas = -200`, `netCashOnHandPesewas = 2300`.
- Snake-case JSON deserialization for `RiderProfile`, `RiderPayoutLedgerEntry` (with `order_id: null`), and `RiderCashLedgerEntry`.

- [ ] **Step 2: Run `:core:model:test` to verify RED**

Run: `.\gradlew.bat :core:model:test --console=plain`
Expected: FAIL with unresolved rider model symbols.

- [ ] **Step 3: Implement `RiderModels.kt`**

- [ ] **Step 4: Run `:core:model:test :app-customer:testDebugUnitTest :app-vendor:testDebugUnitTest` to verify GREEN**

Run: `.\gradlew.bat :core:model:test :app-customer:testDebugUnitTest :app-vendor:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/core/model/
git commit -m "feat(model): add rider domain models, COD limit, dispatch and ledger helpers"
```

---

### Task 2: `:core:supabase` `currentUserEmail`, `uploadDeliveryProof`, and `RiderRepository`

**Files:**
- Modify: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/AuthRepository.kt` *(add defaulted `suspend fun currentUserEmail(): String? = null`)*
- Modify: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseAuthRepository.kt` *(override `currentUserEmail()` via `auth.currentUserOrNull()?.email`)*
- Modify: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/StorageRepository.kt` *(add `StoragePathBuilder.buildDeliveryProofPath(orderId, fileName)` & `uploadDeliveryProof(...)`)*
- Modify: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseStorageRepository.kt` *(implement `uploadDeliveryProof` uploading to `"delivery-proofs"`, `upsert = false`, returning storage path `"$orderId/$fileName"`)*
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/RiderRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseRiderRepository.kt`
- Modify: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/fakes/VendorFakes.kt` *(implement `uploadDeliveryProof` on `FakeStorageRepository`)*
- Modify: `android/core/supabase/src/test/kotlin/com/chowdash/core/supabase/StoragePathBuilderTest.kt`
- Create: `android/core/supabase/src/test/kotlin/com/chowdash/core/supabase/RiderRepositoryPayloadTest.kt`

**Interfaces:**
- Consumes: `:core:model` (`RiderProfile`, `VehicleType`, `RiderPayoutLedgerEntry`, `RiderCashLedgerEntry`, `ActiveOrderContact`, `RiderLocationEvent`, `Order`).
- Produces (`com.chowdash.core.supabase`):
  - `AuthRepository.currentUserEmail(): String?`
  - `StoragePathBuilder.buildDeliveryProofPath(orderId: Long, fileName: String): String`
  - `StorageRepository.uploadDeliveryProof(orderId: Long, fileName: String, bytes: ByteArray, contentType: String = "image/jpeg"): Result<String>`
  - Payload DTOs (NO Kotlin `= null` defaults on nullable fields!): `ApplyAsRiderRequest`, `ApplyAsRiderRpcParams`, `RiderOrderIdRpcParams`, `RiderUnclaimRpcParams`, `ConfirmDeliveryProofRpcParams`, `RiderOnlinePatch`, `RiderLocationPatch`, `RiderVehiclePatch`.
  - `interface RiderRepository`:
    - `suspend fun getOwnRiderProfile(): Result<RiderProfile?>`
    - `suspend fun applyAsRider(request: ApplyAsRiderRequest): Result<RiderProfile>`
    - `suspend fun setRiderOnline(isOnline: Boolean): Result<RiderProfile>`
    - `suspend fun updateRiderVehicle(vehicleType: VehicleType, plateNumber: String?): Result<RiderProfile>` *(trims & normalizes blank `plateNumber` to `null`)*
    - `suspend fun updateRiderLocationSnapshot(lat: Double, lng: Double, lastLocationAtIso: String): Result<Unit>`
    - `suspend fun broadcastRiderLocation(orderId: Long, event: RiderLocationEvent): Result<Unit>` *(Mutex-guarded channel `"order-tracking:$orderId"`, `isPrivate = false`, awaits `subscribe(blockUntilSubscribed = true)`, broadcasts `"rider_location"`)*
    - `suspend fun stopBroadcastingLocation(orderId: Long)`
    - `suspend fun getOpenDeliveryJobs(): Result<List<Order>>`
    - `suspend fun getActiveAssignedOrder(): Result<Order?>` *(matches all 5 non-terminal statuses: `placed`, `accepted`, `preparing`, `ready_for_pickup`, `picked_up`)*
    - `suspend fun getCompletedDeliveries(): Result<List<Order>>` *(filtered `rider_id = uid`, `status = 'delivered'`, ordered `created_at DESC, id DESC`)*
    - `fun observeRiderOrders(): Flow<Order>` *(base `PostgresAction`, decodes `Insert` and `Update`, ignores `Delete`)*
    - `suspend fun claimDeliveryJob(orderId: Long): Result<Order>`
    - `suspend fun unclaimDelivery(orderId: Long, reason: String? = null): Result<Order>`
    - `suspend fun markPickedUp(orderId: Long): Result<Order>`
    - `suspend fun confirmDeliveryWithProof(orderId: Long, customerCode: String, photoPath: String): Result<Order>`
    - `suspend fun getActiveOrderContact(orderId: Long): Result<ActiveOrderContact>`
    - `suspend fun getRiderPayoutLedger(): Result<List<RiderPayoutLedgerEntry>>` *(explicit `eq("rider_id", uid)`, `created_at DESC, id DESC`)*
    - `suspend fun getRiderCashLedger(): Result<List<RiderCashLedgerEntry>>` *(explicit `eq("rider_id", uid)`, `created_at DESC, id DESC`)*

- [ ] **Step 1: Write failing unit tests (`StoragePathBuilderTest`, `RiderRepositoryPayloadTest`)**

- `StoragePathBuilderTest`: `buildDeliveryProofPath(42L, "proof_1.jpg") == "42/proof_1.jpg"`; rejects `orderId <= 0`, blank, `/`, `\`, `..`.
- `RiderRepositoryPayloadTest` *(Review Focus #4)*:
  - Serialize `ApplyAsRiderRequest(VehicleType.FOOT, plateNumber = null, phone = null).toRpcParams()` with `SupabaseConfig.ChowDashJson` and assert all 3 keys (`p_vehicle_type`, `p_plate_number`, `p_phone`) are present with explicit `null`s.
  - Serialize `RiderUnclaimRpcParams(orderId = 9L, reason = null)` and `ConfirmDeliveryProofRpcParams(orderId = 9L, customerCode = "1234", photoPath = "9/abc.jpg")` and assert exact SQL keys.
  - Serialize `RiderOnlinePatch`, `RiderLocationPatch`, and `RiderVehiclePatch(VehicleType.MOTORBIKE, plateNumber = null)` and assert NONE of the 7 guarded columns (`user_id`, `approval_status`, `is_approved`, `reviewed_by`, `reviewed_at`, `rejection_reason`, `cash_on_hand_pesewas`) exist in the JSON keys, and `plate_number` serializes explicit `null` when cleared.

- [ ] **Step 2: Run `:core:supabase:testDebugUnitTest` to verify RED**

Run: `.\gradlew.bat :core:supabase:testDebugUnitTest --console=plain`
Expected: FAIL with unresolved symbols.

- [ ] **Step 3: Implement `AuthRepository`, `StorageRepository`, `RiderRepository` additions and update `VendorFakes.FakeStorageRepository`**

- [ ] **Step 4: Run `:core:supabase:testDebugUnitTest :app-customer:testDebugUnitTest :app-vendor:testDebugUnitTest` to verify GREEN**

Run: `.\gradlew.bat :core:supabase:testDebugUnitTest :app-customer:testDebugUnitTest :app-vendor:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/core/supabase/ android/app-vendor/src/test/
git commit -m "feat(supabase): add RiderRepository, delivery-proof storage upload, and currentUserEmail"
```

---

### Task 3: `:app-rider` Module Scaffold, Shell, Media/Location/Map Utilities, Navigation & Auth

**Files:**
- Modify: `android/settings.gradle.kts` *(add `include(":app-rider")`)*
- Create: `android/app-rider/build.gradle.kts` *(includes `libs.maplibre.android`, Coil 3, Compose BOM, Navigation Compose, `:core:*`)*
- Create: `android/app-rider/src/main/AndroidManifest.xml` *(INTERNET, ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, `FileProvider` `com.chowdash.rider.fileprovider`)*
- Create: `android/app-rider/src/main/res/xml/file_paths.xml` *(`cache-path` for `delivery_proofs/`)*
- Create: `android/app-rider/src/debug/AndroidManifest.xml`, `android/app-rider/src/debug/res/xml/network_security_config.xml`
- Create: `android/app-rider/src/main/res/drawable/{ic_launcher_background,ic_launcher_foreground}.xml`, `mipmap-anydpi-v26/{ic_launcher,ic_launcher_round}.xml`, `values/{strings,themes}.xml`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/ChowDashRiderApp.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/di/RiderAppContainer.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/media/RiderImageCompressor.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/location/RiderLocationTracker.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/map/RiderDeliveryMap.kt` *(MapLibre `11.13.0` + OSM raster tiles + `HttpRequestUtil` user-agent + lifecycle observer without manual `onStart`/`onResume` duplication)*
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/navigation/{RiderRoutes,RiderNavHost}.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/MainActivity.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/auth/{RiderAuthViewModel,RiderAuthScreen}.kt`
- Test: `android/app-rider/src/test/kotlin/com/chowdash/rider/fakes/RiderFakes.kt` *(reusable fakes for Tasks 3–7: `MainDispatcherRule`, `FakeAuthRepository`, `FakeCatalogRepository`, `FakeOrderRepository`, `FakeChatRepository`, `FakeRiderRepository`, `FakeStorageRepository`, `FakeImageCompressor`, `FakeLocationTracker`, `RiderTestFixtures`)*
- Test: `android/app-rider/src/test/kotlin/com/chowdash/rider/feature/auth/RiderAuthViewModelTest.kt`

**Interfaces:**
- Consumes: `:core:model`, `:core:designsystem`, `:core:supabase` (`AuthRepository`, `CatalogRepository`, `OrderRepository`, `ChatRepository`, `RiderRepository`, `StorageRepository`).
- Produces (`com.chowdash.rider`):
  - `interface RiderImageCompressor { suspend fun compressUriToJpeg(uriString: String, maxDimensionPx: Int = 1280, quality: Int = 82): Result<ByteArray> }` + `AndroidRiderImageCompressor`.
  - `data class RiderCoordinate(val lat: Double, val lng: Double, val heading: Double? = null, val timestampMs: Long)` & `interface LocationTracker { fun observeLocation(): Flow<RiderCoordinate> }` + `AndroidLocationTracker`.
  - `RiderDeliveryMap` composable (vendor pin, campus drop-off pin, live rider marker, Ember `LineLayer` route polyline).
  - Typed `@Serializable` `RiderRoutes`: `Auth`, `Gate`, `Application(prefillExisting: Boolean = false)`, `Jobs`, `ActiveDelivery`, `OrderChat(orderId: Long, isChatWritable: Boolean)`, `Earnings`, `Profile`.
  - `RiderNavHost`: persists hoisted `activeRiderProfile: RiderProfile?` and `activeUserProfile: UserProfile?` across config changes via `rememberSaveable` (`SupabaseConfig.ChowDashJson` `Saver`), renders 4-tab bottom bar (`Jobs`, `Active`, `Earnings`, `Profile`) only inside approved console, clears state on `UNAUTHENTICATED`.
  - `RiderAuthViewModel` / `RiderAuthScreen`: Email & password Sign In / Create Rider Account (with email-confirmation notice when `signUp` returns no immediate session).

- [ ] **Step 1: Scaffold `:app-rider` build files & write `RiderFakes.kt` + failing `RiderAuthViewModelTest.kt`**

- [ ] **Step 2: Run `:app-rider:testDebugUnitTest` to verify RED**

Run: `.\gradlew.bat :app-rider:testDebugUnitTest --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement manifests, `FileProvider`, debug network config, resources, `RiderAppContainer`, `RiderImageCompressor`, `RiderLocationTracker`, `RiderDeliveryMap`, `RiderRoutes`/`RiderNavHost`, `MainActivity`, and `RiderAuthViewModel`/`RiderAuthScreen`**

- [ ] **Step 4: Run `:app-rider:testDebugUnitTest` to verify GREEN**

Run: `.\gradlew.bat :app-rider:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/settings.gradle.kts android/app-rider/
git commit -m "feat(rider): scaffold app-rider module, MapLibre map, location tracker, nav shell, and auth"
```

---

### Task 4: `:app-rider` Approval Gate & Self-Service Rider Application

**Files:**
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/onboarding/RiderGateViewModel.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/onboarding/RiderGateScreen.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/onboarding/RiderApplicationViewModel.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/onboarding/RiderApplicationScreen.kt`
- Modify: `android/app-rider/src/main/kotlin/com/chowdash/rider/navigation/RiderNavHost.kt` *(wire `Gate` and `Application`)*
- Test: `android/app-rider/src/test/kotlin/com/chowdash/rider/feature/onboarding/RiderGateViewModelTest.kt`
- Test: `android/app-rider/src/test/kotlin/com/chowdash/rider/feature/onboarding/RiderApplicationViewModelTest.kt`

**Interfaces:**
- Consumes: `AuthRepository` (`currentUserId`, `getProfile`, `signOut`), `RiderRepository` (`getOwnRiderProfile`, `applyAsRider`).
- Produces: `RiderGateScreen` (`SignedOut`, `Loading`, `NoProfile`, `Pending(riderProfile)`, `Rejected(riderProfile)`, `Approved(riderProfile, userProfile, isRestricted)` where `isRestricted = !userProfile.isActive || userProfile.role != "rider"`), `RiderApplicationScreen` (vehicle type selector, optional plate number, contact phone pre-filled from `profiles.phone` or existing rejected application).

- [ ] **Step 1: Write failing unit tests (`RiderGateViewModelTest`, `RiderApplicationViewModelTest`)**

- `RiderGateViewModelTest` *(Review Focus #5)*: routes `null` rider profile -> `NoProfile`, `PENDING` -> `Pending`, `REJECTED` -> `Rejected(rejectionReason)`, `APPROVED && isApproved && userProfile.isActive && role == "rider"` -> `Approved(isRestricted = false)`, `APPROVED` with `!userProfile.isActive` OR `role != "rider"` -> `Approved(isRestricted = true)`, `refresh()` re-queries status, `signOut()` transitions cleanly.
- `RiderApplicationViewModelTest`: pre-fills phone from `AuthRepository.getProfile()`, pre-fills vehicle type & plate when `prefillExisting = true`, validates non-blank phone, submits `ApplyAsRiderRequest` (normalizing blank plate to `null`), emits `NavigateToGate` on success, surfaces errors without clearing form.

- [ ] **Step 2: Run onboarding tests to verify RED**

Run: `.\gradlew.bat :app-rider:testDebugUnitTest --tests "com.chowdash.rider.feature.onboarding.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement `RiderGate*`, `RiderApplication*`, and wire `RiderNavHost`**

- [ ] **Step 4: Run `:app-rider:testDebugUnitTest` to verify GREEN**

Run: `.\gradlew.bat :app-rider:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/app-rider/
git commit -m "feat(rider): add approval gate and self-service rider application flow"
```

---

### Task 5: `:app-rider` Available Jobs Pool, Online/Offline Toggle & COD Cash-Limit Guard

**Files:**
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/jobs/RiderJobsViewModel.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/jobs/RiderJobsScreen.kt`
- Modify: `android/app-rider/src/main/kotlin/com/chowdash/rider/navigation/RiderNavHost.kt` *(wire `Jobs`)*
- Test: `android/app-rider/src/test/kotlin/com/chowdash/rider/feature/jobs/RiderJobsViewModelTest.kt`

**Interfaces:**
- Consumes: `RiderRepository` (`setRiderOnline`, `getOpenDeliveryJobs`, `getActiveAssignedOrder`, `observeRiderOrders`, `claimDeliveryJob`, `getOwnRiderProfile`), `CatalogRepository` (`getVendors`, `getCampusLocations`, `getPlatformSettings`), `:core:model` (`isCodLimitReached`, `Order.isClaimableOpenDelivery()`, `OrderStatus.isRiderActiveStatus()`).
- Produces: `RiderJobsScreen` (Online/Offline switch, suspended/role-mismatch banner, COD cash-limit banner, active-job pinned banner, hydrated open delivery job cards with Claim CTA, Realtime + `ON_RESUME` + pull-to-refresh + periodic foreground reconciliation).

- [ ] **Step 1: Write failing unit tests in `RiderJobsViewModelTest.kt`**

Assert *(Review Focus #2, #3, #5)*:
- When `isOnline == false`, open jobs list stays empty and shows offline prompt; toggling Online calls `setRiderOnline(true)` optimistically, notifies `onRiderProfileUpdated`, and fetches open jobs; rolls back on failure.
- When `isRestricted == true` (`!userProfile.isActive || role != "rider"`), `toggleOnline` is a no-op and `isRestricted` banner state is exposed.
- Hydrates vendor name/pickup zone & campus location drop-off name from `CatalogRepository.getVendors()` + `getCampusLocations()`.
- When `isCodLimitReached(cashOnHandPesewas, riderCashLimitPesewas)` is `true`, `isCodBlocked == true` (disabling claim on `COD` jobs while `MOMO` jobs remain claimable).
- When an active assigned order exists (including admin pre-assigned `PLACED`/`ACCEPTED`), `activeOrder != null` and claiming a second job is blocked.
- Realtime `INSERT`/`UPDATE` adds newly claimable delivery jobs and removes non-claimable ones.
- Claiming a job that fails with `AppError.Validation(code = "22023")` surfaces *"Another rider just claimed this delivery"* and immediately refreshes the open pool; successful claim emits `NavigateToActiveDelivery`.

- [ ] **Step 2: Run jobs tests to verify RED**

Run: `.\gradlew.bat :app-rider:testDebugUnitTest --tests "com.chowdash.rider.feature.jobs.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement `RiderJobsViewModel`, `RiderJobsScreen`, and wire `RiderRoutes.Jobs` in `RiderNavHost`**

- [ ] **Step 4: Run `:app-rider:testDebugUnitTest` to verify GREEN**

Run: `.\gradlew.bat :app-rider:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/app-rider/
git commit -m "feat(rider): add live jobs pool, online toggle, COD cash-limit guard, and job claiming"
```

---

### Task 6: `:app-rider` Active Delivery Console, Live Map/GPS Broadcast, Customer Chat & Proof-of-Delivery + PIN Handoff

**Files:**
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/delivery/ActiveDeliveryViewModel.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/delivery/ActiveDeliveryScreen.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/delivery/RiderOrderChatViewModel.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/delivery/RiderOrderChatScreen.kt`
- Modify: `android/app-rider/src/main/kotlin/com/chowdash/rider/navigation/RiderNavHost.kt` *(wire `ActiveDelivery` & `OrderChat`)*
- Test: `android/app-rider/src/test/kotlin/com/chowdash/rider/feature/delivery/ActiveDeliveryViewModelTest.kt`
- Test: `android/app-rider/src/test/kotlin/com/chowdash/rider/feature/delivery/RiderOrderChatViewModelTest.kt`

**Interfaces:**
- Consumes: `RiderRepository` (`getActiveAssignedOrder`, `observeRiderOrders`, `unclaimDelivery`, `markPickedUp`, `confirmDeliveryWithProof`, `getActiveOrderContact`, `broadcastRiderLocation`, `stopBroadcastingLocation`, `updateRiderLocationSnapshot`, `getOwnRiderProfile`), `OrderRepository` (`getOrderWithItems`), `CatalogRepository` (`getVendors`, `getCampusLocations`), `ChatRepository`, `StorageRepository.uploadDeliveryProof`, `RiderImageCompressor`, `LocationTracker`, `RiderDeliveryMap`.
- Produces: `ActiveDeliveryScreen` (MapLibre/OSM route map, foreground GPS broadcast + `BuildConfig.DEBUG`-only campus move simulator, Call Customer `ACTION_DIAL`, Chat button gated by `order.status.isChatWritable()`, Unclaim dialog, Mark Picked Up, `PICKED_UP`-only Proof-of-Delivery camera `TakePicture` + `PickVisualMedia` fallback + 4-digit PIN confirmation, completion summary, graceful cancellation notice), `RiderOrderChatScreen`.

- [ ] **Step 1: Write failing unit tests (`ActiveDeliveryViewModelTest`, `RiderOrderChatViewModelTest`)**

- `ActiveDeliveryViewModelTest` *(Review Focus #1, #2, #5)*:
  - Loads active assigned order (including admin pre-assigned `PLACED`/`ACCEPTED`), hydrates items via `OrderRepository.getOrderWithItems` + vendor/location metadata (gracefully handling deactivated vendor `null`).
  - Exposes `canChat = order.status.isChatWritable()` (`false` in `PLACED`/`ACCEPTED`, `true` in `PREPARING`/`READY_FOR_PICKUP`/`PICKED_UP`).
  - `unclaimDelivery` succeeds in `PREPARING`/`READY_FOR_PICKUP`, clears active order, stops location broadcast.
  - `markPickedUp` transitions `READY_FOR_PICKUP -> PICKED_UP`.
  - **Proof photo gate (Review Focus #1):** `uploadProofPhoto(uri)` rejects when `status != PICKED_UP`; when `status == PICKED_UP`, compresses via `RiderImageCompressor`, uploads to `"delivery-proofs"` at `"$orderId/<uuid>.jpg"`, and stores `uploadedPhotoPath`.
  - **PIN confirmation (Review Focus #1):** requires both `uploadedPhotoPath != null` and 4-digit PIN; HTTP 200 with unchanged `status == PICKED_UP` does NOT complete and sets inline `pinError`; `AppError.Unauthorized(code = "42501", message = "...locked...")` sets `isPinLocked = true`; non-locked `AppError.Unauthorized(code = "42501", message = "Order is not assigned...")` does NOT set `isPinLocked` and triggers active-order refresh; `status == DELIVERED` refreshes `getOwnRiderProfile()` (updating `cashOnHandPesewas`), stops location broadcast, and shows completion summary.
  - **Cancellation reconciliation (Review Focus #2):** when `refresh()` finds `getActiveAssignedOrder() == null` while an active order was loaded, clears active order and sets cancellation notice *"This order was cancelled or reassigned"*.
  - `callCustomer()` calls `getActiveOrderContact` and emits `DialPhone(phone)` (or friendly error if `phone == null`).
  - Location streaming (`onLocationUpdate` / debug `simulateCampusStep`) calls `broadcastRiderLocation(orderId, event)` and throttles `updateRiderLocationSnapshot`.
- `RiderOrderChatViewModelTest` *(Review Focus #5)*: loads history, sends message when `isChatWritable == true`, blocks send when `isChatWritable == false`, appends Realtime incoming messages without duplicates.

- [ ] **Step 2: Run delivery & chat tests to verify RED**

Run: `.\gradlew.bat :app-rider:testDebugUnitTest --tests "com.chowdash.rider.feature.delivery.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement `ActiveDelivery*`, `RiderOrderChat*`, and wire `RiderNavHost`**

- [ ] **Step 4: Run `:app-rider:testDebugUnitTest` to verify GREEN**

Run: `.\gradlew.bat :app-rider:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/app-rider/
git commit -m "feat(rider): add active delivery console, live map/GPS broadcast, chat, and proof+PIN handoff"
```

---

### Task 7: `:app-rider` Earnings & Cash-on-Hand Ledgers, Profile Settings & Phase 4 Exit Gate

**Files:**
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/earnings/RiderEarningsViewModel.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/earnings/RiderEarningsScreen.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/profile/RiderProfileViewModel.kt`
- Create: `android/app-rider/src/main/kotlin/com/chowdash/rider/feature/profile/RiderProfileScreen.kt`
- Modify: `android/app-rider/src/main/kotlin/com/chowdash/rider/navigation/RiderNavHost.kt` *(wire `Earnings` & `Profile` — zero placeholder screens remaining)*
- Test: `android/app-rider/src/test/kotlin/com/chowdash/rider/feature/earnings/RiderEarningsViewModelTest.kt`
- Test: `android/app-rider/src/test/kotlin/com/chowdash/rider/feature/profile/RiderProfileViewModelTest.kt`

**Interfaces:**
- Consumes: `RiderRepository` (`getRiderPayoutLedger`, `getRiderCashLedger`, `getCompletedDeliveries`, `getOwnRiderProfile`, `setRiderOnline`, `updateRiderVehicle`), `CatalogRepository.getPlatformSettings()`, `AuthRepository` (`getProfile`, `currentUserEmail`, `signOut`), `:core:model` (`calculateRiderEarningsSummary`, `calculateRiderCashSummary`, `isCodLimitReached`, `formatPesewas`).
- Produces: `RiderEarningsScreen` (Payouts & Cash on Hand segmented tabs), `RiderProfileScreen` (Online/Offline switch, Vehicle & Plate editor, Account info card with email/phone/status/COD limit, Sign out), debug APK `android/app-rider/build/outputs/apk/debug/app-rider-debug.apk`.

- [ ] **Step 1: Write failing unit tests (`RiderEarningsViewModelTest`, `RiderProfileViewModelTest`)**

- `RiderEarningsViewModelTest`: loads payout ledger, cash ledger, completed deliveries count, rider profile, and platform settings; computes Payouts summary & Cash-on-Hand summary + `isCodLimitReached`; handles empty and error/retry states cleanly.
- `RiderProfileViewModelTest`: displays name, email (`currentUserEmail()`), phone, approval status, and COD limit; updates vehicle type & plate number via `updateRiderVehicle` (normalizing blank plate to `null`) and calls `onRiderProfileUpdated`; toggles Online/Offline with rollback (disabled when `isRestricted`); `signOut()` calls `AuthRepository.signOut()` and emits `SignedOut`.

- [ ] **Step 2: Run earnings & profile tests to verify RED**

Run: `.\gradlew.bat :app-rider:testDebugUnitTest --tests "com.chowdash.rider.feature.earnings.*" --tests "com.chowdash.rider.feature.profile.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement `RiderEarnings*`, `RiderProfile*`, and complete `RiderNavHost` wiring (zero placeholders)**

- [ ] **Step 4: Run complete Phase 4 Exit Gate & Regression Verification**

Run inside `android/`:
```powershell
.\gradlew.bat :core:model:test :core:designsystem:testDebugUnitTest :core:supabase:testDebugUnitTest :app-customer:testDebugUnitTest :app-vendor:testDebugUnitTest :app-rider:testDebugUnitTest :app-rider:assembleDebug --console=plain
```
Expected: ALL 6 unit test suites PASS (0 failures, 0 errors, 0 skipped, 0 compiler warnings), and `android/app-rider/build/outputs/apk/debug/app-rider-debug.apk` builds cleanly.

- [ ] **Step 5: Commit**

```bash
git add android/app-rider/
git commit -m "feat(rider): add earnings and COD cash ledgers, profile settings, and final nav wiring"
```
