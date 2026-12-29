# Database schema reference (sanitized)

Source: owner-supplied rfid.sql, phpMyAdmin export, MariaDB 10.4.32, XAMPP. 52 tables; schema-only (no INSERT statements). Source file analyzed locally, not copied to this public repository. This is a schema snapshot, not live data, query plans or a migration. See DB_SOURCE_MAP.md for full entity mapping, rollup grain and schema reconciliation; confirmed static source vs snapshot discrepancies are pending live verification. Do not store credentials, data or customer identifiers.

## Complete table inventory (52)

- Administration / identity (12): tenants, companies, regions, branches, users, roles, role_permissions, user_roles, permissions, modules, tenant_super_admins, refresh_tokens.
- RFID client / workforce / activity (12): client, client_details, client_location_master, client_location_tower_master, activeunits_table, main, namemapping, staffinfo, staffs, departments, rfid_attendance, entry_logs.
- Reporting / performance (8): dashboard_daily_summary, performance_daily, reportjobsummary, report_daily_summary, report_food_daily_summary, report_nonpunch_daily_summary, report_room_daily_summary, designation_interval_rules.
- Operational support (5): audit_logs, backup_log, bulkjobstatus, mapping_sync_status, shedlock.
- **Assessment System frozen (15)**: assessment_sessions, assessments, assessment_attempts, assessment_audit_logs, registrations, registration_forms, form_fields, students, student_answers, questions, attendance, certificates, certificate_templates, email_queue, recurring_delivery_schedules.
- Total 52. The grouping is for navigation only; shared consumers must be traced before any changes.

## Relationships and query conventions

- New administrative ownership uses tenant_id; company and branch hierarchies also reference company_id and optionally region_id. RFID legacy data associates with client_code; some scope also uses location/tower and employee identifier. Preserve authenticated mapping; do not assume that the two identifier systems are interchangeable.
- MAIN (table name main, not the Git branch) stores RFID event detail; namemapping maps identifiers to staff/client/location. activeunits_table has device counts by client/location/tower/date. Client location and tower masters have composite uniqueness by client and location/tower.
- Dashboard/performance/report summary tables store precomputed data keyed by client and date with additional dimensions depending on report. report_daily_summary unique key includes client_code/location/employee_id/report_date. Existing rollup design must remain compatible with raw events and date/tenant filtering; verify raw-vs-rollup parity and late-arriving event behavior.
- Assessment graph is protected: session -> registration/form and assessment versions -> attempts/questions -> answers/certificates; attendance & recurring delivery / email queue support that workflow. Do not alter these tables or their indexes, constraints, data or related services. No testing with live write actions.
- Snapshot contains ten explicit foreign key constraints, mainly assessment-related. Application-level ownership relations and DB enforcement must be verified per change; never infer presence of an FK solely from a column name.
- Several exact duplicate or overlapping index definitions occur in legacy RFID/master tables. Treat as optimization candidates only. No index removals/additions until actual SHOW INDEX, EXPLAIN, workload impact, migration and rollback are reviewed.
- Schema review identified sensitive identity/auth field categories; no values should be captured, logged or committed. Store only sanitized schema metadata. Owner should review data retention and access controls privately.

## Schema change standard

1. Check live schema read-only through local MariaDB using a restricted account or obtain sanitized SHOW CREATE TABLE/SHOW INDEX output; compare to snapshot.
2. Keep existing tables and Assessment frozen. For an approved device feature, trace activeunits/location/tower data and existing dashboard consumers; design additive tenant-scoped module tables only if required.
3. Document table names/columns/types, tenant/company relationships, unique keys, FK/index semantics, migration and rollback. Use MariaDB 10.4-compatible SQL and explicit date/time semantics. Evaluate query plans on representative isolated data.
4. No local or production DDL/data changes without approval and backup. Test versioned migrations in an isolated DB; record status. Do not commit raw SQL dumps with real data. Never use live credentials in a test.
