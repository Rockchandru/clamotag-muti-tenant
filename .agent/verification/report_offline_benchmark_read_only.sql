-- LOCAL isolated backup only. Executes read-only SELECTs via MariaDB ANALYZE (not ANALYZE TABLE).
-- Fill the three placeholder inputs for the already verified location; never commit values.
-- No source records returned; outputs plans, actual row estimates and elapsed times.
-- Four runs in one snapshot; baseline repeated to expose cache/order effects.
-- Existing index name verified by owner SHOW CREATE TABLE. No index creation or persistent changes.
SET SESSION max_statement_time = 45;
SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ;
START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY;
SET @clientCode = CONVERT('' USING utf8) COLLATE utf8_unicode_ci;
SET @sourceLocation = CONVERT('' USING utf8) COLLATE utf8_unicode_ci;
SET @fromDate = NULL; -- enter the same date used for the 9s Offline report test
SET @toDate = @fromDate;
SET @companyId = NULL;
SET @branchId = NULL;
SET @towerId = NULL;
SET @roomSearch = '';
SET @start = CAST(@fromDate AS DATETIME);
SET @end = DATE_ADD(CAST(@toDate AS DATETIME), INTERVAL 1 DAY);
SET @limit = 25;
SET @offset = 0;
SET @tenantId = (SELECT IF(COUNT(*) = 1, MIN(id), NULL)
  FROM tenants WHERE BINARY client_code = BINARY @clientCode
    AND status = 'ACTIVE' AND deleted_at IS NULL);
SET @locationId = (SELECT IF(COUNT(*) = 1, MIN(m.id), NULL)
  FROM report_location_ownership o
  JOIN client_location_master m ON m.id = o.location_master_id
    AND BINARY m.client_code = BINARY o.source_client_code
    AND BINARY m.location = BINARY o.source_location
  WHERE o.tenant_id = @tenantId
    AND BINARY o.source_client_code = BINARY @clientCode
    AND BINARY o.source_location = BINARY @sourceLocation
    AND o.verified_from <= @toDate);
SET @historyFrom = (SELECT verified_from FROM report_location_ownership WHERE location_master_id = @locationId AND tenant_id = @tenantId);
SELECT CASE WHEN @tenantId IS NULL OR @locationId IS NULL OR @fromDate IS NULL OR @historyFrom IS NULL
  THEN 'STOP: fill valid verified local inputs' ELSE 'READY: one verified location' END AS diagnostic_status;

SELECT 'A1 prior baseline / optimizer' AS benchmark_variant;
SET @benchStart = NOW(6);
ANALYZE
WITH permitted AS (
            
            SELECT m.id AS location_id, m.location, o.source_client_code, o.verified_from
            
            FROM report_location_ownership o
            JOIN client_location_master m ON m.id = o.location_master_id
                 AND BINARY m.client_code = BINARY o.source_client_code
                 AND BINARY m.location = BINARY o.source_location
            JOIN tenants n ON n.id = o.tenant_id
                 AND BINARY n.client_code = BINARY o.source_client_code
                 AND n.status = 'ACTIVE' AND n.deleted_at IS NULL
            JOIN companies c ON c.id = o.company_id AND c.tenant_id = n.id
                 AND c.status = 'ACTIVE' AND c.deleted_at IS NULL
            JOIN branches b ON b.id = o.branch_id AND b.tenant_id = n.id
                 AND b.company_id = c.id AND b.status = 'ACTIVE' AND b.deleted_at IS NULL
            
            WHERE o.tenant_id = @tenantId
              AND BINARY o.source_client_code = BINARY @clientCode
              AND (@companyId IS NULL OR o.company_id = @companyId)
              AND (@branchId IS NULL OR o.branch_id = @branchId)
            
              AND o.verified_from <= @toDate
              AND (@locationId IS NULL OR m.id = @locationId)
             AND @locationId IS NOT NULL
 AND @fromDate IS NOT NULL AND @toDate IS NOT NULL

            ), rooms AS (
                SELECT p.location_id,
                       MIN(p.location) AS location,
                       MIN(COALESCE(e.tower, '')) AS tower,
                       MIN(e.room_number) AS room_number,
                       MAX(CASE WHEN e.time_of_sheet_update >= @start
                                THEN 1 ELSE 0 END) AS reported,
                       MAX(CASE WHEN e.time_of_sheet_update < @start
                                 AND TIME_TO_SEC(e.time_from_device) BETWEEN 0 AND 86399
                                 AND TIMESTAMP(e.date, e.time_from_device) < @start
                                THEN TIMESTAMP(e.date, e.time_from_device)
                                ELSE NULL END) AS last_punch
                FROM permitted p
                JOIN main e ON e.client_code = CONVERT(@clientCode USING utf8) COLLATE utf8_unicode_ci
                           AND BINARY e.client_code = BINARY p.source_client_code
                           AND e.location = CONVERT(p.location USING utf8) COLLATE utf8_unicode_ci
                           AND BINARY e.location = BINARY p.location
                WHERE e.date >= p.verified_from AND e.date <= @toDate
                  AND e.time_of_sheet_update < @end
                  AND e.room_number IS NOT NULL AND TRIM(e.room_number) <> ''
                  AND (@roomSearch = '' OR LOCATE(@roomSearch, e.room_number) > 0)
                  AND (@towerId IS NULL OR EXISTS (
                       SELECT 1 FROM client_location_tower_master t
                       WHERE t.id = @towerId
                         AND BINARY t.client_code = BINARY p.source_client_code
                         AND BINARY t.location = BINARY p.location
                         AND BINARY t.tower = BINARY e.tower
                  ))
                GROUP BY p.location_id, BINARY COALESCE(e.tower, ''), BINARY e.room_number
            )
            
            , ranked AS (
                SELECT location_id, location, tower, room_number, last_punch, reported,
                       COUNT(*) OVER () AS total_rooms,
                       SUM(reported) OVER () AS reported_rooms,
                       COUNT(*) OVER () - SUM(reported) OVER () AS offline_rooms,
                       ROW_NUMBER() OVER (ORDER BY reported, location, location_id,
                                                    BINARY tower, BINARY room_number) AS row_no
                FROM rooms
            )
            SELECT location_id, location, tower, room_number, last_punch, reported,
                   total_rooms, reported_rooms, offline_rooms, row_no
            FROM ranked
            WHERE row_no = 1 OR (reported = 0 AND row_no > @offset AND row_no <= @offset + @limit)
            ORDER BY row_no;
SELECT 'A1 prior baseline / optimizer' AS benchmark_variant, ROUND(TIMESTAMPDIFF(MICROSECOND,@benchStart,NOW(6))/1000, 1) AS elapsed_ms;

SELECT 'B bound location and history / optimizer' AS benchmark_variant;
SET @benchStart = NOW(6);
ANALYZE
WITH permitted AS (
            
            SELECT m.id AS location_id, m.location, o.source_client_code, o.verified_from
            
            FROM report_location_ownership o
            JOIN client_location_master m ON m.id = o.location_master_id
                 AND BINARY m.client_code = BINARY o.source_client_code
                 AND BINARY m.location = BINARY o.source_location
            JOIN tenants n ON n.id = o.tenant_id
                 AND BINARY n.client_code = BINARY o.source_client_code
                 AND n.status = 'ACTIVE' AND n.deleted_at IS NULL
            JOIN companies c ON c.id = o.company_id AND c.tenant_id = n.id
                 AND c.status = 'ACTIVE' AND c.deleted_at IS NULL
            JOIN branches b ON b.id = o.branch_id AND b.tenant_id = n.id
                 AND b.company_id = c.id AND b.status = 'ACTIVE' AND b.deleted_at IS NULL
            
            WHERE o.tenant_id = @tenantId
              AND BINARY o.source_client_code = BINARY @clientCode
              AND (@companyId IS NULL OR o.company_id = @companyId)
              AND (@branchId IS NULL OR o.branch_id = @branchId)
            
              AND o.verified_from <= @toDate
              AND (@locationId IS NULL OR m.id = @locationId)
             AND @locationId IS NOT NULL
 AND @fromDate IS NOT NULL AND @toDate IS NOT NULL

            ), rooms AS (
                SELECT p.location_id,
                       MIN(p.location) AS location,
                       MIN(COALESCE(e.tower, '')) AS tower,
                       MIN(e.room_number) AS room_number,
                       MAX(CASE WHEN e.time_of_sheet_update >= @start
                                THEN 1 ELSE 0 END) AS reported,
                       MAX(CASE WHEN e.time_of_sheet_update < @start
                                 AND TIME_TO_SEC(e.time_from_device) BETWEEN 0 AND 86399
                                 AND TIMESTAMP(e.date, e.time_from_device) < @start
                                THEN TIMESTAMP(e.date, e.time_from_device)
                                ELSE NULL END) AS last_punch
                FROM permitted p
                JOIN main e ON e.client_code = CONVERT(@clientCode USING utf8) COLLATE utf8_unicode_ci
                           AND BINARY e.client_code = BINARY p.source_client_code
                           AND e.location = CONVERT(p.location USING utf8) COLLATE utf8_unicode_ci
                           AND BINARY e.location = BINARY p.location
                WHERE e.date >= p.verified_from AND e.date <= @toDate
                  AND (@locationId IS NULL OR (
                       e.location = CONVERT(@sourceLocation USING utf8) COLLATE utf8_unicode_ci
                       AND e.date >= @historyFrom))
                  AND e.time_of_sheet_update < @end
                  AND e.room_number IS NOT NULL AND TRIM(e.room_number) <> ''
                  AND (@roomSearch = '' OR LOCATE(@roomSearch, e.room_number) > 0)
                  AND (@towerId IS NULL OR EXISTS (
                       SELECT 1 FROM client_location_tower_master t
                       WHERE t.id = @towerId
                         AND BINARY t.client_code = BINARY p.source_client_code
                         AND BINARY t.location = BINARY p.location
                         AND BINARY t.tower = BINARY e.tower
                  ))
                GROUP BY p.location_id, BINARY COALESCE(e.tower, ''), BINARY e.room_number
            )
            
            , ranked AS (
                SELECT location_id, location, tower, room_number, last_punch, reported,
                       COUNT(*) OVER () AS total_rooms,
                       SUM(reported) OVER () AS reported_rooms,
                       COUNT(*) OVER () - SUM(reported) OVER () AS offline_rooms,
                       ROW_NUMBER() OVER (ORDER BY reported, location, location_id,
                                                    BINARY tower, BINARY room_number) AS row_no
                FROM rooms
            )
            SELECT location_id, location, tower, room_number, last_punch, reported,
                   total_rooms, reported_rooms, offline_rooms, row_no
            FROM ranked
            WHERE row_no = 1 OR (reported = 0 AND row_no > @offset AND row_no <= @offset + @limit)
            ORDER BY row_no;
SELECT 'B bound location and history / optimizer' AS benchmark_variant, ROUND(TIMESTAMPDIFF(MICROSECOND,@benchStart,NOW(6))/1000, 1) AS elapsed_ms;

SELECT 'C bound location and history / existing composite index' AS benchmark_variant;
SET @benchStart = NOW(6);
ANALYZE
WITH permitted AS (
            
            SELECT m.id AS location_id, m.location, o.source_client_code, o.verified_from
            
            FROM report_location_ownership o
            JOIN client_location_master m ON m.id = o.location_master_id
                 AND BINARY m.client_code = BINARY o.source_client_code
                 AND BINARY m.location = BINARY o.source_location
            JOIN tenants n ON n.id = o.tenant_id
                 AND BINARY n.client_code = BINARY o.source_client_code
                 AND n.status = 'ACTIVE' AND n.deleted_at IS NULL
            JOIN companies c ON c.id = o.company_id AND c.tenant_id = n.id
                 AND c.status = 'ACTIVE' AND c.deleted_at IS NULL
            JOIN branches b ON b.id = o.branch_id AND b.tenant_id = n.id
                 AND b.company_id = c.id AND b.status = 'ACTIVE' AND b.deleted_at IS NULL
            
            WHERE o.tenant_id = @tenantId
              AND BINARY o.source_client_code = BINARY @clientCode
              AND (@companyId IS NULL OR o.company_id = @companyId)
              AND (@branchId IS NULL OR o.branch_id = @branchId)
            
              AND o.verified_from <= @toDate
              AND (@locationId IS NULL OR m.id = @locationId)
             AND @locationId IS NOT NULL
 AND @fromDate IS NOT NULL AND @toDate IS NOT NULL

            ), rooms AS (
                SELECT p.location_id,
                       MIN(p.location) AS location,
                       MIN(COALESCE(e.tower, '')) AS tower,
                       MIN(e.room_number) AS room_number,
                       MAX(CASE WHEN e.time_of_sheet_update >= @start
                                THEN 1 ELSE 0 END) AS reported,
                       MAX(CASE WHEN e.time_of_sheet_update < @start
                                 AND TIME_TO_SEC(e.time_from_device) BETWEEN 0 AND 86399
                                 AND TIMESTAMP(e.date, e.time_from_device) < @start
                                THEN TIMESTAMP(e.date, e.time_from_device)
                                ELSE NULL END) AS last_punch
                FROM permitted p
                JOIN main e FORCE INDEX (idx_main_client_loc_date) ON e.client_code = CONVERT(@clientCode USING utf8) COLLATE utf8_unicode_ci
                           AND BINARY e.client_code = BINARY p.source_client_code
                           AND e.location = CONVERT(p.location USING utf8) COLLATE utf8_unicode_ci
                           AND BINARY e.location = BINARY p.location
                WHERE e.date >= p.verified_from AND e.date <= @toDate
                  AND (@locationId IS NULL OR (
                       e.location = CONVERT(@sourceLocation USING utf8) COLLATE utf8_unicode_ci
                       AND e.date >= @historyFrom))
                  AND e.time_of_sheet_update < @end
                  AND e.room_number IS NOT NULL AND TRIM(e.room_number) <> ''
                  AND (@roomSearch = '' OR LOCATE(@roomSearch, e.room_number) > 0)
                  AND (@towerId IS NULL OR EXISTS (
                       SELECT 1 FROM client_location_tower_master t
                       WHERE t.id = @towerId
                         AND BINARY t.client_code = BINARY p.source_client_code
                         AND BINARY t.location = BINARY p.location
                         AND BINARY t.tower = BINARY e.tower
                  ))
                GROUP BY p.location_id, BINARY COALESCE(e.tower, ''), BINARY e.room_number
            )
            
            , ranked AS (
                SELECT location_id, location, tower, room_number, last_punch, reported,
                       COUNT(*) OVER () AS total_rooms,
                       SUM(reported) OVER () AS reported_rooms,
                       COUNT(*) OVER () - SUM(reported) OVER () AS offline_rooms,
                       ROW_NUMBER() OVER (ORDER BY reported, location, location_id,
                                                    BINARY tower, BINARY room_number) AS row_no
                FROM rooms
            )
            SELECT location_id, location, tower, room_number, last_punch, reported,
                   total_rooms, reported_rooms, offline_rooms, row_no
            FROM ranked
            WHERE row_no = 1 OR (reported = 0 AND row_no > @offset AND row_no <= @offset + @limit)
            ORDER BY row_no;
SELECT 'C bound location and history / existing composite index' AS benchmark_variant, ROUND(TIMESTAMPDIFF(MICROSECOND,@benchStart,NOW(6))/1000, 1) AS elapsed_ms;

SELECT 'A2 prior baseline / warmed' AS benchmark_variant;
SET @benchStart = NOW(6);
ANALYZE
WITH permitted AS (
            
            SELECT m.id AS location_id, m.location, o.source_client_code, o.verified_from
            
            FROM report_location_ownership o
            JOIN client_location_master m ON m.id = o.location_master_id
                 AND BINARY m.client_code = BINARY o.source_client_code
                 AND BINARY m.location = BINARY o.source_location
            JOIN tenants n ON n.id = o.tenant_id
                 AND BINARY n.client_code = BINARY o.source_client_code
                 AND n.status = 'ACTIVE' AND n.deleted_at IS NULL
            JOIN companies c ON c.id = o.company_id AND c.tenant_id = n.id
                 AND c.status = 'ACTIVE' AND c.deleted_at IS NULL
            JOIN branches b ON b.id = o.branch_id AND b.tenant_id = n.id
                 AND b.company_id = c.id AND b.status = 'ACTIVE' AND b.deleted_at IS NULL
            
            WHERE o.tenant_id = @tenantId
              AND BINARY o.source_client_code = BINARY @clientCode
              AND (@companyId IS NULL OR o.company_id = @companyId)
              AND (@branchId IS NULL OR o.branch_id = @branchId)
            
              AND o.verified_from <= @toDate
              AND (@locationId IS NULL OR m.id = @locationId)
             AND @locationId IS NOT NULL
 AND @fromDate IS NOT NULL AND @toDate IS NOT NULL

            ), rooms AS (
                SELECT p.location_id,
                       MIN(p.location) AS location,
                       MIN(COALESCE(e.tower, '')) AS tower,
                       MIN(e.room_number) AS room_number,
                       MAX(CASE WHEN e.time_of_sheet_update >= @start
                                THEN 1 ELSE 0 END) AS reported,
                       MAX(CASE WHEN e.time_of_sheet_update < @start
                                 AND TIME_TO_SEC(e.time_from_device) BETWEEN 0 AND 86399
                                 AND TIMESTAMP(e.date, e.time_from_device) < @start
                                THEN TIMESTAMP(e.date, e.time_from_device)
                                ELSE NULL END) AS last_punch
                FROM permitted p
                JOIN main e ON e.client_code = CONVERT(@clientCode USING utf8) COLLATE utf8_unicode_ci
                           AND BINARY e.client_code = BINARY p.source_client_code
                           AND e.location = CONVERT(p.location USING utf8) COLLATE utf8_unicode_ci
                           AND BINARY e.location = BINARY p.location
                WHERE e.date >= p.verified_from AND e.date <= @toDate
                  AND e.time_of_sheet_update < @end
                  AND e.room_number IS NOT NULL AND TRIM(e.room_number) <> ''
                  AND (@roomSearch = '' OR LOCATE(@roomSearch, e.room_number) > 0)
                  AND (@towerId IS NULL OR EXISTS (
                       SELECT 1 FROM client_location_tower_master t
                       WHERE t.id = @towerId
                         AND BINARY t.client_code = BINARY p.source_client_code
                         AND BINARY t.location = BINARY p.location
                         AND BINARY t.tower = BINARY e.tower
                  ))
                GROUP BY p.location_id, BINARY COALESCE(e.tower, ''), BINARY e.room_number
            )
            
            , ranked AS (
                SELECT location_id, location, tower, room_number, last_punch, reported,
                       COUNT(*) OVER () AS total_rooms,
                       SUM(reported) OVER () AS reported_rooms,
                       COUNT(*) OVER () - SUM(reported) OVER () AS offline_rooms,
                       ROW_NUMBER() OVER (ORDER BY reported, location, location_id,
                                                    BINARY tower, BINARY room_number) AS row_no
                FROM rooms
            )
            SELECT location_id, location, tower, room_number, last_punch, reported,
                   total_rooms, reported_rooms, offline_rooms, row_no
            FROM ranked
            WHERE row_no = 1 OR (reported = 0 AND row_no > @offset AND row_no <= @offset + @limit)
            ORDER BY row_no;
SELECT 'A2 prior baseline / warmed' AS benchmark_variant, ROUND(TIMESTAMPDIFF(MICROSECOND,@benchStart,NOW(6))/1000, 1) AS elapsed_ms;

ROLLBACK;
