# Development work log

## 2026-12-29 — initial agent setup (documentation only)
- Owner: protect Assessment System completely; reuse existing Java/React/MariaDB architecture; reduce repeated analysis/tests; keep current branch/repo/setup and requirement history versioned.
- Authorized remote write scope: dev only. Source baseline 8302ad8702566ce4a511f5d101c411377e6eb698. main, staging and device/report/email features were at the same source commit at inspection.
- Completed: remote branch verification; full tracked-path inventory, focused review of 47 key source/config files, entire supplied schema inventory (52 tables); protected module boundaries documented. No application code, database, tests, CI/CD or deployment changed by this setup.
- Local runtime reported by owner, not independently tested. Browser plugin returned originating local browser context unavailable. No login performed; no credentials stored. Build/test/DB runtime/security checks pending.
- Current feature focus: Device Management. New requirements pending; no implementation/design approval yet. Report and Email are distinct branches/workstreams. Obtain correct branch authorization before any remote feature code writes.
- Follow-up: secure repository/artifact handling with owner privately; confirm browser access, compare local schema/config, baseline compile + build once under safe isolation; proceed with new module requirement and design. Do not repeat prior inventory unless changed.
- This initial setup does not certify application security or production readiness.

## 2026-12-29 — extended static source audit (report-management)
- Current owner-selected workstream: feature/report-management; dev and remote report branch matched edb99156b9655c77d904f9392437be738ee14c04 at source audit. Remote agent writes remain dev only.
- Verified full tracked application Java and TS/TSX retrieval, plus tests/config/context (697 files, all blob SHAs matched); static package, dependency, route, entity and query-reference inventory; focused business rules and API/export/persistence/authorization review. SQL schema 52 tables reconciled. 9 report page files, 8 wired routes. Source discovery and reusable static context complete; not a line-by-line manual review or runtime certification.
- Added APPLICATION_AUDIT.md, REPORT_MANAGEMENT.md, DB_SOURCE_MAP.md, VERIFICATION_PLAN.md and refreshed AGENTS.md/BASELINE.md/DATABASE_SCHEMA.md. No application/backend/frontend/database/Assessment implementation or test change.
- Findings to resolve only with approved scope: raw/rollup and filter/aggregation/export parity, schema reference reconciliation, date/tenant/cache boundaries, report read-on-demand persistence, dormant designation/offline functionality, CI/release gates. No code fixes authorized by audit.
- Testing not run. Live DB comparison, actual runtime configuration, baseline compile/build, isolated tests and local browser verification remain pending. No secret stored, no mail sent, no migration.
- Next: user provides new report concept; design and acceptance criteria approval before code changes. Sync docs from dev into report branch by owner after documentation commit. Verify latest branch when coding begins.

## Entry template for each task
- Date / task / approved requirement and acceptance criteria:
- Branch / base and HEAD:
- Existing behavior and relevant files reviewed:
- Approved design / dependencies / Assessment impact review:
- Changes and migrations (if approved):
- Tests actually run (command, commit, environment, result):
- Code review / protected boundary / tenant security check:
- Unresolved blockers and next step:
- Commit/PR/release status (only actual outcomes):

## 2026-12-30 — Report V2 Batch 01: Master Admin performance
- Owner confirmed direct implementation writes on feature/report-management only and explicitly requested all-tenant Master Admin dashboard performance. Feature ref was 22f8112c33ae0a3ceda78bf3590926a23edea760; dev 36a67f38b7b885fd5579cfade46b9e5379486b09 contained two documentation-only additions and is the source parent for this feature batch. No dev/staging/main write in this batch.
- Implemented dedicated global daily performance SQL service, canonical request scope dispatch, optional tenant identifier on staff rows, dashboard scope/reset, stale request cancellation, API error/empty handling, compliance percentage label correction. Existing selected-tenant service preserved. All-tenant date window <=93 days, page size <=100, active-clients only. No migrations, login changes, Assessment/Device/Email edits. Company/branch scope and configuration remain later work; no release.
- Verification: Java compiler parser task with -source 17, -proc:none passed syntax for 5 changed Java files (not typecheck). In-memory SQLite SQL fixture against new service CTE passed duplicate employee ID across tenants, inactive tenant, date/location and threshold filtering, stable paging, role totals and empty result. Added reproducible SQLite fixture (.agent/verification/master_dashboard_sql_fixture.py) and controller/service regression tests (JUnit not executed). Maven/TS builds, MariaDB and live browser need local isolated verification; Maven absent and remote clone TLS access blocked. No live database or email operations.
- Remaining: validate global SQL with MariaDB and compare Master/tenant dashboard on isolated data; implement approved location mapping and per-company/branch scoping/dynamic tower/rollup and other report requirements. Commit/push restricted to feature branch; promotion requires verified PR and owner approval.

## 2026-12-30 — Batch 01 local verification checkpoint
- Owner confirmed f0d0530 pulled on feature/report-management with clean fast-forward, backend build succeeded and runtime restarted. Exact JUnit result not supplied. Frontend build output supplied: tsc -b + Vite build successful in 17.46 s, Vite dev server started on localhost:5173; chunk-size warning only.
- Browser extension connection unavailable; no local login/API verification performed. Added .agent/verification/dashboard_playwright_smoke.cjs (syntax checked via node --check) as local isolated test DB fallback; actual Playwright execution pending. Only aggregate counts/status printed, no credentials or personal rows, no application/Assessment changes or DB writes by agent. Do not promote until actual isolated smoke and relevant JUnit/MariaDB verification recorded.

## 2026-12-30 — Batch 01 local runtime smoke passed; Batch 02 mapping review started
- Owner supplied successful Playwright output for dec527df1c931c15a7be99001d60ca8aa0a8f055, Windows local Vite/Java/MariaDB setup; isolated database acknowledgement set by owner. Master Admin global and selected tenant, Tenant Super Admin login/performance checks all PASS; nine requests HTTP 200, page size 10; selected tenant and tenant admin counts match. No need to repeat unchanged checks. No exact tenant counts, client identifiers or credentials recorded. JUnit, independent raw-versus-rollup reconciliation, timings and full company/branch isolation remain pending.
- Reviewed live source declarations for ClientLocationMaster, ClientLocationTowerMaster, Tenant, Company, Branch, EmployeeSwipe, TenantContext, AuthorizationService and LocationTowerService. Raw punch ownership is client code + source location, not company/branch; a mapping must be owner-verified and fail closed for unknown/ambiguous sources.
- Added REPORT_LOCATION_CONFIG_DESIGN.md, a review-only candidate additive mapping DDL, and read-only schema preflight under .agent/migrations. No automatic migration or application source changes. Candidate design requires one stable historical owner per source identity and verified history start date; no silent reassignment. Before application activation: confirm schema types/collations, owner-confirmed historical mapping, isolated backup/test, proper tenant role tests and scoped read paths. Only feature/report-management modified; Assessment/shared login/other module code untouched.

## 2026-12-30 — Batch 02A: RFID location configuration + scoped choices
- Owner confirmed unique one-owner source location within same client; parent feature f8e46c019ba26d371d0b3f686b0c378f48881256. Read supplied schema definitions (no INSERTs): source main utf8_unicode_ci, tower VARCHAR(10); location and tower master utf8mb4_unicode_ci, signed BIGINT IDs and unique client/location[/tower]. Clarified candidate DDL collation; no actual preflight or DDL executed.
- Added ReportLocationConfigService/Controller, ReportLocationScopeService/Controller, ReportLocationConfigPage and four route/menu integrations, two JUnit tests and portable SQL fixture. Status/read routes and scoped option paging, immutable mapping, verified_from, guarded CRUD with default write lock, master check, tenant/company/branch intersection and exact identity checks, audited after commit. No legacy report/dashboard calculation changes, no Assessment/Device/Email/login code edits. Legacy data exposure remains unresolved until scope-aware reader migration.
- Verification: parsed six Java files with JDK 21 compiler JavacTask -source 17 -proc:none (syntax PASS, not compile); parsed five TSX files using Playwright Babel parser (syntax PASS, not tsc/build); python .agent/verification/report_location_scope_sql_fixture.py PASS on synthetic SQLite using actual joins (not MariaDB). Maven/JUnit, frontend compile/build, isolated SQL migration, EXPLAIN, browser RBAC and company reader isolation await local verification. No repeated Batch 01 smoke needed now. No data/credentials stored or deployment.
- Next: local targeted Maven and frontend build once for shared route checkpoint, metadata preflight and approved isolated backup before migration, then scoped existing report/dashboard queries and dynamic tower rollups. Configuration write flag remains off for shared DB; do not promote.
