# Read-only local MariaDB aggregate probe; no employee values or credentials in output.
$ErrorActionPreference = "Stop"
$client = (Read-Host "Exact local client code").Trim()
$location = (Read-Host "Exact verified location").Trim()
$date = (Read-Host "Completed date YYYY-MM-DD").Trim()
$parsed = [datetime]::MinValue
if (-not $client -or -not $location -or $client.Length -gt 50 -or $location.Length -gt 100 -or
    -not [datetime]::TryParseExact($date,"yyyy-MM-dd",[Globalization.CultureInfo]::InvariantCulture,[Globalization.DateTimeStyles]::None,[ref]$parsed)) {
    throw "Invalid source or date"
}
function Convert-Hex([string]$value) {
    return [BitConverter]::ToString([Text.Encoding]::UTF8.GetBytes($value)).Replace("-","")
}
$clientHex = Convert-Hex $client
$locHex = Convert-Hex $location
$sql = "SET @clientCode=CONVERT(UNHEX('$clientHex') USING utf8mb4); SET @sourceLocation=CONVERT(UNHEX('$locHex') USING utf8mb4); SET @businessDate=CAST('$date' AS DATE);" +
    [Environment]::NewLine + (Get-Content -Raw "$PSScriptRoot\report_dynamic_refresh_probe_read_only.sql")
& "C:\xampp\mysql\bin\mysql.exe" -h 127.0.0.1 -P 3306 -u root -p --database=rfid --table --execute="$sql"
if ($LASTEXITCODE -ne 0) { throw "Read-only refresh probe failed (exit $LASTEXITCODE)" }
