-- REVIEW ONLY — DO NOT EXECUTE on live/shared rfid.
-- Candidate additive DDL, MariaDB 10.4.32.
-- Verify IDs/signedness, InnoDB and source/master collation with
-- REPORT_002_preflight_read_only.sql on an isolated backup before approval.
-- Supplied schema snapshot confirms signed BIGINT master IDs and utf8mb4_unicode_ci
-- on both master tables. Set it explicitly; verify the current isolated DB first.
-- Raw main is utf8/utf8_unicode_ci; report ownership comparisons use exact labels.
-- No backfill, raw data alteration, legacy table alteration or automatic runner.
-- No IF NOT EXISTS: existing incompatible table must stop migration.
CREATE TABLE report_location_ownership (
    location_master_id BIGINT NOT NULL,
    tenant_id BIGINT NOT NULL,
    company_id BIGINT NOT NULL,
    branch_id BIGINT NOT NULL,
    source_client_code VARCHAR(50) NOT NULL,
    source_location VARCHAR(100) NOT NULL,
    verified_from DATE NOT NULL,
    config_active TINYINT(1) NOT NULL DEFAULT 1,
    verified_by BIGINT NOT NULL,
    updated_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (location_master_id),
    UNIQUE KEY uq_report_owner_source (source_client_code, source_location),
    KEY ix_report_owner_scope (tenant_id, company_id, branch_id, location_master_id),
    CONSTRAINT ck_report_owner_active CHECK (config_active IN (0, 1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Rollback review: MariaDB DDL implicitly commits. Do not DROP a populated
-- mapping or a table referenced by application code. Use the approved backup
-- and rollback plan after checking that no verified mapping will be lost.
