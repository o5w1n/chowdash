# ChowDash Phase 2 Design Document: Customer Android App

**Date:** 2026-11-30
**Status:** Ready for User Approval
**Campus Scope:** Academic City University (Haatso, Accra, Ghana) and environs (`5.6919, -0.2070`)
**Currency:** Ghanaian Cedi (`GHS` / GH₵), stored and computed in integer **pesewas** (`100 pesewas = GH₵ 1.00`)
**Platform Build Order:** Phase 1: Supabase Backend *(Complete @ `main` `80068b1`)* → **Phase 2: Customer App (this document)** → Phase 3: Vendor App → Phase 4: Rider App → Phase 5: Admin Dashboard

---

## 1. Intent & Scope

Phase 2 builds the **ChowDash Customer Android App** (`:app-customer`) in Kotlin + Jetpack Compose inside a shared multi-module Gradle workspace (`android/`), backed directly by the verified Phase 1 Supabase backend.

The app adapts the Uber Eats ordering flow to a single campus: named hostels, halls, and gates instead of street addresses, zone-based delivery fees, a **Delivery | Pickup** mode toggle, **GH₵** pricing, **MTN MoMo via Paystack** or **Cash on Delivery (COD)**, live **MapLibre + OpenStreetMap** campus tracking, a 5-step status stepper, a 4-digit customer confirmation PIN, and live in-app rider chat.

The shared `:core:*` modules (`:core:model`, `:core:designsystem`, `:core:supabase`) established here will also power Phase 3 (`:app-vendor`) and Phase 4 (`:app-rider`).

---

## 2. Goals, Non-Goals & Anti-Goals

### Goals
- **Mockup-faithful Compose UI:** Implement all 4 core customer screens from the design mockup—**Home feed**, **Store page**, **Item sheet**, and **Order tracking**—plus **Browse/Search**, **Cart & Checkout**, **In-App Order Chat**, **Orders & Reviews**, and **Auth/Account**.
- **Swappable Ember design system:** Centralize all placeholder Ember colours, typography, shapes, and shared components inside `:core:designsystem` so final brand colours, logo, and app icon can be swapped in one place later without touching feature screens.
- **Browse-first campus UX:** Allow `anon` users to browse campus locations, approved/active stores, categories, and menus immediately; prompt for email/password sign-in only when placing an order, favoriting, or opening Orders/Account *(Agent call: matches Phase 1 `anon` RLS and lowers first-run friction)*.
- **Strict integer pesewa accounting & server authority:** Perform all UI/cart math in integer pesewas (`Int`), enforce single-vendor carts, enforce `platform_settings.max_cod_order_pesewas` (`10000`) in UI, and rely on `create_order` and `paystack-verify` for authoritative totals and payment confirmation.
- **Zero-key campus map tracking:** Render Academic City University (Haatso) via **MapLibre Android SDK + OpenStreetMap** tiles with store, hostel/hall, and moving rider markers plus an ember route polyline—requiring no Google Cloud API key or billing card.
- **Automated JVM verification & APK build:** Verify `:core:model`, `:core:supabase`, and `:app-customer` ViewModels/state logic with JVM unit tests and compile a clean debug APK (`:app-customer:assembleDebug`).

### Non-Goals
- Vendor App (`:app-vendor`, Phase 3), Rider App (`:app-rider`, Phase 4), and Admin Web Dashboard (Phase 5).
- Phone OTP authentication (deferred per user until all core apps are built) or Google OAuth sign-in.
- Student ID or school email verification (explicitly **not** required).
- Firebase Cloud Messaging (FCM) push notifications (Phase 2 uses in-app Supabase Realtime subscriptions while active).
- Promo codes, loyalty wallets, multi-vendor split carts, or scheduled future orders.
- Google Maps Compose SDK.

### Anti-Goals
- **Hardcoded keys or secrets:** Never embed live Supabase keys or Paystack keys in source files; load local/staging config from `android/local.properties` (git-ignored) via `BuildConfig`.
- **Floating-point money math:** Never use `Float` or `Double` for GH₵ amounts, deltas, fees, or totals.
- **Silent cart loss:** Never discard the customer's cart on app process death or during the Chrome Custom Tab Paystack redirect, and never replace a cart from another store without explicit confirmation.
- **Blind HTTP-200 assumptions:** Never mark an order paid on return from Paystack without verifying via `paystack-verify` or observing `orders.payment_status = 'paid'`.

---

## 3. Approaches Considered & Selected

| Approach | Summary | Tradeoffs | Decision |
|---|---|---|---|
| **1. Multi-Module `android/` + Compose + `supabase-kt` + MapLibre/OSM** | Shared `:core:model`, `:core:designsystem`, `:core:supabase` plus `:app-customer` in one Gradle workspace; Chrome Custom Tabs + deep link for Paystack; MapLibre/OSM for campus tracking. | Reused directly by Phases 3–4, centralizes placeholder Ember palette, works on emulators/devices with zero Google Cloud billing. Slightly more initial Gradle setup. | **Selected** |
| **2. Multi-Module `android/` + Google Maps Compose** | Same multi-module architecture, substituting Google `maps-compose` for MapLibre/OSM. | Familiar Google Maps styling, **but** requires a Google Maps API key with Cloud billing enabled (blank map without one). | Rejected |
| **3. Standalone Single-Module Customer App** | Single-module Gradle project under `customer-app/`. | Faster initial file layout, but forces duplicating DTOs, Supabase client setup, pesewa helpers, and theme tokens for Vendor and Rider apps. | Rejected |

---

## 4. Multi-Module Architecture & Tech Stack

### Build Environment & SDK Targets
- **Workspace root:** `android/` (Gradle Kotlin DSL + `gradle/libs.versions.toml` version catalog)
- **Toolchain floors:** JDK 17 (installed locally), Kotlin `2.1.x`, Android Gradle Plugin `8.7+`
- **Android SDK:** `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26` (all `android-35` platform & build-tools `35.0.0` installed locally)
- **Dependency Injection:** Manual `CustomerAppContainer` + `ViewModelProvider.Factory` *(Agent call: eliminates Hilt/KSP annotation-processing friction while making every ViewModel testable with in-memory fake repositories)*
- **Configuration (`BuildConfig`):** Read `CHOWDASH_SUPABASE_URL` (default `http://10.0.2.2:54321` for Android emulator reaching local Docker Supabase), `CHOWDASH_SUPABASE_PUBLISHABLE_KEY` (defaulting from `android/local.properties`, git-ignored, with a `DEBUG`-only local emulator fallback if unset), and optional `CHOWDASH_PAYSTACK_CALLBACK_URL` (`https://...`, blank by default) *(Agent call)*. Never include `service_role` or Paystack secret keys.

### Gradle Modules

1. **`:core:model`** *(pure Kotlin JVM library — zero Android dependencies)*
   - `@Serializable` domain/DTO models matching Phase 1 Supabase tables and RPC payloads:
     - `PlatformSettings`, `DeliveryZone`, `CampusLocation` (`hostel | hall | gate | academic_block | landmark`)
     - `UserProfile`, `VendorSummary`, `VendorDetail`, `MenuCategory`, `MenuItem`, `ItemOptionGroup`, `ItemOption`
     - `Order`, `OrderItem`, `OrderItemOption`, `OrderSecret`, `OrderTrackingDetails`, `OrderMessage`, `Review`
     - `RiderLocationEvent` (`lat: Double`, `lng: Double`, `heading: Double? = null`, `timestampMs: Long` serialized as `"timestamp_ms"`) — shared Realtime Broadcast payload for Phase 2 and Phase 4 *(Agent call)*.
     - `PaystackInitResult`, `PaystackVerifyResult`
   - Pure business/UI utilities:
     - `formatPesewas(pesewas: Int): String` (e.g., `3500 -> "GH₵ 35.00"`, `250 -> "GH₵ 2.50"`)
     - `CartState` / `CartLineItem` integer pesewa calculators, option group selection validator (`min_select` / `max_select` / `is_required`), single-vendor guard, vendor minimum-order check, and COD cap eligibility (`totalPesewas <= maxCodOrderPesewas`).
     - `OrderStatus` enum and `toCustomerStepperIndex()` mapping (`placed` → 0 Placed, `accepted` → 1 Accepted, `preparing` / `ready_for_pickup` → 2 Preparing, `picked_up` → 3 On the way, `delivered` → 4 Delivered).

2. **`:core:designsystem`** *(Android Jetpack Compose Material 3 library)*
   - Centralized placeholder **Ember** color tokens (`EmberPrimary = #D95F28`, `EmberDark = #B94816`, `CreamBackground = #FAF3EB`, `CreamSurfaceVariant = #F3E7D9`, `CardSurface = #FFFFFF`, `EspressoInk = #1F1712`, `MutedInk = #6E5D52`, `AmberBadgeBg = #F6D88C`, `SuccessGreen = #2E7D32`, `ErrorRed = #C62828`) matching the uploaded mockup.
   - Shared Material 3 `ChowDashTheme`, typography scale, rounded card/chip shapes (`16.dp`, `24.dp`, pill `50%`), and reusable components (`DeliveryPickupToggle`, `FloatingCartBar`, `StoreRatingMetaRow`, `OrderStatusStepper`, `SectionHeader`, `ChowDashPrimaryButton`, `ChowDashErrorBanner`).

3. **`:core:supabase`** *(Android library)*
   - `supabase-kt` 3.x (`Auth`, `Postgrest`, `Realtime`, `Functions`) backed by Ktor OkHttp engine and `kotlinx-serialization`.
   - Repository interfaces + Supabase implementations:
     - `AuthRepository` (email/password sign-in, sign-up, sign-out, reactive `SessionStatus` flow, `profiles` read/update)
     - `CatalogRepository` (`platform_settings`, active `delivery_zones`, active `campus_locations`, approved/active `vendors`, `menu_categories`, `menu_items`, `item_option_groups`, `item_options`, customer `favorites`)
     - `OrderRepository` (`create_order`, `customer_cancel_order`, customer `orders` + `order_items` + `order_secrets` fetch, `get_order_tracking_details`, `reviews` insert, Realtime `orders` Postgres Changes flow, Realtime Broadcast `order-tracking:<order_id>` flow)
     - `PaymentRepository` (`paystack-initialize` and `paystack-verify` Edge Function invocations)
     - `ChatRepository` (`order_messages` fetch, `send_order_message` RPC, Realtime `order_messages` Postgres Changes flow)
   - Maps Supabase `RestException` SQLSTATE codes (`22023`, `42501`, `PGRST*`) and network errors into clean sealed domain failures (`AppError.Validation`, `AppError.Unauthorized`, `AppError.Network`, `AppError.Unknown`).

4. **`:app-customer`** *(Android Application — `com.chowdash.customer`)*
   - Single `MainActivity` (`launchMode="singleTask"` supporting optional `chowdash://paystack-callback` deep links if configured).
   - Jetpack Navigation Compose with type-safe routes (`Home`, `Browse`, `Orders`, `Account`, `Store(vendorId)`, `Checkout`, `OrderTracking(orderId)`, `OrderChat(orderId)`, `Auth(returnRoute)`).
   - **Persistence:** `androidx.datastore:datastore-preferences` storing selected `campus_location_id`, selected `fulfillment_mode` (`delivery` | `pickup`), JSON-serialized `CartState`, and `pending_paystack_reference` / `pending_paystack_order_id` *(Agent call: survives process death and Paystack Chrome Custom Tab switches)*.
   - **Maps:** MapLibre Android SDK (`org.maplibre.gl:android-sdk`) loading bundled `res/raw/osm_style.json` pointing to `https://tile.openstreetmap.org/{z}/{x}/{y}.png` with proper User-Agent header and offline-friendly campus bounds fallback centered on Academic City University (`5.6919, -0.2070`).
   - **Images:** Coil 3 (`io.coil-kt.coil3`) with warm ember/cream placeholder drawables so stores/items without URLs or offline emulators render cleanly.
   - **Payments:** `androidx.browser:browser` (`CustomTabsIntent`) launching Paystack `authorization_url`.
   - **Realtime Broadcast Contract:** Public Broadcast channel `order-tracking:<order_id>` with event name `"rider_location"` carrying JSON `RiderLocationEvent` (`lat`, `lng`, `heading`, `timestamp_ms`) *(Agent call: matches Phase 1 public Broadcast setup and locks the shared contract for Phase 4)*.

---

## 5. Screen-by-Screen UX & Backend Binding

> **Visual Reference Note:** The layout geometry, Ember color tokens, typography, and component placements below capture the complete 4-screen customer app visual spec directly from the design mockups so implementation needs no external image files.

### 1. Home Feed (`HomeScreen`)
Matches mockup Screen 1 (warm `#FAF3EB` cream canvas, white `16.dp`-rounded cards, `#D95F28` ember active pills and floating cart bar, `#F6D88C` amber badges):
- **Top bar:** Tappable `Deliver to: <selected location name> ▾` (defaults to user's `profiles.default_location_id` or first active `on_campus` location) + **`Delivery | Pickup`** pill toggle. Tapping location opens a **Campus Location Picker Sheet** grouped by `delivery_zones` (`On-Campus`, `Near Environs`, `Outer Environs`) showing each zone's GH₵ delivery fee (or `Free` in Pickup mode).
- **Search bar:** Tapping navigates to Browse/Search with keyboard focus.
- **Category chips:** Horizontal pill chips derived dynamically from active stores' `category_tags` (`All`, `Rice`, `Chicken`, `Snacks`, `Drinks`, etc.). Tapping filters the feed or jumps to filtered Browse.
- **Featured section:** Large hero store cards (`vendors.is_featured = true`) with cover image, heart favorite button, store name, star rating (`rating_avg`), ETA (`prep_time_min–prep_time_max min`), zone delivery fee badge (or `Free delivery` / `Pickup` badge when fee is 0).
- **Popular near you section:** 2-column grid of store cards with heart favorite button, rating, ETA, and zone delivery fee.
- **Floating cart bar:** Anchored above the 4-tab bottom navigation (`Home`, `Browse`, `Orders`, `Account`) whenever `cart.totalItemCount > 0`, showing `"<N> items · GH₵ <subtotal>"` and **`View cart`** button.

### 2. Browse / Search (`BrowseScreen`)
- Live search bar filtering `vendors.name`, `vendors.category_tags`, and matching `menu_items.name`.
- Category filter chips + quick filter toggles (`Open now`, `Lowest fee`).
- Tapping any store opens `StoreScreen`.

### 3. Store Page (`StoreScreen`)
Matches mockup Screen 2:
- **Hero banner:** Store `cover_image_url` with top-left **Back** button and top-right **Favorite** heart button (if unauthenticated, heart prompts sign-in or redirects to `Auth`).
- **Store header:** Store `name`, `rating_avg` (`rating_count`), `prep_time_min–prep_time_max min`, active zone delivery fee (or `Pickup available`), `Minimum GH₵ XX`, and a clear **`Closed right now`** banner if `is_open = false` (disabling item adding).
- **Sticky category tabs:** `Popular` (items where `is_popular = true`) followed by `menu_categories` ordered by `sort_order`. Tapping smoothly scrolls to that section; scrolling updates the active tab.
- **Item rows:** Dish `name`, `GH₵ XX.XX` formatted from `price_pesewas`, short description, and rounded square `image_url`. Unavailable items (`is_available = false`) appear dimmed with a **`Sold out`** pill and are non-tappable.
- **Floating cart bar:** Shown at the bottom whenever the cart has items.

### 4. Item Option Sheet (`ItemOptionSheet`)
Matches mockup Screen 3 (Modal Bottom Sheet):
- Dish photo with top-right `X` close button, dish `name`, `description`, and base `GH₵ XX.XX` price.
- **Option groups (`item_option_groups` ordered by `sort_order`):**
  - Header showing group `name` and **`Required`** pill (when `is_required = true` or `min_select > 0`) or **`Optional`** pill.
  - **Single-select (`max_select == 1`):** Radio rows; pre-selects `is_default = true` option (or first available option if required and no default). Shows `(included)` when `price_delta_pesewas == 0` or `(+GH₵ X.XX)` when `> 0`.
  - **Multi-select (`max_select > 1`):** Checkbox rows enforcing `max_select` cap with inline helper text (`Select up to N`).
- **Quantity stepper (`- 1 +`)** (`>= 1`) and **`Special instructions`** text field (`max 200 chars`).
- **Full-width CTA:** `Add to order · GH₵ <unit_plus_options * qty>`, disabled until all required/min_select constraints are met.
- **Single-vendor conflict dialog:** If the cart currently holds items from a different `vendor_id`, prompt *"Start a new cart with <Store Name>? Your items from <Old Store> will be cleared."* before replacing.

### 5. Cart & Checkout (`CheckoutScreen`)
- **Auth gate:** If signed out, tapping **`Continue to checkout`** routes to `Auth` and returns directly to `CheckoutScreen` with the cart intact.
- **Order items:** Edit quantity (`+` / `-` / remove) or clear cart; enforce `subtotal_pesewas >= vendor.min_order_pesewas` with clear inline gap message.
- **Fulfillment & Location:** Toggle `Delivery | Pickup`; if `Delivery`, show selected campus location (editable via the Campus Location Picker Sheet) and optional **Delivery instructions** (e.g., `"Block B, Room 204"`).
- **Contact phone:** Pre-filled from `profiles.phone`; required before placing order (passed as `p_contact_phone` to `create_order`).
- **Fee summary:** `Subtotal`, `Delivery fee` (zone fee or `GH₵ 0.00` for Pickup), `Service fee` (`platform_settings.service_fee_pesewas`), and **`Total`** in GH₵.
- **Payment method:**
  - **MTN MoMo (Paystack)** — always available.
  - **Cash on Delivery (COD)** — enabled only when `totalPesewas <= platform_settings.max_cod_order_pesewas` (`GH₵ 100.00`); when over the cap, clearly disabled with `"COD available up to GH₵ 100.00"`.
- **Place Order flow:**
  1. Calls `create_order(...)` RPC.
  2. Clears local cart on success (`order_id` returned).
  3. If `payment_method == "cod"`: navigates directly to `OrderTracking(orderId)`.
  4. If `payment_method == "momo"`: calls `paystack-initialize` Edge Function (omitting `callback_url` unless `BuildConfig.CHOWDASH_PAYSTACK_CALLBACK_URL` is a non-blank `https://` URL, since Paystack API rejects custom `chowdash://` schemes *(Agent call)*) → saves `pending_paystack_reference` + `pending_paystack_order_id` in DataStore → launches Paystack `authorization_url` in Chrome Custom Tab → on `Lifecycle.Event.ON_RESUME` (when customer closes the Custom Tab after MoMo approval), deep link, or tapping the manual **"I've completed payment — Verify"** button, calls `paystack-verify` → once `paid` / `placed`, navigates to `OrderTracking(orderId)` (or shows `Retry Payment` / `Cancel Order` if failed/abandoned).

### 6. Order Tracking (`OrderTrackingScreen`)
Matches mockup Screen 4:
- **Top bar:** `X` close button, **`Track order`**, and `order_code` badge (`CD-000001`).
- **Campus map (top ~45%):** MapLibre + OpenStreetMap centered around Academic City University (`5.6919, -0.2070`), showing:
  - Vendor pin (`vendors.lat/lng` or vendor's campus location)
  - Destination pin (`orders.delivery_lat/lng`, omitted for Pickup)
  - Stylized ember polyline connecting store → rider → destination
  - Moving rider marker updated live from public Supabase Realtime Broadcast channel `order-tracking:<order_id>` (event `"rider_location"`, `RiderLocationEvent` payload, seeded initially from `get_order_tracking_details(order_id)`).
- **Bottom tracking sheet:**
  - Headline status (`Placed`, `Waiting for store`, `Preparing your order`, `Ready for pickup`, `On the way`, `Delivered`, `Cancelled`, or `Payment pending`).
  - **5-step horizontal stepper:** `Placed` → `Accepted` → `Preparing` → `On the way` → `Delivered` driven live by Supabase Realtime Postgres Changes on `orders` (`id=eq.<order_id>`). *(For Pickup orders, step 4 label reads `Ready` / `Picked up` cleanly.)*
  - **4-digit Delivery PIN card:** Displays `order_secrets.delivery_code` (fetched for the customer's own order) with clear prompt *"Share this code with your rider at handoff"* (or *"Show at counter"* for Pickup). Hidden once `delivered` or `cancelled`.
  - **Rider card** (when `rider_id != null` and order is active): Rider `first_name` (`"Kofi, your rider"`), vehicle type, **Call** button (`Intent.ACTION_DIAL` using `get_order_tracking_details.phone`), and **Chat** button (opens `OrderChatScreen`).
  - **Order summary row** (`Jollof with chicken x1 · GH₵ 41.50` expandable to full line items & breakdown).
  - **Contextual actions:**
    - `Pay now` button if `status IN ('pending_payment', 'payment_failed')`.
    - `Cancel order` button if `status IN ('pending_payment', 'payment_failed', 'placed')` (calls `customer_cancel_order`).
    - `Rate your order` button if `status == 'delivered'` and not yet reviewed (opens Review Sheet).
    - `Help` link opening a campus support info dialog with `order_code`.

### 7. In-App Order Chat (`OrderChatScreen`)
- Fetches existing `order_messages` for `order_id` (`ORDER BY created_at ASC`) and subscribes to Realtime Postgres Changes (`order_messages`, `order_id=eq.<order_id>`).
- Message composer calls `send_order_message(order_id, body)` RPC while `status IN ('preparing', 'ready_for_pickup', 'picked_up')` and `rider_id != null`.
- Displays a read-only banner (*"Chat closed — order completed/cancelled"*) when `status IN ('delivered', 'cancelled')`, preserving message history.

### 8. Orders History & Reviews (`OrdersScreen`)
- **Active** and **Past** segmented tabs querying `orders` (`ORDER BY created_at DESC`) joined with `vendors` and `order_items`.
- Tapping any order opens `OrderTrackingScreen`.
- Delivered past orders without an entry in `reviews` show a **`Rate`** action opening a 1–5 star rating + optional comment sheet submitting to `reviews`.

### 9. Auth & Account (`AuthScreen`, `AccountScreen`)
- **Auth (`AuthScreen`):** Clean toggle between **Sign in** and **Create account** using email + password (plus **Full name** and **Phone number** on sign-up, saved to `profiles` right after session creation). No student ID or `.edu` email required.
- **Account (`AccountScreen`):** Edit `full_name`, `phone`, and `default_location_id`; view **Saved Favorites**; **Sign out**.

---

## 6. Verification & Testing Strategy (Exit Gate for Phase 2)

Phase 2 is complete when all of the following pass cleanly:
1. **Pure JVM Domain & Cart Unit Tests (`:core:model:test`):**
   - `formatPesewas` formatting (`0`, `250`, `3500`, `10000`).
   - Option group validation (`required`, `min_select`, `max_select`), line-item delta math, single-vendor replacement rule, vendor min-order check, and exact `10000` / `10001` pesewa COD cap boundary.
   - `OrderStatus` 5-step stepper mapping for Delivery and Pickup.
2. **Data & ViewModel Unit Tests (`:core:supabase:testDebugUnitTest`, `:app-customer:testDebugUnitTest`):**
   - Supabase error code mapping (`22023`, `42501`, network).
   - Fake-repository ViewModel tests covering Home feed filtering, Store catalog + closed-store guard, Item sheet required/optional constraints, Checkout COD disablement & MoMo `paystack-initialize` -> `paystack-verify` flow, Order Tracking stepper + PIN display + Realtime updates, and Chat read-only transition on `delivered`/`cancelled`.
3. **Android Debug Build (`./gradlew :app-customer:assembleDebug`):**
   - Zero compilation/Compose/resource errors; produces valid `app-customer-debug.apk`.
4. **Live Emulator / Visual Smoke Check (if AVD or device is connected):**
   - Run `:app-customer` against local Supabase (`10.0.2.2:54321`) with Phase 1 `seed.sql` loaded and verify Home, Store, Item Sheet, Checkout, and Tracking visually via `android screen` / Compose previews.

---

## 7. What's Left to the Builder

- Scaffolding `android/` (`settings.gradle.kts`, root `build.gradle.kts`, `gradle/libs.versions.toml`, Gradle Wrapper `8.10+`, `local.properties` template).
- Pinning compatible versions for Kotlin `2.1.x`, Compose BOM, `supabase-kt` `3.x`, Ktor OkHttp, MapLibre Android SDK, Coil 3, and DataStore.
- Creating bundled `res/raw/osm_style.json` and placeholder vector icons/brand launcher icon for `:app-customer`.
- Writing Navigation Compose graph, all screens/ViewModels, and full unit test suites.
