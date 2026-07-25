-- ============================================================
--  迁移脚本：从 P2 初版 DDL 升级到符合 DEVELOPMENT-STANDARDS 规范的 DDL
--  详见 ../docs/plans/p2/0010-soft-delete-standard.md
--  详见 ../docs/DEVELOPMENT-STANDARDS.md（§1 数据库表规范）
--  详见 ../docs/plans/p2/SCRIPTS.md
--
--  ★★★ 默认场景：已跑过 init-1 / init-2 的现有数据库 ★★★
--  空 DB 跑本脚本无害（IF NOT EXISTS / IF EXISTS 兜底）
--
--  变更点（4 张 P2 表）：
--    §1. 加 deleted 列（如果还没加）
--    §2. 加 status SMALLINT 列（如果还没加）
--    §3. 改字段名 created_at → create_time, updated_at → update_time
--    §4. 迁移 ai_skill_definition status='DRAFT' → status=0
--    §5. 加 update_time 自动刷新触发器（BEFORE UPDATE）
--    §6. ai_tool_definition 删除冗余 enabled 字段（如有）
--  重复执行安全（IF NOT EXISTS / DROP IF EXISTS / IF EXISTS 守卫）
--
--  执行方式：psql -v ON_ERROR_STOP=1 -f migrate-1-统一软删除规范.sql
-- ============================================================

-- §1. 加 deleted 列（4 张表，空 DB 安全：FOREACH + EXCEPTION 守卫）---
DO $$ BEGIN RAISE NOTICE 'migrate-1 §1 加 deleted 列 开始'; END $$;

DO $m1$
DECLARE
    tbl TEXT;
BEGIN
    FOREACH tbl IN ARRAY ARRAY[
        'ai_skill_definition',
        'ai_tool_definition',
        'ai_audit_log',
        'ai_config_audit_log'
    ] LOOP
        BEGIN
            EXECUTE format(
                'ALTER TABLE %I ADD COLUMN IF NOT EXISTS deleted SMALLINT NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1))',
                tbl
            );
            RAISE NOTICE 'migrate-1 §1 加 deleted ✓ %', tbl;
        EXCEPTION WHEN undefined_table THEN
            RAISE NOTICE 'migrate-1 §1 跳过：% 不存在（空 DB）', tbl;
        END;
    END LOOP;
END $m1$;

-- §2. 加 status SMALLINT 列（4 张表，空 DB 安全：FOREACH + EXCEPTION 守卫）---
-- 已用新 DDL 建表的，status SMALLINT 已存在，ADD COLUMN IF NOT EXISTS 自动跳过
DO $$ BEGIN RAISE NOTICE 'migrate-1 §2 加 status SMALLINT 列 开始'; END $$;

DO $m2$
DECLARE
    tbl TEXT;
BEGIN
    FOREACH tbl IN ARRAY ARRAY[
        'ai_skill_definition',
        'ai_tool_definition',
        'ai_audit_log',
        'ai_config_audit_log'
    ] LOOP
        BEGIN
            EXECUTE format(
                'ALTER TABLE %I ADD COLUMN IF NOT EXISTS status SMALLINT NOT NULL DEFAULT 1 CHECK (status IN (0, 1))',
                tbl
            );
            RAISE NOTICE 'migrate-1 §2 加 status ✓ %', tbl;
        EXCEPTION WHEN undefined_table THEN
            RAISE NOTICE 'migrate-1 §2 跳过：% 不存在（空 DB）', tbl;
        END;
    END LOOP;
END $m2$;

-- §3. 改字段名 created_at → create_time, updated_at → update_time---
DO $$ BEGIN RAISE NOTICE 'migrate-1 §3 改字段名 开始'; END $$;

DO $rename_columns$
BEGIN
    -- ai_skill_definition
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='ai_skill_definition' AND column_name='created_at') THEN
        ALTER TABLE ai_skill_definition RENAME COLUMN created_at TO create_time;
        RAISE NOTICE 'ai_skill_definition.created_at → create_time';
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='ai_skill_definition' AND column_name='updated_at') THEN
        ALTER TABLE ai_skill_definition RENAME COLUMN updated_at TO update_time;
        RAISE NOTICE 'ai_skill_definition.updated_at → update_time';
    END IF;

    -- ai_tool_definition
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='ai_tool_definition' AND column_name='created_at') THEN
        ALTER TABLE ai_tool_definition RENAME COLUMN created_at TO create_time;
        RAISE NOTICE 'ai_tool_definition.created_at → create_time';
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='ai_tool_definition' AND column_name='updated_at') THEN
        ALTER TABLE ai_tool_definition RENAME COLUMN updated_at TO update_time;
        RAISE NOTICE 'ai_tool_definition.updated_at → update_time';
    END IF;

    -- ai_audit_log（如果当前是 TIMESTAMP 类型需先改 TIMESTAMPTZ）
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='ai_audit_log' AND column_name='invoked_at' AND data_type='timestamp without time zone') THEN
        ALTER TABLE ai_audit_log ALTER COLUMN invoked_at TYPE TIMESTAMPTZ USING invoked_at AT TIME ZONE 'UTC';
        RAISE NOTICE 'ai_audit_log.invoked_at 类型 → TIMESTAMPTZ';
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='ai_audit_log' AND column_name='created_at') THEN
        ALTER TABLE ai_audit_log RENAME COLUMN created_at TO create_time;
        RAISE NOTICE 'ai_audit_log.created_at → create_time';
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='ai_audit_log' AND column_name='updated_at') THEN
        ALTER TABLE ai_audit_log RENAME COLUMN updated_at TO update_time;
        RAISE NOTICE 'ai_audit_log.updated_at → update_time';
    END IF;
    -- ai_audit_log 标准 4 字段补齐（如果当前缺）
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='ai_audit_log' AND column_name='create_time') THEN
        ALTER TABLE ai_audit_log ADD COLUMN create_time TIMESTAMPTZ NOT NULL DEFAULT NOW();
        RAISE NOTICE 'ai_audit_log.create_time 新增';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='ai_audit_log' AND column_name='update_time') THEN
        ALTER TABLE ai_audit_log ADD COLUMN update_time TIMESTAMPTZ NOT NULL DEFAULT NOW();
        RAISE NOTICE 'ai_audit_log.update_time 新增';
    END IF;

    -- ai_config_audit_log 标准 4 字段补齐（如果当前缺）
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='ai_config_audit_log' AND column_name='create_time') THEN
        ALTER TABLE ai_config_audit_log ADD COLUMN create_time TIMESTAMPTZ NOT NULL DEFAULT NOW();
        RAISE NOTICE 'ai_config_audit_log.create_time 新增';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name='ai_config_audit_log' AND column_name='update_time') THEN
        ALTER TABLE ai_config_audit_log ADD COLUMN update_time TIMESTAMPTZ NOT NULL DEFAULT NOW();
        RAISE NOTICE 'ai_config_audit_log.update_time 新增';
    END IF;
END $rename_columns$;

-- §4. 迁移 ai_skill_definition 旧 status VARCHAR 值 → SMALLINT---
DO $$ BEGIN RAISE NOTICE 'migrate-1 §4 迁移旧 status 值 开始'; END $$;

-- 检测 ai_skill_definition.status 当前类型
DO $migrate_status$
DECLARE
    col_type TEXT;
    draft_count INTEGER;
    disabled_count INTEGER;
BEGIN
    SELECT data_type INTO col_type
      FROM information_schema.columns
     WHERE table_name='ai_skill_definition' AND column_name='status';

    IF col_type = 'character varying' THEN
        -- 旧 VARCHAR 列：DRAFT → 0, DISABLED → 0, ACTIVE → 1
        SELECT COUNT(*) INTO draft_count    FROM ai_skill_definition WHERE status = 'DRAFT';
        SELECT COUNT(*) INTO disabled_count FROM ai_skill_definition WHERE status = 'DISABLED';
        UPDATE ai_skill_definition SET status = '0' WHERE status = 'DRAFT';
        UPDATE ai_skill_definition SET status = '0' WHERE status = 'DISABLED';
        UPDATE ai_skill_definition SET status = '1' WHERE status = 'ACTIVE';
        RAISE NOTICE 'ai_skill_definition.status 迁移：% DRAFT + % DISABLED → 0，其余 ACTIVE → 1', draft_count, disabled_count;

        -- 删 VARCHAR CHECK 约束（如果有）
        ALTER TABLE ai_skill_definition DROP CONSTRAINT IF EXISTS ai_skill_status_chk;

        -- 改类型
        ALTER TABLE ai_skill_definition ALTER COLUMN status TYPE SMALLINT USING status::SMALLINT;

        -- 加新 SMALLINT CHECK
        ALTER TABLE ai_skill_definition ADD CONSTRAINT ai_skill_status_chk CHECK (status IN (0, 1));
        RAISE NOTICE 'ai_skill_definition.status 类型 → SMALLINT';
    ELSE
        RAISE NOTICE 'ai_skill_definition.status 已是 SMALLINT，跳过';
    END IF;

    -- ai_tool_definition 同上
    SELECT data_type INTO col_type
      FROM information_schema.columns
     WHERE table_name='ai_tool_definition' AND column_name='status';

    IF col_type = 'character varying' THEN
        UPDATE ai_tool_definition SET status = '0' WHERE status = 'DISABLED';
        UPDATE ai_tool_definition SET status = '1' WHERE status = 'ACTIVE';
        ALTER TABLE ai_tool_definition DROP CONSTRAINT IF EXISTS ai_tool_status_chk;
        ALTER TABLE ai_tool_definition ALTER COLUMN status TYPE SMALLINT USING status::SMALLINT;
        ALTER TABLE ai_tool_definition ADD CONSTRAINT ai_tool_status_chk CHECK (status IN (0, 1));
        RAISE NOTICE 'ai_tool_definition.status 类型 → SMALLINT';
    ELSE
        RAISE NOTICE 'ai_tool_definition.status 已是 SMALLINT，跳过';
    END IF;
END $migrate_status$;

-- §5. 加 update_time 自动刷新触发器（空 DB 安全：FOREACH + EXCEPTION 守卫）---
DO $$ BEGIN RAISE NOTICE 'migrate-1 §5 加 update_time 触发器 开始'; END $$;

-- 通用触发器函数（4 张表共用，CREATE OR REPLACE 幂等，不依赖表存在性）
CREATE OR REPLACE FUNCTION trg_set_update_time()
RETURNS TRIGGER AS $$
BEGIN
    NEW.update_time = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- 给 4 张表加触发器（FOREACH + EXCEPTION 守卫：表不存在则 RAISE NOTICE 跳过，不致死脚本）
DO $m5$
DECLARE
    tbl TEXT;
BEGIN
    FOREACH tbl IN ARRAY ARRAY[
        'ai_skill_definition',
        'ai_tool_definition',
        'ai_audit_log',
        'ai_config_audit_log'
    ] LOOP
        BEGIN
            EXECUTE format('DROP TRIGGER IF EXISTS set_update_time ON %I', tbl);
            EXECUTE format(
                'CREATE TRIGGER set_update_time BEFORE UPDATE ON %I '
                'FOR EACH ROW EXECUTE FUNCTION trg_set_update_time()',
                tbl
            );
            RAISE NOTICE 'migrate-1 §5 触发器装 ✓ %', tbl;
        EXCEPTION WHEN undefined_table THEN
            RAISE NOTICE 'migrate-1 §5 跳过：% 不存在（空 DB）', tbl;
        END;
    END LOOP;
END $m5$;

-- §6. ai_tool_definition 删除冗余 enabled 字段---
DO $$ BEGIN RAISE NOTICE 'migrate-1 §6 删除冗余 enabled 字段 开始'; END $$;

ALTER TABLE ai_tool_definition DROP COLUMN IF EXISTS enabled;

-- §7. 验证---
DO $$ BEGIN RAISE NOTICE 'migrate-1 §7 验证 开始'; END $$;

-- A. 4 张表都应有 deleted + status + create_time + update_time 4 字段
SELECT table_name,
       bool_and(column_name IN ('deleted','status','create_time','update_time')) AS all_4_fields
  FROM information_schema.columns
 WHERE table_schema='public'
   AND table_name IN ('ai_skill_definition','ai_tool_definition','ai_audit_log','ai_config_audit_log')
   AND column_name IN ('deleted','status','create_time','update_time')
 GROUP BY table_name
 ORDER BY table_name;
-- 期望：4 行 all_4_fields=t

-- B. 触发器是否都装上
SELECT event_object_table, trigger_name
  FROM information_schema.triggers
 WHERE event_object_schema='public'
   AND event_object_table IN ('ai_skill_definition','ai_tool_definition','ai_audit_log','ai_config_audit_log')
   AND trigger_name = 'set_update_time'
 ORDER BY event_object_table;
-- 期望：4 行

-- C. status 类型全部 SMALLINT
SELECT table_name, column_name, data_type
  FROM information_schema.columns
 WHERE table_schema='public'
   AND table_name IN ('ai_skill_definition','ai_tool_definition','ai_audit_log','ai_config_audit_log')
   AND column_name = 'status'
 ORDER BY table_name;
-- 期望：data_type 全部 = smallint

-- D. ai_audit_log.invoked_at 全部 TIMESTAMPTZ
SELECT table_name, column_name, data_type
  FROM information_schema.columns
 WHERE table_schema='public'
   AND table_name = 'ai_audit_log' AND column_name = 'invoked_at';
-- 期望：data_type = timestamp with time zone

DO $$ BEGIN RAISE NOTICE 'migrate-1 全部完成 ✓'; END $$;