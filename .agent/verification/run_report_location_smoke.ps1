# Runs local Playwright UI smoke. Prompted credentials remain in process memory only.
# Owner must have started the local backend and Vite on isolated, restorable rfid.
param([switch]$OfflineOnly, [switch]$NightOnly)
if ($OfflineOnly -and $NightOnly) { throw "Select only one focused test mode." }
$ErrorActionPreference = "Stop"
$repo = (Resolve-Path "$PSScriptRoot\..\..").Path
$pw = Join-Path $env:TEMP "clamotag-playwright"
if (-not (Test-Path "$pw\node_modules\playwright\package.json")) {
    throw "Playwright missing. Run: npm install --prefix $pw playwright; then install chromium."
}
$envKeys = @("CLAMOTAG_MASTER_USER","CLAMOTAG_MASTER_PASSWORD","CLAMOTAG_TENANT_USER","CLAMOTAG_TENANT_PASSWORD",
    "CLAMOTAG_TEST_CLIENT_CODE","CLAMOTAG_TEST_URL","CLAMOTAG_ISOLATED_DB","CLAMOTAG_HEADED",
    "CLAMOTAG_MAPPING_CONFIRMED","CLAMOTAG_MAPPING_LOCATION","CLAMOTAG_MAPPING_COMPANY",
    "CLAMOTAG_MAPPING_BRANCH","CLAMOTAG_MAPPING_VERIFIED_FROM","CLAMOTAG_REPORT_DATE","CLAMOTAG_OFFLINE_ONLY","CLAMOTAG_NIGHT_ONLY","CLAMOTAG_DIAGNOSTIC_LOCATION","NODE_PATH")
$old = @{}
foreach ($key in $envKeys) { $old[$key] = [Environment]::GetEnvironmentVariable($key, "Process") }
try {
    if ((Read-Host "Confirm running backend uses ONLY the isolated local rfid backup copy, with outbound email disabled. Type YES") -cne "YES") {
        throw "Local isolated test not confirmed"
    }
    $master = Get-Credential -Message "Master Admin login"
    $tenant = $null
    if (-not $OfflineOnly) { $tenant = Get-Credential -Message "Tenant SUPERADMIN login" }
    if (-not $master -or (-not $OfflineOnly -and -not $tenant)) { throw "Credentials cancelled" }
    $env:CLAMOTAG_MASTER_USER = $master.UserName
    $env:CLAMOTAG_MASTER_PASSWORD = $master.GetNetworkCredential().Password
    if ($tenant) {
        $env:CLAMOTAG_TENANT_USER = $tenant.UserName
        $env:CLAMOTAG_TENANT_PASSWORD = $tenant.GetNetworkCredential().Password
    }
    $env:CLAMOTAG_TEST_CLIENT_CODE = (Read-Host "Tenant client code").Trim()
    $env:CLAMOTAG_TEST_URL = "http://localhost:5173"
    $env:CLAMOTAG_ISOLATED_DB = "YES"
    $env:CLAMOTAG_HEADED = "1"
    $env:NODE_PATH = "$pw\node_modules"
    $env:CLAMOTAG_MAPPING_CONFIRMED = "NO"
    foreach ($key in @("CLAMOTAG_MAPPING_LOCATION","CLAMOTAG_MAPPING_COMPANY","CLAMOTAG_MAPPING_BRANCH",
        "CLAMOTAG_MAPPING_VERIFIED_FROM","CLAMOTAG_REPORT_DATE")) { [Environment]::SetEnvironmentVariable($key, $null, "Process") }
    $env:CLAMOTAG_OFFLINE_ONLY = "NO"
    $env:CLAMOTAG_NIGHT_ONLY = "NO"
    $env:CLAMOTAG_DIAGNOSTIC_LOCATION = ""
    if ($OfflineOnly -or $NightOnly) {
        if ($OfflineOnly) { $env:CLAMOTAG_OFFLINE_ONLY = "YES" }
        if ($NightOnly) { $env:CLAMOTAG_NIGHT_ONLY = "YES" }
        $env:CLAMOTAG_DIAGNOSTIC_LOCATION = (Read-Host "Exact existing verified source location (read-only)").Trim()
        if (-not $env:CLAMOTAG_DIAGNOSTIC_LOCATION) { throw "Verified location required" }
    } elseif ((Read-Host "Already KNOW the actual owner of one existing RFID source and earliest verified date? Type YES to test saving it, or Enter for read-only smoke") -ceq "YES") {
        $env:CLAMOTAG_MAPPING_LOCATION = Read-Host "Exact existing source location"
        $env:CLAMOTAG_MAPPING_COMPANY = Read-Host "Exact verified company name"
        $env:CLAMOTAG_MAPPING_BRANCH = Read-Host "Exact verified branch name"
        $env:CLAMOTAG_MAPPING_VERIFIED_FROM = Read-Host "Earliest verified ownership date (YYYY-MM-DD)"
        if ((Read-Host "Confirm these are VERIFIED facts. Type YES to create only this existing source ownership mapping") -ceq "YES") {
            $env:CLAMOTAG_MAPPING_CONFIRMED = "YES"
        } else { throw "Mapping not confirmed; no test write executed" }
    }
    $date = Read-Host "Optional report date YYYY-MM-DD (Enter for yesterday, or verified date if later)"
    if ($date) {
        $parsed = [datetime]::MinValue
        if (-not [datetime]::TryParseExact($date, "yyyy-MM-dd", [Globalization.CultureInfo]::InvariantCulture, [Globalization.DateTimeStyles]::None, [ref]$parsed)) { throw "Use YYYY-MM-DD or leave blank" }
        $env:CLAMOTAG_REPORT_DATE = $date
    }
    & node "$repo\.agent\verification\report_location_playwright_smoke.cjs"
    if ($LASTEXITCODE -ne 0) { throw "Playwright smoke failed (exit $LASTEXITCODE)" }
}
finally {
    foreach ($key in $envKeys) { [Environment]::SetEnvironmentVariable($key, $old[$key], "Process") }
    Remove-Variable master, tenant -ErrorAction SilentlyContinue
    $old.Clear()
}
