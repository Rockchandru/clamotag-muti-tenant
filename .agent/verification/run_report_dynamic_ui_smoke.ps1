# Read-only focused UI smoke, local isolated rfid and outbound email disabled.
param([ValidateSet("All","Master","Tenant","Restricted","Resume")][string]$Mode="All")
$ErrorActionPreference="Stop"
$pw=Join-Path $env:TEMP "clamotag-playwright"
if (-not (Test-Path "$pw\node_modules\playwright\package.json")) { throw "Existing Playwright installation missing" }
$keys=@("CLAMOTAG_ISOLATED_DB","CLAMOTAG_TEST_CLIENT_CODE","CLAMOTAG_TEST_URL","CLAMOTAG_REPORT_DATE","CLAMOTAG_DIAGNOSTIC_LOCATION",
"CLAMOTAG_DYNAMIC_UI_MODE","CLAMOTAG_HEADED","NODE_PATH","CLAMOTAG_MASTER_USER","CLAMOTAG_MASTER_PASSWORD",
"CLAMOTAG_TENANT_USER","CLAMOTAG_TENANT_PASSWORD","CLAMOTAG_RESTRICTED_USER","CLAMOTAG_RESTRICTED_PASSWORD")
$old=@{}
foreach($key in $keys){$old[$key]=[Environment]::GetEnvironmentVariable($key,"Process")}
try {
    if ((Read-Host "Confirm isolated local rfid and outbound email disabled; VITE_DYNAMIC_STAFF_REPORTS=true. Type YES") -cne "YES") {throw "Not confirmed"}
    $env:CLAMOTAG_ISOLATED_DB="YES"
    $env:CLAMOTAG_TEST_CLIENT_CODE=(Read-Host "Tenant client code").Trim()
    $env:CLAMOTAG_DIAGNOSTIC_LOCATION=(Read-Host "Exact already prepared location").Trim()
    $env:CLAMOTAG_REPORT_DATE=(Read-Host "Prepared completed date YYYY-MM-DD").Trim()
    $parsed=[datetime]::MinValue
    if(-not [datetime]::TryParseExact($env:CLAMOTAG_REPORT_DATE,"yyyy-MM-dd",[Globalization.CultureInfo]::InvariantCulture,[Globalization.DateTimeStyles]::None,[ref]$parsed)){throw "Invalid date"}
    $env:CLAMOTAG_DYNAMIC_UI_MODE=$Mode
    $env:CLAMOTAG_TEST_URL="http://localhost:5173"
    $env:CLAMOTAG_HEADED="1"
    $env:NODE_PATH="$pw\node_modules"
    if($Mode -ne "Tenant" -and $Mode -ne "Resume"){
        $master=Get-Credential -Message "Master Admin login"
        if(-not $master){throw "Cancelled"}
        $env:CLAMOTAG_MASTER_USER=$master.UserName
        $env:CLAMOTAG_MASTER_PASSWORD=$master.GetNetworkCredential().Password
    }
    if($Mode -eq "Resume" -or $Mode -eq "All" -or $Mode -eq "Tenant"){
        $tenant=Get-Credential -Message "Tenant Super Admin login"
        if(-not $tenant){throw "Cancelled"}
        $env:CLAMOTAG_TENANT_USER=$tenant.UserName
        $env:CLAMOTAG_TENANT_PASSWORD=$tenant.GetNetworkCredential().Password
    }
    if($Mode -eq "Resume" -or $Mode -eq "All" -or $Mode -eq "Restricted"){
        $restricted=Get-Credential -Message "Same-client company or branch restricted login outside selected location's owner (not super admin)"
        if(-not $restricted){throw "Cancelled"}
        $env:CLAMOTAG_RESTRICTED_USER=$restricted.UserName
        $env:CLAMOTAG_RESTRICTED_PASSWORD=$restricted.GetNetworkCredential().Password
    }
    & node "$PSScriptRoot\report_dynamic_ui_smoke.cjs"
    if($LASTEXITCODE -ne 0){throw "Dynamic UI smoke failed (exit $LASTEXITCODE)"}
}finally{
    foreach($key in $keys){[Environment]::SetEnvironmentVariable($key,$old[$key],"Process")}
    Remove-Variable master,tenant,restricted -ErrorAction SilentlyContinue
    $old.Clear()
}
