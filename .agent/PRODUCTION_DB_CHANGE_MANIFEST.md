# ClamoTag Report V2 — production database change manifest

Owner instruction (2026-12-30 IST): prefer reuse of existing database tables and indexes; keep a release-specific account of every new table, existing table structure/index change, data migration/configuration effect, execution order, backup, validation, rollback, and required production approvals. Maintain this manifest with every subsequent report batch. Do not treat an empty list as permission to create speculative tables.

**Current status: local isolated REPORT_002 table creation confirmed by owner; empty mapping count verified. Production review-only.** Production database: `rfid` (owner reported). Isolated local schema: `rfid` on the owner's XAMPP workstation (owner explicitly confirmed local isolated development copy and backup ready, local migration/testing authorized; current schema metadata and datasource pending). Production `rfid` is a different environment. Earlier `test` schema setup abandoned; do not overwrite it. This is not production migration authorization or deployment sign-off.

## 1. Schema delta as of report feature 4bd4145

| ID | Object | Change | Status |
|---|---|---|---|
| REPORT_002 | `report_location_ownership` | One new additive table, InnoDB, utf8mb4_unicode_ci, reviewed ID/label/timestamp types, primary key location_master_id, unique key (source_client_code, source_location), scope index (tenant_id, company_id, branch_id, location_master_id), config_active check | Owner-confirmed creation on isolated local rfid; zero mappings; complete post-DDL shape and production metadata still unverified |
| Existing schema | All existing tables | No ALTER TABLE, column addition/removal/rename, index addition/removal, table replacement, DROP/TRUNCATE | None required by implemented Batch 01/02A/02B/02C source |

Candidate file: `.agent/migrations/REPORT_002_ownership_candidate.sql`. Read-only schema preflight: `.agent/migrations/REPORT_002_preflight_read_only.sql`. Follow the reviewed SQL exactly after environment approval; do not run automatically on app startup. If the proposed table already exists or metadata differs, stop and reconcile rather than overwriting or skipping it.

### Why one new table rather than changing existing tables?

Reuse existing `client_location_master` stable identity and `client_location_tower_master` dynamic tower definitions. The separate report ownership table is only the missing tenant/company/branch and verified history mapping for a unique raw source identity. Existing masters are shared with legacy modules and must not change their semantics; the raw `main` records do not contain reliable company/branch IDs. The new table isolates verified report authorization without adding columns to or rewriting shared/raw tables. Do not create a new table for every report. Additional normalized rollup schema, if needed for dynamic towers or scoped history, needs documented proof that current rollups cannot safely represent the approved counts, query/EXPLAIN review, and owner approval before adding to this manifest.

## 2. Existing data tables and approved application behavior

These are not DDL or bulk SQL migrations. Existing data changes are possible only as part of explicitly approved scoped configuration operations after testing and release approval; do not issue ad hoc production UPDATE/INSERTs.

| Existing table | Current report usage and possible data effects |
|---|---|
| `client_location_master` | Reuse exact existing client/location row. Insert a new row only when an authorized Master Admin or Tenant Super Admin confirms a genuinely new source location; current code does not rename or update existing master rows during ownership assignment. |
| `client_location_tower_master` | Reuse existing tower configuration; add a new tower row or change is_active and updated_at using authorized UI when enabled. No deletion, renaming, fixed A-E replacement or automatic data updates. |
| `tenants`, `companies`, `branches` | Read/validate current active hierarchy and IDs. No hierarchy migration/structural change. |
| `main` | Read existing RFID source events. No new columns, inserts, updates, deletions or copying application data to another table as part of this release candidate. |
| `performance_daily`, `report_daily_summary`, other existing rollups | Existing reporting/scheduled behavior continues. Batch 02B corrects explicit-client producer input but does not repair previously stored rollups. No unconditional production rebuild, delete, backfill or index change. Any approved reconciliation/rebuild must be a separate versioned plan. |
| `audit_logs` | Reuse existing audit mechanism for configuration operations. No schema change. |
| Assessment tables and other protected module tables | Frozen, no report migration/mutation. |

New ownership rows must be entered by an authorized operator with verified exact source client/location, company, branch, and earliest confirmed business date. The system must never infer ownership or assign historical records based on display names. Unknown/unmapped/conflicting history is withheld, not mapped to a default tenant/company. Configuration writer defaults disabled (`report.location-config.writes-enabled=false`). Enable only for approved isolated or released environment with correct role and validated legacy-reader cutover; no direct production SQL backfill.

## 3. Isolated test and release gates

1. Owner confirmed local XAMPP `rfid` is an isolated development copy with backup ready. Verify its metadata and actual backend datasource; do not use empty `test` or any shared/mirrored database. Existing startup schedulers can perform database writes. Use a separate test connection and prevent email delivery; no DB or login/Assessment source rewrite.
2. Perform only the read-only preflight; check MariaDB/MySQL version, table/column presence, engine, signed BIGINT IDs, collations, source length and unique keys, date/time fields, session/server timezone and relevant indexes. If schemas differ, revise the candidate instead of applying it blindly.
3. Review independent backup/restore procedure and obtain explicit approval for isolated-only DDL. Apply only the approved versioned table creation to the isolated DB, confirm schema afterwards, then use designated test accounts/verified source configuration to test ownership scope, role denial, dynamic towers, historical dates, offline row/count/export parity, pagination and actual query plans/timing. No writes against shared DB.
4. Finish report/dashboard legacy reader isolation, existing rollup reconciliation, Night/designation and common export integration; full regression (including protected Assessment read-only navigation), frontend/backend builds, security and performance evidence. No release while legacy endpoints can bypass scoped access.
5. **Before production:** generate final exact migration ledger against the actual target release SHA, compare production readonly schema with tested migration, include every approved new table, existing table/index/column change, operational configuration/data effect, explicit versioned SQL order and expected outcomes. Arrange maintenance window and restorable backup, rehearse restore in isolation, record expected downtime and rollback plan. Review approval with owner; promote feature -> dev -> staging -> main via reviewed PRs. Production DBA executes approved SQL only; this agent does not execute live DDL/data repair. Keep config writers disabled until release gates complete.
6. **Rollback:** schema DDL may implicitly commit. Preserve prior application version and backup. If rollback required, disable new configuration writes and restore compatible prior application; retain additive table and verified mappings until owner reviews whether safe removal/restore is necessary. Any destructive rollback/restore must be explicitly approved and account for writes after backup; never automatically drop a populated ownership table. Verify previous application and data integrity.

## 4. Change journal

| Batch | Source commit | Database migration delta | Status |
|---|---|---|---|
| 01 | f0d0530 / dec527d | None | Dashboard scoped/global smoke PASS (owner) |
| 02A | 39628e8 | Candidate REPORT_002 only | Build/tests PASS, migration pending |
| 02B | 85c7ad6 | None | 7 targeted tests PASS |
| 02C | 4bd4145 | None | 11 targeted tests PASS; frontend built, runtime/mapping pending |
| 03A | Designation Room source batch | None; REPORT_002 remains sole candidate | Source syntax and portable SQL fixture PASS, owner Maven/frontend and MariaDB runtime pending |
| Production | Not assigned | Final release manifest to be reconciled | Not approved / not executed |

Owner's latest frontend console: Vite production build 14.87s, Vite v7.2.2 dev server ready in 326ms. No database migration, isolated runtime verification, backup restore or production deployment evidence supplied. Actual release changes will be refreshed before promotion.

## 5. Isolated schema preflight checkpoint (owner console)

Read-only REPORT_002 preflight on database `test` returned MariaDB 10.4.32, session time_zone SYSTEM, system time_zone Asia/Calcutta, schema default utf8 / utf8_general_ci. All requested ClamoTag table, column and index metadata queries returned zero rows. At the time this was treated as a blocker. The same filtered query returned zero rows on the populated local rfid schema later confirmed with SHOW FULL TABLES; therefore no conclusion about test table absence is justified by this filtered output alone. test setup was abandoned by owner decision. No table created or modified. Do not apply the ownership candidate to this database before preparing a complete isolated application schema plus synthetic or sanitized designated test records, checking metadata again, confirming datasource isolation, and explicit isolated migration approval. No real customer/Assessment records should be copied into test; do not overwrite an existing test schema. Production rfid remains unmodified by this preflight.


## 6. Local rfid authorization and Designation Room batch (2026-12-30)

Owner explicitly confirmed that local XAMPP `rfid` is an isolated development copy, backup ready, local migration/testing authorized. Use local `rfid` instead of preparing `test`. The direct schema check supersedes the inconclusive filtered preflight (see section 7); actual running backend datasource still needs validation before runtime/configuration testing. No schema execution evidence yet. If the table exists or metadata mismatches, reconcile first. Designation Room source reads existing `main`, hierarchy, location/tower masters, the candidate ownership table and existing designation interval rules. No new table, ALTER, index, data backfill or changes to Assessment. Production migration remains unapproved; one candidate new table only. Database compatibility and EXPLAIN remain pending.


## 7. Local isolated rfid direct schema compatibility checkpoint (2026-12-30)

Owner supplied `SHOW FULL TABLES FROM rfid` and complete native mysql-client `SHOW CREATE TABLE` output for the six relevant existing tables, from explicit 127.0.0.1:3306/database rfid. Required hierarchy, master, main and prior rollup tables present; `report_location_ownership` absent at this checkpoint. MariaDB 10.4.32; SYSTEM/Asia/Calcutta; schema default utf8/utf8_general_ci. Filtered information_schema results were empty despite this evidence; preflight now explicitly includes SHOW FULL TABLES and direct DDL fallback. No assumption about test schema absence from that query.

- Location and tower masters: signed BIGINT primary IDs, utf8mb4_unicode_ci InnoDB, source client_code VARCHAR(50), location VARCHAR(100), tower master VARCHAR(20), source uniqueness constraints exactly (client_code, location) and (client_code, location, tower); active flags/timestamps present.
- tenants/companies/branches: signed BIGINT IDs/parent IDs, utf8mb4_general_ci InnoDB; tenant client_code VARCHAR(50), status/deleted_at, company/branch parent fields present. Main: signed INT sno primary key, DATE, TIME, receipt TIMESTAMP, client_code VARCHAR(100), location VARCHAR(100), tower VARCHAR(10), room VARCHAR(255), employee_no VARCHAR(50), name/designation VARCHAR(100), utf8_unicode_ci InnoDB. Match the candidate's master identity, signed IDs and explicit collation. Existing reader binary comparisons address different collations, not automatic label correction. Source labels exceeding master constraints or raw tower limit must not be truncated/inferred.
- Existing composite indexes on main cover client/date, client/location/date, client/employee/date and other date/employee patterns. Duplicate definitions are visible for (client_code,date,time_from_device) and (client_code,date,employee_no), alongside other overlapping index orderings. Do not add/drop indexes on metadata alone. Actual query plans/timing are still pending, and overlapping indexes are not necessarily equivalent. No new index approved.
- REVIEW RESULT: candidate REPORT_002 compatible with the supplied six table contracts and absent target; owner confirmed isolated backup/authorization. Proceed only on local XAMPP rfid, executing the exact versioned candidate once, then SHOW CREATE TABLE and COUNT(*) of the new mapping table (initially zero). No existing table rewrite, new FK, automatic data assignment, raw backfill, or production change. Actual execution, backend datasource, role tests, mapping accuracy and query plans remain pending. Prior approved local-only writes guard still applies; validate datasource before enabling. Production migration review/approval remains separate.


## 8. Local isolated REPORT_002 migration checkpoint (2026-12-30)

Owner supplied successful SHOW CREATE TABLE rfid.report_location_ownership (phpMyAdmin truncated DDL display) and SELECT COUNT(*) AS mapping_count FROM rfid.report_location_ownership = 0. This verifies the new table exists and is empty in local rfid; does not independently prove the full post-DDL constraint/index declaration or active backend connection. No old-table change, mapping/backfill or production operation requested or evidenced. Candidate creation is not to be repeated. Before runtime, confirm actual local JDBC datasource; startup schedulers may write. Temporarily enable configuration writes only for this isolated test with JVM option -Dreport.location-config.writes-enabled=true; remove it after local tests. Use verified existing source locations and actual company/branch/date; no inferred mapping; leave new tower list empty when existing towers suffice. Full post-DDL shape and production metadata/release approval still required before promotion.


## 9. Dashboard landing and report scope UX

No new DDL, index or data migration. Local ownership table still confirmed empty at last owner evidence. Local-only configuration write switch is distinct from profile/datasource; use explicit isolated run option, remove after checks. Added opt-in owner-confirmed UI mapping smoke for an existing source, no new master/towers or guessed ownership. No live mapping or browser runtime evidence yet (extension unavailable); local runner requires isolated datasource and email disabled. Production unchanged; release gates remain.


## 10. Local mapping runtime and Offline optimization

Owner reported successful verified existing location assignment; existing master/towers reused, dynamic tower choices returned five; no owner/source labels recorded. Offline list timed out; actual backend HTTP/elapsed/plan unknown. No new DDL/index/rollup or raw history change in this batch. List query uses one grouped scan/window count and bounded page plus metadata sentinel; raw main.location collation conversion matches local reviewed utf8_unicode_ci, exact BINARY authorization retained. Confirm same raw column type/collation against target production metadata and review EXPLAIN with current indexes before release. Existing export count guard unchanged. Read-only inventory script lists existing masters/towers and current ownership; no automatic mapping/backfill. Live MariaDB timing and query plan pending. Dashboard-only selection/UI simplification has no DB delta. Production remains untouched.

## 11. Night Report source batch — no additional database migration

The report-only Night reader uses existing main (date/time/client/location/employee/room/designation), tenant/company/branch, client_location_master, report_location_ownership and designation_interval_rules. Existing ownership migration remains the sole approved additive report DDL; no persistent night table, index, ALTER, backfill, automatic mapping, or DB session/server recursion-limit change. Raw history remains read-only. Verify target main TIME precision, source collation/index and designation rules schema, plus ACTUAL/ALL MariaDB query compatibility, recursion-limit behavior and EXPLAIN/performance before production approval. Portable SQLite fixture and Java syntax checks are not production schema verification. Existing local ownership and previous Offline/Designation data-bearing smoke passed; Night runtime pending. Production remains untouched.

## 12. Offline selected-location index reuse (no schema change)
Existing local MariaDB main index `idx_main_client_loc_date` (full ordered prefix client_code, location, date) benchmarked in read-only ANALYZE. Selected location uses this existing hint only after SHOW INDEX confirms all three full-column ordered prefix entries; absent/mismatched key or All locations uses the prior unhinted SQL. No CREATE INDEX, ALTER, new table, data backfill, or persistent setting is requested. Before promotion, review target `SHOW INDEX FROM main` (including index visibility/ignored status where supported), raw collation, representative selected/All execution plans and application read performance, and confirm DB account can inspect its own main index metadata. If index absent, the application uses unhinted path; no automatic schema repair. Any proposed new index requires separate approval, cost/rollback review and isolated validation. Production unchanged; no release authorization.

## 13. Approved dynamic tower payload candidate (2026-12-31)
- Existing table: report_daily_summary. Add only `tower_counts_json LONGTEXT NULL` through `.agent/migrations/REPORT_003_dynamic_tower_payload_candidate.sql`. No new table, new index, main/Assessment alteration or legacy column rewrite. REPORT_002 ownership table and existing location/tower masters reused.
- First run `.agent/migrations/REPORT_003_preflight_read_only.sql` on isolated local rfid. Review actual existing id/client_code/location/employee_id/report_date types, unique grain, indexes/collations and target-column absence/compatibility; stop on mismatch. Confirm backup/restorability and stop local backend/schedulers before separately running candidate. MariaDB DDL implicitly commits; verify exact new column with SHOW COLUMNS and unchanged legacy schema afterward. Do not execute production DDL from this feature branch.
- Payload preparation only via guarded admin API after local tests, default false property; enable temporarily on isolated database only after exact owner-confirmed history, completed day and tower IDs. No automatic history backfill, invented ownership or raw record writes. Legacy rollup replacement can invalidate prepared data; complete durable scheduled producer and freshness validation before cutover.
- Production later: review same metadata, both migrations and current existing mappings, backup and maintenance plan, separately approve additive DDL, measure table alteration cost, run release verification (permissions, scope, actual data and export parity/performance). Rollback application to prior code with switch disabled; nullable column may safely remain unused. Do not drop column or erase payloads without separate explicit approval and backup. No production execution/release authorized.

## 14. REPORT_003 local migration evidence (2026-12-31)
Owner provided successful local preflight (MariaDB 10.4.32, InnoDB daily summary, full unique client/location/employee/day key and lookup/range keys, ownership/tower masters). Local isolated rfid candidate ALTER confirmed by SHOW COLUMNS: tower_counts_json longtext YES default NULL. Do not repeat local DDL. Legacy daily uniqueness uses utf8mb4_general_ci; exact identity mismatch must refuse preparation rather than overwrite or merge case/collation-colliding raw identities. No new table, no new index or raw/backfill DDL. Production column still requires separately reviewed target metadata, backup, maintenance, release approval; no production operation. Focused preparation runner is local-only, opt-in, one verified completed date; scheduler currently replaces recent rows and no durable refresh or release is certified.

## 15. Data-bearing REPORT_003 local payload verification
Owner confirmed one explicitly verified completed day/location with 5 historical towers, 9657 raw punches and 137 existing employee rows; report-only payload preparation wrote 137 rows, DB page 25/137 and second page, wrong-tenant denial 403, export format/count smoke PASS. No private row values or credentials retained. No new DB change associated with opt-in frontend; existing migrations unchanged. Automatic refresh policy still pending approval; never use local prepared rows as a production backfill or infer other history. Production rollout not authorized.
