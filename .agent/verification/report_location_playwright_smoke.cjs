/**
 * Local isolated development DB only. No credentials, identities, row values,
 * screenshots, storage-state or exported contents are logged or saved to git.
 * Optional write: map an EXISTING UNMAPPED source only with operator-confirmed
 * exact location, company, branch, date and explicit confirmation. No raw rows,
 * Assessment, email, new source/tower creation or ownership reassignment.
 */
"use strict";
const { chromium } = require("playwright");
const env = process.env;
const base = new URL(env.CLAMOTAG_TEST_URL || "http://localhost:5173");
const clientCode = (env.CLAMOTAG_TEST_CLIENT_CODE || "").trim();
const timeout = 60000;
let stage = "preflight";
let browser;
class SmokeFailure extends Error {}
function ensure(condition, message) { if (!condition) throw new SmokeFailure(message); }
function isLocal(u) { return ["localhost", "127.0.0.1", "[::1]"].includes(u.hostname) && ["http:", "https:"].includes(u.protocol); }
function url(path) { return new URL(path, base).href; }
function waitApi(page, path, method = "GET", matches = () => true, wait = timeout) {
  return page.waitForResponse(r => {
    const u = new URL(r.url());
    return isLocal(u) && u.pathname.endsWith("/" + path) && r.request().method() === method && matches(u);
  }, { timeout: wait });
}
async function body(response, label) {
  ensure(response.ok(), label + " HTTP " + response.status());
  return response.json();
}
async function login(page, master) {
  await page.goto(url("/login"));
  await page.getByRole("tab", { name: master ? "Master Admin" : "Tenant Login", exact: true }).click();
  await page.locator("#login-email").fill(master ? env.CLAMOTAG_MASTER_USER : env.CLAMOTAG_TENANT_USER);
  await page.locator("#login-password").fill(master ? env.CLAMOTAG_MASTER_PASSWORD : env.CLAMOTAG_TENANT_PASSWORD);
  if (!master) await page.locator("#client-code").fill(clientCode);
  const [response] = await Promise.all([
    waitApi(page, "auth/login", "POST"),
    page.getByRole("button", { name: "Sign In", exact: true }).click(),
  ]);
  const data = (await body(response, "Login"))?.data;
  ensure(data?.userType === (master ? "MASTERADMIN" : "SUPERADMIN") && data?.accessToken, "Unexpected role or session missing");
  await page.waitForURL(u => u.pathname === "/index", { timeout });
  await page.getByText(/^Welcome,/).first().waitFor({ state: "visible", timeout });
  const selector = page.getByRole("combobox", { name: "Select tenant scope" });
  if (master) {
    await selector.waitFor({ state: "visible", timeout });
    ensure(await selector.inputValue() === "", "Master dashboard did not default to All Tenants");
  } else {
    ensure(await selector.count() === 0, "Tenant selector leaked into tenant dashboard");
  }
  console.log("PASS", master ? "Master" : "Tenant", "default dashboard and tenant-selector visibility");
  return data;
}
async function openConfig(page, tenantId, master) {
  const statusWait = waitApi(page, "report-location-config/status", "GET", u => u.searchParams.get("tenantId") === String(tenantId));
  const locationsWait = waitApi(page, "report-location-config/locations", "GET", u => u.searchParams.get("tenantId") === String(tenantId));
  const [statusResponse, listResponse] = await Promise.all([statusWait, locationsWait, page.goto(url("/rfid-report/location-config"))]);
  const status = await body(statusResponse, "Configuration status");
  const list = await body(listResponse, "Location list");
  ensure(Number(status.tenantId) === Number(tenantId) && status.clientCode === clientCode, "Configuration scope mismatch");
  ensure(status.schemaReady === true, "Ownership schema not ready");
  ensure(Array.isArray(list.rows) && Number.isFinite(list.total) && list.rows.length <= 25 && list.total >= list.rows.length,
    "Location list page invalid");
  await page.getByRole("heading", { name: "RFID Location Configuration", exact: true }).waitFor({ state: "visible", timeout });
  await page.getByRole("heading", { name: "Location ownership", exact: true }).waitFor({ state: "visible", timeout });
  const selector = page.getByRole("combobox", { name: "Select tenant scope" });
  ensure(await selector.count() === 0, "Configuration must reuse dashboard scope without a tenant selector");
  console.log("PASS", master ? "Master" : "Tenant", "configuration schema, scope and DB pagination; writes enabled =", status.writesEnabled);
  return { status, list, statusResponse };
}
async function searchLocation(page, tenantId, wanted) {
  const search = page.getByRole("textbox", { name: "Search locations", exact: true });
  // Debounced search; wait for the exact request and the rendered row.
  const current = await search.inputValue();
  let result;
  if (current === wanted) {
    const cleared = waitApi(page, "report-location-config/locations", "GET", u =>
      u.searchParams.get("tenantId") === String(tenantId) && !u.searchParams.get("q"));
    await Promise.all([cleared, search.fill("")]);
  }
  const [response] = await Promise.all([
    waitApi(page, "report-location-config/locations", "GET", u =>
      u.searchParams.get("tenantId") === String(tenantId) && u.searchParams.get("q") === wanted),
    search.fill(wanted),
  ]);
  result = await body(response, "Source location search");
  const matching = result.rows.filter(r => r.location === wanted);
  ensure(matching.length === 1, "Confirmed existing exact source not found uniquely. No write attempted.");
  const row = page.getByRole("row").filter({ has: page.getByRole("cell", { name: wanted, exact: true }) });
  await row.waitFor({ state: "visible", timeout });
  return { data: matching[0], row };
}
async function chooseExact(page, dialog, tenantId, kind, value) {
  const plural = kind === "company" ? "companies" : "branches";
  const [response] = await Promise.all([
    waitApi(page, "report-location-config/" + plural, "GET", u =>
      u.searchParams.get("tenantId") === String(tenantId) && u.searchParams.get("q") === value),
    dialog.getByRole("textbox", { name: "Search " + kind, exact: true }).fill(value),
  ]);
  const data = await body(response, "Confirmed " + kind + " lookup");
  const exact = data.rows.filter(item => item.label === value);
  ensure(exact.length === 1 && data.total <= 100, "Confirmed " + kind + " not uniquely matched; no write attempted");
  await dialog.locator("#" + plural + "-select").selectOption(String(exact[0].id), { timeout });
}
async function mapping(page, tenantId, status) {
  if (env.CLAMOTAG_MAPPING_CONFIRMED !== "YES") return null;
  const { CLAMOTAG_MAPPING_LOCATION: location, CLAMOTAG_MAPPING_COMPANY: company,
    CLAMOTAG_MAPPING_BRANCH: branch, CLAMOTAG_MAPPING_VERIFIED_FROM: verifiedFrom } = env;
  ensure(location && company && branch && /^\d{4}-\d{2}-\d{2}$/.test(verifiedFrom || ""), "Confirmed mapping inputs missing");
  ensure(status.writesEnabled, "Local configuration write switch is disabled");
  const entry = await searchLocation(page, tenantId, location);
  if (entry.data.status === "ACTIVE") {
    ensure(entry.data.companyName === company && entry.data.branchName === branch && entry.data.verifiedFrom === verifiedFrom,
      "Existing ownership differs; no reassignment attempted");
    console.log("PASS existing confirmed mapping; no duplicate written");
    return entry.data;
  }
  ensure(entry.data.masterActive && entry.data.status === "UNMAPPED", "Location not an active unmapped source; no write attempted");
  await entry.row.getByRole("button", { name: "Configure", exact: true }).click();
  const dialog = page.getByRole("dialog");
  await dialog.waitFor({ state: "visible", timeout });
  ensure(await dialog.locator("#mapping-location").inputValue() === location, "Source identity mismatch");
  await chooseExact(page, dialog, tenantId, "company", company);
  await chooseExact(page, dialog, tenantId, "branch", branch);
  await dialog.locator("#mapping-verified-date").fill(verifiedFrom);
  ensure(await dialog.locator("#mapping-towers").inputValue() === "", "New tower list unexpectedly nonempty");
  await dialog.locator("#mapping-confirm").check();
  const [response] = await Promise.all([
    waitApi(page, "report-location-config/locations", "POST", u => u.searchParams.get("tenantId") === String(tenantId)),
    dialog.getByRole("button", { name: "Save configuration", exact: true }).click(),
  ]);
  const created = await body(response, "Create verified ownership");
  ensure(Number(created.id) === Number(entry.data.id), "Existing location master ID not reused");
  await page.getByText("Location ownership saved.", { exact: true }).waitFor({ state: "visible", timeout });
  const saved = await searchLocation(page, tenantId, location);
  ensure(saved.data.status === "ACTIVE" && saved.data.companyName === company
    && saved.data.branchName === branch && saved.data.verifiedFrom === verifiedFrom, "Saved ownership verification failed");
  console.log("PASS confirmed existing location ownership created; existing master and towers reused");
  return saved.data;
}
function yesterdayIST() {
  const s = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Kolkata", year:"numeric", month:"2-digit", day:"2-digit" }).formatToParts(new Date());
  const value = ["year","month","day"].map(k => s.find(p => p.type === k).value).join("-");
  const d = new Date(value + "T00:00:00Z");
  d.setUTCDate(d.getUTCDate() - 1);
  return d.toISOString().slice(0,10);
}
function csvRecordCount(buffer) {
  const csv = buffer.toString("utf8").replace(/^\uFEFF/, "");
  let quoted = false, records = 0;
  for (let i = 0; i < csv.length; i++) {
    if (csv[i] === '"') {
      if (quoted && csv[i+1] === '"') i++;
      else quoted = !quoted;
    } else if (csv[i] === "\n" && !quoted) records++;
  }
  ensure(!quoted, "CSV contains unbalanced quotes");
  if (csv.length && !csv.endsWith("\n")) records++;
  return records;
}
async function verifyExports(page, spec, expectedTotal) {
  for (const format of ["pdf", "xlsx", "csv"]) {
    stage = spec.name + " " + format + " export";
    await page.locator("#" + spec.prefix + "-format").selectOption(format);
    const [response, download] = await Promise.all([
      waitApi(page, spec.api + "/export", "GET", u => u.searchParams.get("format") === format, 150000),
      page.waitForEvent("download", { timeout: 150000 }),
      page.locator("button").filter({ hasText: /^\s*Export all\s*$/ }).click(),
    ]);
    ensure(response.ok(), "Export HTTP " + response.status());
    const bytes = await response.body();
    ensure(bytes.length > 0 && download.suggestedFilename().endsWith("." + format), "Empty or wrong-format download");
    if (format === "pdf") ensure(bytes.subarray(0,4).toString() === "%PDF", "PDF signature mismatch");
    if (format === "xlsx") ensure(bytes.subarray(0,2).toString() === "PK", "Excel signature mismatch");
    if (format === "csv") ensure(csvRecordCount(bytes) === expectedTotal + 1, "CSV count differs from report count; check unchanged data");
    // Playwright's temporary download contains private rows; delete after signature/count verification.
    await download.delete();
    console.log("PASS", spec.name, format, "download" + (format === "csv" ? " and exact record count" : " signature"));
  }
}
function selectDiagnosticLocation(rows) {
  const wanted = (env.CLAMOTAG_OFFLINE_ONLY === "YES" || env.CLAMOTAG_NIGHT_ONLY === "YES") ? env.CLAMOTAG_DIAGNOSTIC_LOCATION : "";
  if (wanted) {
    const matches = rows.filter(r => r.label === wanted);
    ensure(matches.length === 1, "Verified location not uniquely offered on the first date-scoped choices page; no report query sent");
    return { id: matches[0].id, location: matches[0].label };
  }
  return rows.length ? { id: rows[0].id, location: rows[0].label } : null;
}
async function testReport(page, tenantId, master, spec, selected) {
  const optionsWait = waitApi(page, "report-location-scope/locations", "GET", u => u.searchParams.get("tenantId") === String(tenantId));
  const [firstOptions] = await Promise.all([optionsWait, page.goto(url(spec.route))]);
  const options = await body(firstOptions, spec.name + " location options");
  ensure(Array.isArray(options.rows) && options.rows.length <= 100, "Unbounded location choices");
  await page.getByRole("heading", { name: spec.name, exact: true }).waitFor({ state: "visible", timeout });
  const selector = page.getByRole("combobox", { name: "Select tenant scope" });
  ensure(await selector.count() === 0, "Report must reuse dashboard/session scope without a tenant selector");
  ensure(await page.locator("#" + spec.prefix + "-company, #" + spec.prefix + "-branch").count() === 0, "Unexpected report hierarchy filters");
  const from = page.locator("#" + spec.prefix + "-from");
  const isNight = spec.prefix === "night";
  const to = isNight ? from : page.locator("#" + spec.prefix + "-to");
  const date = env.CLAMOTAG_REPORT_DATE || (selected?.verifiedFrom > yesterdayIST() ? selected.verifiedFrom : yesterdayIST());
  // A partial-history date cannot be tested as authorized. Choose a verified date.
  if (selected) ensure(date >= selected.verifiedFrom, "Report date is before verified history; choose an authorized date");
  const datesChanged = await from.inputValue() !== date || await to.inputValue() !== date;
  let selectedFilter = selected;
  if (datesChanged) {
    const [dateResponse] = await Promise.all([
      waitApi(page, "report-location-scope/locations", "GET", u => u.searchParams.get("businessDate") === date),
      (async () => { await from.fill(date); if (!isNight) await to.fill(date); })(),
    ]);
    const choices = await body(dateResponse, "Date-scoped location choices");
    if (!selectedFilter) selectedFilter = selectDiagnosticLocation(choices.rows);
  } else if (!selectedFilter) {
    selectedFilter = selectDiagnosticLocation(options.rows);
  }
  const loc = page.locator("#" + spec.prefix + "-location");
  if (selectedFilter && isNight) {
    await loc.selectOption(String(selectedFilter.id), { timeout });
    console.log("PASS Night verified location selection");
  } else if (selectedFilter) {
    // Selecting the exact location verifies it is offered by the real scoped API.
    const [towerResponse] = await Promise.all([
      waitApi(page, "report-location-scope/locations/" + selectedFilter.id + "/towers"),
      loc.selectOption(String(selectedFilter.id), { timeout }),
    ]);
    const towers = await body(towerResponse, spec.name + " dynamic tower options");
    ensure(Array.isArray(towers.rows) && towers.rows.length <= 100, "Tower options invalid");
    console.log("PASS dynamic location/tower choices; returned tower page size", towers.rows.length);
  }
  stage = spec.name + " apply filters / report API";
  // Target the submit control in the actual report form, not a global
  // accessible-name match (icon fonts/other forms can alter that match).
  const form = from.locator("xpath=ancestor::form[1]");
  const button = form.locator('button[type="submit"]');
  ensure(await form.count() === 1, "Report date input has no unique enclosing filter form");
  const submitCount = await button.count();
  ensure(submitCount === 1, "Expected one submit button in report filter form; found " + submitCount);
  console.log("PASS report form submit control located");
  const formState = async () => {
    try {
      return await from.evaluate(el => {
        const form = el.form;
        return { formPresent: !!form, invalidControls: form ? Array.from(form.querySelectorAll(":invalid"), x => x.id || x.tagName) : [],
          applyDisabled: form ? !!form.querySelector('button[type="submit"]')?.disabled : null };
      });
    } catch { return { formPresent: false, invalidControls: [], applyDisabled: null }; }
  };
  const initial = await formState();
  console.log("Apply form state:", JSON.stringify(initial));
  ensure(initial.formPresent && !initial.invalidControls.length && !initial.applyDisabled, "Apply form is invalid or disabled; check date fields");
  const start = Date.now();
  // Observe the endpoint before imposing the tenant assertion: a wrong or
  // missing parameter must fail explicitly, not look like a server timeout.
  const matches = r => {
    const u = new URL(r.url());
    return isLocal(u) && u.pathname.endsWith("/" + spec.api) && r.method() === "GET";
  };
  let pageErrors = 0;
  const onError = () => { pageErrors++; };
  page.on("pageerror", onError);
  let request;
  try {
    const issued = page.waitForRequest(matches, { timeout: 25000 }).catch(() => null);
    try { await button.click({ timeout: 10000 }); }
    catch { throw new SmokeFailure("Apply filters click failed; button blocked or detached. Form state: " + JSON.stringify(await formState())); }
    request = await issued;
    if (!request) {
      console.log("Post-click form state:", JSON.stringify(await formState()), "browser errors:", pageErrors);
      console.log("Report prompt still visible:", await page.getByText("Choose filters and apply them to load the report.", { exact: true }).isVisible());
      throw new SmokeFailure("No report GET dispatched within 25 seconds after Apply. Inspect frontend submit/query state, not database performance yet.");
    }
    const actual = new URL(request.url());
    const tenantMatches = actual.searchParams.get("tenantId") === String(tenantId);
    const dateMatches = isNight ? actual.searchParams.get("nightDate") === date : actual.searchParams.get("fromDate") === date && actual.searchParams.get("toDate") === date;
    const locationMatches = !selectedFilter || actual.searchParams.get("locationId") === String(selectedFilter.id);
    console.log("Report GET dispatched after", Date.now() - start, "ms; tenant/date/location match:", tenantMatches, dateMatches, locationMatches);
    ensure(tenantMatches && dateMatches && locationMatches, "Report request scope/filter parameters do not match the selected values");
  } finally { page.off("pageerror", onError); }
  let timer;
  let response;
  try {
    response = await Promise.race([
      request.response(),
      new Promise((_, reject) => { timer = setTimeout(() => reject(new SmokeFailure("Report GET dispatched, but no HTTP response within 115 seconds; inspect backend SQL/pool logs.")), 115000); }),
    ]);
  } finally { clearTimeout(timer); }
  ensure(response, "Report GET dispatched but failed without HTTP response after " + (Date.now() - start) + " ms; inspect backend and browser network.");
  console.log("Report API HTTP", response.status(), "elapsed ms", Date.now() - start);
  const result = await body(response, spec.name);
  ensure(Array.isArray(result.rows) && Number.isFinite(result.total) && result.rows.length <= 25
    && result.total >= result.rows.length && Number(result.page) === 0, "Invalid report page/count");
  if (selectedFilter) ensure(result.rows.every(r => r.location === selectedFilter.location), "Report leaked location outside selection");
  if (isNight) {
    ensure(result.nightDate === date && typeof result.windowStart === "string" && typeof result.windowEnd === "string"
      && result.windowStart.startsWith(date) && result.windowEnd > result.windowStart && ["ACTUAL", "ALL"].includes(result.punchBasis), "Night window metadata invalid");
    ensure(result.rows.every(r => Number.isFinite(r.expectedPunch) && Number.isFinite(r.totalPunch)), "Night punch counts missing");
    console.log("PASS Night configured window and punch basis", result.punchBasis);
    if (spec.verifyScope) await spec.verifyScope(response);
  }
  console.log("PASS", master ? "Master" : "Tenant", spec.name, "DB page", result.rows.length, "total", result.total);
  if (!master && result.total > 25) {
    stage = spec.name + " second DB page";
    const tableCard = page.locator(".card").filter({ has: page.getByRole("heading", { name: spec.prefix === "offline" ? "Offline rooms" : isNight ? "Night staff visits" : "Designation room visits", exact: true }) }).last();
    const [nextResponse] = await Promise.all([
      waitApi(page, spec.api, "GET", u => u.searchParams.get("page") === "1", 120000),
      tableCard.locator("button").filter({ hasText: /^\s*Next\s*$/ }).click(),
    ]);
    const next = await body(nextResponse, "Report second page");
    ensure(next.page === 1 && next.total === result.total && next.rows.length === Math.min(25, result.total - 25),
      "Second page/count mismatch; verify stable data");
    if (selectedFilter) ensure(next.rows.every(r => r.location === selectedFilter.location), "Second page leaked location");
    console.log("PASS", spec.name, "second database page");
  }
  if (!master && result.total > 0 && result.total <= 5000) await verifyExports(page, spec, result.total);
  else if (!master) console.log("SKIP data-bearing export checks: no rows or exceeds bounded export limit");
  return result.total;
}
async function main() {
  ensure(env.CLAMOTAG_ISOLATED_DB === "YES" && isLocal(base) && clientCode && env.CLAMOTAG_MASTER_USER
    && env.CLAMOTAG_MASTER_PASSWORD && (env.CLAMOTAG_OFFLINE_ONLY === "YES" ? env.CLAMOTAG_DIAGNOSTIC_LOCATION : (env.CLAMOTAG_TENANT_USER && env.CLAMOTAG_TENANT_PASSWORD)), "Local test precondition or credentials missing");
  browser = await chromium.launch({ headless: env.CLAMOTAG_HEADED !== "1" });
  const mc = await browser.newContext();
  const master = await mc.newPage();
  stage = "Master Admin login/default dashboard";
  const tenants = new Map();
  master.on("response", async r => {
    try {
      if (isLocal(new URL(r.url())) && new URL(r.url()).pathname.endsWith("/tenants") && r.ok()) {
        const items = (await r.json())?.data;
        if (Array.isArray(items)) for (const t of items)
          if (t?.clientCode && (t.tenantId ?? t.id) != null) tenants.set(String(t.clientCode), String(t.tenantId ?? t.id));
      }
    } catch { /* never log response contents */ }
  });
  await login(master, true);
  await master.waitForFunction(() => {
    const s = document.querySelector('select[aria-label="Select tenant scope"]');
    return s && !s.disabled && s.options.length > 1;
  }, undefined, { timeout });
  stage = "Master tenant selection";
  let tenantId = tenants.get(clientCode);
  const selector = master.getByRole("combobox", { name: "Select tenant scope" });
  if (!tenantId) tenantId = await selector.locator("option").evaluateAll((options, code) => {
    const matches = options.filter(o => o.value && o.textContent.trim().endsWith("(" + code + ")"));
    return matches.length === 1 ? matches[0].value : null;
  }, clientCode);
  ensure(tenantId, "Requested test tenant unavailable");
  await selector.selectOption(tenantId);
  if (env.CLAMOTAG_OFFLINE_ONLY === "YES") {
    stage = "Master Offline Room Report (read-only diagnostic)";
    await testReport(master, tenantId, true,
      { name: "Offline Room Report", route: "/rfid-report/offline-devices", api: "report-offline-rooms", prefix: "offline" }, null);
    await mc.close();
    console.log("PASS: focused Master offline report read; no mapping, tenant login or export checks performed.");
    return;
  }
  if (env.CLAMOTAG_NIGHT_ONLY === "YES") {
    ensure(env.CLAMOTAG_DIAGNOSTIC_LOCATION, "Night test requires an existing verified source location");
    const spec = { name: "Night Report", route: "/rfid-report/night", api: "report-night", prefix: "night" };
    stage = "Master Night Report";
    const masterTotal = await testReport(master, tenantId, true, spec, null);
    await mc.close();
    const tc = await browser.newContext();
    const tenant = await tc.newPage();
    stage = "Tenant login/default dashboard";
    await login(tenant, false);
    const anotherId = [...tenants.values()].find(id => id !== tenantId);
    stage = "Tenant Night Report";
    const tenantTotal = await testReport(tenant, tenantId, false, { ...spec, verifyScope: async response => {
      if (!anotherId) { console.log("SKIP cross-tenant Night denial: no alternate tenant"); return; }
      stage = "Night cross-tenant denial";
      const source = new URL(response.url());
      ensure(isLocal(source), "Unexpected API origin");
      source.searchParams.set("tenantId", anotherId);
      const headers = {};
      for (const key of ["authorization", "x-client-code", "accept"]) {
        const value = await response.request().headerValue(key);
        if (value) headers[key] = value;
      }
      const forbidden = await tc.request.get(source.href, { headers, maxRedirects: 0, timeout });
      ensure([400,403,404].includes(forbidden.status()), "Cross-tenant Night request was not denied");
      console.log("PASS Night tenant cross-tenant denial", forbidden.status());
    } }, null);
    ensure(masterTotal === tenantTotal, "Master and Tenant Night count mismatch; check data freshness and scope");
    await tc.close();
    console.log("PASS Master/Tenant Night counts match; other report/config tests skipped");
    if (tenantTotal === 0) console.log("NOTICE empty night; nonempty calculated rows and export parity not verified.");
    return;
  }
  stage = "Master configuration";
  const masterConfig = await openConfig(master, tenantId, true);
  stage = "Optional verified existing source mapping";
  const selected = await mapping(master, tenantId, masterConfig.status);
  // Verify master report navigation retains the already chosen tenant without
  // a new login or separate tenant selection.
  stage = "Master Offline Room Report";
  await testReport(master, tenantId, true,
    { name: "Offline Room Report", route: "/rfid-report/offline-devices", api: "report-offline-rooms", prefix: "offline" }, selected);
  await mc.close();
  stage = "Tenant login/default dashboard";
  const tc = await browser.newContext();
  const tenant = await tc.newPage();
  await login(tenant, false);
  stage = "Tenant configuration (automatic scope)";
  const own = await openConfig(tenant, tenantId, false);
  // Test server denial of another tenant ID using only legitimate authenticated
  // request headers observed from the current local session. Never log values.
  const anotherId = [...tenants.values()].find(id => id !== tenantId);
  if (anotherId) {
    stage = "Tenant cross-tenant denial";
    const source = new URL(own.statusResponse.url());
    ensure(isLocal(source), "Unexpected API origin");
    source.searchParams.set("tenantId", anotherId);
    const headers = {};
    for (const key of ["authorization", "x-client-code", "accept"]) {
      const value = await own.statusResponse.request().headerValue(key);
      if (value) headers[key] = value;
    }
    const forbidden = await tc.request.get(source.href, { headers, maxRedirects: 0, timeout });
    ensure([400,403,404].includes(forbidden.status()), "Cross-tenant config request was not denied");
    console.log("PASS tenant cross-tenant configuration denial", forbidden.status());
  } else console.log("SKIP cross-tenant denial: no alternate tenant in isolated fixture");
  const reports = [
    { name: "Offline Room Report", route: "/rfid-report/offline-devices", api: "report-offline-rooms", prefix: "offline" },
    { name: "Designation Room Report", route: "/rfid-report/designation-room", api: "report-designation-rooms", prefix: "designation" },
  ];
  let dataVerified = false;
  for (const spec of reports) {
    stage = spec.name;
    const total = await testReport(tenant, tenantId, false, spec, selected);
    dataVerified ||= total > 0;
  }
  await tc.close();
  if (!selected) console.log("NOTICE no new mapping was requested; existing verified history only. Mapping write not tested.");
  console.log("NOTICE PDF/Excel signatures and CSV count are checked only for nonempty bounded reports; detailed PDF/Excel row parity and company/branch-restricted login require separate focused verification.");
  if (!dataVerified) console.log("NOTICE no rows in selected test period; data-bearing report/export parity is not verified.");
  console.log("PASS: login landing, master-only tenant selector, configuration and report read smoke checks.");
}
main().catch(err => {
  console.error("FAIL at stage:", stage);
  if (err instanceof SmokeFailure) console.error(err.message);
  else if (err?.name === "TimeoutError") console.error("Timed out waiting for local UI/API. Inspect local backend logs.");
  else console.error("Unexpected local smoke failure. Inspect browser/backend without sharing credentials or private rows.");
  process.exitCode = 1;
}).finally(async () => { if (browser) await browser.close(); });
