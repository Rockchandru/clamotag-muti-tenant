# ClamoTag Report V2 — production database change manifest

Owner instruction (2026-12-30 IST): prefer reuse of existing database tables and indexes; keep a release-specific account of every new table, existing table structure/index change, data migration/configuration effect, execution order, backup, validation, rollback, and required production approvals. Maintain this manifest with every subsequent report batch. Do not treat an empty list as permission to create speculative tables.

**Current status: review-only.** Production database: `rfid` (owner reported). Isolated local schema: `rfid` on the owner's XAMPP workstation (owner explicitly confirmed local isolated development copy and backup ready, local migration/testing authorized; current schema metadata and datasource pending). Production `rfid` is a different environment. Earlier `test` schema setup abandoned; do not overwrite it. This is not production migration authorization or deployment sign-off.

## 1. Schema delta as of report feature 4bd4145

| ID | Object | Change | Status |
|---|---|---|---|
| REPORT_002 | `report_location_ownership` | One new additive table, InnoDB, utf8mb4_unicode_ci, reviewed ID/label/timestamp types, primary key location_master_id, unique key (source_client_code, source_location), scope index (tenant_id, company_id, branch_id, location_master_id), config_active check | Candidate only; not executed or validated against current test/production metadata |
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

Read-only REPORT_002 preflight on database `test` returned MariaDB 10.4.32, session time_zone SYSTEM, system time_zone Asia/Calcutta, schema default utf8 / utf8_general_ci. All requested ClamoTag table, column and index metadata queries returned zero rows. This establishes that `test` is not a usable copy of the required application schema; it does not establish that every unrelated table is absent or that the running Java app connects to test. No table created or modified. Do not apply the ownership candidate to this database before preparing a complete isolated application schema plus synthetic or sanitized designated test records, checking metadata again, confirming datasource isolation, and explicit isolated migration approval. No real customer/Assessment records should be copied into test; do not overwrite an existing test schema. Production rfid remains unmodified by this preflight.


## 6. Local rfid authorization and Designation Room batch (2026-12-30)

Owner explicitly confirmed that local XAMPP `rfid` is an isolated development copy, backup ready, local migration/testing authorized. Use local `rfid` instead of preparing `test`. Required next gate: verify read-only preflight against local `rfid` and active datasource before candidate DDL; no schema execution evidence yet. If the table exists or metadata mismatches, reconcile first. Designation Room source reads existing `main`, hierarchy, location/tower masters, the candidate ownership table and existing designation interval rules. No new table, ALTER, index, data backfill or changes to Assessment. Production migration remains unapproved; one candidate new table only. Database compatibility and EXPLAIN remain pending.
