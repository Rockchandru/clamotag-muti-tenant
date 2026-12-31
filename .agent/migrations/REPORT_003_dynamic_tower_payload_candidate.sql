-- REPORT_003 candidate (MariaDB 10.4), one approved additive column.
-- STOP: run REPORT_003_preflight_read_only.sql, review metadata/key/collation,
-- confirm isolated backup, disable email and stop application/schedulers first.
-- Never apply to production until separate release approval.
-- MariaDB DDL auto-commits; verify name/type/NULL before and after.
ALTER TABLE report_daily_summary ADD COLUMN IF NOT EXISTS tower_counts_json LONGTEXT NULL;
SHOW COLUMNS FROM report_daily_summary LIKE 'tower_counts_json';
-- Old rows remain NULL; no backfill, index, table, or existing value change.
