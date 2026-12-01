# Running ChowDash in Android Studio

All three ChowDash Android apps live in the single multi-module Gradle workspace at `android/` and have distinct `applicationId`s (`com.chowdash.customer`, `com.chowdash.vendor`, `com.chowdash.rider`), so you can install and run **all three side-by-side on the same Android Emulator**!

## 1. Open the Android Workspace
1. In **Android Studio**, choose **File → Open** and select the **`android/`** folder (not the repo root).
2. Confirm **Settings → Build, Execution, Deployment → Build Tools → Gradle → Gradle JDK** is set to **JDK 17**.
3. Let Gradle Sync finish (`gradle.properties` is tuned with `-Xmx3072m`, parallel builds, and build caching).

## 2. Wire Local Supabase (1 Command)
Start Docker Desktop and local Supabase from the repo root, then sync your local publishable key into `android/local.properties`:

```powershell
npx supabase start
.\android\sync-local-supabase.ps1
```

- **Android Emulator (default):** Configures `CHOWDASH_SUPABASE_URL=http://10.0.2.2:54321` (cleartext HTTP is permitted in debug builds strictly for `10.0.2.2` and `localhost`).
- **Physical Android device over USB:** Run `adb reverse tcp:54321 tcp:54321` and `.\android\sync-local-supabase.ps1 -PhysicalDevice`.
- **Hosted Supabase:** Copy `android/local.properties.example` into `android/local.properties` and set your HTTPS project URL + publishable/anon key.
- After updating `android/local.properties`, click **Sync Project with Gradle Files** in Android Studio so `BuildConfig` regenerates.

## 3. Run Configurations Included
Shared Run Configurations are pre-configured in `android/.idea/runConfigurations/` and appear automatically in Android Studio's toolbar dropdown:

- **ChowDash Customer** (`:app-customer`) — `com.chowdash.customer`
- **ChowDash Vendor** (`:app-vendor`) — `com.chowdash.vendor`
- **ChowDash Rider** (`:app-rider`) — `com.chowdash.rider` (includes the debug-only **Simulate Move (Debug)** GPS button on Active Delivery)
- **All Android Unit Tests** — runs all 258 JVM unit tests across `:core:*` and all 3 apps

## 4. Seeded Local Dev Accounts (`supabase/seed.sql`)
Password for all local dev accounts: **`Password123!`**

| App | Email | Role |
| --- | --- | --- |
| Customer (`:app-customer`) | `customer@chowdash.local` | Customer |
| Vendor (`:app-vendor`) | `vendor@chowdash.local` | Owner of all 3 seeded campus stores |
| Rider (`:app-rider`) | `rider@chowdash.local` | Approved & online rider |
| Admin (`admin/`) | `admin@chowdash.local` | Platform admin |
