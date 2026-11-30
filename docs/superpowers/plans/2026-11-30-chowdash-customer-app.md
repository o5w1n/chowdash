# ChowDash Phase 2 (Customer Android App) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build the ChowDash Customer Android App (`:app-customer`) and shared Kotlin/Compose core modules (`:core:model`, `:core:designsystem`, `:core:supabase`) inside `android/`, fully wired to the Phase 1 Supabase backend for Academic City University (Haatso, Accra).

**Architecture:** Single multi-module Gradle workspace (`android/`) with pure-JVM `:core:model`, Material 3 Ember `:core:designsystem`, `supabase-kt` 3.x `:core:supabase`, and Jetpack Compose `:app-customer` using manual `CustomerAppContainer` DI, DataStore persistence, Chrome Custom Tabs for Paystack MTN MoMo, and MapLibre + OpenStreetMap for campus tracking.

**Tech Stack:** Kotlin `2.1.20`, Android Gradle Plugin `8.9.1`, Gradle `8.13`, JDK 17, `compileSdk = 35` / `targetSdk = 35` / `minSdk = 26`, Jetpack Compose BOM `2025.02.00`, Navigation Compose `2.8.9`, `supabase-kt` BOM `3.1.4` (`auth-kt`, `postgrest-kt`, `realtime-kt`, `functions-kt`), Ktor OkHttp `3.0.3`, `kotlinx-serialization-json` `1.7.3`, `kotlinx-coroutines` `1.9.0`, DataStore Preferences `1.1.3`, Coil 3 (`coil-compose:3.2.0` + `coil-network-okhttp:3.2.0`), MapLibre Android SDK (`org.maplibre.gl:android-sdk:11.13.0`), `androidx.browser:browser:1.8.0`, JUnit 4 + `kotlinx-coroutines-test`.

**Spec:** `docs/superpowers/specs/2026-11-30-chowdash-customer-app-design.md`

---

## Global Constraints

- **Workspace root:** `android/` using Gradle Kotlin DSL + `gradle/libs.versions.toml` + Gradle Wrapper `8.13`.
- **Toolchain & SDK floors:** JDK 17, Kotlin `2.1.20`, AGP `8.9.1`, `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`.
- **Dependency injection:** Manual `CustomerAppContainer` + `ViewModelProvider.Factory` (no Hilt/KSP).
- **Money math & formatting:** Integer pesewas (`Int`) everywhere (`100 pesewas = GH₵ 1.00`, formatted `GH₵ XX.XX`); never use `Float` or `Double` for prices, deltas, fees, or totals.
- **Auth & browsing:** Email & password only; no student ID, `.edu` email, phone OTP, or Google OAuth. Browse-first (`anon` reads `platform_settings`, `delivery_zones`, `campus_locations`, approved/active `vendors`, `menu_categories`, `menu_items`, `item_option_groups`, `item_options`; auth gated at checkout, favorites, orders, and account actions).
- **Configuration & secrets:** Read `CHOWDASH_SUPABASE_URL` (debug default `http://10.0.2.2:54321`), `CHOWDASH_SUPABASE_PUBLISHABLE_KEY` (from git-ignored `android/local.properties`, with `DEBUG`-only local emulator fallback), and optional `CHOWDASH_PAYSTACK_CALLBACK_URL` (`https://...`, blank by default) via `BuildConfig`. Never embed `service_role` or Paystack secret keys.
- **Paystack callback & payment verification:** Omit `callback_url` from `paystack-initialize` unless `CHOWDASH_PAYSTACK_CALLBACK_URL` is a non-blank `https://` URL; never mark an order paid without `paystack-verify` (`verified == true`) or observing `orders.payment_status == "paid"`.
- **Campus coordinates & map:** Academic City University (Haatso, Accra) `5.6919, -0.2070` via MapLibre + OSM (`res/raw/osm_style.json`, `https://tile.openstreetmap.org/{z}/{x}/{y}.png`, explicit User-Agent header); no Google Maps SDK.
- **Realtime Broadcast contract:** Public channel `order-tracking:<order_id>`, event `"rider_location"`, JSON payload `RiderLocationEvent(lat, lng, heading, timestamp_ms)`.
- **Ember design tokens:** Centralized in `:core:designsystem`: `EmberPrimary = #D95F28`, `EmberDark = #B94816`, `CreamBackground = #FAF3EB`, `CreamSurfaceVariant = #F3E7D9`, `CardSurface = #FFFFFF`, `EspressoInk = #1F1712`, `MutedInk = #6E5D52`, `AmberBadgeBg = #F6D88C`, `SuccessGreen = #2E7D32`, `ErrorRed = #C62828`.
- **Windows Gradle execution:** Use `.\gradlew.bat` in `android/` (or `./gradlew` on POSIX). Subagents run sandboxed; parent controller runs Gradle commands when network/cache access requires it.

## Review Focus

1. **COD cap exact boundary & fulfillment switch:** Switching from Pickup to Delivery or increasing quantity pushes `totalPesewas` from `10000` (valid) to `10001` (over `max_cod_order_pesewas`); COD must immediately disable with `"COD available up to GH₵ 100.00"` and auto-switch away from `cod` so stale COD cannot be submitted. *(Pinned in Task 2 `CartCalculatorTest` & Task 8 `CheckoutViewModelTest`)*
2. **Closed store / sold-out item / server validation rejection without cart loss:** Tapping a sold-out item (`is_available = false`) or trying to add from a closed store (`is_open = false`) is blocked in UI, and a `22023` error from `create_order` displays cleanly while keeping the customer's cart intact. *(Pinned in Task 7 `StoreViewModelTest` & Task 8 `CheckoutViewModelTest`)*
3. **Paystack Custom Tab abandonment & process-death recovery:** Persisted `pending_paystack_reference` + `pending_paystack_order_id` restore cleanly after process restart; `paystack-verify` returning `verified = false` never marks the order paid and keeps Retry / `"I've completed payment — Verify"` / Cancel actions available. *(Pinned in Task 5 `CustomerPreferencesStoreTest` & Task 8 `CheckoutViewModelTest`)*
4. **Cross-vendor cart conflict without silent overwrite:** Adding an item from Vendor B while Vendor A items are in cart emits a conflict prompt; dismissing keeps Vendor A's cart unchanged, confirming replaces with Vendor B's item. *(Pinned in Task 2 `CartCalculatorTest` & Task 7 `ItemOptionViewModelTest`)*
5. **Realtime terminal-state transition in Tracking & Chat:** When `orders.status` transitions via Realtime to `delivered` or `cancelled`, `OrderTrackingViewModel` hides the 4-digit PIN and clears live rider coordinates/call card, and `OrderChatViewModel` flips to `isReadOnly = true` while preserving message history and rejecting new sends. *(Pinned in Task 9 `OrderTrackingViewModelTest` & `OrderChatViewModelTest`)*

---

## File Structure

```
.gitignore                                                    # Ignore android/.gradle, local.properties, build/, .idea/
android/
├── gradle/
│   ├── libs.versions.toml                                    # Centralized dependency & plugin catalog
│   └── wrapper/
│       ├── gradle-wrapper.jar
│       └── gradle-wrapper.properties                         # Gradle 8.13 bin distribution
├── gradlew / gradlew.bat
├── gradle.properties
├── local.properties.example                                  # Template for sdk.dir & optional Supabase/Paystack props
├── settings.gradle.kts                                       # :core:model, :core:designsystem, :core:supabase, :app-customer
├── build.gradle.kts
├── core/
│   ├── model/
│   │   ├── build.gradle.kts                                  # Pure Kotlin JVM + kotlinx.serialization
│   │   └── src/
│   │       ├── main/kotlin/com/chowdash/core/model/
│   │       │   ├── CurrencyFormat.kt
│   │       │   ├── CatalogModels.kt
│   │       │   ├── OrderModels.kt
│   │       │   └── CartModels.kt
│   │       └── test/kotlin/com/chowdash/core/model/
│   │           ├── CurrencyFormatTest.kt
│   │           ├── CartCalculatorTest.kt
│   │           └── OrderStatusTest.kt
│   ├── designsystem/
│   │   ├── build.gradle.kts                                  # Android library + Compose Material 3
│   │   └── src/
│   │       ├── main/AndroidManifest.xml
│   │       ├── main/kotlin/com/chowdash/core/designsystem/
│   │       │   ├── theme/{Color,Type,Shape,Theme}.kt
│   │       │   └── components/{DeliveryPickupToggle,FloatingCartBar,StoreRatingMetaRow,OrderStatusStepper,CommonChrome}.kt
│   │       └── test/kotlin/com/chowdash/core/designsystem/OrderStatusStepperTest.kt
│   └── supabase/
│       ├── build.gradle.kts                                  # Android library + supabase-kt 3.1.4 + BuildConfig props
│       └── src/
│           ├── main/AndroidManifest.xml
│           ├── main/kotlin/com/chowdash/core/supabase/
│           │   ├── AppError.kt
│           │   ├── SupabaseConfig.kt
│           │   ├── SupabaseClientFactory.kt
│           │   ├── AuthRepository.kt / SupabaseAuthRepository.kt
│           │   ├── CatalogRepository.kt / SupabaseCatalogRepository.kt
│           │   ├── OrderRepository.kt / SupabaseOrderRepository.kt
│           │   ├── PaymentRepository.kt / SupabasePaymentRepository.kt
│           │   └── ChatRepository.kt / SupabaseChatRepository.kt
│           └── test/kotlin/com/chowdash/core/supabase/
│               ├── SupabaseErrorMapperTest.kt
│               ├── PaystackRequestBuilderTest.kt
│               └── CreateOrderPayloadTest.kt
└── app-customer/
    ├── build.gradle.kts                                      # Application com.chowdash.customer + Compose + MapLibre + Coil + DataStore
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/
        │   │   ├── raw/osm_style.json
        │   │   ├── drawable/{ic_launcher_foreground,ic_launcher_background,placeholder_food}.xml
        │   │   ├── mipmap-anydpi-v26/{ic_launcher,ic_launcher_round}.xml
        │   │   └── values/{strings,themes}.xml
        │   └── kotlin/com/chowdash/customer/
        │       ├── ChowDashCustomerApp.kt
        │       ├── MainActivity.kt
        │       ├── di/CustomerAppContainer.kt
        │       ├── data/CustomerPreferencesStore.kt
        │       ├── navigation/{Routes,CustomerNavHost}.kt
        │       └── feature/
        │           ├── auth/{AuthViewModel,AuthScreen}.kt
        │           ├── account/{AccountViewModel,AccountScreen}.kt
        │           ├── home/{HomeViewModel,HomeScreen,CampusLocationPickerSheet}.kt
        │           ├── browse/{BrowseViewModel,BrowseScreen}.kt
        │           ├── store/{StoreViewModel,StoreScreen,ItemOptionViewModel,ItemOptionSheet}.kt
        │           ├── checkout/{CheckoutViewModel,CheckoutScreen,PaystackLauncher}.kt
        │           ├── tracking/{OrderTrackingViewModel,OrderTrackingScreen,CampusTrackingMap}.kt
        │           ├── chat/{OrderChatViewModel,OrderChatScreen}.kt
        │           └── orders/{OrdersViewModel,OrdersScreen,ReviewSheet}.kt
        └── test/kotlin/com/chowdash/customer/
            ├── fakes/{FakeAuthRepository,FakeCatalogRepository,FakeOrderRepository,FakePaymentRepository,FakeChatRepository,FakeCustomerPreferencesStore,TestFixtures}.kt
            ├── data/CustomerPreferencesStoreTest.kt
            └── feature/{auth,account,home,browse,store,checkout,tracking,chat,orders}/*Test.kt
```

---

## Tasks

### Task 1: Multi-Module Android Gradle Workspace Scaffold

**Files:**
- Modify: `.gitignore`
- Create: `android/settings.gradle.kts`, `android/build.gradle.kts`, `android/gradle.properties`, `android/gradle/libs.versions.toml`, `android/local.properties.example`, `android/local.properties` *(git-ignored)*, `android/gradlew`, `android/gradlew.bat`, `android/gradle/wrapper/gradle-wrapper.properties`, `android/gradle/wrapper/gradle-wrapper.jar`
- Create: `android/core/model/build.gradle.kts`, `android/core/designsystem/build.gradle.kts`, `android/core/designsystem/src/main/AndroidManifest.xml`, `android/core/supabase/build.gradle.kts`, `android/core/supabase/src/main/AndroidManifest.xml`, `android/app-customer/build.gradle.kts`, `android/app-customer/src/main/AndroidManifest.xml`

**Interfaces:**
- Consumes: Cached Gradle `8.13` distribution in `C:\Users\O M E N\.gradle\wrapper\dists\gradle-8.13-bin`, Android SDK at `C:\Android\androidsdk`.
- Produces: Compilable 4-module Gradle workspace (`:core:model`, `:core:designsystem`, `:core:supabase`, `:app-customer`), `libs.versions.toml` version catalog, and `BuildConfig` fields (`CHOWDASH_SUPABASE_URL`, `CHOWDASH_SUPABASE_PUBLISHABLE_KEY`, `CHOWDASH_PAYSTACK_CALLBACK_URL`) in `:core:supabase`.

- [ ] **Step 1: Update root `.gitignore` for Android build outputs and local properties**

Append `android/.gradle/`, `android/local.properties`, `android/**/build/`, `android/.idea/`, `android/*.iml`, and `android/captures/` to `.gitignore`.

- [ ] **Step 2: Create root Gradle files, `libs.versions.toml`, `local.properties.example`, and git-ignored `local.properties`**

Configure `android/gradle/libs.versions.toml` with Kotlin `2.1.20`, AGP `8.9.1`, Compose BOM `2025.02.00`, Navigation Compose `2.8.9`, `supabase-kt` BOM `3.1.4`, Ktor `3.0.3`, `kotlinx-serialization-json` `1.7.3`, `kotlinx-coroutines` `1.9.0`, DataStore `1.1.3`, Coil 3 `3.2.0`, MapLibre `11.13.0`, Browser `1.8.0`, Lifecycle `2.8.7`, Activity Compose `1.10.1`, JUnit `4.13.2`, Coroutines Test `1.9.0`.
In `android/core/supabase/build.gradle.kts`, enable `buildFeatures { buildConfig = true }` and load `CHOWDASH_SUPABASE_URL` (default `http://10.0.2.2:54321`), `CHOWDASH_SUPABASE_PUBLISHABLE_KEY` (default `""` in release, local emulator fallback in debug if unset), and `CHOWDASH_PAYSTACK_CALLBACK_URL` (default `""`) from `rootProject.file("local.properties")`.
Set `android/local.properties` (git-ignored) with `sdk.dir=C:\\Android\\androidsdk`.

- [ ] **Step 3: Create module `build.gradle.kts` and minimal `AndroidManifest.xml` shells**

Configure:
- `:core:model` -> `kotlin("jvm")`, `kotlin("plugin.serialization")`, JVM toolchain 17.
- `:core:designsystem` -> `com.android.library`, Compose enabled, Material 3 + Compose UI + Icons Extended.
- `:core:supabase` -> `com.android.library`, `kotlin("plugin.serialization")`, `implementation(project(":core:model"))`, `supabase-kt` BOM (`auth-kt`, `postgrest-kt`, `realtime-kt`, `functions-kt`), `ktor-client-okhttp`.
- `:app-customer` -> `com.android.application`, `applicationId = "com.chowdash.customer"`, `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26`, Compose enabled, `kotlin("plugin.serialization")`, dependencies on `:core:model`, `:core:designsystem`, `:core:supabase`, Navigation Compose, DataStore, Coil 3, MapLibre, `androidx.browser:browser`.

- [ ] **Step 4: Generate Gradle `8.13` wrapper using cached local distribution and verify task graph**

Run `C:\Users\O M E N\.gradle\wrapper\dists\gradle-8.13-bin\5xuhj0ry160q40clulazy9h7d\gradle-8.13\bin\gradle.bat wrapper --gradle-version 8.13 --distribution-type bin` inside `android/`, then run:
`.\gradlew.bat tasks --console=plain`
Expected: Exit code 0; output includes `:core:model:test`, `:core:supabase:testDebugUnitTest`, `:app-customer:testDebugUnitTest`, `:app-customer:assembleDebug`.

- [ ] **Step 5: Commit**

```bash
git add .gitignore android/
git commit -m "chore(android): scaffold multi-module Gradle workspace for ChowDash"
```

---

### Task 2: `:core:model` Domain DTOs, Pesewa Formatter, Cart Engine & Order Status Mapper

**Files:**
- Create: `android/core/model/src/main/kotlin/com/chowdash/core/model/CurrencyFormat.kt`
- Create: `android/core/model/src/main/kotlin/com/chowdash/core/model/CatalogModels.kt`
- Create: `android/core/model/src/main/kotlin/com/chowdash/core/model/OrderModels.kt`
- Create: `android/core/model/src/main/kotlin/com/chowdash/core/model/CartModels.kt`
- Test: `android/core/model/src/test/kotlin/com/chowdash/core/model/CurrencyFormatTest.kt`
- Test: `android/core/model/src/test/kotlin/com/chowdash/core/model/CartCalculatorTest.kt`
- Test: `android/core/model/src/test/kotlin/com/chowdash/core/model/OrderStatusTest.kt`

**Interfaces:**
- Consumes: `kotlinx.serialization` annotations only (zero Android dependencies).
- Produces:
  - `fun formatPesewas(pesewas: Int): String`
  - DTOs: `PlatformSettings`, `DeliveryZone`, `CampusLocation`, `UserProfile`, `VendorSummary`, `VendorDetail`, `MenuCategory`, `MenuItem`, `ItemOptionGroup`, `ItemOption`, `Favorite`, `Order`, `OrderItem`, `OrderItemOption`, `OrderSecret`, `OrderTrackingDetails`, `OrderMessage`, `Review`, `RiderLocationEvent(lat: Double, lng: Double, heading: Double? = null, @SerialName("timestamp_ms") val timestampMs: Long)`, `CreateOrderItemPayload`, `CreateOrderResult`, `PaystackInitResult`, `PaystackVerifyResult`.
  - Enums: `FulfillmentMode` (`DELIVERY`, `PICKUP`), `PaymentMethod` (`MOMO`, `COD`), `PaymentStatus`, `OrderStatus` (`PENDING_PAYMENT`, `PAYMENT_FAILED`, `PLACED`, `ACCEPTED`, `PREPARING`, `READY_FOR_PICKUP`, `PICKED_UP`, `DELIVERED`, `CANCELLED`) with `toCustomerStepperIndex(): Int`, `isTerminal(): Boolean`, `canCustomerCancel(): Boolean`, `isChatWritable(): Boolean`.
  - Cart API: `CartState`, `CartLineItem`, `SelectedOptionSnapshot`, `CartPricingSummary`, `OptionGroupValidationResult`, `CartConflictResult`, `validateOptionGroups(groups: List<ItemOptionGroup>, selectedOptionIdsByGroup: Map<Long, Set<Long>>): OptionGroupValidationResult`, `addOrUpdateCartItem(current: CartState, incoming: CartLineItem, forceReplaceVendor: Boolean = false): CartConflictResult`, `calculateCartSummary(cart: CartState, deliveryFeePesewas: Int, serviceFeePesewas: Int, minOrderPesewas: Int, maxCodOrderPesewas: Int, fulfillmentMode: FulfillmentMode): CartPricingSummary`.

- [ ] **Step 1: Write failing unit tests in `:core:model`**

- `CurrencyFormatTest`: assert `formatPesewas(0) == "GH₵ 0.00"`, `formatPesewas(250) == "GH₵ 2.50"`, `formatPesewas(3500) == "GH₵ 35.00"`, `formatPesewas(10000) == "GH₵ 100.00"`, and negative input formatting `"-GH₵ 1.50"`.
- `CartCalculatorTest`:
  - Option validation rejects missing required group (`isRequired = true` or `minSelect > 0`) and rejects exceeding `maxSelect`.
  - `CartLineItem.unitPricePesewas` sums `basePricePesewas + options.sumOf { it.priceDeltaPesewas }`, and `lineTotalPesewas == unitPricePesewas * quantity`.
  - Single-vendor guard: adding Vendor 2 item while Vendor 1 items exist with `forceReplaceVendor = false` returns `CartConflictResult.VendorConflict(existingVendorId, existingVendorName)` leaving `CartState` unchanged; with `forceReplaceVendor = true` returns `CartConflictResult.Updated` with only Vendor 2's item.
  - Exact COD boundary *(Review Focus #1)*: `subtotal = 9800, serviceFee = 200, deliveryFee = 0` (Pickup, total `10000`) -> `isCodEligible == true`; switching to Delivery with `deliveryFee = 500` or pushing total to `10001` against `maxCodOrderPesewas = 10000` -> `isCodEligible == false`.
  - Min-order check sets `meetsMinOrder = false` and `minOrderGapPesewas = minOrderPesewas - subtotalPesewas`.
- `OrderStatusTest`:
  - `toCustomerStepperIndex()` maps `PLACED -> 0`, `ACCEPTED -> 1`, `PREPARING -> 2`, `READY_FOR_PICKUP -> 2`, `PICKED_UP -> 3`, `DELIVERED -> 4`.
  - `isTerminal()`, `canCustomerCancel()` (`PENDING_PAYMENT`, `PAYMENT_FAILED`, `PLACED`), and `isChatWritable()` (`PREPARING`, `READY_FOR_PICKUP`, `PICKED_UP`).
  - `RiderLocationEvent` JSON encodes/decodes `"timestamp_ms"` exact snake_case key.

- [ ] **Step 2: Run `:core:model:test` to verify it fails**

Run: `.\gradlew.bat :core:model:test --console=plain`
Expected: FAIL with unresolved references in `com.chowdash.core.model`.

- [ ] **Step 3: Implement `CurrencyFormat.kt`, `CatalogModels.kt`, `OrderModels.kt`, and `CartModels.kt`**

Map every Phase 1 Postgres column and RPC payload with `@SerialName` annotations (`snake_case` JSON matching Supabase columns verbatim). Keep all money fields as `Int` pesewas. Merge identical `(menuItemId, sortedOptionIds, normalizedInstructions)` line items by incrementing `quantity`.

- [ ] **Step 4: Run `:core:model:test` to verify all tests pass**

Run: `.\gradlew.bat :core:model:test --console=plain`
Expected: PASS (0 failures, 0 skipped).

- [ ] **Step 5: Commit**

```bash
git add android/core/model/
git commit -m "feat(model): add ChowDash domain DTOs, pesewa formatter, cart engine, and status mapper"
```

---

### Task 3: `:core:designsystem` Swappable Ember Theme & Shared Compose Components

**Files:**
- Create: `android/core/designsystem/src/main/kotlin/com/chowdash/core/designsystem/theme/Color.kt`
- Create: `android/core/designsystem/src/main/kotlin/com/chowdash/core/designsystem/theme/Type.kt`
- Create: `android/core/designsystem/src/main/kotlin/com/chowdash/core/designsystem/theme/Shape.kt`
- Create: `android/core/designsystem/src/main/kotlin/com/chowdash/core/designsystem/theme/Theme.kt`
- Create: `android/core/designsystem/src/main/kotlin/com/chowdash/core/designsystem/components/DeliveryPickupToggle.kt`
- Create: `android/core/designsystem/src/main/kotlin/com/chowdash/core/designsystem/components/FloatingCartBar.kt`
- Create: `android/core/designsystem/src/main/kotlin/com/chowdash/core/designsystem/components/StoreRatingMetaRow.kt`
- Create: `android/core/designsystem/src/main/kotlin/com/chowdash/core/designsystem/components/OrderStatusStepper.kt`
- Create: `android/core/designsystem/src/main/kotlin/com/chowdash/core/designsystem/components/CommonChrome.kt`
- Test: `android/core/designsystem/src/test/kotlin/com/chowdash/core/designsystem/OrderStatusStepperTest.kt`

**Interfaces:**
- Consumes: `:core:model` (`FulfillmentMode`, `OrderStatus`, `formatPesewas`).
- Produces:
  - `ChowDashColors` object holding all 10 spec Ember hex constants + `ChowDashTheme(content: @Composable () -> Unit)`
  - `@Composable fun DeliveryPickupToggle(selected: FulfillmentMode, onSelect: (FulfillmentMode) -> Unit, modifier: Modifier = Modifier)`
  - `@Composable fun FloatingCartBar(itemCount: Int, subtotalPesewas: Int, onClick: () -> Unit, modifier: Modifier = Modifier)`
  - `@Composable fun StoreRatingMetaRow(ratingAvg: Double, ratingCount: Int, prepMin: Int, prepMax: Int, feeLabel: String, modifier: Modifier = Modifier)`
  - `fun stepperLabelsForMode(mode: FulfillmentMode): List<String>` & `@Composable fun OrderStatusStepper(status: OrderStatus, fulfillmentMode: FulfillmentMode, modifier: Modifier = Modifier)`
  - `@Composable fun SectionHeader(...)`, `ChowDashPrimaryButton(...)`, `ChowDashErrorBanner(...)`, `StatusPillBadge(...)`

- [ ] **Step 1: Write failing unit test `OrderStatusStepperTest.kt`**

Assert `stepperLabelsForMode(FulfillmentMode.DELIVERY) == listOf("Placed", "Accepted", "Preparing", "On the way", "Delivered")` and `stepperLabelsForMode(FulfillmentMode.PICKUP) == listOf("Placed", "Accepted", "Preparing", "Ready", "Picked up")`.

- [ ] **Step 2: Run `:core:designsystem:testDebugUnitTest` to verify failure**

Run: `.\gradlew.bat :core:designsystem:testDebugUnitTest --console=plain`
Expected: FAIL (`stepperLabelsForMode` unresolved).

- [ ] **Step 3: Implement Ember theme tokens and shared Compose components**

Use the exact 10 Ember palette colors in `Color.kt`, Material 3 `Typography` and `Shapes` (`16.dp` medium cards, `24.dp` bottom sheets, `50` percent pills), and build all 5 component files cleanly with accessible contrast and `48.dp` min touch targets.

- [ ] **Step 4: Run tests and Kotlin compilation for `:core:designsystem`**

Run: `.\gradlew.bat :core:designsystem:testDebugUnitTest :core:designsystem:compileDebugKotlin --console=plain`
Expected: PASS and exit code 0.

- [ ] **Step 5: Commit**

```bash
git add android/core/designsystem/
git commit -m "feat(designsystem): add Ember Material 3 theme tokens and shared Compose components"
```

---

### Task 4: `:core:supabase` Client Factory, Error Mapper & Repositories

**Files:**
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/AppError.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseConfig.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseClientFactory.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/AuthRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseAuthRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/CatalogRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseCatalogRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/OrderRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseOrderRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/PaymentRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabasePaymentRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/ChatRepository.kt`
- Create: `android/core/supabase/src/main/kotlin/com/chowdash/core/supabase/SupabaseChatRepository.kt`
- Test: `android/core/supabase/src/test/kotlin/com/chowdash/core/supabase/SupabaseErrorMapperTest.kt`
- Test: `android/core/supabase/src/test/kotlin/com/chowdash/core/supabase/PaystackRequestBuilderTest.kt`
- Test: `android/core/supabase/src/test/kotlin/com/chowdash/core/supabase/CreateOrderPayloadTest.kt`

**Interfaces:**
- Consumes: `:core:model` DTOs & enums, `BuildConfig.CHOWDASH_SUPABASE_*` / `CHOWDASH_PAYSTACK_CALLBACK_URL`.
- Produces:
  - `sealed interface AppError`: `Validation(message)`, `Unauthorized(message)`, `Network(message)`, `Unknown(message)` + `SupabaseErrorMapper.map(error: Throwable): AppError`
  - `interface AuthRepository`: `sessionStatus: Flow<AuthSessionState>`, `suspend fun currentUserId(): String?`, `suspend fun signIn(email: String, password: String): Result<Unit>`, `suspend fun signUp(email: String, password: String, fullName: String, phone: String): Result<Unit>`, `suspend fun signOut(): Result<Unit>`, `suspend fun getProfile(): Result<UserProfile?>`, `suspend fun updateProfile(fullName: String?, phone: String?, defaultLocationId: Long?): Result<UserProfile>`
  - `interface CatalogRepository`: `suspend fun getPlatformSettings(): Result<PlatformSettings>`, `suspend fun getDeliveryZones(): Result<List<DeliveryZone>>`, `suspend fun getCampusLocations(): Result<List<CampusLocation>>`, `suspend fun getVendors(): Result<List<VendorSummary>>`, `suspend fun getVendorDetail(vendorId: Long): Result<VendorDetail>`, `suspend fun getFavoriteVendorIds(): Result<Set<Long>>`, `suspend fun setFavorite(vendorId: Long, isFavorite: Boolean): Result<Unit>`
  - `interface OrderRepository`: `suspend fun createOrder(request: CreateOrderRequest): Result<CreateOrderResult>`, `suspend fun cancelOrder(orderId: Long, reason: String?): Result<Order>`, `suspend fun getCustomerOrders(): Result<List<Order>>`, `suspend fun getOrderWithItems(orderId: Long): Result<OrderWithItems>`, `suspend fun getOrderSecret(orderId: Long): Result<OrderSecret?>`, `suspend fun getOrderTrackingDetails(orderId: Long): Result<OrderTrackingDetails>`, `suspend fun getReviewedOrderIds(): Result<Set<Long>>`, `suspend fun submitReview(orderId: Long, vendorId: Long, rating: Int, comment: String?): Result<Review>`, `fun observeOrder(orderId: Long): Flow<Order>`, `fun observeRiderLocation(orderId: Long): Flow<RiderLocationEvent>`
  - `interface PaymentRepository`: `suspend fun initializePaystack(orderId: Long, callbackUrl: String? = null): Result<PaystackInitResult>`, `suspend fun verifyPaystack(reference: String): Result<PaystackVerifyResult>`
  - `interface ChatRepository`: `suspend fun getOrderMessages(orderId: Long): Result<List<OrderMessage>>`, `suspend fun sendOrderMessage(orderId: Long, body: String): Result<OrderMessage>`, `fun observeOrderMessages(orderId: Long): Flow<OrderMessage>`

- [ ] **Step 1: Write failing unit tests in `:core:supabase`**

- `SupabaseErrorMapperTest`: map SQLSTATE `22023` message -> `AppError.Validation`, `42501` -> `AppError.Unauthorized`, `IOException` -> `AppError.Network`, generic `IllegalStateException` -> `AppError.Unknown`.
- `PaystackRequestBuilderTest`: `buildPaystackInitializeBody(orderId = 42L, callbackUrl = "")` omits `"callback_url"`, `callbackUrl = "chowdash://paystack-callback"` omits `"callback_url"`, and `callbackUrl = "https://example.com/cb"` includes `"callback_url":"https://example.com/cb"`.
- `CreateOrderPayloadTest`: `CreateOrderRequest.toRpcParams()` emits exact snake_case keys `p_vendor_id`, `p_fulfillment_mode`, `p_payment_method`, `p_campus_location_id`, `p_delivery_notes`, `p_contact_phone`, `p_items`.

- [ ] **Step 2: Run `:core:supabase:testDebugUnitTest` to verify failure**

Run: `.\gradlew.bat :core:supabase:testDebugUnitTest --console=plain`
Expected: FAIL with unresolved symbols.

- [ ] **Step 3: Implement `AppError`, `SupabaseConfig`, `SupabaseClientFactory`, and all 5 Supabase repositories**

Ensure `SupabaseOrderRepository.observeRiderLocation` subscribes to public Realtime channel `"order-tracking:$orderId"` listening to `broadcastFlow<RiderLocationEvent>("rider_location")` and cleanly leaves the channel on Flow cancellation. Wrap repository calls with `runCatching` mapping exceptions through `SupabaseErrorMapper`.

- [ ] **Step 4: Run `:core:supabase:testDebugUnitTest` to verify pass**

Run: `.\gradlew.bat :core:supabase:testDebugUnitTest --console=plain`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/core/supabase/
git commit -m "feat(supabase): add supabase-kt client factory, error mapper, and repositories"
```

---

### Task 5: `:app-customer` App Shell, DataStore Persistence, Navigation, Auth & Account

**Files:**
- Create: `android/app-customer/src/main/res/raw/...` *(Wait: `osm_style.json` goes in Task 9)*, `android/app-customer/src/main/res/drawable/{ic_launcher_foreground,ic_launcher_background,placeholder_food}.xml`, `android/app-customer/src/main/res/mipmap-anydpi-v26/{ic_launcher,ic_launcher_round}.xml`, `android/app-customer/src/main/res/values/{strings,themes}.xml`
- Modify: `android/app-customer/src/main/AndroidManifest.xml` *(set `ChowDashCustomerApp`, `launchMode="singleTask"`, `INTERNET` permission, optional `chowdash://paystack-callback` intent-filter)*
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/data/CustomerPreferencesStore.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/di/CustomerAppContainer.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/ChowDashCustomerApp.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/navigation/Routes.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/navigation/CustomerNavHost.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/MainActivity.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/auth/{AuthViewModel,AuthScreen}.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/account/{AccountViewModel,AccountScreen}.kt`
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/fakes/Fakes.kt` *(Fake repositories + FakeCustomerPreferencesStore + sample fixtures for Tasks 5–9)*
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/data/CustomerPreferencesStoreTest.kt`
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/feature/auth/AuthViewModelTest.kt`
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/feature/account/AccountViewModelTest.kt`

**Interfaces:**
- Consumes: `:core:model`, `:core:designsystem`, `:core:supabase` (`AuthRepository`, `CatalogRepository`, etc.).
- Produces:
  - `interface CustomerPreferencesStore`: `preferences: Flow<CustomerLocalPreferences>` (`selectedLocationId: Long?`, `fulfillmentMode: FulfillmentMode`, `cart: CartState`, `pendingPaystackReference: String?`, `pendingPaystackOrderId: Long?`), `setSelectedLocationId(Long?)`, `setFulfillmentMode(FulfillmentMode)`, `saveCart(CartState)`, `clearCart()`, `setPendingPaystack(reference: String, orderId: Long)`, `clearPendingPaystack()`
  - `CustomerAppContainer`: exposes all 5 repositories, `preferencesStore`, `paystackDeepLinkEvents: SharedFlow<String>`, `viewModelFactory(...)`
  - Typed Navigation `@Serializable` routes: `Home`, `Browse(initialCategory: String? = null)`, `Orders`, `Account`, `Store(vendorId: Long)`, `Checkout`, `OrderTracking(orderId: Long)`, `OrderChat(orderId: Long)`, `Auth(returnToCheckout: Boolean = false)`

- [ ] **Step 1: Create shared test fakes and failing unit tests (`CustomerPreferencesStoreTest`, `AuthViewModelTest`, `AccountViewModelTest`)**

- `CustomerPreferencesStoreTest` *(Review Focus #3)*: write `CartState` + `setPendingPaystack("CHOW-9-123", 9L)` -> recreate codec/store over same temp file or serialized prefs -> assert exact `CartState` and `pendingPaystackReference == "CHOW-9-123"`, `pendingPaystackOrderId == 9L`.
- `AuthViewModelTest`: blank email/short password shows validation error; `signUp` calls `AuthRepository.signUp(email, password, fullName, phone)` and emits `AuthSuccessEvent(returnToCheckout)`.
- `AccountViewModelTest`: signed-out shows sign-in CTA; signed-in loads profile + favorites, `saveProfile` updates name/phone/`default_location_id`, `signOut` clears profile state.

- [ ] **Step 2: Run `:app-customer:testDebugUnitTest` to verify failure**

Run: `.\gradlew.bat :app-customer:testDebugUnitTest --console=plain`
Expected: FAIL with missing classes.

- [ ] **Step 3: Implement app resources, `CustomerPreferencesStore`, `CustomerAppContainer`, `Routes`/`CustomerNavHost`, `MainActivity`, `Auth`, and `Account`**

Configure 4-tab bottom navigation (`Home`, `Browse`, `Orders`, `Account`) shown only on top-level tabs. Add placeholder screen composables (or route stubs) only until Tasks 6–9 replace them, keeping every ViewModel constructed via `CustomerAppContainer`.

- [ ] **Step 4: Run `:app-customer:testDebugUnitTest` to verify pass**

Run: `.\gradlew.bat :app-customer:testDebugUnitTest --console=plain`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/app-customer/
git commit -m "feat(customer): add app shell, DataStore persistence, navigation, auth, and account screens"
```

---

### Task 6: `:app-customer` Home Feed, Campus Location Picker & Browse/Search

**Files:**
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/home/HomeViewModel.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/home/HomeScreen.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/home/CampusLocationPickerSheet.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/browse/BrowseViewModel.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/browse/BrowseScreen.kt`
- Modify: `android/app-customer/src/main/kotlin/com/chowdash/customer/navigation/CustomerNavHost.kt` *(wire Home & Browse)*
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/feature/home/HomeViewModelTest.kt`
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/feature/browse/BrowseViewModelTest.kt`

**Interfaces:**
- Consumes: `CatalogRepository`, `AuthRepository`, `CustomerPreferencesStore`, `:core:designsystem` (`DeliveryPickupToggle`, `FloatingCartBar`, `StoreRatingMetaRow`, `SectionHeader`).
- Produces: Reusable `CampusLocationPickerSheet(zones, locationsByZone, selectedLocationId, fulfillmentMode, onSelectLocation, onDismiss)` (also reused by Task 8 Checkout), `HomeScreen`, `BrowseScreen`.

- [ ] **Step 1: Write failing unit tests (`HomeViewModelTest`, `BrowseViewModelTest`)**

- `HomeViewModelTest`: defaults selected location to profile's `defaultLocationId` or first active `on_campus` location; toggling `FulfillmentMode.PICKUP` displays `"Free"` / `0` fee and saves preference; category chip `"Rice"` filters featured & popular vendors; tapping heart while signed out emits `HomeEffect.RequireAuth` without calling `setFavorite`.
- `BrowseViewModelTest`: search query matches vendor `name`, `categoryTags`, and any `MenuItem.name`; `"Open now"` filter hides `isOpen == false` vendors; `"Lowest fee"` sorts by active zone fee ascending.

- [ ] **Step 2: Run unit tests to verify failure**

Run: `.\gradlew.bat :app-customer:testDebugUnitTest --tests "com.chowdash.customer.feature.home.*" --tests "com.chowdash.customer.feature.browse.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement `HomeViewModel`, `HomeScreen`, `CampusLocationPickerSheet`, `BrowseViewModel`, `BrowseScreen`, and wire into `CustomerNavHost`**

Follow mockup Screen 1 layout (`#FAF3EB` cream canvas, top `Deliver to: <location> ▾` + `Delivery | Pickup` toggle, search trigger, dynamic category chips, `Featured` hero cards, `Popular near you` 2-column grid, `FloatingCartBar` above the bottom bar).

- [ ] **Step 4: Run `:app-customer:testDebugUnitTest` to verify pass**

Run: `.\gradlew.bat :app-customer:testDebugUnitTest --console=plain`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/app-customer/
git commit -m "feat(customer): add Home feed, campus location picker sheet, and Browse/Search screens"
```

---

### Task 7: `:app-customer` Store Page & Item Option Sheet

**Files:**
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/store/StoreViewModel.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/store/StoreScreen.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/store/ItemOptionViewModel.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/store/ItemOptionSheet.kt`
- Modify: `android/app-customer/src/main/kotlin/com/chowdash/customer/navigation/CustomerNavHost.kt` *(wire Store & ItemOptionSheet)*
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/feature/store/StoreViewModelTest.kt`
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/feature/store/ItemOptionViewModelTest.kt`

**Interfaces:**
- Consumes: `CatalogRepository`, `AuthRepository`, `CustomerPreferencesStore`, `:core:model` (`validateOptionGroups`, `addOrUpdateCartItem`), `:core:designsystem` (`FloatingCartBar`, `StoreRatingMetaRow`).
- Produces: `StoreScreen`, `ItemOptionSheet` with single-vendor replacement confirmation dialog.

- [ ] **Step 1: Write failing unit tests (`StoreViewModelTest`, `ItemOptionViewModelTest`)**

- `StoreViewModelTest` *(Review Focus #2)*: builds `Popular` + ordered category sections; tapping an unavailable item (`isAvailable = false`) or tapping any item when `vendor.isOpen = false` does NOT open `ItemOptionSheet`; heart button toggles favorite when signed in or emits auth prompt when signed out.
- `ItemOptionViewModelTest` *(Review Focus #4)*: pre-selects `isDefault` (or first available option when required); radio group switches single choice; checkbox group blocks selecting above `maxSelect`; CTA total updates as `(base + deltas) * quantity`; special instructions capped at 200 chars; adding from Vendor B when cart holds Vendor A raises conflict prompt — dismiss preserves Vendor A cart, confirm replaces with Vendor B item.

- [ ] **Step 2: Run Store unit tests to verify failure**

Run: `.\gradlew.bat :app-customer:testDebugUnitTest --tests "com.chowdash.customer.feature.store.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement `StoreViewModel`, `StoreScreen`, `ItemOptionViewModel`, `ItemOptionSheet`, and wire into `CustomerNavHost`**

Match mockup Screen 2 & Screen 3: hero image with back/favorite actions, store meta, `Closed right now` banner when `isOpen == false`, sticky `Popular` + category tabs synced to `LazyColumn` scroll, dimmed `Sold out` rows, modal bottom sheet with `Required` / `Optional` pills, `(included)` vs `(+GH₵ X.XX)` option rows, quantity stepper, `200`-char special instructions, and conflict dialog.

- [ ] **Step 4: Run `:app-customer:testDebugUnitTest` to verify pass**

Run: `.\gradlew.bat :app-customer:testDebugUnitTest --console=plain`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/app-customer/
git commit -m "feat(customer): add Store menu screen and Item Option bottom sheet with single-vendor guard"
```

---

### Task 8: `:app-customer` Cart, Checkout & Paystack MTN MoMo Flow

**Files:**
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/checkout/PaystackLauncher.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/checkout/CheckoutViewModel.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/checkout/CheckoutScreen.kt`
- Modify: `android/app-customer/src/main/kotlin/com/chowdash/customer/navigation/CustomerNavHost.kt` *(wire Checkout, auth return redirect, and `ON_RESUME` / deep-link Paystack verification)*
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/feature/checkout/CheckoutViewModelTest.kt`

**Interfaces:**
- Consumes: `AuthRepository`, `CatalogRepository`, `OrderRepository`, `PaymentRepository`, `CustomerPreferencesStore`, `CampusLocationPickerSheet`, `:core:model` (`calculateCartSummary`).
- Produces: `CheckoutScreen`, `CheckoutViewModel.verifyPendingPayment()` (called on `ON_RESUME`, deep-link event, and manual `"I've completed payment — Verify"` button), `PaystackLauncher.launch(context: Context, authorizationUrl: String)`.

- [ ] **Step 1: Write failing unit tests (`CheckoutViewModelTest`)**

Cover every critical path & review focus:
- Signed-out user tapping Continue routes to `Auth(returnToCheckout = true)` without clearing cart.
- Vendor minimum order unmet disables Place Order with GH₵ gap message.
- Exact COD boundary *(Review Focus #1)*: `totalPesewas == 10000` allows `PaymentMethod.COD`; switching from Pickup (`0` delivery fee) to Delivery (`500` delivery fee -> total `10300`) or increasing qty above `10000` disables COD (`"COD available up to GH₵ 100.00"`) and auto-switches `selectedPaymentMethod` to `MOMO`.
- `createOrder` returning `AppError.Validation` (`22023`) displays error and **keeps cart intact** *(Review Focus #2)*.
- COD happy path: calls `createOrder`, clears cart, navigates to `OrderTracking(orderId)`.
- MoMo happy path: calls `createOrder`, clears cart, calls `initializePaystack` (omitting non-https callback URL), saves `pendingPaystackReference` + `pendingPaystackOrderId`, emits Custom Tab URL; on `verifyPendingPayment()` with `verified = true`, clears pending Paystack prefs and navigates to `OrderTracking(orderId)`.
- MoMo abandonment / failure *(Review Focus #3)*: `verifyPaystack` returns `verified = false` -> keeps `PendingPaymentOverlay` visible with Retry Payment, `"I've completed payment — Verify"`, and Cancel Order (`cancelOrder`) without marking order paid; restarting ViewModel with persisted pending reference restores the verification prompt cleanly.

- [ ] **Step 2: Run Checkout tests to verify failure**

Run: `.\gradlew.bat :app-customer:testDebugUnitTest --tests "com.chowdash.customer.feature.checkout.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Implement `PaystackLauncher`, `CheckoutViewModel`, `CheckoutScreen`, and wire `CustomerNavHost`**

Hook `LifecycleEventEffect(Lifecycle.Event.ON_RESUME)` (or `LocalLifecycleOwner` observer) and `paystackDeepLinkEvents` on `CheckoutScreen` so returning from Chrome Custom Tabs triggers `verifyPendingPayment()`.

- [ ] **Step 4: Run `:app-customer:testDebugUnitTest` to verify pass**

Run: `.\gradlew.bat :app-customer:testDebugUnitTest --console=plain`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add android/app-customer/
git commit -m "feat(customer): add Cart, Checkout, COD cap enforcement, and Paystack MTN MoMo flow"
```

---

### Task 9: `:app-customer` Order Tracking (MapLibre/OSM), Order Chat, Orders/Reviews & Phase 2 Exit Gate

**Files:**
- Create: `android/app-customer/src/main/res/raw/osm_style.json`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/tracking/CampusTrackingMap.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/tracking/OrderTrackingViewModel.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/tracking/OrderTrackingScreen.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/chat/OrderChatViewModel.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/chat/OrderChatScreen.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/orders/OrdersViewModel.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/orders/OrdersScreen.kt`
- Create: `android/app-customer/src/main/kotlin/com/chowdash/customer/feature/orders/ReviewSheet.kt`
- Modify: `android/app-customer/src/main/kotlin/com/chowdash/customer/navigation/CustomerNavHost.kt` *(wire OrderTracking, OrderChat, Orders)*
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/feature/tracking/OrderTrackingViewModelTest.kt`
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/feature/chat/OrderChatViewModelTest.kt`
- Test: `android/app-customer/src/test/kotlin/com/chowdash/customer/feature/orders/OrdersViewModelTest.kt`

**Interfaces:**
- Consumes: `OrderRepository` (`getOrderWithItems`, `getOrderSecret`, `getOrderTrackingDetails`, `observeOrder`, `observeRiderLocation`, `cancelOrder`, `submitReview`), `ChatRepository`, `PaymentRepository`, `:core:designsystem` (`OrderStatusStepper`).
- Produces: `OrderTrackingScreen` (mockup Screen 4 + MapLibre OSM map), `OrderChatScreen`, `OrdersScreen`, `ReviewSheet`, debug APK `android/app-customer/build/outputs/apk/debug/app-customer-debug.apk`.

- [ ] **Step 1: Write failing unit tests (`OrderTrackingViewModelTest`, `OrderChatViewModelTest`, `OrdersViewModelTest`)**

- `OrderTrackingViewModelTest` *(Review Focus #5)*:
  - Loads order, items, 4-digit PIN from `order_secrets`, and tracking details; emits step progression on Realtime `observeOrder` updates (`placed -> accepted -> preparing -> picked_up -> delivered`).
  - Live `RiderLocationEvent` updates `riderCoordinate` while order is active.
  - Transitioning to `DELIVERED` or `CANCELLED` hides 4-digit PIN (`showPinBanner == false`), clears `riderCoordinate`, and hides active Call card.
  - Pickup mode hides destination pin and adjusts step 4 label (`Ready` / `Picked up`).
  - `cancelOrder` cancels in `placed`/`pending_payment`/`payment_failed`.
- `OrderChatViewModelTest` *(Review Focus #5)*:
  - Loads historical `order_messages`, appends Realtime incoming message, calls `sendOrderMessage` when active + rider assigned (`PREPARING`/`READY_FOR_PICKUP`/`PICKED_UP`), and on `DELIVERED`/`CANCELLED` sets `isReadOnly = true`, shows read-only banner copy, preserves existing messages, and rejects `sendMessage()`.
- `OrdersViewModelTest`:
  - Separates Active vs Past orders, marks unreviewed delivered orders as rateable, submits 1–5 star review via `submitReview` and clears rateable badge on success.

- [ ] **Step 2: Run Tracking, Chat, and Orders tests to verify failure**

Run: `.\gradlew.bat :app-customer:testDebugUnitTest --tests "com.chowdash.customer.feature.tracking.*" --tests "com.chowdash.customer.feature.chat.*" --tests "com.chowdash.customer.feature.orders.*" --console=plain`
Expected: FAIL.

- [ ] **Step 3: Create `osm_style.json`, `CampusTrackingMap.kt`, Tracking, Chat, Orders & Review UI/ViewModels, and wire `CustomerNavHost`**

Configure `osm_style.json` with OSM raster tiles `https://tile.openstreetmap.org/{z}/{x}/{y}.png` and initialize MapLibre `MapLibre.getInstance(context)` cleanly with lifecycle forwarding (`onStart`/`onResume`/`onPause`/`onStop`/`onDestroy`) on `MapView`, centered on `5.6919, -0.2070` (Academic City Haatso) with vendor marker, optional destination marker, ember `#D95F28` route polyline, and live rider marker. Implement Call (`Intent.ACTION_DIAL`) + Chat buttons, PIN banner, `Pay now` / `Cancel order` / `Rate your order` / `Help` actions, read-only chat state, and review submission sheet.

- [ ] **Step 4: Run complete Phase 2 verification suite & debug APK build**

Run inside `android/`:
```powershell
.\gradlew.bat :core:model:test :core:designsystem:testDebugUnitTest :core:supabase:testDebugUnitTest :app-customer:testDebugUnitTest :app-customer:assembleDebug --console=plain
```
Expected: ALL unit test suites PASS with 0 failures/skips, and `android/app-customer/build/outputs/apk/debug/app-customer-debug.apk` builds cleanly.
*(Optional if an Android AVD/device is connected: install & launch debug APK against local `10.0.2.2:54321` with `seed.sql` loaded and capture smoke-test verification.)*

- [ ] **Step 5: Commit**

```bash
git add android/app-customer/
git commit -m "feat(customer): add MapLibre campus order tracking, live rider chat, order history, and reviews"
```
