# ClamoTag — repository development instructions

Read this file first in every coding session. Then read only relevant sections of `.agent/BASELINE.md`, `.agent/DATABASE_SCHEMA.md` and `.agent/WORK_LOG.md`. For architecture questions use `.agent/APPLICATION_AUDIT.md`; for report work read `.agent/REPORT_MANAGEMENT.md`, `.agent/DB_SOURCE_MAP.md` and relevant `.agent/VERIFICATION_PLAN.md` sections. They are maintained technical context, not a substitute for checking changed source. Do not repeat a full repository audit unless the baseline or architecture changed; refresh only stale parts.

## Non-negotiable scope and safety

- **Assessment System is frozen / read-only.** Do not edit, move, delete, refactor, reformat, rename, regenerate or run write operations against Assessment-owned frontend, backend, APIs, database tables, files, email or scheduler logic. Do not alter its behavior through shared code either. Read-only inspection to establish dependencies is allowed. If a requirement conflicts with this boundary, stop and ask the owner before any change. See the protected inventory in `.agent/BASELINE.md`; it is not exhaustive.
- Only implement requirements explicitly approved by the owner. First document existing behavior, acceptance criteria, UI/API/DB contract, dependencies, risk and design; get design approval. Avoid unrelated fixes and speculative redesign.
- Use existing application layout, module patterns, auth, RBAC, tenant scope, API client, filters, paging, errors, audit and caching. Keep module-specific implementation separate. A small additive shared integration (route/menu or module registration) requires impact review, and must preserve Assessment routes and behavior.
- Never persist secrets: passwords, tokens, JWT keys, database credentials, client data, live dumps, email addresses or generated private files in tracked files, docs, logs, test fixtures or screenshots. Use local environment/configuration and synthetic fixtures. Do not read or expose private generated storage artifacts. The app must remain local unless the owner explicitly approves exposure.
- Never run migrations, DDL, data repair, bulk writes, email sending or destructive tests on a live/shared database. Some report GETs can rebuild and persist missing rollups; use isolated test DB for report queries, not live data. For schema work require an approved versioned migration, backup, isolated test DB, rollback plan and tenant isolation review. Do not use `ddl-auto=update` as a migration strategy. Do not make changes to Assessment tables.
- Do not relax authentication/authorization, trust arbitrary clientCode from the UI, or use master privilege to bypass tenant checks. Enforce server-side tenant/company/branch scope and module permissions for every read/write/export; scope cache keys, background jobs and files too.

## Git and permissions

Repository: Rockchandru/clamotag-muti-tenant. Windows workspace: D:\Final Restructure\Clamatog.
- main = approved production baseline; staging = integration/QA/UAT; dev = development integration.
- New module branches originate from up-to-date dev. Existing feature branches: feature/device-management, feature/report-management, feature/email-management. Do not mix module changes.
- Owner explicitly authorized the agent to commit/push approved Report Management V2 implementation on feature/report-management only. Existing dev permission for setup documentation is separate; do not commit implementation to dev, other feature branches, staging or main without separate authorization. Owner may do feature development locally. For shared setup docs, dev-only commit is permitted. Do not change repository permissions or branch rules automatically.
- Before a write: verify branch, HEAD, clean working tree and remote, inspect diff and protected paths. Never switch away from uncommitted work; never force-push, reset or mass stage unrelated files.
- For approved feature implementation on an authorized feature branch: review changes, targeted tests, then explicit file staging, commit and push. Promote feature -> dev -> staging -> main via reviewed PRs; no direct release/automatic deployment. No merge or deployment until approved, build and runtime verification evidence recorded.
- Common context files on dev must be synchronized into feature branches by the owner or separately authorized merge; do not assume branches inherit later commits.

## Development and verification process

1. Read approved requirement and relevant baseline/working log. Check current branch and changed files since documented baseline.
2. Inspect only affected backend/frontend/DB dependency files; document design, affected paths, migration and acceptance criteria. Flag Assessment dependencies and wait for owner design approval.
3. Implement small reviewed changes on authorized branch. Use Java 17/Spring Boot and React/TS conventions; reuse existing abstractions before introducing new ones.
4. Run focused unit/API/component tests and tenant negative tests on isolated test data. Avoid repeated successful tests when nothing relevant changed. Record exact commands, commit, environment, result and time; never infer/claim unrun tests passed.
5. Run backend compile/test and frontend type-check/build at integration/release checkpoints, or earlier for shared changes. Affected shared security/router/DB/contracts require broader regression including read-only Assessment smoke checks; never exercise Assessment state-changing actions without permission.
6. Review diff, scope, error handling, performance, validation, access control, schema compatibility, secrets and protected-path changes. Update `.agent/WORK_LOG.md` with requirement/design/changed files/test evidence/remaining blockers and baseline deltas. Only then commit/push if authorized.
7. Browser tests: use connected local Browser plugin against localhost:5173 after confirming local accessibility. Test master-admin login without client code, tenant login with a supplied client code, scope switching and module authorization using designated test accounts. Never save/display passwords; do not use real production data, create assessment records or send email. Record observations, not credentials. If inaccessible, report blocked and ask owner to enable connected local browser or run locally.
8. Deployment: staging validation and owner release approval precede production; verify environment separation, backup/rollback, migrations, startup/health and monitoring. No deployment in this setup task.

## Report database release manifest

- Maintain `.agent/PRODUCTION_DB_CHANGE_MANIFEST.md` for every approved report change affecting database schema, indexes, configuration data, backfill/reconciliation or deployment. Prefer existing table/index reuse; justify and obtain approval for each new table or schema change. Before promotion, reconcile the final target release SHA with tested SQL, exact production change list, isolation, backup/restore, rollback and owner approval. No automatic production changes.

## Current focus

Report Management is the active module (`feature/report-management`); Report V2 requirements and Master Admin global performance direction are approved; implementation status and remaining verification gates are in .agent/REPORT_IMPLEMENTATION_STATUS.md. Device and Email feature branches remain separate. Keep the Assessment System intact. Current baseline and limitations are recorded under `.agent/`.
