-- ============================================================
-- dev-only: DROP ALL 业务表，强制重新走 IDENTITY DDL
-- 仅在 spring.sql.init.mode=always 时执行
-- 配合 spring.sql.init.continue-on-error: true 兼容正式环境
-- 2026-08-16: 雪花 → AUTO_INCREMENT 改造同步引入
-- ============================================================

DO $$
DECLARE
    r RECORD;
BEGIN
    FOR r IN (
        SELECT tablename FROM pg_tables
        WHERE schemaname = 'public'
          AND tablename NOT IN ('flyway_schema_history')  -- 预留：未来上 Flyway 时保留
          AND tablename NOT LIKE 'pg_%'
          AND tablename NOT LIKE 'sql_%'
    ) LOOP
        EXECUTE 'DROP TABLE IF EXISTS public."' || r.tablename || '" CASCADE';
        RAISE NOTICE '[init-00] dropped: %', r.tablename;
    END LOOP;
END $$;