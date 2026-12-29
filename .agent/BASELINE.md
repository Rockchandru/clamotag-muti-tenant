# Application baseline — 2026-12-29

## Evidence and status

- Repository tree inspected at source baseline commit `8302ad8702566ce4a511f5d101c411377e6eb698` (Initial commit - ClamoTag Multi Tenant). At inspection main, staging, dev and the three feature branches all pointed to this commit. Repository has 1,692 tree entries (including directories), 364 Java files under the main package, 23 backend test files, 295 frontend TypeScript/TSX files. This is a complete tracked-path inventory with focused source review, not a line-by-line implementation audit.
- Reviewed build/config, routing/layout, API/auth storage, tenant scope/RBAC, representative report and device/location APIs, Assessment dependencies, report rollup/job and selected service code. Full behavior, compile, runtime, dependency vulnerability scan and live DB data are not verified.
- Owner-provided SQL dump: rfid, MariaDB 10.4.32 (XAMPP), 52 CREATE TABLE declarations, schema-only, no INSERT statements. Entire dump parsed read-only. The dump is not committed. See DATABASE_SCHEMA.md.
- Local Windows runtime is owner-reported: Vite 7.2.2 serving http://localhost:5173/index; Java backend started in IntelliJ; Apache/MySQL running in XAMPP (3306 DB port). Vite proxy config targets http://localhost:8888 for /api; actual running backend port/config not independently verified. Browser plugin could not access originating local browser in this session. No login, build, SQL or runtime tests were executed.

## Technical map

| Layer | Verified source facts |
| --- | --- |
| Backend | Tamsen-Backend, Java 17, Spring Boot 3.1.5, Maven wrapper, package com.tamsen.rfidreport, Spring Web/JPA/Validation/Security, JWT, Caffeine, ShedLock, MySQL driver, POI/iText, mail |
| Frontend | Tamsen-Frontend, React ^19.2.0, TS ~5.9.3, Vite ^7.2.2, React Router ^7.9.6, Redux Toolkit, Axios, Bootstrap, Jest; package scripts dev/build/lint/test |
| Database | MariaDB 10.4.32 schema in owner export, InnoDB; mixed legacy client_code and newer tenant_id/company_id ownership; see DATABASE_SCHEMA.md |
| Runtime/config | Backend application*.properties and local .env are not tracked in baseline; do not assume active config or create/commit secrets. frontend environment.tsx, vite.config.ts, API configuration and local environment determine URLs. Vite production base is /dashboard/. Verify actual deployment settings locally. |

### Backend path map (relative to Tamsen-Backend/src/main/java/com/tamsen/rfidreport/)
- config/: SecurityConfig, JwtAuthFilter, JwtUtil, TenantContext, TenantScope, TenantScopeResolver, RfidReportScope, CorsConfig, CacheConfig, ShedLockConfig, scheduling configuration.
- controller/: REST entry points including AuthController, TenantController, RegionController, CompanyController, BranchController, UserController, ModuleController, MainController (large legacy RFID/report/export API), DashboardController, DashboardFastController, PerformanceController, StaffController, dedicated RFID report controllers and protected assessment controllers.
- service/: business logic (AuthorizationService, PermissionSeeder, LocationTowerService, MainService, DashboardService, PerformanceService, ReportRollupService, ReportJobService, ReportDispatcher and report generators).
- repository/: JPA/native-query data access; model/: entities; dto/: request/response projections; exception/: validation and error handling; scheduler/: cron, rollups and emails; util/: helpers.
- TenantScopeResolver resolves authenticated identity; MASTERADMIN can be global or select active client scope, tenant-bound accounts cannot override client code. RfidReportScope restricts global reporting to master and enumerates active client codes. AuthorizationService provides tenant/company/branch access + module permission checks; PermissionSeeder creates CREATE/VIEW/EDIT/DELETE/ALLOW_ALL per registered module. Verify each new endpoint calls proper checks; existence of helpers is not proof every endpoint is secure.
- Existing device/location-related code: active-units master-only endpoints in MainController/SecurityConfig; ActiveUnitService, ActiveUnit/ActiveUnitRepository, LocationTowerService and ClientLocationMaster/ClientLocationTowerMaster models/repos, device DTOs, DashboardService and dashboard device status. No dedicated Device Management entity/controller/page was identified by device-name path inventory at this baseline; validate requirement before designing one.

### Frontend path map (relative to Tamsen-Frontend/src/)
- main.tsx, routes/all_routes.tsx, routes/router.link.tsx, routes/router.tsx, routes/ProtectedRoute.tsx; layouts/feature.tsx wraps Header/Sidebar/Outlet. sidebar/sidebarData.tsx lives under components/. Keep existing layout/navigation; use module-specific route and permission.
- components/common-api/apiClient.ts provides Axios bearer token, effective X-Client-Code, refresh handling; core/auth/authStorage.ts maintains login and master selected tenant scope; service/adminApi.ts contains administration API integration. Inspect active imports; not all legacy clients are necessarily identical.
- pages/Administration/ contains Tenants, Regions, Companies, Branches, Users, RolesAndPermissions, Modules and HierarchyOverview. Existing staff pages under pages/manage-module/staffs/. Dashboard under pages/dashboard/.
- RFID report pages in pages/rfid-report/report model/: ActiveUnitsPage, Designationroomreportpage, EmployeeReportPage, NonPunchingReportPage, RoomReportpage, StaffFoodPage, SummaryReportPage, TimingReportPage, TowerReportPage. Reuse report-shared (pagination/states/toast/fetcher/icons), reports-datePicker-filter and reportUtils where appropriate.
- MainController RFID report endpoints include /summary, /nonpunching-summary, /tower-report, /timing-report, /roomreport, /stafffood, /employee-report, /designation-summary and corresponding exports, plus active-units/location/tower endpoints. Existing ReportDailySummary/Food/NonPunch/Room rollups and report schedulers/export jobs should be reused if relevant. Email work must explicitly avoid assessment delivery changes.

## PROTECTED ASSESSMENT SYSTEM — do not change

- Entire frontend `Tamsen-Frontend/src/pages/assesmentSession/` (exact existing spelling): session list, assessment dashboard, registration builder and public registration, attendance, assessment builder, public assessment test, reassessment, results, file management; their styles, types and APIs.
- All Assessment-related route imports/entries and menu links within shared routing/sidebar files; do not change public registration/test access, redirects, permissions, layouts or API behavior.
- Backend controllers, services, models, repositories, DTOs, enums and exceptions for Assessment, AssessmentDashboard, AssessmentAttempt/AttemptDetail, AssessmentAuditLog, Session, Registration, RegistrationForm, FormField, Student/StudentAnswer, Question, Attendance, Certificate, CertificateTemplate, EvaluationEngine, VersioningService, PostEvaluationService, and assessment FileController/FileStorageService and PdfGeneratorService paths. Include their dependent email queues, recurring delivery schedules, AssessmentEmailScheduler, RecurringDeliveryScheduler and AssessmentAppConfig. Protect assessment-specific logic in shared SecurityConfig/JwtAuthFilter/auth/config, ObjectMapper, shared email/file/PDF services, schedulers and tests. Names are a guide; trace imports/relations before touching any shared file.
- Existing Assessment schema tables and dependencies listed in DATABASE_SCHEMA.md are strictly frozen. No read/write behavior, SQL migration, generated PDF/certificate handling or data edits. No live test registration, assessment submission, certificate creation or email dispatch. Read-only smoke navigation only, when permitted.
- A shared code change touching assessment behavior or an uncertain dependency requires explicit owner design approval; otherwise stop. Even an authorized device/report/email task is not permission to edit Assessment.

## Audit and release gates

- Confirm local clean baseline, actual Java/Node versions, DB schema version and sanitized config without exposing credentials; run once when appropriate. Do not run broad tests automatically merely for documentation.
- Backend Windows: from Tamsen-Backend, `.\mvnw.cmd -DskipTests compile`; targeted `.\mvnw.cmd -Dtest=<TestClass> test` using isolated test config/DB. Full `.\mvnw.cmd test` only after checking scheduler/email and DB safety. Frontend: from Tamsen-Frontend, `npm ci` if deps not installed/lock changed; `npm run build` and targeted `npm test -- --runInBand <test>`; use existing scripts. Running backend tests against live DB is prohibited.
- Master login no client code vs tenant login requiring a supplied client code; use only local designated test accounts. Validate module permissions, own tenant data, cross-tenant denial, independent cache/export scope, pagination/error handling and browser navigation. Do not store login credentials or tenant identifiers here.
- Branch boundaries are workflow rules, not automatic protection. Review actual repository branch protection and CI before release. Repository privacy/generated artifact review and secret management require owner follow-up through a private channel. Do not copy raw dumps or generated runtime files into Git.
- Full audit pending: exhaustive source review, dependency scan, DB live schema comparison/query plans, isolated builds/tests, browser smoke test, branch protection/CI and release verification. Do not mark PASS without evidence.
