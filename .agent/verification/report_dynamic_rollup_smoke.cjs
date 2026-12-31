"use strict";
/* Isolated local rfid only. No credentials, tokens, employee data or downloads are logged. */
const env = process.env;
const base = "http://localhost:8888/api/";
let stage = "preflight";
class Failure extends Error {}
function check(ok, message) { if (!ok) throw new Failure(message); }
const safeMessages = new Set([
  "Raw employee identities and existing daily summary rows do not match; no payload written.",
  "Raw history is unavailable or exceeds the single-day preparation cap.",
  "No bounded existing daily summary is available for this location/day.",
  "An employee identity or designation is incomplete.",
  "Conflicting employee name or designation in the same day.",
  "Existing daily summary identity is ambiguous.",
  "Dynamic rollup preparation writes are disabled.",
  "Location is not verified in this tenant for that date.",
  "A confirmed tower does not belong to the verified location."
]);
let token, code;
async function request(path, params = {}, post, auth = true) {
  const url = new URL(path, base);
  check(url.origin === new URL(base).origin && url.pathname.startsWith("/api/"), "Unexpected API URL");
  for (const [key, value] of Object.entries(params)) if (value != null) url.searchParams.set(key, String(value));
  const headers = { Accept: "application/json" };
  if (auth) { headers.Authorization = "Bearer " + token; headers["X-Client-Code"] = code; }
  if (post !== undefined) headers["Content-Type"] = "application/json";
  const start = Date.now();
  const res = await fetch(url, { method: post === undefined ? "GET" : "POST", headers,
    body: post === undefined ? undefined : JSON.stringify(post), redirect: "error", signal: AbortSignal.timeout(150000) });
  return { res, ms: Date.now() - start };
}
async function json(result, label) {
  const { res, ms } = result;
  if (!res.ok) {
    let reason = "";
    try { const obj = await res.json();
      if (safeMessages.has(obj.message)) reason = "; " + obj.message;
    } catch {}
    throw new Failure(label + " HTTP " + res.status + " after " + ms + " ms" + reason);
  }
  return res.json();
}
function countCsv(bytes) {
  const csv = bytes.toString("utf8").replace(/^\uFEFF/, "");
  let quoted = false, records = 0;
  for (let i = 0; i < csv.length; i++) {
    if (csv[i] === '"') {
      if (quoted && csv[i+1] === '"') i++;
      else quoted = !quoted;
    } else if (csv[i] === "\n" && !quoted) records++;
  }
  check(!quoted, "Unbalanced CSV quotes");
  return records + (csv.length && !csv.endsWith("\n") ? 1 : 0);
}
async function main() {
  check(env.CLAMOTAG_ISOLATED_DB === "YES" && env.CLAMOTAG_TENANT_USER && env.CLAMOTAG_TENANT_PASSWORD,
    "Local isolated DB and credentials required");
  code = (env.CLAMOTAG_TEST_CLIENT_CODE || "").trim();
  const date = env.CLAMOTAG_REPORT_DATE, location = env.CLAMOTAG_DIAGNOSTIC_LOCATION;
  const labels = (env.CLAMOTAG_CONFIRMED_TOWERS || "").split(",").map(s => s.trim()).filter(Boolean);
  const write = env.CLAMOTAG_DYNAMIC_PREPARE === "YES";
  check(code && location && /^\d{4}-\d{2}-\d{2}$/.test(date || "") && labels.length > 0 &&
    labels.length <= 100 && new Set(labels).size === labels.length, "Exact verified historical source, date and tower set required");
  stage = "Tenant Super Admin login";
  const login = (await json(await request("auth/login", {}, {
    username: env.CLAMOTAG_TENANT_USER, password: env.CLAMOTAG_TENANT_PASSWORD, clientCode: code
  }, false), "Login"))?.data;
  check(login?.userType === "SUPERADMIN" && login.clientCode === code && login.accessToken &&
    Number.isSafeInteger(Number(login.tenantId)) && Number(login.tenantId) > 0, "Unexpected login role or scope");
  token = login.accessToken;
  const tenantId = Number(login.tenantId);
  console.log("PASS Tenant Super Admin login");
  stage = "Dynamic schema and scoped options";
  const status = await json(await request("report-dynamic-rollup/status", { tenantId }), "Status");
  check(status.schemaReady && status.version === 1, "Dynamic schema not ready");
  check(!write || status.writesEnabled, "Preparation write switch disabled; no write attempted");
  console.log("PASS Dynamic schema, writes enabled =", status.writesEnabled);
  const filter = { tenantId, businessDate: date, activeOnly: false, page: 0, size: 100 };
  const locs = await json(await request("report-location-scope/locations", filter), "Scoped locations");
  const matches = locs.rows.filter(r => r.label === location);
  check(locs.total <= 100 && matches.length === 1, "Verified location not uniquely available");
  const locationId = matches[0].id;
  const towers = await json(await request("report-location-scope/locations/" + locationId + "/towers", filter), "Scoped towers");
  check(towers.total <= 100, "Tower choice cap exceeded");
  const confirmedTowerIds = labels.map(label => {
    const matching = towers.rows.filter(t => t.label === label);
    check(matching.length === 1, "A confirmed historical tower label did not match exactly");
    return matching[0].id;
  });
  const body = { locationId, date, confirmedTowerIds, confirmedHistory: true };
  stage = "Single completed day preview";
  const preview = await json(await request("report-dynamic-rollup/preview", { tenantId }, body), "Preview");
  check(preview.locationId === locationId && preview.date === date && preview.written === false &&
    preview.employees > 0 && preview.rawRows > 0 && preview.towers === labels.length, "Preview counts/identity invalid");
  console.log("PASS preview, employee rows", preview.employees, "raw punches", preview.rawRows, "towers", preview.towers);
  if (!write) { console.log("PASS read-only preview; no payload, report page or export verified."); return; }
  stage = "Explicit verified one-day preparation";
  const prepared = await json(await request("report-dynamic-rollup/prepare", { tenantId }, body), "Prepare");
  check(prepared.written && prepared.locationId === locationId && prepared.date === date &&
    prepared.employees === preview.employees && prepared.rawRows === preview.rawRows, "Preparation result changed; check raw/scheduler activity");
  console.log("PASS payload prepared, employees", prepared.employees);
  stage = "Dynamic summary DB page";
  const params = { tenantId, locationId, fromDate: date, toDate: date, size: 25, page: 0 };
  const first = await request("report-dynamic-summary", params);
  const page = await json(first, "Dynamic summary");
  check(page.ready && page.total === prepared.employees && page.rows.length === Math.min(25, page.total)
    && page.coverage.plannedLocationDays === 1 && page.coverage.preparedLocationDays === 1, "Coverage or page total mismatch");
  function verifyRows(rows) {
    for (const r of rows) {
      check(r.locationId === locationId && r.employeeDays === 1 && r.towers.length === labels.length &&
        r.towers.every(t => confirmedTowerIds.includes(t.towerId) && Number.isInteger(t.count) && t.count >= 0 && t.coveredDays === 1) &&
        r.towers.reduce((sum, t) => sum+t.count, 0) === r.total && r.missing === Math.max(r.expected-r.total, 0),
        "Dynamic row identity, tower count or arithmetic mismatch");
    }
  }
  verifyRows(page.rows);
  console.log("PASS data-bearing summary HTTP 200", first.ms, "ms, page", page.rows.length, "total", page.total);
  if (page.total > 25) {
    stage = "Second DB page";
    const next = await json(await request("report-dynamic-summary", {...params, page: 1}), "Second page");
    check(next.total === page.total && next.rows.length === Math.min(25, page.total-25) &&
      !next.rows.some(r => page.rows.some(x => x.locationId === r.locationId && x.employeeId === r.employeeId)), "Page overlap or count mismatch");
    verifyRows(next.rows);
    console.log("PASS second DB page");
  }
  stage = "Exact employee search and selected tower";
  const employee = page.rows[0].employeeId;
  const found = await json(await request("report-dynamic-summary", {...params, employeeId: employee}), "Exact employee search");
  check(found.ready && found.total === 1 && found.rows[0].employeeId === employee, "Exact employee search mismatch");
  const towerId = confirmedTowerIds[0];
  const single = await json(await request("report-dynamic-summary", {...params, towerId, employeeId: employee}), "Selected tower");
  check(single.ready && single.total === 1 && single.rows[0].towers.length === 1 &&
    single.rows[0].total === found.rows[0].towers.find(t => t.towerId === towerId).count, "Selected tower mismatch");
  console.log("PASS exact employee and tower filtering");
  stage = "Tenant mismatch denial";
  const denied = await request("report-dynamic-summary", {...params, tenantId: tenantId + 1});
  check([403, 404].includes(denied.res.status), "Mismatched tenant not denied");
  console.log("PASS mismatched tenant denial", denied.res.status);
  if (page.total <= 5000) for (const format of ["pdf","xlsx","csv"]) {
    stage = "Dynamic export " + format;
    const {res} = await request("report-dynamic-summary/export", {...params, format});
    check(res.ok, "Export HTTP " + res.status);
    const bytes = Buffer.from(await res.arrayBuffer());
    check(bytes.length > 0, "Empty export");
    if (format === "pdf") check(bytes.subarray(0,4).toString() === "%PDF", "PDF signature");
    if (format === "xlsx") check(bytes.subarray(0,2).toString() === "PK", "XLSX signature");
    if (format === "csv") check(countCsv(bytes) === page.total + 1, "CSV record count mismatch");
    console.log("PASS",format,"export",format === "csv" ? "record count" : "signature");
  } else console.log("SKIP export above cap");
  console.log("PASS focused dynamic runtime; no legacy report or mapping tests repeated. Master/restricted roles, scheduler freshness and detailed export value parity remain pending.");
}
main().catch(err => {
  console.error("FAIL at stage:", stage);
  console.error(err instanceof Failure ? err.message : "Unexpected local API/network failure; inspect backend logs without sharing secrets or private rows.");
  process.exitCode = 1;
}).finally(() => { token = undefined; });
