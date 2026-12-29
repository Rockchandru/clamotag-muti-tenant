# Existing Report Management module — source-based design baseline

Source: edb99156b9655c77d904f9392437be738ee14c04. New requirements not yet supplied/approved. Working stream is feature/report-management, with agent documentation updated in dev only.

## Existing navigation (verified source)
9 report page files exist under Tamsen-Frontend/src/pages/rfid-report/report model/. Eight are actively wired by routes/router.link.tsx and components/sidebar/sidebarData.tsx:
| Screen and route | Frontend file | Backend list / export (prefix /api) |
| --- | --- | --- |
| Daily Staff / Room — /rfid-report/room | RoomReportpage.tsx | GET /roomreport JSON; GET /roomreport/download; /roomreport PDF |
| Summary — /rfid-report/summary | SummaryReportPage.tsx | GET /summary; POST /summary/download; legacy GET /summary/csv |
| Employee — /rfid-report/employee | EmployeeReportPage.tsx | GET /employee-report; POST /employee/download |
| Tower — /rfid-report/tower | TowerReportPage.tsx | GET /tower-report; POST /tower/download |
| Timing — /rfid-report/timing | TimingReportPage.tsx | GET /timing-report; POST /timing/download |
| Non-Punching — /rfid-report/nonpunching | NonPunchingReportPage.tsx | GET /nonpunching-summary; POST /nonpunching/download |
| Active Units — /rfid-report/active-units | ActiveUnitsPage.tsx | GET /active-units-report, master-only POST/PUT/DELETE /active-units |
| Staff Food — /rfid-report/staff-food | StaffFoodPage.tsx | GET /stafffood; GET /stafffood/download |
| Designation Room — source only, not mounted | Designationroomreportpage.tsx | GET /designation-summary/designations, /designation-summary, /designation-summary/employees/search; POST /designation-summary/download |
Offline Device route/sidebar entry is commented out; backend GET /offline/summary + POST /offline/download exists. Client food and specialized scheduled RFID report APIs exist independently. Do not automatically enable dormant pages or repurpose Active Units as a device registry.

## Frontend contracts/reuse
- service/adminApi.ts: fetch/downloadSummaryReport, fetch/downloadEmployeeReport, fetch/downloadNonPunchingReport, fetch/downloadStaffFoodReport, fetch/downloadTimingReport, fetch/downloadTowerReport, room functions, fetchOfflineReport, designation list/report/search/download. Tower, Room and Active Units pages also call common-api/apiClient directly. Inspect current import per page.
- components/report-shared: icons, toasts, states, pagination, useReportAbort/useDebounce. DateRangePicker and ReportFilters, utils/reportUtils, date helpers and hooks/useLocationTower. Hook normalizes location/tower lists (trim/dedup/sort + All), resets tower on location change and guards stale responses. Scope change/reload and request cancellation should be verified.
- Filters vary by report: single date or fromDate/toDate, location, tower, employee ID/name/designation, page/size; timing interval; room shift parameters. Preserve dates/timezone, existing user-visible columns, server response envelope and filename/content type. Some endpoints use 1-based page and per_page/total_pages; room and food include several legacy meta aliases; others return full rows. Contract differences are compatibility constraints, not new design.
- Existing layout and sidebar group MODULE.REPORTS; Active Units specifically has masterAdminOnly guard. New report access must be checked by frontend and backend. Shared routes/menu cannot alter Assessment behavior.

## Backend execution and data sources
All paths below relative to Tamsen-Backend/src/main/java/com/tamsen/rfidreport/.

| Report | Current read flow | Existing export / calculations |
| --- | --- | --- |
| Summary | MainController.getSummary (~3806), RfidReportScope, ReportDailySummaryRepository.aggregateRange(/ForEmployee), on-demand ReportRollupService, in-memory filter/page | downloadSummaryReport (~3918) rebuilds from raw EmployeeSwipeRepository headers/events via SummaryService.buildSummaries; PDF/Excel/CSV paths vary |
| Tower | getTowerReport (~4264) reads same daily aggregation, tower selection from stored A–E columns; global scope loops client codes | downloadTowerReport (~4357), raw SummaryService + ReportDispatcher |
| Employee | getEmployeeReport (~4931), employee-specific daily aggregate; scoped by client and date/location | downloadEmployeeReport (~5018), raw SummaryService + ReportDispatcher |
| Timing | getTimingReport (~4404), raw EmployeeSwipeRepository + buildTimingReport, interval buckets/tower sets | downloadTimingReport (~4459), raw timings via dispatcher |
| Non-punching | getNonPunchingSummary (~4005), daily non-punch rollup; when absent builds via NameMappingRepository and SummaryService, dedup by client+employee, in-memory page | downloadNonPunchingReport (~4088) builds raw report and dispatches; range meaning and duplicate rules must match |
| Room | roomReportJson (~4523), ReportRoomDailySummaryRepository.aggregateRangePage/countAggregateRange; on-demand build when applicable | downloadRoomReport (~4645) computes raw shift-aware per-day room summaries; room PDF alternative; preserve all/page option and format |
| Staff Food | staffFoodReport (~4751), daily food rollup, database paging chooses earliest available report date per matching identity in range | downloadStaffFoodReport (~4848) computes from raw StaffFoodReportRepository and SummaryService. Query uses meal time windows and dining place type; confirm range semantics |
| Active Units | getActiveUnitsReport (~2579), ActiveUnitService + ActiveUnitRepository; master-only config CRUD uses write scope and refreshes dashboard cache/rollup | Not a per-device inventory; rows are deployed counts, no new device tables approved |
| Designation Room | getDesignationSummary (~5193), raw EmployeeSwipeRepository.findDesignationRoomSummary, DB page; designation filter normalization and buildDesignationRoomSummaries | downloadDesignationSummary (~5250), existing PDF; preserve not-mounted state until approved |
| Offline | getOfflineReportSummary (~4131), OfflineReportRepository compares room activity within range vs known rooms, in-memory page | downloadOfflineReport (~4212), ReportDispatcher |

Line numbers are navigation hints for this commit; follow actual active methods, not commented backup code. Exports must not be assumed equal simply because labels are the same.

## Calculation rules observed
- SummaryService.toDayTimestamps/resolveReportDateRange (controller) and device timestamp parsing define date/time handling. DB zone default Asia/Kolkata; preserve inclusive business dates with exclusive end where implemented. Confirm actual runtime zone/config.
- SummaryService.buildSummaries (~649) normalizes designation/tower, obtains employee raw swipes, counts distinct raw swipe identities then groups times into interval buckets and distinct tower hits; sums tower hits for valid punch count. Uses configured designation frequency, expected count special cases and 8-hour shift default for normal calculation; missing is max(expected - actual,0). buildSummaryForEmployee (~906) uses effective designation-rule lookup and ceil in expected computation; these are not automatically equivalent.
- Timing report (~560) groups device timestamps by interval and unique towers, generates time slots; validate midnight/multi-day alignment and time origin, not merely display format.
- Non-punching raw list derives staff without qualifying punches via NameMappingRepository and shapes zero-valued rows. Daily rollup stores per-client/location/date employee list. Current range read deduplicates by client+employee; business meaning (none across whole range vs absent any day) must be agreed rather than silently changed.
- Room logic (~1063–1407) reads daily raw swipes and groups employee+room, parses device timestamps, debounces close reads (default 30 seconds), collapses within interval and pairs events to count activity and duration. It computes expected employee slots and avoids repeating expected count for each room, adding total/expected rows on raw path. Rollup uses fixed/default calculation dimensions; range repository aggregates by client+employee+room using MIN(first), MAX(last), MAX(allPunch/expected), SUM(actual/totalMinutes), MAX(interval). The API accepts shift defaults 12h/day start 6/night start 20. Compare raw vs stored semantics and custom-shift behavior with fixtures; do not presume parity. Keep total minutes canonical; some existing presentation uses hours.minutes encoding rather than decimal hours.
- StaffFoodReportRepository groups employee/name/location/designation/place, meal windows 06:00–10:00, 12:00–15:00, 19:00–22:00, dining filter and Y/N flags. Food rollup and raw range export may differ. Confirm whether user expects daily rows, distinct employees, any/all meal days or meal totals.
- Designation room summary computes expected based on range span divided by effective designation interval and missing max(expected - punchCount,0). Do not mix this grain with room shift-pair counts.
- ReportDailySummaryRepository groups by client+employee, sums tower/count/expected/missing/raw across matching stored locations/days, MAX(name/designation). Room aggregate grain differs. Report-related IDs must include correct client and location grain where relevant.

## Rollups, caching, delivery, operations
- ReportRollupService/RoomReportRollupService/FoodReportRollupService/NonPunchingRollupService build daily snapshots using SummaryService and scoped repositories, replace existing rows and persist. Scheduled startup/window refresh and retention jobs; RollupClientCodeProvider iterates tenant codes; ShedLock controls scheduled jobs. Some list GETs trigger on-demand rollup persistence for absent data. Test on isolated DB only.
- ReportDailySummaryRepository, ReportRoomDailySummaryRepository, ReportFoodDailySummaryRepository, ReportNonPunchDailySummaryRepository hold range projections, page/count and scoped replace/cleanup logic. DashboardDailyRollup and PerformanceRollup are separate consumers with independent aggregation invariants. Device/active-units updates invalidate relevant dashboard caches.
- ReportDispatcher maps type/format; PdfReportGenerator, ExcelReportGenerator, CsvReportGenerator, PdfHeaderEvent and specialized Rfid*ExcelGenerator classes. Not all report/format combinations share the dispatcher. Review exact current format support, MIME types, mobile download handling and no-content behavior; do not assume every format exists.
- Dedicated RfidEmployee/Night/Staff report controllers/services/senders, RfidConsolidatedReportSender/Service, StaffFoodReportScheduler, WellnessCoordinatorReportScheduler, EmailScheduler, Emailservices, ReportJobService/Repository track or deliver jobs. Email Management is separate feature scope. Do not change Assessment email/delivery or dispatch test mail.

## Before approving next design
1. User defines report type, audience, inputs, data grain, output columns, calculation rules, period semantics, permissions and export requirement.
2. Compare with existing 8 wired screens + dormant source and API. Decide whether existing report enhancement or new module route is needed. Reuse appropriate current UI components and query/rollup path.
3. Agree exact list/export parity, filter incl. All, tenant identity and location/tower semantics, pagination, sort, empty data, performance targets and safe migration (only if necessary).
4. Confirm no edits to Assessment or unrelated Device/Email work. Review shared imports; document decisions then implement on an authorized branch.
5. Use VERIFICATION_PLAN.md for targeted tests. Existing issues are audit candidates, not authorization to change app or database.
