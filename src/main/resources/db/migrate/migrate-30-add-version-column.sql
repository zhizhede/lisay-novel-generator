-- ============================================================
--  migrate-30-add-version-column.sql
--  为所有继承 BaseAuditEntity 的表加 version 列（MP 乐观锁字段）
--  同步重命名 ai_skill_definition.version / ai_tool_definition.version
--  → cache_version（业务版本号，与乐观锁语义不同）
--
--  适用场景：
--    P3-now（2026-07-26）升级 BaseAuditEntity 从 5 字段到 6 字段
--    业务表需要乐观锁防止并发修改（章节生成 / 大纲编辑 / 状态切换）
--
--  完全 idempotent：
--    - DO block 用 information_schema 检查列是否已存在
--    - 重命名用 IF EXISTS + NOT EXISTS 双重保护
--    - 可重复执行不会报错
--
--  前置：migrate-20-*.sql 已执行（字段命名 + 类型对齐）
--  前置：BaseAuditEntity.java 已升级到 6 字段（含 @Version Integer version）
--
--  执行：psql -d novel_generator -f src/main/resources/db/migrate/migrate-30-add-version-column.sql
-- ============================================================

-- ------------------------------------------------------------
-- §1. 为 15 张表添加 version 列（乐观锁）
-- ------------------------------------------------------------
DO $$
DECLARE
    table_rec RECORD;
    tables_to_add TEXT[] := ARRAY[
        'sys_admin_user',
        'sys_admin_role',
        'sys_admin_user_role',
        'sys_admin_permission',
        'sys_admin_role_permission',
        'sys_client_user',
        'sys_client_role',
        'sys_client_user_role',
        'sys_client_permission',
        'sys_client_role_permission',
        'sys_refresh_token',
        'ai_provider_config',
        'ai_model_config',
        'ai_config_audit_log',
        'ai_knowledge_chunk'
    ];
    tbl TEXT;
BEGIN
    FOREACH tbl IN ARRAY tables_to_add LOOP
        -- 仅当表存在且 version 列不存在时才加（idempotent + 安全）
        IF EXISTS (
            SELECT 1 FROM information_schema.tables
            WHERE table_name = tbl
        ) AND NOT EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_name = tbl AND column_name = 'version'
        ) THEN
            EXECUTE format(
                'ALTER TABLE %I ADD COLUMN version INT NOT NULL DEFAULT 0',
                tbl
            );
            RAISE NOTICE '%.version 列已添加', tbl;
        ELSE
            RAISE NOTICE '%.version 列已存在或表不存在，跳过', tbl;
        END IF;
    END LOOP;
END $$;

-- ------------------------------------------------------------
-- §2. 重命名 ai_skill_definition.version → cache_version
--     业务版本号（缓存失效），与乐观锁字段不同
-- ------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'ai_skill_definition'
          AND column_name = 'version'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'ai_skill_definition'
          AND column_name = 'cache_version'
    ) THEN
        ALTER TABLE ai_skill_definition RENAME COLUMN version TO cache_version;
        RAISE NOTICE 'ai_skill_definition.version → cache_version（业务版本号）';
    ELSE
        RAISE NOTICE 'ai_skill_definition.cache_version 已存在或 version 不存在，跳过重命名';
    END IF;
END $$;

-- ------------------------------------------------------------
-- §3. 重命名 ai_tool_definition.version → cache_version
--     业务版本号（接口签名 hash），与乐观锁字段不同
-- ------------------------------------------------------------
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'ai_tool_definition'
          AND column_name = 'version'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'ai_tool_definition'
          AND column_name = 'cache_version'
    ) THEN
        ALTER TABLE ai_tool_definition RENAME COLUMN version TO cache_version;
        RAISE NOTICE 'ai_tool_definition.version → cache_version（接口签名 hash）';
    ELSE
        RAISE NOTICE 'ai_tool_definition.cache_version 已存在或 version 不存在，跳过重命名';
    END IF;
END $$;

-- ------------------------------------------------------------
-- §4. 完整性自检（注释形式，可手工执行验证）
-- ------------------------------------------------------------
-- 4.1 验证 15 张表都有 version 列：
-- SELECT table_name
-- FROM information_schema.columns
-- WHERE table_name IN (
--     'sys_admin_user','sys_admin_role','sys_admin_user_role','sys_admin_permission','sys_admin_role_permission',
--     'sys_client_user','sys_client_role','sys_client_user_role','sys_client_permission','sys_client_role_permission','sys_refresh_token',
--     'ai_provider_config','ai_model_config','ai_config_audit_log','ai_knowledge_chunk'
-- )
--   AND column_name = 'version'
-- ORDER BY table_name;
-- 预期：15 行

-- 4.2 验证 ai_skill_definition / ai_tool_definition 的 version 已重命名：
-- SELECT table_name, column_name
-- FROM information_schema.columns
-- WHERE table_name IN ('ai_skill_definition','ai_tool_definition')
--   AND column_name IN ('version','cache_version')
-- ORDER BY table_name, column_name;
-- 预期：4 行（每张表 2 列：cache_version 已存在，version 不存在）

-- 4.3 ai_audit_log 不动（独立维护，INSERT ONLY）：
-- SELECT column_name
-- FROM information_schema.columns
-- WHERE table_name = 'ai_audit_log' AND column_name = 'version';
-- 预期：0 行

-- 4.4 检查现有 UPDATE 是否兼容乐观锁：
--    BaseAuditEntity.version 默认 0，MP updateById 会自动追加 WHERE version = ?
--    老数据 version = 0，UPDATE 一次后 version = 1，不影响业务
--    UPDATE 时 affectedRows = 0 → 抛 OptimisticLockerException
--    业务层需要捕获处理（当前 P3 模块需要做）

-- ============================================================
--  变更清单（17 处）：
--    §1 加 version 列：15 张表
--    §2 RENAME COLUMN：ai_skill_definition
--    §3 RENAME COLUMN：ai_tool_definition
--  不动：ai_audit_log（独立维护，INSERT ONLY）
-- ============================================================