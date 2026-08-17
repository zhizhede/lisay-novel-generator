-- ============================================================
--  migrate-66-align-shared-sys-audit-bigint.sql
--  修复共享 sys_* 表 created_by/updated_by 类型与 BaseAuditEntity(Long) 不一致
--  并清理历史写入的 'system' 字符串值
--
--  ⚠️  背景（2026-08-17 启动报错排查）：
--      migrate-25 把 5 张共享表（sys_user / sys_role / sys_permission /
--      sys_user_role / sys_role_permission）的 created_by/updated_by 建成了
--      VARCHAR(64)，与 BaseAuditEntity.createdBy/updatedBy（Long，javadoc 明确
--      "与 sys_* 表 BIGINT 对齐"）不一致；
--      migrate-64/65 又向 sys_permission / sys_role_permission 写入了字面量
--      'system'。应用启动时 ClientDataInitializer.syncSharedRolePermissionBindings()
--      读 sys_permission，MyBatis LongTypeHandler.getLong() 碰到 'system' 抛
--      PSQLException: 不良的类型值 long : system → Application run failed。
--
--  本脚本（幂等，可重复执行）：
--    §1 清理 5 张表 created_by/updated_by 中的非数字值（'system' 等 → NULL）
--    §2 把 5 张表 created_by/updated_by 从 VARCHAR(64) 收敛为 BIGINT
--        （仅当列仍是 varchar 时才 ALTER，已 BIGINT 则跳过）
--
--  执行：
--    psql -d novel_generator -f src/main/resources/db/migrate/migrate-66-align-shared-sys-audit-bigint.sql
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'migrate-66 共享表审计列 BIGINT 对齐 start'; END $$;

-- ===========================================================
-- §1 清理非数字审计值：'system' → NULL
--    只清纯非数字串，纯数字串 / NULL 保持不动
-- ===========================================================
DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY['sys_user', 'sys_role', 'sys_permission', 'sys_user_role', 'sys_role_permission']
    LOOP
        EXECUTE format(
            'UPDATE %I SET created_by = NULL WHERE created_by IS NOT NULL AND created_by !~ ''^[0-9]+$''',
            t);
        EXECUTE format(
            'UPDATE %I SET updated_by = NULL WHERE updated_by IS NOT NULL AND updated_by !~ ''^[0-9]+$''',
            t);
        RAISE NOTICE '§1 已清理 % 的非数字 created_by/updated_by', t;
    END LOOP;
END $$;

-- ===========================================================
-- §2 列类型 VARCHAR(64) → BIGINT（与 BaseAuditEntity.Long 对齐）
--    已 BIGINT 的列跳过；空串 / 非数字串已在 §1 处理为 NULL
-- ===========================================================
DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY['sys_user', 'sys_role', 'sys_permission', 'sys_user_role', 'sys_role_permission']
    LOOP
        IF EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = current_schema()
              AND table_name = t
              AND column_name = 'created_by'
              AND data_type = 'character varying'
        ) THEN
            EXECUTE format(
                'ALTER TABLE %I ALTER COLUMN created_by TYPE BIGINT USING NULLIF(created_by, '''')::bigint',
                t);
        END IF;
        IF EXISTS (
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = current_schema()
              AND table_name = t
              AND column_name = 'updated_by'
              AND data_type = 'character varying'
        ) THEN
            EXECUTE format(
                'ALTER TABLE %I ALTER COLUMN updated_by TYPE BIGINT USING NULLIF(updated_by, '''')::bigint',
                t);
        END IF;
        RAISE NOTICE '§2 已对齐 % 的 created_by/updated_by 为 BIGINT', t;
    END LOOP;
END $$;

DO $$ BEGIN RAISE NOTICE 'migrate-66 共享表审计列 BIGINT 对齐 OK'; END $$;
