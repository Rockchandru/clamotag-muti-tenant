-- Local isolated backup only. Wrapper sets exact source and date session variables.
-- Metadata and aggregate counts only. No employee identifiers/payload contents.
SELECT DATABASE() AS schema_name,
       CASE WHEN @clientCode IS NULL OR @sourceLocation IS NULL OR @businessDate IS NULL
            THEN 'STOP: missing parameters' ELSE 'READY' END AS diagnostic_status;

WITH scoped AS (
  SELECT r.id, r.computed_at, CASE WHEN JSON_VALID(r.tower_counts_json)=1
                    THEN r.tower_counts_json ELSE NULL END AS payload,
         o.tenant_id, o.company_id, o.branch_id, o.location_master_id
  FROM report_location_ownership o
  JOIN client_location_master m ON m.id=o.location_master_id
     AND BINARY m.client_code=BINARY o.source_client_code
     AND BINARY m.location=BINARY o.source_location
  JOIN tenants t ON t.id=o.tenant_id
     AND BINARY t.client_code=BINARY o.source_client_code
     AND t.status='ACTIVE' AND t.deleted_at IS NULL
  JOIN companies c ON c.id=o.company_id AND c.tenant_id=t.id
     AND c.status='ACTIVE' AND c.deleted_at IS NULL
  JOIN branches b ON b.id=o.branch_id AND b.company_id=c.id AND b.tenant_id=t.id
     AND b.status='ACTIVE' AND b.deleted_at IS NULL
  JOIN report_daily_summary r ON r.client_code=CONVERT(@clientCode USING utf8mb4) COLLATE utf8mb4_general_ci
     AND r.location=CONVERT(@sourceLocation USING utf8mb4) COLLATE utf8mb4_general_ci
     AND BINARY r.client_code=BINARY o.source_client_code
     AND BINARY r.location=BINARY o.source_location
  WHERE @clientCode IS NOT NULL AND @sourceLocation IS NOT NULL AND @businessDate IS NOT NULL
    AND BINARY o.source_client_code=BINARY @clientCode
    AND BINARY o.source_location=BINARY @sourceLocation
    AND o.verified_from<=@businessDate AND r.report_date=@businessDate
), decoded AS (
  SELECT id,computed_at,
       JSON_UNQUOTE(JSON_EXTRACT(payload,'$.batch')) AS batch_key,
       JSON_UNQUOTE(JSON_EXTRACT(payload,'$.preparedAt')) AS prepared_at,
       CAST(JSON_UNQUOTE(JSON_EXTRACT(payload,'$.employeeCount')) AS SIGNED) AS declared_count,
       CASE WHEN JSON_UNQUOTE(JSON_EXTRACT(payload,'$.version'))='1'
              AND JSON_UNQUOTE(JSON_EXTRACT(payload,'$.tenantId'))=CAST(tenant_id AS CHAR)
              AND JSON_UNQUOTE(JSON_EXTRACT(payload,'$.companyId'))=CAST(company_id AS CHAR)
              AND JSON_UNQUOTE(JSON_EXTRACT(payload,'$.branchId'))=CAST(branch_id AS CHAR)
              AND JSON_UNQUOTE(JSON_EXTRACT(payload,'$.locationId'))=CAST(location_master_id AS CHAR)
              AND JSON_UNQUOTE(JSON_EXTRACT(payload,'$.date'))=CAST(@businessDate AS CHAR)
              AND JSON_TYPE(JSON_EXTRACT(payload,'$.batch'))='STRING'
              AND JSON_TYPE(JSON_EXTRACT(payload,'$.towerCounts'))='OBJECT'
              THEN 1 ELSE 0 END AS eligible
  FROM scoped
)
SELECT COUNT(*) AS daily_rows, COALESCE(SUM(eligible),0) AS eligible_payload_rows,
       COUNT(DISTINCT batch_key) AS batch_count, MIN(declared_count) AS min_declared_count,
       MAX(declared_count) AS max_declared_count, MIN(id) AS min_daily_row_id,
       MAX(id) AS max_daily_row_id, MAX(computed_at) AS latest_legacy_refresh,
       MAX(prepared_at) AS latest_payload_refresh_utc
FROM decoded;
