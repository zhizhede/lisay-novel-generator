-- ============================================================
--  迁移脚本：P2 DDL-3 auth 域 PK 类型回退
--  详见 ../docs/lisay-govel-generator开发规约.md §1.3 PK 策略
--  详见 ../docs/plans/p2/TODO-p2-now-execution.md §1 P2-DDL-3
--
--  ★★★ 背景：auth 域采用雪花算法（@TableId ASSIGN_ID）作为 PK 生成策略，
--        但 init-20-sys-tables.sql 把 3 张 auth 表（admin_user / client_user /
--        refresh_token）写成了 BIGSERIAL——序列永远不会被消费，相当于浪费。
--        按 §1.3 拆分规约（auth 雪花 / ai AUTO），这 3 张表应回退为 BIGINT。
--  ★★★ 默认场景：已跑过 init-20 / init-30 的现有数据库 ★★★
--  空 DB 跑本脚本无害（IF EXISTS 兜底）
--
--  变更点（3 张 auth 表）：
--    §1. sys_admin_user.id  : BIGSERIAL → BIGINT，DROP DEFAULT，DROP SEQUENCE
--    §2. sys_client_user.id : BIGSERIAL → BIGINT，DROP DEFAULT，DROP SEQUENCE
--    §3. sys_refresh_token.id: BIGSERIAL → BIGINT，DROP DEFAULT，DROP SEQUENCE
--  重复执行安全（IF EXISTS 守卫）
--
--  执行方式：psql -v ON_ERROR_STOP=1 -f migrate-20-auth-pk-revert.sql
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'migrate-20 auth PK revert start'; END $$;

-- §1. sys_admin_user ------------------------------------------------------
DO $r1$ BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'sys_admin_user'
          AND column_name = 'id'
          AND data_type = 'bigint'
          AND column_default LIKE 'nextval%'
    ) THEN
        ALTER TABLE sys_admin_user ALTER COLUMN id DROP DEFAULT;
        ALTER TABLE sys_admin_user ALTER COLUMN id TYPE BIGINT;
        DROP SEQUENCE IF EXISTS sys_admin_user_id_seq CASCADE;
        RAISE NOTICE '§1 sys_admin_user.id reverted to BIGINT';
    ELSE
        RAISE NOTICE '§1 sys_admin_user.id already BIGINT, skipped';
    END IF;
END $r1$;

-- §2. sys_client_user -----------------------------------------------------
DO $r2$ BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'sys_client_user'
          AND column_name = 'id'
          AND data_type = 'bigint'
          AND column_default LIKE 'nextval%'
    ) THEN
        ALTER TABLE sys_client_user ALTER COLUMN id DROP DEFAULT;
        ALTER TABLE sys_client_user ALTER COLUMN id TYPE BIGINT;
        DROP SEQUENCE IF EXISTS sys_client_user_id_seq CASCADE;
        RAISE NOTICE '§2 sys_client_user.id reverted to BIGINT';
    ELSE
        RAISE NOTICE '§2 sys_client_user.id already BIGINT, skipped';
    END IF;
END $r2$;

-- §3. sys_refresh_token ----------------------------------------------------
DO $r3$ BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'sys_refresh_token'
          AND column_name = 'id'
          AND data_type = 'bigint'
          AND column_default LIKE 'nextval%'
    ) THEN
        ALTER TABLE sys_refresh_token ALTER COLUMN id DROP DEFAULT;
        ALTER TABLE sys_refresh_token ALTER COLUMN id TYPE BIGINT;
        DROP SEQUENCE IF EXISTS sys_refresh_token_id_seq CASCADE;
        RAISE NOTICE '§3 sys_refresh_token.id reverted to BIGINT';
    ELSE
        RAISE NOTICE '§3 sys_refresh_token.id already BIGINT, skipped';
    END IF;
END $r3$;

DO $$ BEGIN RAISE NOTICE 'migrate-20 auth PK revert OK (3 tables)'; END $$;