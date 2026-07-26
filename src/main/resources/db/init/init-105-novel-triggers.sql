-- ============================================================
--  init-105-novel-triggers.sql
--  P3 小说业务模块 - 18 张 novel_* 表装 update_time 触发器
--
--  trg_set_update_time 函数已在 init-95 定义（DO block CREATE OR REPLACE
--  是幂等的，重复执行不会报错），这里只装触发器到 novel_* 表上。
--
--  不装触发器的表（1 张）：
--    novel_event_log（INSERT ONLY 业务审计日志，无 update_time 字段）
--
--  触发器集中安装（FOREACH）+ idempotent（DROP IF EXISTS 再 CREATE）
--  配合 init-100 CREATE TABLE，必须 init-100 先跑
--
--  执行：psql -d novel_generator -f src/main/resources/db/init/init-105-novel-triggers.sql
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-105 sec 0 ensure trg_set_update_time function exists'; END $$;

-- 触发器函数定义（CREATE OR REPLACE 幂等，复用 init-95 的定义）
CREATE OR REPLACE FUNCTION trg_set_update_time()
RETURNS TRIGGER AS $$
BEGIN
    NEW.update_time = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- sec 1, update_time trigger 集中安装（18 张 novel_* 表 FOREACH）
DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY[
        'novel_project',
        'novel_worldbuilding',
        'novel_world_time',
        'novel_world_location',
        'novel_world_rules',
        'novel_world_organizations',
        'novel_world_power_system',
        'novel_world_races',
        'novel_world_artifacts',
        'novel_character',
        'novel_character_relationship',
        'novel_character_appearance',
        'novel_outline',
        'novel_volume',
        'novel_outline_node',
        'novel_chapter_outline',
        'novel_chapter',
        'novel_chapter_version'
    ] LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS set_update_time ON %I', t);
        EXECUTE format(
            'CREATE TRIGGER set_update_time BEFORE UPDATE ON %I '
            'FOR EACH ROW EXECUTE FUNCTION trg_set_update_time()',
            t
        );
    END LOOP;
END $$;

DO $$ BEGIN RAISE NOTICE 'init-105 触发器集中安装 OK（18 张 novel_* 表）'; END $$;

-- ============================================================
--  19 张 novel_* 表装触发器统计：
--    装触发器（18 张）：novel_project, novel_worldbuilding, novel_world_time,
--                      novel_world_location, novel_world_rules,
--                      novel_world_organizations, novel_world_power_system,
--                      novel_world_races, novel_world_artifacts,
--                      novel_character, novel_character_relationship,
--                      novel_character_appearance, novel_outline, novel_volume,
--                      novel_outline_node, novel_chapter_outline, novel_chapter,
--                      novel_chapter_version
--    不装触发器（1 张）：novel_event_log（INSERT ONLY，无 update_time 字段）
--
--  配合 init-95，全局触发器覆盖：
--    18 张 sys_*/ai_* 表 + 18 张 novel_* 表 = 36 张表
-- ============================================================