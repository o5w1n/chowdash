<#
.SYNOPSIS
  Syncs local Supabase emulator URL & publishable/anon key into android/local.properties.
.DESCRIPTION
  Reads `npx supabase status -o env` from the repo root, preserves existing `sdk.dir`,
  and writes `CHOWDASH_SUPABASE_URL`, `CHOWDASH_SUPABASE_PUBLISHABLE_KEY`, and
  `CHOWDASH_PAYSTACK_CALLBACK_URL` to `android/local.properties` without printing secrets.
.PARAMETER PhysicalDevice
  Use http://localhost:54321 (for USB devices with `adb reverse tcp:54321 tcp:54321`)
  instead of http://10.0.2.2:54321 (Android Emulator default).
#>
param(
    [switch]$PhysicalDevice
)

$ErrorActionPreference = "Stop"

$repoRoot = Split-Path -Parent $PSScriptRoot
$localPropsPath = Join-Path $PSScriptRoot "local.properties"

Push-Location $repoRoot
try {
    $envLines = npx supabase status -o env 2>&1
    if ($LASTEXITCODE -ne 0) {
        Write-Error "Local Supabase is not running. Start Docker Desktop and run 'npx supabase start' first."
    }
} finally {
    Pop-Location
}

$parsed = @{}
foreach ($line in $envLines) {
    if ($line -match '^\s*([A-Z0-9_]+)\s*=\s*"?([^"\r\n]+)"?\s*$') {
        $parsed[$Matches[1]] = $Matches[2].Trim()
    }
}

$apiKey = $parsed["PUBLISHABLE_KEY"]
if (-not $apiKey) { $apiKey = $parsed["ANON_KEY"] }
if (-not $apiKey) {
    Write-Error "Could not find PUBLISHABLE_KEY or ANON_KEY in 'npx supabase status -o env' output."
}

$supabaseUrl = if ($PhysicalDevice) { "http://localhost:54321" } else { "http://10.0.2.2:54321" }
$callbackUrl = "chowdash://paystack/callback"

$existingLines = @()
if (Test-Path $localPropsPath) {
    $existingLines = Get-Content $localPropsPath | Where-Object {
        $_ -notmatch '^\s*CHOWDASH_SUPABASE_URL\s*=' -and
        $_ -notmatch '^\s*CHOWDASH_SUPABASE_PUBLISHABLE_KEY\s*=' -and
        $_ -notmatch '^\s*CHOWDASH_PAYSTACK_CALLBACK_URL\s*='
    }
}

$updatedLines = @()
$updatedLines += $existingLines
if ($updatedLines.Count -gt 0 -and $updatedLines[-1].Trim() -ne "") {
    $updatedLines += ""
}
$updatedLines += "CHOWDASH_SUPABASE_URL=$supabaseUrl"
$updatedLines += "CHOWDASH_SUPABASE_PUBLISHABLE_KEY=$apiKey"
$updatedLines += "CHOWDASH_PAYSTACK_CALLBACK_URL=$callbackUrl"

Set-Content -Path $localPropsPath -Value $updatedLines -Encoding UTF8
Write-Host "Updated android/local.properties for Android Studio ($supabaseUrl). Sync Gradle in Android Studio to apply."
