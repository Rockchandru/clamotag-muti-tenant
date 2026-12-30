/**
 * Local Playwright smoke test for Report V2 Batch 01.
 * Run only with a dedicated local TEST database (dashboard GETs may refresh rollups).
 * No screenshots, trace, storage-state export, credentials, personal rows or tokens are logged.
 * Install Playwright in a temporary folder, and make it resolvable through NODE_PATH.
 */
"use strict";
const assert = require("node:assert/strict");
const { chromium } = require("playwright");

const env = process.env;
const base = new URL(env.CLAMOTAG_TEST_URL || "http://localhost:5173");
const code = (env.CLAMOTAG_TEST_CLIENT_CODE || "").trim();
const endpoints = ["top", "low", "compliance"];
const timeout = 60000;
let stage = "preflight";
let browser;

class SmokeFailure extends Error {}
function ensure(condition, message) {
  if (!condition) throw new SmokeFailure(message);
}
function endpointOf(response, name) {
  const url = new URL(response.url());
  return url.pathname.endsWith("/performance/" + name)
    && response.request().method() === "GET";
}
async function scopeMatches(response, expected) {
  const header = (await response.request().headerValue("x-client-code")) || "";
  return expected ? header.trim().toLowerCase() === expected.toLowerCase()
    : header.trim() === "" || header.trim().toUpperCase() === "MASTER";
}

function watchPerformance(page, expectedClient) {
  return Promise.all(endpoints.map(name => page.waitForResponse(async response =>
    endpointOf(response, name) && await scopeMatches(response, expectedClient),
  { timeout })));
}

async function login(page, type) {
  const master = type === "MASTERADMIN";
  await page.goto(new URL("/login", base).href);
  await page.getByRole("tab", { name: master ? "Master Admin" : "Tenant Login", exact: true }).click();
  await page.locator("#login-email").fill(master ? env.CLAMOTAG_MASTER_USER : env.CLAMOTAG_TENANT_USER);
  await page.locator("#login-password").fill(master ? env.CLAMOTAG_MASTER_PASSWORD : env.CLAMOTAG_TENANT_PASSWORD);
  if (!master) await page.locator("#client-code").fill(code);
  const [response] = await Promise.all([
    page.waitForResponse(r => new URL(r.url()).pathname.endsWith("/auth/login")
      && r.request().method() === "POST", { timeout }),
    page.getByRole("button", { name: "Sign In", exact: true }).click(),
  ]);
  ensure(response.ok(), "Login HTTP status " + response.status());
  const result = await response.json();
  ensure(result?.data?.userType === type, "Unexpected account role");
  ensure(Boolean(result?.data?.accessToken), "Login did not return a session");
  await page.waitForURL(u => u.pathname === (master ? "/administration/hierarchy-overview" : "/index"), { timeout });
}

const cards = {
  top: { heading: "Top Performing Staff", empty: "No Top Performing Staff Found", error: "Unable to load performance" },
  low: { heading: "Low Performing Staff", empty: "No Low Performing Staff Found", error: "Unable to load performance" },
  compliance: { heading: "Staff by Role Compliance", empty: "No compliance data for this period", error: "Unable to load compliance" },
};

async function verifyPerformance(page, responses, label, global) {
  const result = {};
  let window;
  for (let i = 0; i < endpoints.length; i++) {
    const name = endpoints[i];
    const response = responses[i];
    ensure(response.ok(), label + " " + name + " HTTP " + response.status());
    const body = await response.json();
    ensure(Array.isArray(body?.data), name + " response has no data array");
    ensure(Number.isFinite(body.totalRecords) && body.totalRecords >= 0, name + " invalid totalRecords");
    ensure(body.data.length <= 10, name + " page-size limit exceeded");
    ensure(body.data.length <= body.totalRecords, name + " page exceeds count");
    const currentWindow = [body.from, body.to];
    ensure(currentWindow.every(x => typeof x === "string" && /^\d{4}-\d{2}-\d{2}$/.test(x)), name + " response date window missing");
    if (window) assert.deepEqual(window, currentWindow, "Performance cards have inconsistent date windows");
    else window = currentWindow;
    for (const row of body.data) {
      if (name !== "compliance") {
        ensure(typeof row.performanceScore === "number" && row.performanceScore >= 0 && row.performanceScore <= 100, name + " invalid score");
        ensure(name === "top" ? row.performanceScore >= 40 : row.performanceScore < 40, name + " score threshold mismatch");
        if (global) ensure(typeof row.clientCode === "string" && row.clientCode.trim().length > 0 && row.clientCode !== "MASTER", "Global row missing tenant identity");
      } else {
        ensure(Number.isFinite(row.compliancePercent) && row.compliancePercent >= 0 && row.compliancePercent <= 100, "Invalid compliance percentage");
        ensure(Number.isFinite(row.totalEmployees) && row.totalEmployees >= 0, "Invalid role employee count");
        ensure(row.compliantEmployees + row.nonCompliantEmployees === row.totalEmployees, "Role employee totals are inconsistent");
      }
    }
    const spec = cards[name];
    const card = page.locator(".card").filter({ has: page.getByRole("heading", { name: spec.heading, exact: true }) }).first();
    await card.waitFor({ state: "visible", timeout });
    if (body.data.length === 0) {
      await card.getByText(spec.empty, { exact: false }).first().waitFor({ state: "visible", timeout });
    } else {
      // Verify the returned first row renders; never print its private fields.
      const first = name === "compliance" ? body.data[0]?.designation : body.data[0]?.name;
      if (typeof first === "string" && first.trim()) {
        await card.getByText(first, { exact: true }).first().waitFor({ state: "visible", timeout });
      }
    }
    ensure(!(await card.getByText(spec.error, { exact: false }).first().isVisible()), label + " " + name + " UI error");
    result[name] = { total: body.totalRecords, employees: body.summary?.totalEmployees ?? null, pageRows: body.data.length };
    // Aggregate counts only; no names, tokens, client identifiers, or screenshots.
    console.log(label, name, "HTTP", response.status(), "total", body.totalRecords, "page", body.data.length);
  }
  return { window, ...result };
}

async function main() {
  ensure(env.CLAMOTAG_ISOLATED_DB === "YES", "Confirm the backend uses a dedicated isolated test DB before running.");
  ensure(["localhost", "127.0.0.1", "[::1]"].includes(base.hostname) && ["http:", "https:"].includes(base.protocol), "Only localhost is allowed.");
  ensure(code && env.CLAMOTAG_MASTER_USER && env.CLAMOTAG_MASTER_PASSWORD
    && env.CLAMOTAG_TENANT_USER && env.CLAMOTAG_TENANT_PASSWORD, "Missing test account environment variables.");
  browser = await chromium.launch({ headless: env.CLAMOTAG_HEADED !== "1" });

  // Separate browser contexts prevent Master Admin cookies/localStorage from leaking into tenant verification.
  const masterContext = await browser.newContext();
  const master = await masterContext.newPage();
  const seenTenants = new Map();
  master.on("response", async response => {
    try {
      if (new URL(response.url()).pathname.endsWith("/tenants") && response.ok()) {
        const data = (await response.json())?.data;
        if (Array.isArray(data)) for (const t of data) {
          if (t?.clientCode && (t.tenantId ?? t.id) != null)
            seenTenants.set(String(t.clientCode), String(t.tenantId ?? t.id));
        }
      }
    } catch { /* no logging of response content */ }
  });
  stage = "Master Admin login";
  await login(master, "MASTERADMIN");
  console.log("PASS Master Admin login");

  stage = "Master Admin All Tenants dashboard";
  const [globalResponses] = await Promise.all([
    watchPerformance(master, null),
    master.goto(new URL("/index", base).href),
  ]);
  const global = await verifyPerformance(master, globalResponses, "Master All Tenants", true);
  const selector = master.getByRole("combobox", { name: "Select tenant scope" });
  await selector.waitFor({ state: "visible", timeout });
  ensure(await selector.inputValue() === "", "Master All Tenants filter was not selected");

  stage = "Master Admin selected tenant dashboard";
  // Look up the actual tenant ID from the application's own tenant list or confirmed visible option.
  // Wait for the master dropdown's options to load before selection.
  await master.waitForFunction(() => {
    const select = document.querySelector('select[aria-label="Select tenant scope"]');
    return select && !select.disabled && select.options.length > 1;
  }, undefined, { timeout });
  let tenantId = seenTenants.get(code);
  if (!tenantId) {
    tenantId = await selector.locator("option").evaluateAll((options, wanted) => {
      const matches = options.filter(o => o.value && o.textContent.trim().endsWith("(" + wanted + ")"));
      return matches.length === 1 ? matches[0].value : null;
    }, code);
  }
  ensure(Boolean(tenantId), "Tenant not available in Master Admin selector");
  const [selectedResponses] = await Promise.all([
    watchPerformance(master, code),
    selector.selectOption(tenantId),
  ]);
  const selected = await verifyPerformance(master, selectedResponses, "Master Selected Tenant", false);
  await masterContext.close();

  stage = "Tenant Super Admin login and dashboard";
  const tenantContext = await browser.newContext();
  const tenant = await tenantContext.newPage();
  const [tenantResponses] = await Promise.all([
    watchPerformance(tenant, code),
    login(tenant, "SUPERADMIN"),
  ]);
  const own = await verifyPerformance(tenant, tenantResponses, "Tenant Super Admin", false);
  await tenantContext.close();

  stage = "Scope and result comparison";
  assert.deepEqual(global.window, selected.window, "Global and selected date windows differ");
  assert.deepEqual(selected.window, own.window, "Selected and tenant date windows differ");
  for (const name of endpoints) {
    ensure(selected[name].total === own[name].total, name + ": selected versus tenant total mismatch (check rollup refresh)");
    ensure(global[name].total >= selected[name].total, name + ": global total smaller than tenant total");
  }
  if (own.compliance.employees != null && selected.compliance.employees != null)
    ensure(own.compliance.employees === selected.compliance.employees, "Selected versus tenant employee count mismatch");
  if (selected.compliance.employees != null && global.compliance.employees != null)
    ensure(global.compliance.employees >= selected.compliance.employees, "Global employee count smaller than selected tenant count");

  console.log("Date window:", global.window.join(" to "));
  if (global.compliance.total === 0 || selected.compliance.total === 0 || own.compliance.total === 0) {
    console.log("INCONCLUSIVE: endpoints and scope checks responded but selected period has no role data. Verify isolated rollup coverage.");
    process.exitCode = 2;
    return;
  }
  console.log("PASS: Master global, Master selected tenant, tenant login and performance smoke checks.");
}

main().catch(err => {
  // Assertion errors are our fixed messages; do not dump Playwright errors that could include form values.
  console.error("FAIL at stage:", stage);
  if (err instanceof SmokeFailure) console.error(err.message);
  else if (err instanceof assert.AssertionError) console.error("Assertion failed; inspect counts and scope.");
  else if (err?.name === "TimeoutError") console.error("Timed out waiting for UI or API; inspect local browser/backend.");
  else if (err?.constructor === Error && !err.message.includes("locator.") && !err.message.includes("page.") && !err.message.includes("browserType.")) {
    // Only print known, sanitized errors generated by this smoke script.
    console.error("Check account role, local app availability, response shape, selected scope and rollup coverage.");
  }
  process.exitCode = 1;
}).finally(async () => {
  if (browser) await browser.close();
});
