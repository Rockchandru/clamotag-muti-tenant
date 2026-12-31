# Local isolated rfid only. No browser dependency or persistent credentials.
param([switch]$Prepare)
$ErrorActionPreference = "Stop"
$keys = @("CLAMOTAG_ISOLATED_DB","CLAMOTAG_TENANT_USER","CLAMOTAG_TENANT_PASSWORD","CLAMOTAG_TEST_CLIENT_CODE",
    "CLAMOTAG_REPORT_DATE","CLAMOTAG_DIAGNOSTIC_LOCATION","CLAMOTAG_CONFIRMED_TOWERS","CLAMOTAG_DYNAMIC_PREPARE")
$old = @{}
foreach ($key in $keys) { $old[$key] = [Environment]::GetEnvironmentVariable($key, "Process") }
try {
    if ((Read-Host "Confirm local isolated rfid backup, email disabled. Type YES") -cne "YES") { throw "Not authorized" }
    $env:CLAMOTAG_ISOLATED_DB = "YES"
    $env:CLAMOTAG_TEST_CLIENT_CODE = (Read-Host "Tenant client code").Trim()
    $env:CLAMOTAG_DIAGNOSTIC_LOCATION = (Read-Host "Exact already verified source location").Trim()
    $env:CLAMOTAG_REPORT_DATE = (Read-Host "Verified completed report date YYYY-MM-DD (outside scheduler refresh window)").Trim()
    $parsed = [datetime]::MinValue
    if (-not [datetime]::TryParseExact($env:CLAMOTAG_REPORT_DATE, "yyyy-MM-dd", [Globalization.CultureInfo]::InvariantCulture, [Globalization.DateTimeStyles]::None, [ref]$parsed)) { throw "Invalid date" }
    $env:CLAMOTAG_CONFIRMED_TOWERS = (Read-Host "Exact owner-verified historical tower labels, comma separated").Trim()
    if ((Read-Host "Confirm all tower labels were applicable on the selected date. Type YES") -cne "YES") { throw "History not confirmed" }
    $env:CLAMOTAG_DYNAMIC_PREPARE = "NO"
    if ($Prepare) {
        if ((Read-Host "Authorize payload-only write to existing daily rows for this specific date/location. Type YES") -cne "YES") { throw "Write declined" }
        $env:CLAMOTAG_DYNAMIC_PREPARE = "YES"
    }
    $cred = Get-Credential -Message "Tenant Super Admin login"
    if (-not $cred) { throw "Cancelled" }
    $env:CLAMOTAG_TENANT_USER = $cred.UserName
    $env:CLAMOTAG_TENANT_PASSWORD = $cred.GetNetworkCredential().Password
    & node "$PSScriptRoot\report_dynamic_rollup_smoke.cjs"
    if ($LASTEXITCODE -ne 0) { throw "Dynamic report smoke failed (exit $LASTEXITCODE)" }
} finally {
    foreach ($key in $keys) { [Environment]::SetEnvironmentVariable($key, $old[$key], "Process") }
    Remove-Variable cred -ErrorAction SilentlyContinue
    $old.Clear()
}
