# db/migrate/ scripts index

| # | File                            | Key Content                                                                 | Safe for empty DB |
|---|---------------------------------|-----------------------------------------------------------------------------|-------------------|
| 1 | migrate-10-soft-delete.sql      | unifies soft-delete standard: ALTER TABLE 4 ai_* tables add deleted/status + trigger | YES (FOREACH + EXCEPTION) |

## Notes

- migrate-10 is IDEMPOTENT for non-empty DB (ALTER TABLE IF NOT EXISTS column).
- migrate-10 is NOOP for empty DB (every FOREACH iteration hits EXCEPTION WHEN undefined_table THEN RAISE NOTICE).
- Run after init-95 (triggers centralized). Or run after seed-* if you only need data.