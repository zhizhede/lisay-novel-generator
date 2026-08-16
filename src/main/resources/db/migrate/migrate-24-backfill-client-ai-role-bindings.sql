-- ============================================================
--  migrate-24-backfill-client-ai-role-bindings.sql
--  给 USER / VIP 角色补全 11 个 ai:* 权限绑定
--
--  适用：
--    1. 已跑过 init-81 但漏绑（init-81 老版本的 generate_series(513, 521) 漏 522/523）
--    2. 已跑过 migrate-23 但 role-permission 绑定没完全迁移
--    3. ClientDataInitializer 没启动 / 启动后被中止 / 启动但 DB 已经有 ai:client-*
--       导致它"以 code 查权限"查不到 ai:* 而跳过绑定
--    4. 测试环境反复初始化，绑定状态混乱
--
--  完全 idempotent：
--    - 先 SELECT 已存在绑定排除
--    - ON CONFLICT (role_id, permission_id) 防御
--
--  配套（务必先跑）：
--    - migrate-23-rename-client-ai-permissions.sql
--      （把 ai:client-* 软删，把 ai:* 插入；否则 §1 的 SELECT 查不到 ai:* 权限码）
--
--  执行：
--    psql -d novel_generator -f src/main/resources/db/migrate/migrate-24-backfill-client-ai-role-bindings.sql
--
--  回滚（手动）：
--    DELETE FROM sys_client_role_permission
--    WHERE permission_id BETWEEN 513 AND 523
--      AND role_id IN (1, 2)
--      AND id BETWEEN 7000 AND 7999;
-- ============================================================

BEGIN;

-- ============================================================
-- §1. 用 code 字符串找 11 个 ai:* 权限码的 id
-- ============================================================
DO $$
DECLARE
    perm_record RECORD;
    role_id_val BIGINT;
    existing_count INT;
    inserted_count INT := 0;
BEGIN
    FOR perm_record IN
        SELECT id, code FROM sys_client_permission
        WHERE deleted = 0
          AND code IN (
            'ai:provider:list',   'ai:provider:create',
            'ai:provider:update', 'ai:provider:delete',
            'ai:provider:toggle', 'ai:provider:test',
            'ai:model:list',      'ai:model:create',
            'ai:model:update',    'ai:model:delete',
            'ai:model:toggle',    'ai:model:test'
          )
        ORDER BY id
    LOOP
        -- 遍历 USER (1) 和 VIP (2)
        FOREACH role_id_val IN ARRAY ARRAY[1, 2]
        LOOP
            -- 检查是否已绑定（避免重复）
            SELECT COUNT(*) INTO existing_count
            FROM sys_client_role_permission
            WHERE role_id = role_id_val
              AND permission_id = perm_record.id
              AND deleted = 0;

            IF existing_count = 0 THEN
                INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time, update_time, deleted, created_by, updated_by)
                VALUES (
                    -- id 用 (perm_id + role_id * 1000 + 8000) 偏移，避免撞 init-81 的 i+5000
                    perm_record.id + role_id_val * 1000 + 8000,
                    role_id_val,
                    perm_record.id,
                    NOW(),
                    NOW(),
                    0,
                    NULL,
                    NULL
                )
                ON CONFLICT (role_id, permission_id) WHERE deleted = 0 DO NOTHING;
                inserted_count := inserted_count + 1;
                RAISE NOTICE '绑定 role_id=% perm_id=% (code=%)', role_id_val, perm_record.id, perm_record.code;
            END IF;
        END LOOP;
    END LOOP;

    RAISE NOTICE 'migrate-24 完成：插入 % 条新绑定', inserted_count;
END $$;

COMMIT;

-- ============================================================
--  自检（跑完上面再跑这两段确认）
-- ============================================================
--
-- 1) USER 角色绑定的 ai:* 应 11 个
-- SELECT COUNT(*) AS user_ai_count
-- FROM sys_client_role_permission rp
-- JOIN sys_client_role r ON r.id = rp.role_id AND r.deleted = 0
-- JOIN sys_client_permission p ON p.id = rp.permission_id AND p.deleted = 0
-- WHERE r.code = 'USER' AND rp.deleted = 0
--   AND (p.code LIKE 'ai:provider:%' OR p.code LIKE 'ai:model:%');
--   预期：11
--
-- 2) 详细列表
-- SELECT p.code
-- FROM sys_client_role_permission rp
-- JOIN sys_client_role r ON r.id = rp.role_id AND r.deleted = 0
-- JOIN sys_client_permission p ON p.id = rp.permission_id AND p.deleted = 0
-- WHERE r.code = 'USER' AND rp.deleted = 0
--   AND (p.code LIKE 'ai:provider:%' OR p.code LIKE 'ai:model:%')
-- ORDER BY p.code;
--   预期：ai:model:create / ai:model:delete / ai:model:list / ai:model:test
--         ai:model:toggle / ai:model:update
--         ai:provider:create / ai:provider:delete / ai:provider:list
--         ai:provider:test / ai:provider:toggle / ai:provider:update
-- ============================================================