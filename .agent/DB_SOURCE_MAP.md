# Database-to-source reconciliation (static)

Evidence: the owner-provided rfid.sql schema snapshot (MariaDB 10.4.32, 52 CREATE TABLE statements, no INSERTs) and repository edb9915. No live DB read/write. Matching normalizes backticks and case; actual Windows/Linux collation/table casing requires runtime check. Do not commit raw dump, credentials or customer rows.

## Explicit entity mapping and related sources

| SQL table | Java entity / source | Main use |
| --- | --- | --- |
| tenants | Tenant / TenantRepository | tenant identity and client mapping |
| companies | Company / CompanyRepository | tenant/company hierarchy |
| regions | Region / RegionRepository | organisation grouping |
| branches | Branch / BranchRepository | company/tenant scoping |
| users | User / UserRepository | authentication and roles |
| roles | Role / RoleRepository | RBAC |
| permissions | Permission / PermissionRepository | actions |
| modules | RfidModule / ModuleRepository | modules |
| role_permissions | RolePermission / RolePermissionRepository | role actions |
| user_roles | UserRole / UserRoleRepository | assigned roles |
| tenant_super_admins | TenantSuperAdmin / TenantSuperAdminRepository | tenant admin |
| refresh_tokens | RefreshToken / RefreshTokenRepository | refresh lifecycle |
| client | Client / ClientRepository | external client authentication |
| client_details | no explicit @Table match | legacy data, trace consumers before use |
| client_location_master | ClientLocationMaster / ClientLocationMasterRepository | scoped location master |
| client_location_tower_master | ClientLocationTowerMaster / ClientLocationTowerMasterRepository | scoped tower master |
| activeunits_table | ActiveUnit / ActiveUnitRepository | counts by location/tower/date |
| main | EmployeeSwipe / EmployeeSwipeRepository | raw RFID punches; also dashboard/reports |
| namemapping | NameMapping / NameMappingRepository | employee/client/location mapping |
| staffinfo | no explicit @Table match | legacy staff schema; no declared PK in dump |
| staffs | Staff / StaffRepository | staff identity |
| departments | Department | organisational metadata |
| rfid_attendance | no explicit @Table match | legacy RFID table |
| entry_logs | no explicit @Table match | legacy entry table |
| dashboard_daily_summary | DashboardDailySummary / DashboardDailySummaryRepository | dashboard cache/rollup |
| performance_daily | PerformanceDailySummary / PerformanceDailySummaryRepository | staff performance |
| reportjobsummary | ReportJobSummary / ReportJobSummaryRepository | job status |
| report_daily_summary | ReportDailySummary / ReportDailySummaryRepository | employee/tower summary |
| report_food_daily_summary | ReportFoodDailySummary / ReportFoodDailySummaryRepository | per-day food report |
| report_nonpunch_daily_summary | ReportNonPunchDailySummary / ReportNonPunchDailySummaryRepository | per-day non-punch |
| report_room_daily_summary | ReportRoomDailySummary / ReportRoomDailySummaryRepository | per-day room summary |
| designation_interval_rules | DesignationIntervalRules / DesignationIntervalRulesRepository | effective reporting intervals |
| audit_logs | AuditLog / AuditLogRepository | administration actions |
| backup_log | no explicit @Table match | backup records |
| bulkjobstatus | BulkJobStatus / BulkJobRepo | bulk processing |
| mapping_sync_status | no explicit @Table match | legacy sync status |
| shedlock | no explicit @Table match; ShedLock config | distributed schedule locks |
| assessment_sessions | Session | FROZEN |
| assessments | Assessment | FROZEN |
| assessment_attempts | AssessmentAttempt | FROZEN |
| assessment_audit_logs | AssessmentAuditLog | FROZEN |
| registrations | Registration | FROZEN |
| registration_forms | RegistrationForm | FROZEN |
| form_fields | FormField | FROZEN |
| students | Student | FROZEN |
| student_answers | StudentAnswer | FROZEN |
| questions | Question | FROZEN |
| attendance | Attendance | FROZEN |
| certificates | Certificate | FROZEN |
| certificate_templates | CertificateTemplate | FROZEN |
| email_queue | EmailQueue | FROZEN |
| recurring_delivery_schedules | RecurringDeliverySchedule | FROZEN |

46 distinct explicit mapped table names found: 45 match the dump, 1 not present (UserPermission maps user_permissions). Seven dump tables have no direct annotated entity; this does not mean unused. Another native query references Activeunits_devices, absent from dump. Confirm local SHOW CREATE TABLE and actual call paths before any schema decision. No new tables/migrations proposed by this audit. Model package also includes EmployeeFloorSummary/SwipeRecord, not explicit entities.

## Report storage grain and integration
| Table | Primary/unique grain (beyond ID where declared) |
| --- | --- |
| main | sno; raw event date/time, room, employee/card, client/location/tower dimensions |
| namemapping | SNo; employee/client/location/status query indexes, no composite uniqueness inferred |
| activeunits_table | id; deployed count, location/tower/client and date/created_at |
| dashboard_daily_summary | client_code + summary_date |
| performance_daily | client_code + employee_no + performance_date |
| report_daily_summary | client_code + location + employee_id + report_date |
| report_food_daily_summary | client_code + location + employee_id + report_date |
| report_nonpunch_daily_summary | client_code + location + employee_id + report_date |
| report_room_daily_summary | client_code + location + employee_id + room_no + report_date |
| client_location_master | client_code + location |
| client_location_tower_master | client_code + location + tower |
| designation_interval_rules | designation unique in provided dump; verify effective date/history and tenant requirement before changes |

10 explicit FK constraints in dump, predominantly Assessment. Most administrative/RFID ownership is represented by application IDs and queries, not proven database constraints. No speculative FK additions. Some exact duplicate indexes observed in main, namemapping, activeunits_table and companies; evaluate actual workload, EXPLAIN, lock/migration/rollback impact instead of immediate deletion. CustomNamingStrategy and legacy mixed-case native queries must remain MariaDB compatible.

## Safe DB steps for future requirement
- Use dedicated sanitized test schema (not owner live rfid). Compare SHOW TABLES, SHOW CREATE TABLE, SHOW INDEX and case/sql_mode/timezone read-only against current schema; validate missing/different entities/tables. Do not run app with automatic schema writes against production/shared database.
- Define date/identifier grain and explicit client ownership for new report storage. Avoid duplicate shadow tables and preserve current raw vs rollup contracts.
- Use approved, versioned additive migration and rollback only if requirement demands it. Do not change any of the 15 Assessment tables, shared queue or their behavior. No data modifications in this audit.
