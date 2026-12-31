-- LOCAL isolated rfid backup only; read-only, metadata only.
SELECT DATABASE() AS schema_name, VERSION() AS engine_version;
SHOW CREATE TABLE report_daily_summary;
SHOW INDEX FROM report_daily_summary;
SHOW COLUMNS FROM report_daily_summary LIKE 'tower_counts_json';
SHOW CREATE TABLE report_location_ownership;
SHOW CREATE TABLE client_location_tower_master;
