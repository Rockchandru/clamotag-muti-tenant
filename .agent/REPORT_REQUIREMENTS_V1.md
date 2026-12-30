# Report Management & Dashboard Optimization — V1 (DRAFT)

Date: 2026-12-30 (IST). Baseline: 22f8112c33ae0a3ceda78bf3590926a23edea760.
Status: requirements recorded; design awaiting owner approval. Source and existing schema snapshot reviewed. Live browser and live database verification pending. This is a documentation-only change, not an implementation or migration.

## Requirements and scope

- RM-01: Enforce report/dashboard and export scope using the authenticated tenant, company, branch and permitted locations. Master administrator has explicitly selected tenant scope or a bounded aggregated global view; tenant superadmin has its tenant only; company administrator has its company; branch manager and branch-assigned users have assigned branches only, subject to RBAC. All means all authorized entities, never unrestricted access.
- RM-02: Cascading company/branch/location/tower filters from active master data, defaults All within authorized scope, clear dependent selections on scope changes. New locations and arbitrary tower names appear without code changes. Use stable IDs; disambiguate repeated labels. Configured towers with no punches display zero.
- RM-03: Optimize employee lookup with scoped master/roster prefix or exact ID search, bounded suggestions, debounce, cancel stale requests and preserve historical employee lookup where needed.
- RM-04: DB-level pagination/filter/sort/count for all report lists. Keep stable deterministic order, page-size bounds (proposed default 25, 10/25/50/100), reset on filters. Preserve report calculation semantics; compare daily rollups against raw results, not merely page counts.
- RM-05: Review and activate existing Designation Room and Offline Room report routes only with RBAC/menu and backend contract verification. Offline room means a known room without qualifying punches in selected period, not physical device health. Display location and room number (proposed); internal identity must distinguish rooms with repeated numbers. Confirm room universe/date definition and whether floor/tower columns are desired.
- RM-06: Common PDF, XLSX and CSV across report views, using identical scoped filters, columns, sorting and calculations as screen. Default export is all filtered rows, optionally current page; large exports bounded/queued, streamed where possible. Consistent business dates, headers, filenames, CSV formula safety, authorization at generation and download. Do not change email schedules.
- RM-07: Restore dashboard top/low staff and role compliance using scope-aware daily rollups and DB paging. Retain existing score cutoffs pending a signed business-rule change. Separate actual zero results, rollup incomplete, and API errors; confirm compliance percentage vs average performance score labels. For master/global performance use approved bounded aggregate or require selecting a tenant with an explicit message.
- RM-08: Preserve current UI design and all unrelated modules, especially Assessment System. No Assessment changes directly or via shared logic.

## Proposed DB and API design (not approved)

Use existing tenant/company/branch and location/tower master records. Add a reviewed ownership mapping from stable location ID to tenant/company/branch when each physical location has one owner. Verify every existing historical location against owner-approved mapping. If one raw location label is shared by distinct owners, require other reliable source identifiers or add a source/location identifier to ingestion; do not infer ownership from names. No ambiguous record is assigned automatically. Unmapped records are withheld from scoped users and reconciled by authorized admins. Preserve authoritative raw swipe records and all legacy columns. Historical scope/employee transfers require explicit effective-date/identity semantics.

Use report-only scoped read services and compatible API adapters. Validate active ownership and permissions on the server for lists, filters, lookup, totals, exports, cache and scheduled jobs. Include complete scope in normalized cache keys and invalidations. No client-supplied IDs widen the authorization boundary.

Normalize dynamic tower counts into additive per-summary/per-tower rows with stable tower ID; retain legacy A–E columns until parity/cutover approval. Aggregate metrics at the correct employee/location/date grain; never multiply expected punches by tower count. Dashboard/performance rollups must carry the reviewed ownership grain and stable employee identity. Non-additive metrics (distinct staff/locations, ratios) recompute at the requested scope. Backfill verified historical dates in bounded idempotent batches and publish completeness/freshness; reads must not trigger expensive uncontrolled builds. Verify schema compatibility on MariaDB 10.4.x, use EXPLAIN and representative queries before any index changes, avoid redundant indexes and non-sargable predicate patterns. Migration only after backup, isolated DB tests, review and rollback plan.

## Existing screen coverage

Daily Staff/Room, Summary, Employee, Tower, Timing, Non-Punching, Active Units, Staff Food are already wired. Review Designation Room and Offline Room dormant implementations. Specialized food and scheduled reports are not automatically activated or altered. DB paging already exists in selected room/food/designation/performance paths; reuse and correct scope instead of replacing functioning components. Review raw-vs-rollup/export parity, date boundaries, non-punch range semantics, meal and shift differences before changing calculations.

## Execution and acceptance gates

1. Approve location ownership and historical data rules, authorized role matrix, offline semantics, route list, export standard and performance targets. Confirm writable implementation branch before any code change.
2. In isolated DB, verify aggregate coverage for selected business dates and compare raw vs daily rollup counts; reconcile owners and rejected/unmapped data; review query plans. Establish baseline timings.
3. Implement report-specific scope and dynamic masters, then normalized tower reporting and DB-paged shared report query layer; retain compatibility; verify with synthetic cross-company/tenant fixtures.
4. Align dashboard aggregates and performance rollups, ensure historical backfill coverage and clear states. Validate dashboard cards and scope changes.
5. Activate approved dormant screens, unify exports; verify full filtered list/export parity, multi-location and custom tower cases, empty/stale data, invalid scope and deterministic pagination. Run each targeted test once per relevant change; build/typecheck once at integration; browser and regression checks before promotion.
6. Owner reviews migration, tests, protected-file diff and staging release; no direct staging/main change or auto-deploy.

Suggested initial goals on representative local data: warm filter lookup <= 500ms; employee suggestions <= 500ms server time; common report page <= 2s warm for 31-day ranges; dashboard cards <= 2s warm with ready rollups. These are proposed targets, not measured results. Measure percentile, cold/warm separately and record dataset sizes. Large export can return progress rather than blocking UI.

## Work log checkpoint

Baseline and active feature ref matched at the start of the design review; only documentation changes authorized on dev. Source review confirms locations/towers and existing calculations must become scope-aware and dynamic, and dashboard performance reads persisted aggregates. Runtime cause for a particular account or date range remains unverified. No credentials, customer records, live database operations, application edits, migration, tests or deployment performed. Next: owner design approval and read-only aggregate evidence from local environment, then authorized feature implementation.
