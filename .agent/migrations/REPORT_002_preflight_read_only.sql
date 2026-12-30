-- READ ONLY metadata; run only when reviewing migration on isolated backup.
-- No customer record values are selected. Confirm the correct database first.
-- On the owner's MariaDB 10.4.32/phpMyAdmin, the filtered INFORMATION_SCHEMA
-- queries below returned zero rows even on a populated schema. Empty filtered
-- results are NOT reliable proof of absence. Check SHOW FULL TABLES and inspect
-- direct SHOW CREATE TABLE for the required tables before approving any DDL.
SHOW FULL TABLES;

SELECT DATABASE() AS schema_name, VERSION() AS engine_version,
       @@session.time_zone AS session_time_zone, @@system_time_zone AS system_time_zone,
       @@session.sql_mode AS sql_mode;

SELECT default_character_set_name, default_collation_name
FROM information_schema.schemata
WHERE schema_name = DATABASE();

SELECT table_name, engine, table_collation
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND LOWER(table_name) IN ('main', 'tenants', 'companies', 'branches',
     'client_location_master', 'client_location_tower_master',
     'report_location_ownership', 'performance_daily', 'report_daily_summary')
ORDER BY table_name;

SELECT table_name, column_name, column_type, is_nullable, character_set_name,
       collation_name, column_key
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND LOWER(table_name) IN ('main', 'tenants', 'companies', 'branches',
     'client_location_master', 'client_location_tower_master',
     'report_location_ownership', 'performance_daily', 'report_daily_summary')
  AND LOWER(column_name) IN ('id', 'sno', 'location_master_id', 'tenant_id',
     'company_id', 'branch_id', 'client_code', 'source_client_code',
     'location', 'source_location', 'tower', 'status', 'deleted_at',
     'is_active', 'verified_from', 'date', 'report_date', 'performance_date',
     'employee_no', 'employee_id', 'time_from_device', 'time_of_sheet_update', 'room_number')
ORDER BY table_name, ordinal_position;

SELECT table_name, index_name, non_unique, seq_in_index, column_name, sub_part
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND LOWER(table_name) IN ('main', 'tenants', 'companies', 'branches',
     'client_location_master', 'client_location_tower_master',
     'report_location_ownership','performance_daily','report_daily_summary')
ORDER BY table_name, index_name, seq_in_index;

-- If the filtered queries return empty or differ from SHOW FULL TABLES, use the
-- native mysql client (--batch --raw) with the explicitly selected local schema.
-- SHOW CREATE TABLE client_location_master;
-- SHOW CREATE TABLE client_location_tower_master;
-- SHOW CREATE TABLE tenants;
-- SHOW CREATE TABLE companies;
-- SHOW CREATE TABLE branches;
-- SHOW CREATE TABLE main;
-- If report_location_ownership is already listed, inspect its complete DDL and
-- stop for review rather than rerunning the CREATE TABLE candidate.
-- Ownership cannot be inferred from metadata or raw counts. Confirm source
-- identity and earliest verified history with owner before any backfill.
