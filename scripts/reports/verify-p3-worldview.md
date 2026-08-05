# verify-p3-worldview Report

- Run time: 2026-08-02 08:56:48
- Total: 35 | PASS: 35 | FAIL: 0

| # | Step | Result | Detail |
|---|------|--------|--------|
| 1 | table_exists_novel_worldbuilding | PASS | regclass=novel_worldbuilding |
| 2 | table_exists_novel_world_time | PASS | regclass=novel_world_time |
| 3 | table_exists_novel_world_location | PASS | regclass=novel_world_location |
| 4 | table_exists_novel_world_rules | PASS | regclass=novel_world_rules |
| 5 | table_exists_novel_world_organizations | PASS | regclass=novel_world_organizations |
| 6 | table_exists_novel_world_power_system | PASS | regclass=novel_world_power_system |
| 7 | table_exists_novel_world_races | PASS | regclass=novel_world_races |
| 8 | table_exists_novel_world_artifacts | PASS | regclass=novel_world_artifacts |
| 9 | base_cols_novel_worldbuilding | PASS | present=['create_time', 'update_time', 'deleted', 'created_by', 'updated_by', 'version'] missing=[] |
| 10 | base_cols_novel_world_time | PASS | present=['create_time', 'update_time', 'deleted', 'created_by', 'updated_by', 'version'] missing=[] |
| 11 | base_cols_novel_world_location | PASS | present=['create_time', 'update_time', 'deleted', 'created_by', 'updated_by', 'version'] missing=[] |
| 12 | base_cols_novel_world_rules | PASS | present=['create_time', 'update_time', 'deleted', 'created_by', 'updated_by', 'version'] missing=[] |
| 13 | base_cols_novel_world_organizations | PASS | present=['create_time', 'update_time', 'deleted', 'created_by', 'updated_by', 'version'] missing=[] |
| 14 | base_cols_novel_world_power_system | PASS | present=['create_time', 'update_time', 'deleted', 'created_by', 'updated_by', 'version'] missing=[] |
| 15 | base_cols_novel_world_races | PASS | present=['create_time', 'update_time', 'deleted', 'created_by', 'updated_by', 'version'] missing=[] |
| 16 | base_cols_novel_world_artifacts | PASS | present=['create_time', 'update_time', 'deleted', 'created_by', 'updated_by', 'version'] missing=[] |
| 17 | partial_unique_worldbuilding | PASS | CREATE UNIQUE INDEX uk_novel_worldbuilding_project_version ON public.novel_worldbuilding USING btree (project_id, version_tag) WHERE (deleted = 0) |
| 18 | gin_idx_novel_world_power_tier_gin | PASS | CREATE INDEX idx_novel_world_power_tier_gin ON public.novel_world_power_system USING gin (tier_definition) |
| 19 | gin_idx_novel_world_races_traits_gin | PASS | CREATE INDEX idx_novel_world_races_traits_gin ON public.novel_world_races USING gin (traits) |
| 20 | gin_idx_novel_world_time_key_events_gin | PASS | CREATE INDEX idx_novel_world_time_key_events_gin ON public.novel_world_time USING gin (key_events) |
| 21 | worldview_triggers_count | PASS | found=8 triggers (expect 8: 1 per world_* table) |
| 22 | trigger_novel_worldbuilding | PASS | triggers=1 (set_update_time BEFORE UPDATE) |
| 23 | trigger_novel_world_time | PASS | triggers=1 (set_update_time BEFORE UPDATE) |
| 24 | trigger_novel_world_location | PASS | triggers=1 (set_update_time BEFORE UPDATE) |
| 25 | trigger_novel_world_rules | PASS | triggers=1 (set_update_time BEFORE UPDATE) |
| 26 | trigger_novel_world_organizations | PASS | triggers=1 (set_update_time BEFORE UPDATE) |
| 27 | trigger_novel_world_power_system | PASS | triggers=1 (set_update_time BEFORE UPDATE) |
| 28 | trigger_novel_world_races | PASS | triggers=1 (set_update_time BEFORE UPDATE) |
| 29 | trigger_novel_world_artifacts | PASS | triggers=1 (set_update_time BEFORE UPDATE) |
| 30 | insert_worldbuilding | PASS | err= |
| 31 | insert_world_time | PASS | err= |
| 32 | select_world_time | PASS | count=1 |
| 33 | update_trigger_works | PASS | old=1785632206 new=1785632207 |
| 34 | soft_delete_filter | PASS | count(deleted=0)=0 |
| 35 | uk_blocks_duplicate | PASS | err=psql:/tmp/_vwv.sql:1: ERROR:  duplicate key value violates unique constraint "uk_novel_worldbuilding_project_version" DETAIL:  Key (project_id, versio |

## Summary

All checks passed.
