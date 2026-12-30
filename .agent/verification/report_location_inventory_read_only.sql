-- Read-only local inventory. Replace the value below with the selected tenant's actual client code.
-- Existing masters are shown directly; no raw main scan, DDL, mutation or inferred ownership.
SET @report_client_code = 'REPLACE_WITH_CLIENT_CODE';
SELECT m.id AS location_id, m.location AS source_location, m.is_active AS location_active,
       CASE WHEN o.location_master_id IS NULL THEN 'UNMAPPED'
            WHEN c.id IS NULL OR b.id IS NULL OR n.id IS NULL
                 OR NOT (BINARY o.source_client_code = BINARY m.client_code)
                 OR NOT (BINARY o.source_location = BINARY m.location)
                 OR NOT (BINARY o.source_client_code = BINARY n.client_code)
                 THEN 'REVIEW'
            WHEN o.config_active = 1 AND m.is_active = 1 THEN 'ACTIVE'
            ELSE 'INACTIVE' END AS mapping_status,
       c.company_name, b.branch_name, o.verified_from,
       (SELECT GROUP_CONCAT(t.tower ORDER BY t.tower SEPARATOR ', ')
          FROM client_location_tower_master t
          WHERE t.client_code = m.client_code AND t.location = m.location
            AND BINARY t.client_code = BINARY m.client_code AND BINARY t.location = BINARY m.location
            AND t.is_active = 1) AS active_towers
FROM client_location_master m
LEFT JOIN report_location_ownership o ON o.location_master_id = m.id
LEFT JOIN tenants n ON n.id = o.tenant_id AND n.status = 'ACTIVE' AND n.deleted_at IS NULL
LEFT JOIN companies c ON c.id = o.company_id AND c.tenant_id = n.id
                     AND c.status = 'ACTIVE' AND c.deleted_at IS NULL
LEFT JOIN branches b ON b.id = o.branch_id AND b.tenant_id = n.id AND b.company_id = c.id
                    AND b.status = 'ACTIVE' AND b.deleted_at IS NULL
WHERE m.client_code = @report_client_code AND BINARY m.client_code = BINARY @report_client_code
ORDER BY m.location, m.id;
