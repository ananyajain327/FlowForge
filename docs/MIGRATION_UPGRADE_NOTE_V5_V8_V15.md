# Migration Upgrade Note (V5-V8, V15)

## Scope
- `V15__phase12_email_outbox_concurrency.sql`: corrected unique-index drop syntax for MySQL 8.4 compatibility (`DROP INDEX uq_email_dedup`; index name verified against V9 `uq_email_dedup`).
- `V5`-`V8`: kept existing working-tree MySQL-compatible index DDL (`CREATE INDEX ...`) and did **not** restore original `CREATE INDEX IF NOT EXISTS ...` statements.

## Why V5-V8 differ from original committed versions
- Original V5-V8 used `CREATE INDEX IF NOT EXISTS`, which is not supported by MySQL 8.4 for `CREATE INDEX`.
- Fresh MySQL 8.4 installs would fail on V5 before later migrations (including V15/V16) could run.
- The working-tree change is limited to removing `IF NOT EXISTS` from index creation statements; table/column/FK/constraint intent is unchanged.

## Flyway checksum implications (existing databases)
- Any database that already applied original V5-V8 checksums will fail Flyway validation on startup after these file changes (checksum mismatch).
- This includes local/dev databases that previously migrated with the original V5-V8 files.
- A new migration cannot fix this for already-applied historical versions.

## Repair policy (manual only)
- **Do not enable automatic Flyway repair** (`flyway.repair-on-migrate` or equivalent startup auto-repair is prohibited).
- If an existing database must be aligned, perform a **manual, database-specific** Flyway repair only after:
  - confirming the DB is the intended target and has a current backup/snapshot,
  - confirming the only historical diff is the approved V5-V8 index-DDL compatibility change,
  - running `flyway validate`/history review before and after repair.
- Do not run repair against the persistent local H2 DB, secrets stores, or MySQL services as part of normal dev/test runs.

## Verification limits
- Verified on fresh disposable H2 (`application-test.properties`: in-memory H2, MySQL MODE, Flyway enabled) via backend test suite.
- MySQL 8.4 runtime/Flyway execution was **not** verified (MySQL 3307 unavailable; MySQL 3306 not touched).
