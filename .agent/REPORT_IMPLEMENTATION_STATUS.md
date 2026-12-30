# ClamoTag Report Management V2 — Final implementation status and specification

Date: 2026-12-30 (IST)
Source baseline: dev eb44341de50e446f5cfb0858a31cb2d6aa10c319; report feature branch still at 22f8112c33ae0a3ceda78bf3590926a23edea760 at branch comparison.
This specification refines and supersedes the corresponding draft requirements in REPORT_REQUIREMENTS_V1.md. Owner has confirmed direction and the additional requirements below; this checkpoint is for final UI/design review before coding. No application implementation, migration or runtime verification is claimed here.

## Non-negotiable guardrails

- Preserve existing login, JWT/session flow, business login, tenant creation, company/branch/user management and existing RBAC semantics. Consume authenticated context; do not rewrite authentication. New report-only route/permission checks are permitted, not changes to login.
- Assessment System remains strictly frozen: no frontend, backend, database, email, scheduler or shared behavior changes. Do not touch Device or Email Management implementation or Night Report email sender/scheduler; no test emails.
- Active Units existing screen and its MASTERADMIN-only CRUD remain unchanged. Use its layout/pattern for the new configuration screen, NOT its exact role restriction.
- No direct edits to staging/main. Document on dev; implementation on the authorized feature branch after writable branch is confirmed (agent currently authorized to write only dev). No live database DDL, writes, destructive tests or migrations. Versioned additive migration, tested on isolated backup, explicit owner sign-off and rollback required. No credentials/customer data in docs or fixtures.

## Final requirement matrix

| ID | Requirement | Status at checkpoint |
|---|---|---|
| RM-01 | Report/dashboard/list/export scope per tenant, company, branch and permitted location, with current login unchanged | Source gap verified; pending implementation |
| RM-02 | New RFID Location Configuration UI, visible and accessible only to MASTERADMIN and tenant SUPERADMIN | Owner confirmed; pending implementation |
| RM-03 | Dynamic location and tower filter/columns using existing configuration and scoped master data; no fixed A-E logic | Source gap verified; pending implementation |
| RM-04 | Scoped fast employee search, common filters, DB pagination/filter/sort/count, bounded page sizes | Owner confirmed; pending implementation |
| RM-05 | Offline Room Report UI with Location, Room Number, Last Punch | Backend source reviewed; pending implementation |
| RM-06 | Night Report screen using existing backend and calculations, not mail send flow | Existing backend verified; pending implementation |
| RM-07 | Expose existing Designation Room report after checking scope/permissions/contracts | Existing dormant source identified; pending implementation |
| RM-08 | Common PDF/XLSX/CSV for all report screens, exact filter/calculation parity | Owner confirmed; pending implementation |
| RM-09 | Dashboard scope, Top/Low/Compliance correctness, rollup coverage and freshness | Source reviewed; pending implementation; live cause unverified |
| RM-10 | Schema compatibility, performance, security, focused verification and release gates | Plan recorded; pending tests |

## 1. Configuration screen and UI contract

Proposed placement in the existing report/management navigation: RFID Location Configuration next to the existing Active Units pattern. Use current application shell, form controls, list table, loading/empty/error feedback, add/edit/deactivate actions, and page navigation.
- MASTERADMIN: explicitly select active tenant, then company, branch, source location and configured towers. No unrestricted write endpoint.
- SUPERADMIN: tenant fixed from authenticated context; manage only own active companies and branches. Company Admin, Branch Manager and regular users never see this screen and receive denial on direct route/API access. Backend independently checks role, tenant and active hierarchy on reads and mutations; module/action permissions respected. Active Units remains MASTERADMIN-only.
- Grid fields: tenant/client code (master), company, branch, RFID source location, tower names/count, active status and actions. Search and paging. Form: dependent company/branch choices, source location from existing master/discovered RFID source or validated manual value, arbitrary tower names, deduplication and active flag. Explicit confirmation on ownership changes; audit who/when and retain historical ownership. Provide bounded preview/detection of unmapped sources; no automatic data reassignment.
- Use existing client_location_master and client_location_tower_master identities; add a report-specific location ownership mapping referencing tenant/company/branch and stable location ID, with validated unique source identity and effective dates if reassignment is supported. No raw main table alteration is required if source location uniquely identifies owner within client code. Where an identical raw location identifies multiple owners, or employee IDs collide without disambiguating source, quarantine unmapped/ambiguous scope and request reliable source identifiers. Do not guess. Mapping must be verified against historical source labels by owner before backfill.
- Preserve legacy data and existing historical mappings. Deactivation must not delete historical punches or silently hide authorized historical reports. Do not change old configuration by SQL manually once the approved UI/migration is verified. Expose freshness/unmapped status to authorized administrators only.
- Proposed API boundary: scoped configuration list/detail, create/update/deactivate and optional bounded source discovery. Payload uses stable IDs plus validated source labels and towers; server rejects invalid ownership, conflicting source mappings, inactive parent, invalid filters and cross-tenant writes.

## 2. Shared report and dashboard engine

Build report-specific scope from existing authenticated identity and active hierarchy; scope intersection with filters, never trust user-supplied client/company/branch/location/tower. Default All = all authorized records. Master tenant selector and tenant-superadmin company/branch selectors; restricted users only their authorized choices. Empty mappings must not widen to tenant-wide data. Include scope in cache keys and invalidate on mapping/config changes; include authorized scope in list/count/search/exports/rollup jobs. Do not change basic login.

Dynamic tower counts use normalized per-summary/per-tower detail keyed by stable tower ID, source-aware location/employee/date identity, with existing A-E fields retained until reviewed parity/cutover. Use configured active towers including zero-punch towers; distinguish same tower names in different sites. Preserve historical configured towers for historical windows and do not multiply expected punches by number of towers. Reuse existing daily report, room, food, nonpunch and performance rollups where applicable; new grain must retain company/branch ownership. Separate distinct employees/locations/devices from daily counts; compute ratios from underlying totals. Scope aggregation before ranking. Read prepared coverage rather than unbounded raw scans; track complete/partial/failed rollups and data freshness. Backfill in batches only on approved isolated DB before production migration.

Search: exact employee ID or indexed name-prefix lookup, scoped master/roster plus historical lookup as needed, bounded results (proposed 20 max), 300 ms debounce, cancel stale requests. Server-side filter/sort/count and deterministic DB pages. Suggested 25 default and 10/25/50/100 choices; no unbounded screen list. Preserve existing business date and shift semantics. Use EXPLAIN on representative queries before indexes; avoid redundant indexes and full materialization just to slice a page. Existing working DB-page paths should be reused.

## 3. Offline Room Report

Existing sources: OfflineReportRepository, MainController /offline/summary and /offline/download, OfflineDevice DTO; route/sidebar entry currently commented. Source projection requires correction and a new last-punch field. Restore UI with authorized location/tower filters, date range, search by room number, stable paging, summary counters and exports.
- Columns approved: Location | Room Number | Last Punch (date and time in IST). Serial number is only UI row index if needed. No floor column required.
- Existing report measures absence of qualifying room records during selected period, not device heartbeat. Keep existing receipt-time eligibility semantics until an approved change; end boundary exclusive after validating existing date contract. Define historical last punch as the latest valid actual device event timestamp from date + time_from_device for the same authorized room before the selected start, received before that cutoff. Last receipt timestamp may be shown in a tooltip; when event time is unavailable label it unknown (do not misrepresent receipt time as physical punch). No future record may affect historic results. Confirm live timestamp interpretation during test; use consistent agreed cutoff/time zone.
- Use stable scoped room identity including tower/location if repeated room numbers exist; if source cannot distinguish, surface ambiguity before reporting. Known-room universe must be valid as of the selected period (existing observed room set, with configured rooms used only where authoritative). A configured room with no history shows No punch recorded; unknown history is not a fabricated date. DB query must calculate last punch, qualification, unique counts and filters on the same grain, and last punch is also in PDF/XLSX/CSV.
- Acceptance example: known room with last recorded punch on day prior, no qualifying punch on selected day -> appears with the prior last-punch timestamp. Qualifying punch during selected day -> excluded. Same room number in another location/tower -> not combined. Subsequent-day data -> no change to historical list.

## 4. Night Report

Verified source: RfidNightReportController /api/rfid-night/preview and /download; RfidNightReportService; RfidConsolidatedRow; RfidNightExcelGenerator. Existing UI not mounted. Preview returns totalRows, data, windowStart and windowEnd; existing download XLSX. Night window is configurable, default 22:00 to next day 06:00 (night-start date, default yesterday); do not hardcode configuration in frontend. Preserve actual/collapsed punch basis, min punch filter (default 3), designation exclusions, interval rules, debounce and expected counts, cross-midnight handling, room list and existing business sort. Do not change Night Report mail sender, schedule, recipients or invoke send-now.
- Screen: Night Date, Company/Branch selectors when authorized, Location, Employee search/optional designation, window label from backend. Rows: Location (facility), Employee No, Employee Name, Designation, Room Numbers, Expected Punch, Total Punch. Existing calculation rules are preserved; UI does not invent new score values. 
- Add report-only scoped preview/list or compatible adapter, DB-page/count and deterministic sort at the correct aggregated employee/location grain, not page raw swipe records before computing totals. Keep existing consumers compatible and existing scheduling untouched. Implement per-night materialized or proven SQL aggregation if required for server-side pagination and performance; verify against existing service fixtures including overnight boundaries/pairing and exclusion rules. Common export uses same approved query/result and selected scope; retain existing XLSX compatibility; add PDF/CSV for UI. No sending controls.
- Acceptance: selected night matches existing calculations for authorized rows, midnight crossings handled, filters/sort/count/export parity, access denied outside scope, no mail dispatch/scheduler changes.

## 5. Report coverage and common exports

Already active: Daily Staff/Room, Summary, Employee, Tower, Timing, Non-Punching, Active Units, Staff Food. Enable authorized Designation Room, Offline Room and Night Report; total planned 11 screens including existing Active Units. Do not expose unrelated specialized/scheduled reports. Do not broaden existing Active Units management access.
Every screen has appropriate filters (not irrelevant filters), date/date range per existing business rule, total matched rows, loading/empty/error states, DB pagination where lists exist and consistent export options PDF/XLSX/CSV. Default export is all matching authorized rows, optional current page. Use same scope, calculation, filters, order and consistent timestamp formatting. PDF dynamic landscape columns if needed; XLSX streamed for large results and numeric types; CSV escaping and formula-injection safety. Bound/queue large exports; authorization on generation/download, job ownership/cache separation and safe filenames. No email delivery changes.

## 6. Dashboard and verification

Restore scope-aware cards, location overview, attendance/device counts, Top/Low and Role Compliance. Existing performance defaults depend on performance_daily and front-end date range; distinguish incomplete or stale/missing rollups, no data and error. Preserve current performance thresholds (Top >= 40%, Low < 40%, compliant >= 50%) until explicitly changed. Correct compliance vs average performance labeling, display approved scope and data-as-of status. Avoid unrestricted raw scans for global master; require tenant selection for performance unless bounded cross-tenant aggregate is approved. Compare counts against raw data and rollups on isolated fixture, by authorized scopes; no duplicate employees or location counts. Live failure cause not yet verified.
- MariaDB 10.4.x schema snapshot, current Java/Spring Boot and React/TS architecture; migration and rollback review before applying any changes. Record selected business-date coverage and representative volumes/query plans. Proposed warm targets: filters/search <=500 ms, 31-day common report page and ready dashboard <=2 s; actual measurements pending. 
- Acceptance gates: tenant A/B; same client different companies and branches; direct API and export denial; new tenant with arbitrary towers, zero punches and duplicate labels; stale cache scope changes; existing historical locations; unmapped sources fail closed; stable DB paging; raw/rollup and screen/export reconciliation; offline last timestamp; night shift boundary and unchanged calculations; default date, midnight and timezone; offline/empty/error states; role and navigation; existing Active Units master-only and Assessment read-only regression without mutating it. Run targeted tests per affected batch, backend compile/test and frontend type-check/build at integration, record results once in status/WORK_LOG. No claims before evidence.

## 7. Execution phases and progress

| Phase | Scope | Status |
|---|---|---|
| 0 | Final requirements and UI preview, source verification | Documented (review checkpoint) |
| 1 | Mapping/role and API design, migration review; restricted configuration UI and scope isolation | Not started |
| 2 | Dynamic towers, reports, DB pagination/search and rollup compatibility | Not started |
| 3 | Dashboard and performance correctness, coverage/freshness | Not started |
| 4 | Offline last punch, Night and Designation screen, common exports | Not started |
| 5 | Isolated integration, code review, performance and security tests, browser smoke | Not started |
| 6 | Owner review, feature -> dev -> staging -> main promotion | Not started |

Source audit and schema-snapshot review previously completed; this checkpoint verified Night Report controller/service/DTO/generator, offline projection, Active Units route and access pattern. No application code edited, no DB migration, no test run, no live browser/DB confirmation, no production change. Current UI examples are design illustrations only. Pending owner review of presentation and confirmation of feature-branch write permission (or local implementation workflow), historical source ownership mapping and migration plan. Keep future work evidence, changed files, test commands/results and blockers in WORK_LOG and this status matrix.
