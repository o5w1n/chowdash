# ChowDash Phase 3 (Vendor Android App) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add the ChowDash Vendor Android App (`:app-vendor`, `com.chowdash.vendor`) to `android/`, extending `:core:model` and `:core:supabase` (including `storage-kt` for native photo uploads) to deliver self-service vendor onboarding, live Realtime order operations with Pickup PIN handoff, menu & option-group CRUD, earnings ledger, and store settings while keeping `:app-customer` 100% green.

**Architecture:** Reuses the existing multi-module `android/` Gradle workspace (`:core:model`, `:core:designsystem`, `:core:supabase`, `:app-customer`) by adding `:app-vendor` with manual `VendorAppContainer` DI, Ember `ChowDashTheme`, Coil 3, Android Photo Picker (`PickVisualMedia`), and `supabase-kt` 3.1.4 (`Auth`, `Postgrest`, `Realtime`, `Storage`).

**Tech Stack:** Kotlin `2.1.20`, AGP `8.9.1`, Gradle `8.13`, JDK 17, `compileSdk = 35` / `targetSdk = 35` / `minSdk = 26`, Jetpack Compose BOM `2025.02.00`, Navigation Compose `2.8.9`, `supabase-kt` BOM `3.1.4` (`auth-kt`, `postgrest-kt`, `realtime-kt`, `functions-kt`, `storage-kt`), Ktor OkHttp `3.0.3`, `kotlinx-serialization-json` `1.7.3`, `kotlinx-coroutines` `1.9.0`, Coil 3 (`3.2.0`), JUnit 4 + `kotlinx-coroutines-test`.

**Spec:** `docs/superpowers/specs/2026-11-30-chowdash-vendor-app-design.md`

---

## Global Constraints

- **Workspace & toolchain:** Same `android/` workspace, Gradle `8.13`, Kotlin `2.1.20`, AGP `8.9.1`, JDK 17, `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`, manual `VendorAppContainer` DI (no Hilt/KSP), Ember `ChowDashTheme`.
- **Zero breaking changes to `:app-customer`:** Every `:core:model` and `:core:supabase` addition uses defaulted parameters or new files/types so `:app-customer:testDebugUnitTest` remains 100% green without source changes.
- **Money math & parsing:** Integer pesewas (`Int`) everywhere (`100 pesewas = GH₵ 1.00`, formatted via `formatPesewas`). Parse GH₵ text inputs strictly as strings (`parseCediInputToPesewas`) — NEVER through `Float` or `Double`.
- **Auth & security:** Email & password only (no OTP, no Google OAuth). Debug builds use `src/debug/res/xml/network_security_config.xml` permitting cleartext strictly for `10.0.2.2` and `localhost`; release builds remain HTTPS-only. Never commit keys or secrets.
- **No unpaid MoMo orders in kitchen queue:** `pending_payment` and `payment_failed` orders MUST be filtered out of New/Active vendor tabs (`OrderStatus.toVendorOrderTab() == null`).
- **Strict Pickup PIN verification:** `confirm_delivery(orderId, code, null)` returns HTTP 200 with unchanged `status == READY_FOR_PICKUP` on wrong PIN attempts 1–5 and raises `42501` on attempt 6+. Treat pickup as confirmed ONLY when `returnedOrder.status == OrderStatus.DELIVERED`.
- **Admin-guarded columns & RLS anchoring:** `getManagedVendors()` MUST anchor on `vendor_staff` filtered by `user_id = currentUserId()` (never naive `from("vendors").select()`). `VendorProfileUpdatePatch` MUST exclude all 9 `guard_vendor_columns` columns (`approval_status`, `reviewed_by`, `reviewed_at`, `rejection_reason`, `commission_bps`, `is_featured`, `is_active`, `rating_avg`, `rating_count`).
- **PostgREST RPC null-key serialization:** Under `ChowDashJson` (`explicitNulls = true, encodeDefaults = false`), RPC parameter DTOs for `apply_as_vendor` and `vendor_cancel_order` MUST omit Kotlin `= null` default values so every nullable key serializes explicitly.
- **Storage upload paths:** Upload compressed JPEGs to `public-assets` strictly under `vendors/<vendorId>/<relativePath>` (`cover_<uuid>.jpg`, `logo_<uuid>.jpg`, `items/<uuid>.jpg`, `upsert = false`), rejecting blank, leading `/`, or `..`.
- **Windows Gradle execution:** Use `.\gradlew.bat` in `android/`. Subagents run sandboxed; parent controller runs Gradle commands when network/cache access requires it.

## Review Focus

1. **Pickup confirmation wrong-PIN HTTP 200 vs `42501` lockout:** `confirm_delivery` returns HTTP 200 with unchanged `status == READY_FOR_PICKUP` on wrong PIN attempts 1–5 and raises `42501` on attempt 6+; `VendorOrderDetailViewModel` must NOT mark the order delivered when `returnedOrder.status != DELIVERED`, showing an inline wrong-PIN error instead, and showing admin-override lockout copy on `42501`. *(Pinned in Task 5 `VendorOrderDetailViewModelTest`)*
2. **Unpaid MoMo orders leaking into kitchen queue:** Initial fetch or Realtime `INSERT` of `pending_payment`/`payment_failed` orders must never appear in New/Active tabs until a Realtime `UPDATE` moves the order to `placed`. *(Pinned in Task 1 `VendorModelsTest` & Task 5 `VendorOrdersViewModelTest`)*
3. **`getManagedVendors()` RLS anchoring & suspended-store guard:** `getManagedVendors()` anchors strictly on `vendor_staff` (`user_id = uid`); `resolvePrimaryManagedVendor` ranks `APPROVED && isActive` > `APPROVED && !isActive` > `PENDING` > `REJECTED` (newest tiebreak); an approved store with `isActive == false` displays a suspended banner and disables the Open/Closed toggle. *(Pinned in Task 1 `VendorModelsTest`, Task 4 `VendorGateViewModelTest`, Task 5 `VendorOrdersViewModelTest`)*
4. **PostgREST `PGRST202` null-parameter omission & 9 admin-guarded columns:** `ApplyAsVendorRpcParams` and `VendorCancelOrderRpcParams` serialize explicit `null` keys under `ChowDashJson` (`encodeDefaults = false`), and `VendorProfileUpdatePatch` never serializes any of the 9 `guard_vendor_columns` fields. *(Pinned in Task 2 `VendorRepositoryPayloadTest`)*
5. **Deleting a past-ordered dish (`23503`) & uncategorized dishes (`category_id == null`):** Deleting a `menu_item` referenced by `order_items` surfaces friendly `23503` guidance (*"This item is part of past orders and cannot be deleted — mark it Sold out instead."*) without removing it locally; items with `category_id == null` render cleanly under **"Uncategorized"**. *(Pinned in Task 2 `SupabaseErrorMapperTest` & Task 6 `VendorMenuViewModelTest` / `MenuItemEditorViewModelTest`)*

---

## File Structure

```
android/
├── settings.gradle.kts                                       # Add include(":app-vendor")
├── gradle/libs.versions.toml                                 # Add supabase-storage
├── core/
│   ├── model/src/
│   │   ├── main/kotlin/com/chowdash/core/model/
│   │   │   ├── OrderModels.kt                                # Add defaulted vendor earnings fields on Order
│   │   │   └── VendorModels.kt                               # ManagedVendor, Ledger, ActiveOrderContact, pure helpers
│   │   └── test/kotlin/com/chowdash/core/model/
│   │       └── VendorModelsTest.kt
│   └── supabase/
│       ├── build.gradle.kts                                  # Add libs.supabase.storage
│       └── src/
│           ├── main/kotlin/com/chowdash/core/supabase/
│           │   ├── AppError.kt                               # Add optional code: String? = null on Validation/Unauthorized
│           │   ├── SupabaseClientFactory.kt                  # install(Storage)
│           │   ├── StorageRepository.kt / SupabaseStorageRepository.kt
│           │   └── VendorRepository.kt / SupabaseVendorRepository.kt
│           └── test/kotlin/com/chowdash/core/supabase/
│               ├── SupabaseErrorMapperTest.kt                # Add 23503/23505/42501 code retention assertions
│               ├── StoragePathBuilderTest.kt
│               └── VendorRepositoryPayloadTest.kt
└── app-vendor/
    ├── build.gradle.kts                                      # Application com.chowdash.vendor
    └── src/
        ├── debug/
        │   ├── AndroidManifest.xml                           # Wire networkSecurityConfig
        │   └── res/xml/network_security_config.xml           # Cleartext strictly for 10.0.2.2 & localhost
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/{drawable,mipmap-anydpi-v26,values}/
        │   └── kotlin/com/chowdash/vendor/
        │       ├── ChowDashVendorApp.kt
        │       ├── MainActivity.kt
        │       ├── di/VendorAppContainer.kt
        │       ├── media/VendorImageCompressor.kt
        │       ├── navigation/{VendorRoutes,VendorNavHost}.kt
        │       └── feature/
        │           ├── auth/{VendorAuthViewModel,VendorAuthScreen}.kt
        │           ├── onboarding/{VendorGateViewModel,VendorGateScreen,VendorApplicationViewModel,VendorApplicationScreen}.kt
        │           ├── orders/{VendorOrdersViewModel,VendorOrdersScreen,VendorOrderDetailViewModel,VendorOrderDetailScreen}.kt
        │           ├── menu/{VendorMenuViewModel,VendorMenuScreen,MenuItemEditorViewModel,MenuItemEditorScreen,OptionGroupsEditorViewModel,OptionGroupsEditorScreen}.kt
        │           ├── earnings/{VendorEarningsViewModel,VendorEarningsScreen}.kt
        │           └── settings/{VendorStoreSettingsViewModel,VendorStoreSettingsScreen}.kt
        └── test/kotlin/com/chowdash/vendor/
            ├── fakes/VendorFakes.kt
            └── feature/{auth,onboarding,orders,menu,earnings,settings}/*Test.kt
```

---

## Tasks

### Task 1: `:core:model` Vendor Domain Models, Integer GH₵ Parser, Queue & Earnings Helpers

**Files:**
- Modify: `android/core/model/src/main/kotlin/com/chowdash/core/model/OrderModels.kt` *(add defaulted `commissionBps`, `commissionPesewas`, `vendorNetPesewas`, `riderPayoutPesewas`, `cancelledBy` on `Order`)*
- Create: `android/core/model/src/main/kotlin/com/chowdash/core/model/VendorModels.kt`
- Test: `android/core/model/src/test/kotlin/com/chowdash/core/model/VendorModelsTest.kt`

**Interfaces:**
- Consumes: `kotlinx.serialization`, existing `OrderStatus` and `Order` in `com.chowdash.core.model`.
- Produces (`com.chowdash.core.model`):
  - `Order` gains defaulted `@SerialName("commission_bps") val commissionBps: Int = 0`, `@SerialName("commission_pesewas") val commissionPesewas: Int = 0`, `@SerialName("vendor_net_pesewas") val vendorNetPesewas: Int = 0`, `@SerialName("rider_payout_pesewas") val riderPayoutPesewas: Int = 0`, `@SerialName("cancelled_by") val cancelledBy: String? = null`.
  - `ApprovalStatus` (`PENDING`, `APPROVED`, `REJECTED`), `VendorLedgerEntryType` (`ORDER_EARNING`, `PAYOUT_SETTLED`, `ADJUSTMENT`), `ManagedVendor`, `VendorStaffMembership`, `ActiveOrderContact`, `VendorPayoutLedgerEntry`, `VendorEarningsSummary`, `VendorOrderTab` (`NEW`, `ACTIVE`, `HISTORY`), `OptionGroupDraftValidationResult`.
  - Pure functions: `parseCediInputToPesewas(raw: String): Int?`, `formatPesewasAsCediInput(pesewas: Int): String`, `generateVendorSlug(storeName: String, suffix: String? = null): String`, `resolvePrimaryManagedVendor(vendors: List<ManagedVendor>): ManagedVendor?`, `OrderStatus.toVendorOrderTab(): VendorOrderTab?`, `validateOptionGroupDraft(name: String, isRequired: Boolean, minSelect: Int, maxSelect: Int): OptionGroupDraftValidationResult`, `calculateVendorEarningsSummary(entries: List<VendorPayoutLedgerEntry>): VendorEarningsSummary`.

- [ ] **Step 1: Write failing unit tests in `VendorModelsTest.kt`**

Assert:
- `parseCediInputToPesewas`: `"35.50" -> 3550`, `"12" -> 1200`, `"12.5" -> 1250`, `"0" -> 0`, `"0.05" -> 5`; rejects `""`, `"-5"`, `"12.345"`, `"abc"`, `"999999999999"`.
- `formatPesewasAsCediInput(3550) == "35.50"`, `formatPesewasAsCediInput(5) == "0.05"`.
- `generateVendorSlug("Mama Efua's Kitchen!") == "mama-efuas-kitchen"`, with suffix `"2"` -> `"mama-efuas-kitchen-2"`, blank -> `"vendor-store"`.
- `resolvePrimaryManagedVendor` *(Review Focus #3)*: prioritizes `APPROVED && isActive` over `APPROVED && !isActive`, over newest `PENDING`, over newest `REJECTED` (tiebreak `createdAt` desc then `id` desc).
- `OrderStatus.toVendorOrderTab()` *(Review Focus #2)*: `PENDING_PAYMENT -> null`, `PAYMENT_FAILED -> null`, `PLACED -> NEW`, `ACCEPTED/PREPARING/READY_FOR_PICKUP/PICKED_UP -> ACTIVE`, `DELIVERED/CANCELLED -> HISTORY`.
- `validateOptionGroupDraft`: rejects blank name, `minSelect < 0`, `maxSelect < 1`, `maxSelect < minSelect`, and `isRequired == true && minSelect < 1`.
- `calculateVendorEarningsSummary`: positive `order_earning` (`+4000`, `+2500`), negative `payout_settled` (`-3000`), signed `adjustment` (`-500`) -> `totalEarningsPesewas = 6500`, `totalSettledPesewas = 3000` (positive magnitude), `totalAdjustmentsPesewas = -500`, `balanceOwedPesewas = 3000`.
- `Order` JSON deserialization decodes `commission_bps`, `commission_pesewas`, `vendor_net_pesewas` and preserves defaults when omitted.

- [ ] **Step 2: Run `:core:model:test` to verify failure (RED)**

Run: `.\gradlew.bat :core:model:test --console=plain`
Expected: FAIL with unresolved vendor model references.

- [ ] **Step 3: Update `OrderModels.kt` and implement `VendorModels.kt`**

Keep all money math strictly integer `Int`/`Long` (zero `Float`/`Double` parsing).

- [ ] **Step 4: Run `:core:model:test :app-customer:testDebugUnitTest` to verify GREEN & zero regressions**

Run: `.\gradlew.bat :core:model:test :app-customer:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/core/model/
git commit -m "feat(model): add vendor domain models, integer cedi parser, queue and earnings helpers"
```

---

### Task 2: `:core:supabase` Storage (`storage-kt`), Error Codes & `VendorRepository`

**Files:**
- Modify: `android/gradle/libs.versions.toml` *(add `supabase-storage`)*
- Modify: `android/core/supabase/build.gradle.kts` *(add `implementation(libs.supabase.storage)`)*
- Modify: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/AppError.kt` *(add backward-compatible `val code: String? = null` on `AppError.Validation` and `AppError.Unauthorized` populated by `SupabaseErrorMapper`)*
- Modify: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseClientFactory.kt` *(add `install(Storage)`)*
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/StorageRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseStorageRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/VendorRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseVendorRepository.kt`
- Modify: `android/core/supabase/src/test/kotlin/com/chowdash/core/supabase/SupabaseErrorMapperTest.kt`
- Create: `android/core/supabase/src/test/kotlin/com/chowdash/core/supabase/StoragePathBuilderTest.kt`
- Create: `android/core/supabase/src/test/kotlin/com/chowdash/core/supabase/VendorRepositoryPayloadTest.kt`

**Interfaces:**
- Consumes: `:core:model` (`ManagedVendor`, `VendorStaffMembership`, `ActiveOrderContact`, `VendorPayoutLedgerEntry`, `VendorDetail`, `MenuCategory`, `MenuItem`, `ItemOptionGroup`, `ItemOption`, `Order`, `OrderWithItems`, `OrderStatus`).
- Produces (`com.chowdash.core.supabase`):
  - `AppError.Validation(override val message: String, val code: String? = null)` & `AppError.Unauthorized(override val message: String, val code: String? = null)`.
  - `object StoragePathBuilder { fun buildVendorAssetPath(vendorId: Long, relativePath: String): String }`
  - `interface StorageRepository { suspend fun uploadVendorAsset(vendorId: Long, relativePath: String, bytes: ByteArray, contentType: String = "image/jpeg"): Result<String> }`
  - Request/patch DTOs (with NO Kotlin `= null` defaults on RPC param DTOs for `apply_as_vendor` and `vendor_cancel_order`!): `ApplyAsVendorRequest`, `ApplyAsVendorRpcParams`, `VendorCancelOrderRpcParams`, `VendorRespondOrderRpcParams`, `VendorUpdateStatusRpcParams`, `ConfirmPickupRpcParams`, `VendorProfileUpdatePatch` (strictly non-protected columns only), `MenuCategoryDraft`, `MenuItemDraft`, `OptionGroupDraft`, `ItemOptionDraft`.
  - `interface VendorRepository`:
    - `suspend fun getManagedVendors(): Result<List<ManagedVendor>>` *(anchors on `vendor_staff` filtered `eq("user_id", uid)` -> `vendors.isIn("id", ids)`)*
    - `suspend fun applyAsVendor(request: ApplyAsVendorRequest): Result<ManagedVendor>`
    - `suspend fun updateVendorProfile(vendorId: Long, patch: VendorProfileUpdatePatch): Result<ManagedVendor>`
    - `suspend fun setVendorOpen(vendorId: Long, isOpen: Boolean): Result<ManagedVendor>`
    - `suspend fun getVendorOrders(vendorId: Long): Result<List<Order>>`
    - `suspend fun getVendorOrderWithItems(orderId: Long): Result<OrderWithItems>`
    - `fun observeVendorOrders(vendorId: Long): Flow<Order>` *(decodes BOTH `PostgresAction.Insert` and `PostgresAction.Update`, ignoring `Delete`)*
    - `suspend fun respondToOrder(orderId: Long, accept: Boolean, reason: String? = null): Result<Order>`
    - `suspend fun updateOrderStatus(orderId: Long, nextStatus: OrderStatus): Result<Order>`
    - `suspend fun cancelOrder(orderId: Long, reason: String): Result<Order>`
    - `suspend fun getActiveOrderContact(orderId: Long): Result<ActiveOrderContact>`
    - `suspend fun confirmPickupOrder(orderId: Long, customerCode: String): Result<Order>` *(calls `confirm_delivery` with `p_photo_path = null`)*
    - `suspend fun getVendorMenu(vendorId: Long): Result<VendorDetail>` *(returns ALL categories including inactive & ALL items including unavailable)*
    - `suspend fun createCategory(vendorId: Long, draft: MenuCategoryDraft): Result<MenuCategory>`
    - `suspend fun updateCategory(categoryId: Long, draft: MenuCategoryDraft): Result<MenuCategory>`
    - `suspend fun deleteCategory(categoryId: Long): Result<Unit>`
    - `suspend fun createMenuItem(vendorId: Long, draft: MenuItemDraft): Result<MenuItem>`
    - `suspend fun updateMenuItem(itemId: Long, draft: MenuItemDraft): Result<MenuItem>`
    - `suspend fun setMenuItemAvailability(itemId: Long, isAvailable: Boolean): Result<MenuItem>`
    - `suspend fun deleteMenuItem(itemId: Long): Result<Unit>`
    - `suspend fun createOptionGroup(menuItemId: Long, draft: OptionGroupDraft): Result<ItemOptionGroup>`
    - `suspend fun updateOptionGroup(groupId: Long, draft: OptionGroupDraft): Result<ItemOptionGroup>`
    - `suspend fun deleteOptionGroup(groupId: Long): Result<Unit>`
    - `suspend fun createOption(optionGroupId: Long, draft: ItemOptionDraft): Result<ItemOption>`
    - `suspend fun updateOption(optionId: Long, draft: ItemOptionDraft): Result<ItemOption>`
    - `suspend fun deleteOption(optionId: Long): Result<Unit>`
    - `suspend fun getVendorPayoutLedger(vendorId: Long): Result<List<VendorPayoutLedgerEntry>>`

- [ ] **Step 1: Write failing unit tests (`SupabaseErrorMapperTest`, `StoragePathBuilderTest`, `VendorRepositoryPayloadTest`)**

- `SupabaseErrorMapperTest` *(Review Focus #5)*: assert `23503` -> `AppError.Validation(code = "23503")`, `23505` -> `AppError.Validation(code = "23505")`, `42501` -> `AppError.Unauthorized(code = "42501")`.
- `StoragePathBuilderTest`: `buildVendorAssetPath(7L, "items/abc.jpg") == "vendors/7/items/abc.jpg"`; rejects blank, leading `/`, `..`, and `vendorId <= 0`.
- `VendorRepositoryPayloadTest` *(Review Focus #4)*:
  - Serialize `ApplyAsVendorRequest(... description = null, campusLocationId = null, addressNotes = null, phone = null).toRpcParams()` with `SupabaseConfig.ChowDashJson` and assert ALL 7 keys (`p_name`, `p_slug`, `p_description`, `p_category_tags`, `p_campus_location_id`, `p_address_notes`, `p_phone`) are present (including explicit `null`s).
  - Serialize `VendorCancelOrderRpcParams` and `ConfirmPickupRpcParams` (confirming `p_photo_path` is explicit `null`).
  - Serialize `VendorProfileUpdatePatch` with `SupabaseConfig.ChowDashJson` and assert NONE of the 9 guarded columns (`approval_status`, `reviewed_by`, `reviewed_at`, `rejection_reason`, `commission_bps`, `is_featured`, `is_active`, `rating_avg`, `rating_count`) exist in the JSON keys.

- [ ] **Step 2: Run `:core:supabase:testDebugUnitTest` to verify RED**

Run: `.\gradlew.bat :core:supabase:testDebugUnitTest --console=plain`
Expected: FAIL with unresolved symbols.

- [ ] **Step 3: Add `storage-kt`, update `AppError`/`SupabaseClientFactory`, and implement `StorageRepository` & `VendorRepository`**

- [ ] **Step 4: Run `:core:supabase:testDebugUnitTest :app-customer:testDebugUnitTest` to verify GREEN**

Run: `.\gradlew.bat :core:supabase:testDebugUnitTest :app-customer:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/gradle/libs.versions.toml android/core/supabase/
git commit -m "feat(supabase): add storage-kt upload repository, SQLSTATE codes, and VendorRepository"
```

---

### Task 3: `:app-vendor` Module Scaffold, Shell, Image Compressor, Navigation & Auth

**Files:**
- Modify: `android/settings.gradle.kts` *(add `include(":app-vendor")`)*
- Create: `android/app-vendor/build.gradle.kts`
- Create: `android/app-vendor/src/main/AndroidManifest.xml`
- Create: `android/app-vendor/src/debug/AndroidManifest.xml`, `android/app-vendor/src/debug/res/xml/network_security_config.xml`
- Create: `android/app-vendor/src/main/res/drawable/{ic_launcher_background,ic_launcher_foreground,placeholder_food}.xml`, `mipmap-anydpi-v26/{ic_launcher,ic_launcher_round}.xml`, `values/{strings,themes}.xml`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/ChowDashVendorApp.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/di/VendorAppContainer.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/media/VendorImageCompressor.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/navigation/{VendorRoutes,VendorNavHost}.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/MainActivity.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/auth/{VendorAuthViewModel,VendorAuthScreen}.kt`
- Test: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/fakes/VendorFakes.kt` *(reusable in-memory fakes for Tasks 3–7: `MainDispatcherRule`, `FakeAuthRepository`, `FakeCatalogRepository`, `FakeVendorRepository`, `FakeStorageRepository`, `VendorTestFixtures`)*
- Test: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/feature/auth/VendorAuthViewModelTest.kt`

**Interfaces:**
- Consumes: `:core:model`, `:core:designsystem`, `:core:supabase` (`AuthRepository`, `CatalogRepository`, `VendorRepository`, `StorageRepository`, `SupabaseClientFactory`).
- Produces (`com.chowdash.vendor`):
  - `VendorAppContainer`: exposes `authRepository`, `catalogRepository`, `vendorRepository`, `storageRepository`, `imageCompressor`, `viewModelFactory(...)`.
  - `interface ImageCompressor { suspend fun compressUriToJpeg(uriString: String, maxDimensionPx: Int = 1280, quality: Int = 82): Result<ByteArray> }` + Android `VendorImageCompressor(context: Context)` implementation.
  - Typed `@Serializable` `VendorRoutes`: `Auth`, `Gate`, `Application(prefillVendorId: Long? = null)`, `Orders`, `OrderDetail(orderId: Long)`, `Menu`, `MenuItemEditor(vendorId: Long, itemId: Long? = null)`, `OptionGroupsEditor(vendorId: Long, menuItemId: Long, itemName: String)`, `Earnings`, `StoreSettings`.
  - `VendorNavHost`: hoists the active approved `ManagedVendor?` state (populated when `Gate` resolves `Approved`, refreshed/updated when `Orders` or `StoreSettings` updates `isOpen` or profile) and renders a 4-tab bottom bar (`Orders`, `Menu`, `Earnings`, `Store`) only inside the approved vendor console; clean placeholder composables until Tasks 4–7 replace them.
  - `VendorAuthViewModel` / `VendorAuthScreen`: Sign In / Create Vendor Account; if `signUp` returns success while `currentUserId() == null` (email confirmation required), shows confirmation notice instead of advancing to `Gate`.

- [ ] **Step 1: Scaffold `:app-vendor` module config & write `VendorFakes.kt` + failing `VendorAuthViewModelTest.kt`**

Add `:app-vendor` to `settings.gradle.kts` (`applicationId = "com.chowdash.vendor"`, `testOptions { unitTests.isReturnDefaultValues = true }`), create `VendorFakes.kt`, and write `VendorAuthViewModelTest.kt` testing validation, sign-in success -> `NavigateToGate`, sign-up with immediate session -> `NavigateToGate`, sign-up without immediate session -> shows email-confirmation notice, and server error surfacing.

- [ ] **Step 2: Run `:app-vendor:testDebugUnitTest` to verify RED**

Run: `.\gradlew.bat :app-vendor:testDebugUnitTest --console=plain`
Expected: FAIL with missing `VendorAuthViewModel`.

- [ ] **Step 3: Implement app resources, debug network security config, `VendorAppContainer`, `VendorImageCompressor`, `VendorRoutes`/`VendorNavHost`, `MainActivity`, and `VendorAuthViewModel`/`VendorAuthScreen`**

- [ ] **Step 4: Run `:app-vendor:testDebugUnitTest` to verify GREEN**

Run: `.\gradlew.bat :app-vendor:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/settings.gradle.kts android/app-vendor/
git commit -m "feat(vendor): scaffold app-vendor module, DI container, image compressor, nav shell, and auth"
```

---

### Task 4: `:app-vendor` Approval Gate & Self-Service Vendor Application

**Files:**
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/onboarding/VendorGateViewModel.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/onboarding/VendorGateScreen.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/onboarding/VendorApplicationViewModel.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/onboarding/VendorApplicationScreen.kt`
- Modify: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/navigation/VendorNavHost.kt` *(wire `Gate` and `Application` routes)*
- Test: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/feature/onboarding/VendorGateViewModelTest.kt`
- Test: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/feature/onboarding/VendorApplicationViewModelTest.kt`

**Interfaces:**
- Consumes: `AuthRepository` (`getProfile`, `signOut`), `CatalogRepository.getCampusLocations()`, `VendorRepository.getManagedVendors()`, `VendorRepository.applyAsVendor(...)`, `:core:model` (`resolvePrimaryManagedVendor`, `generateVendorSlug`, `ApprovalStatus`).
- Produces: `VendorGateScreen` (handles `SignedOut`, `Loading`, `NoStore`, `Pending(vendor)`, `Rejected(vendor)`, `Approved(vendor)` — surfacing `isSuspended = !vendor.isActive`), `VendorApplicationScreen` (form with auto-slug, editable slug, tags, campus location dropdown/sheet, stall notes, contact phone pre-filled from `profiles.phone`).

- [ ] **Step 1: Write failing unit tests (`VendorGateViewModelTest`, `VendorApplicationViewModelTest`)**

- `VendorGateViewModelTest` *(Review Focus #3)*: routes empty `getManagedVendors()` -> `NoStore`, `PENDING` -> `Pending`, `REJECTED` -> `Rejected` (exposing `rejectionReason`), `APPROVED && isActive` -> `Approved(isSuspended = false)`, `APPROVED && !isActive` -> `Approved(isSuspended = true)`, and ranks `APPROVED && isActive` above older `REJECTED`/`PENDING` rows; `refresh()` re-queries status.
- `VendorApplicationViewModelTest`: pre-fills contact phone from `AuthRepository.getProfile()` for new applications; auto-generates slug from store name until user manually edits slug; validates non-blank name/slug/phone; pre-fills details from rejected vendor with a fresh slug suffix when `prefillVendorId != null`; maps `AppError.Validation(code = "23505")` to inline `slugError` without clearing form; success emits navigation to `Gate`.

- [ ] **Step 2: Run onboarding tests to verify RED**

Run: `.\gradlew.bat :app-vendor:testDebugUnitTest --tests "com.chowdash.vendor.feature.onboarding.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement `VendorGateViewModel`, `VendorGateScreen`, `VendorApplicationViewModel`, `VendorApplicationScreen`, and wire `VendorNavHost`**

- [ ] **Step 4: Run `:app-vendor:testDebugUnitTest` to verify GREEN**

Run: `.\gradlew.bat :app-vendor:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/app-vendor/
git commit -m "feat(vendor): add approval gate and self-service vendor application flow"
```

---

### Task 5: `:app-vendor` Live Orders Queue, Order Detail & Counter Pickup PIN Confirmation

**Files:**
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/orders/VendorOrdersViewModel.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/orders/VendorOrdersScreen.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/orders/VendorOrderDetailViewModel.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/orders/VendorOrderDetailScreen.kt`
- Modify: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/navigation/VendorNavHost.kt` *(wire `Orders` & `OrderDetail`)*
- Test: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/feature/orders/VendorOrdersViewModelTest.kt`
- Test: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/feature/orders/VendorOrderDetailViewModelTest.kt`

**Interfaces:**
- Consumes: `VendorRepository` (`getVendorOrders`, `getVendorOrderWithItems`, `observeVendorOrders`, `setVendorOpen`, `respondToOrder`, `updateOrderStatus`, `cancelOrder`, `getActiveOrderContact`, `confirmPickupOrder`), `:core:model` (`OrderStatus.toVendorOrderTab()`, `formatPesewas`).
- Produces: `VendorOrdersScreen` (Open/Closed toggle, suspended-store banner when `!vendor.isActive`, New/Active/History tabs with live Realtime updates + `ON_RESUME` refresh), `VendorOrderDetailScreen` (items/options/notes, Subtotal/Commission/Net Earnings, Call Customer `ACTION_DIAL`, Reject/Cancel reason dialog, Pickup 4-digit PIN confirmation dialog).

- [ ] **Step 1: Write failing unit tests (`VendorOrdersViewModelTest`, `VendorOrderDetailViewModelTest`)**

- `VendorOrdersViewModelTest` *(Review Focus #2 & #3)*:
  - Filters out `PENDING_PAYMENT` and `PAYMENT_FAILED` orders on initial load AND on Realtime `INSERT`; displays order in **New** tab only once a Realtime `UPDATE` transitions it to `PLACED`.
  - Splits `PLACED` -> New, `ACCEPTED`/`PREPARING`/`READY_FOR_PICKUP`/`PICKED_UP` -> Active, `DELIVERED`/`CANCELLED` -> History.
  - `toggleStoreOpen` optimistically flips `isOpen` and rolls back with error message on failure; disabled when `vendor.isActive == false` (exposing suspended banner state).
  - Quick `acceptOrder` and `advanceOrderStatus` (`ACCEPTED -> PREPARING -> READY_FOR_PICKUP`) update list immediately.
- `VendorOrderDetailViewModelTest` *(Review Focus #1)*:
  - Loads `OrderWithItems` exposing `subtotalPesewas`, `commissionPesewas`, `vendorNetPesewas`.
  - `callCustomer()` invokes `getActiveOrderContact(orderId)` and emits `DialPhone(phone)` (or friendly error if `phone == null`).
  - `rejectOrder` (in `PLACED`) calls `respondToOrder(id, false, reason)`; `cancelOrder` (in `ACCEPTED`/`PREPARING`) requires non-blank reason and calls `cancelOrder(id, reason)`.
  - Pickup `confirmPickup(code)` validation requires 4 digits; **when `confirmPickupOrder` returns HTTP 200 with unchanged `status == READY_FOR_PICKUP`, does NOT mark confirmed and sets `pinError = "Incorrect 4-digit pickup code..."`**; **when it returns `AppError.Unauthorized(code = "42501")`, sets `isPinLocked = true` instructing Admin override**; **when it returns `status == DELIVERED`, updates order state to `DELIVERED` and closes PIN dialog**.

- [ ] **Step 2: Run vendor orders tests to verify RED**

Run: `.\gradlew.bat :app-vendor:testDebugUnitTest --tests "com.chowdash.vendor.feature.orders.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement `VendorOrdersViewModel`, `VendorOrdersScreen`, `VendorOrderDetailViewModel`, `VendorOrderDetailScreen`, and wire `VendorNavHost`**

Hook `Lifecycle.Event.ON_RESUME` on `VendorOrdersScreen` to trigger silent refresh alongside the active `observeVendorOrders(vendorId)` Realtime flow.

- [ ] **Step 4: Run `:app-vendor:testDebugUnitTest` to verify GREEN**

Run: `.\gradlew.bat :app-vendor:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/app-vendor/
git commit -m "feat(vendor): add live Realtime order queue, order detail, customer dial, and Pickup PIN handoff"
```

---

### Task 6: `:app-vendor` Menu, Option Groups CRUD & Native Photo Picker Uploads

**Files:**
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/menu/VendorMenuViewModel.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/menu/VendorMenuScreen.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/menu/MenuItemEditorViewModel.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/menu/MenuItemEditorScreen.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/menu/OptionGroupsEditorViewModel.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/menu/OptionGroupsEditorScreen.kt`
- Modify: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/navigation/VendorNavHost.kt` *(wire `Menu`, `MenuItemEditor`, `OptionGroupsEditor`)*
- Test: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/feature/menu/VendorMenuViewModelTest.kt`
- Test: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/feature/menu/MenuItemEditorViewModelTest.kt`
- Test: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/feature/menu/OptionGroupsEditorViewModelTest.kt`

**Interfaces:**
- Consumes: `VendorRepository` (menu/category/option CRUD), `StorageRepository.uploadVendorAsset`, `ImageCompressor`, `:core:model` (`parseCediInputToPesewas`, `formatPesewasAsCediInput`, `validateOptionGroupDraft`).
- Produces: `VendorMenuScreen`, `MenuItemEditorScreen` (with `ActivityResultContracts.PickVisualMedia` photo upload), `OptionGroupsEditorScreen`.

- [ ] **Step 1: Write failing unit tests (`VendorMenuViewModelTest`, `MenuItemEditorViewModelTest`, `OptionGroupsEditorViewModelTest`)**

- `VendorMenuViewModelTest` *(Review Focus #5)*: groups items by ordered categories PLUS renders an `"Uncategorized"` section for `categoryId == null` (including after deleting a category); `toggleItemAvailability` optimistically flips `isAvailable` and rolls back on failure; category create/rename/delete updates state.
- `MenuItemEditorViewModelTest` *(Review Focus #5)*: parses GH₵ string via `parseCediInputToPesewas` (rejecting invalid/negative/3-decimal strings); `uploadPickedPhoto(uri)` compresses via `ImageCompressor`, uploads to `items/<uuid>.jpg`, and saves returned public URL; `deleteItem()` on `AppError.Validation(code = "23503")` surfaces *"This item is part of past orders and cannot be deleted — mark it Sold out instead."* without dismissing or crashing.
- `OptionGroupsEditorViewModelTest`: creates/updates/deletes option groups enforcing `validateOptionGroupDraft` (rejecting `isRequired = true, minSelect = 0` or `maxSelect < minSelect`); creates/updates/deletes nested options parsing `+GH₵` delta via `parseCediInputToPesewas`.

- [ ] **Step 2: Run menu unit tests to verify RED**

Run: `.\gradlew.bat :app-vendor:testDebugUnitTest --tests "com.chowdash.vendor.feature.menu.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement Menu, Item Editor (with `PickVisualMedia`), Option Groups Editor, and wire `VendorNavHost`**

- [ ] **Step 4: Run `:app-vendor:testDebugUnitTest` to verify GREEN**

Run: `.\gradlew.bat :app-vendor:testDebugUnitTest --console=plain`
Expected: PASS (0 failures, 0 warnings).

- [ ] **Step 5: Commit**

```bash
git add android/app-vendor/
git commit -m "feat(vendor): add menu, category, option-group CRUD and native photo uploads"
```

---

### Task 7: `:app-vendor` Earnings Ledger, Store Settings & Phase 3 Exit Gate

**Files:**
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/earnings/VendorEarningsViewModel.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/earnings/VendorEarningsScreen.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/settings/VendorStoreSettingsViewModel.kt`
- Create: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/feature/settings/VendorStoreSettingsScreen.kt`
- Modify: `android/app-vendor/src/main/kotlin/com/chowdash/vendor/navigation/VendorNavHost.kt` *(wire `Earnings` and `StoreSettings` — zero placeholder screens remaining)*
- Test: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/feature/earnings/VendorEarningsViewModelTest.kt`
- Test: `android/app-vendor/src/test/kotlin/com/chowdash/vendor/feature/settings/VendorStoreSettingsViewModelTest.kt`

**Interfaces:**
- Consumes: `VendorRepository` (`getVendorPayoutLedger`, `updateVendorProfile`, `setVendorOpen`), `CatalogRepository` (`getCampusLocations`, `getPlatformSettings`), `StorageRepository`, `ImageCompressor`, `AuthRepository.signOut()`, `:core:model` (`calculateVendorEarningsSummary`, `parseCediInputToPesewas`).
- Produces: `VendorEarningsScreen`, `VendorStoreSettingsScreen`, debug APK `android/app-vendor/build/outputs/apk/debug/app-vendor-debug.apk`.

- [ ] **Step 1: Write failing unit tests (`VendorEarningsViewModelTest`, `VendorStoreSettingsViewModelTest`)**

- `VendorEarningsViewModelTest`: loads ledger entries, computes Balance Owed / Total Net Earnings / Settled Payouts via `calculateVendorEarningsSummary`, handles empty ledger and error/retry states cleanly.
- `VendorStoreSettingsViewModelTest`: validates `name` non-blank, `minOrder` via `parseCediInputToPesewas`, `prepTimeMin >= 0`, `prepTimeMax >= prepTimeMin`; computes effective commission display from `vendor.commissionBps ?: platformSettings.defaultCommissionBps`; uploads cover (`cover_<uuid>.jpg`) and logo (`logo_<uuid>.jpg`) via `ImageCompressor` + `StorageRepository` and updates store profile; disables Open/Closed switch when `isActive == false`; `signOut()` calls `AuthRepository.signOut()` and emits `SignedOut`.

- [ ] **Step 2: Run earnings & settings tests to verify RED**

Run: `.\gradlew.bat :app-vendor:testDebugUnitTest --tests "com.chowdash.vendor.feature.earnings.*" --tests "com.chowdash.vendor.feature.settings.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement `VendorEarningsViewModel/Screen`, `VendorStoreSettingsViewModel/Screen`, and complete `VendorNavHost` wiring**

- [ ] **Step 4: Run complete Phase 3 Exit Gate & Regression Verification**

Run inside `android/`:
```powershell
.\gradlew.bat :core:model:test :core:designsystem:testDebugUnitTest :core:supabase:testDebugUnitTest :app-customer:testDebugUnitTest :app-vendor:testDebugUnitTest :app-vendor:assembleDebug --console=plain
```
Expected: ALL unit test suites PASS (0 failures, 0 errors, 0 skipped, 0 compiler warnings), and `android/app-vendor/build/outputs/apk/debug/app-vendor-debug.apk` builds cleanly.

- [ ] **Step 5: Commit**

```bash
git add android/app-vendor/
git commit -m "feat(vendor): add earnings payout ledger, store settings with photo uploads, and final nav wiring"
```
