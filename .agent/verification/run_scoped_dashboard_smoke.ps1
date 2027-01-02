# Local isolated rfid only; legacy wide dashboard GET may backfill existing rollups.
param([ValidateSet("All","Resume","Diagnose")][string]$Mode="All")
$ErrorActionPreference="Stop"
$pw=Join-Path $env:TEMP "clamotag-playwright"
if (-not (Test-Path "$pw\node_modules\playwright\package.json")) { throw "Existing Playwright installation missing" }
$keys=@("CLAMOTAG_ISOLATED_DB","CLAMOTAG_TEST_CLIENT_CODE","CLAMOTAG_REPORT_DATE","CLAMOTAG_DIAGNOSTIC_LOCATION",
"CLAMOTAG_EXPECTED_OWN_LOCATION","CLAMOTAG_SCOPED_DASHBOARD_MODE","CLAMOTAG_HEADED","NODE_PATH",
"CLAMOTAG_MASTER_USER","CLAMOTAG_MASTER_PASSWORD","CLAMOTAG_TENANT_USER","CLAMOTAG_TENANT_PASSWORD",
"CLAMOTAG_RESTRICTED_USER","CLAMOTAG_RESTRICTED_PASSWORD")
$old=@{}
foreach($key in $keys){$old[$key]=[Environment]::GetEnvironmentVariable($key,"Process")}
try {
  if((Read-Host "Confirm isolated local rfid and outbound email disabled. Type YES") -cne "YES"){throw "Not confirmed"}
  $env:CLAMOTAG_ISOLATED_DB="YES"
  $env:CLAMOTAG_TEST_CLIENT_CODE=(Read-Host "Tenant client code").Trim()
  $env:CLAMOTAG_SCOPED_DASHBOARD_MODE=$Mode
  $env:CLAMOTAG_DIAGNOSTIC_LOCATION=""
  $env:CLAMOTAG_EXPECTED_OWN_LOCATION=""
  if($Mode -ne "Diagnose"){
    $env:CLAMOTAG_DIAGNOSTIC_LOCATION=(Read-Host "Exact verified source OUTSIDE restricted account").Trim()
    $own=(Read-Host "Verified populated OWN location, or press Enter with NO text if unknown").Trim()
    if($own -in @("if not mapped yet","not mapped","unknown")){
      Write-Host "NOTICE own-location assertion skipped; no mapping inferred"
      $own=""
    }
    $env:CLAMOTAG_EXPECTED_OWN_LOCATION=$own
  }
  $env:CLAMOTAG_REPORT_DATE=(Read-Host "Completed report date YYYY-MM-DD").Trim()
  $parsed=[datetime]::MinValue
  if(-not [datetime]::TryParseExact($env:CLAMOTAG_REPORT_DATE,"yyyy-MM-dd",[Globalization.CultureInfo]::InvariantCulture,[Globalization.DateTimeStyles]::None,[ref]$parsed)){throw "Invalid date"}
  $env:CLAMOTAG_HEADED="1"
  $env:NODE_PATH="$pw\node_modules"
  $kinds=switch($Mode){
    "Diagnose" {@("RESTRICTED")}
    "Resume" {@("TENANT","RESTRICTED")}
    default {@("MASTER","TENANT","RESTRICTED")}
  }
  foreach($kind in $kinds){
    $cred=Get-Credential -Message "$kind local test login"
    if(-not $cred){throw "Cancelled"}
    [Environment]::SetEnvironmentVariable("CLAMOTAG_${kind}_USER",$cred.UserName,"Process")
    [Environment]::SetEnvironmentVariable("CLAMOTAG_${kind}_PASSWORD",$cred.GetNetworkCredential().Password,"Process")
    Remove-Variable cred
  }
  & node "$PSScriptRoot\scoped_dashboard_smoke.cjs"
  if($LASTEXITCODE -ne 0){throw "Scoped dashboard smoke failed (exit $LASTEXITCODE)"}
}finally{
  foreach($key in $keys){[Environment]::SetEnvironmentVariable($key,$old[$key],"Process")}
  Remove-Variable cred -ErrorAction SilentlyContinue
  $old.Clear()
}
