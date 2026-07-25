# db/init/ scripts index (by execution order)

| #  | File                              | Key Content                                              | Expected NOTICE heartbeat              |
|----|-----------------------------------|----------------------------------------------------------|----------------------------------------|
| 1  | init-10-extensions.sql            | pgvector + pg_trgm                                       | `init-10 extensions OK`                |
| 2  | init-20-sys-tables.sql            | 11 sys_* tables (5 admin + 5 client + 1 refresh_token)   | `init-20 sys_* 11 tables OK`           |
| 3  | init-30-sys-dict.sql              | 5 roles + 23 permissions (14 admin + 9 client)           | `init-30 dict data OK`                 |
| 4  | init-40-sys-bindings.sql          | role-permission + 4 sample accounts                      | `init-40 bindings OK`                  |
| 5  | init-60-ai-meta-tables.sql        | 4 P1 ai_* tables (skill/tool/knowledge/audit) + v_ai_health | `init-60 AI meta tables OK`         |
| 6  | init-70-ai-config-tables.sql      | 3 P2 ai_* tables (provider/model/config_audit)           | `init-70 AI config tables OK`          |
| 7  | init-80-ai-permissions.sql        | 12 AI permissions (501-512) + role bindings              | `init-80 AI permissions OK`            |
| 8  | init-90-ai-skill-seed.sql         | 3 default AI skills (outline/chapter/polish)             | `init-90 AI Skill seed OK`             |
| 9  | init-95-ai-triggers.sql           | trg_set_update_time function + 18 triggers + COMMENT     | `init-95 trigger centralized install OK`|

## Dependency chain

```
init-10 -> init-20 -> init-30 -> init-40
                          |          |
                          v          v
init-10 -> init-60 -> init-90    init-80
              |                   |
init-10 -> init-70 -> [seed-10]  init-40 (extends with 501-512)
              |          |
              v          v
         init-95 <- init-95 <- init-95 (single source for 18 triggers)
```

## Failure location

Check NOTICE heartbeat presence:
- Missing init-30 = stuck at init-30 or init-20 -> rerun init-30
- All missing = init-10 failed -> check pgvector requires superuser

## Re-run single file

Must guarantee upstream chain succeeded. e.g.
`psql -v ON_ERROR_STOP=1 -d $DB -f init-80-ai-permissions.sql` requires init-30 + init-40 + init-70.