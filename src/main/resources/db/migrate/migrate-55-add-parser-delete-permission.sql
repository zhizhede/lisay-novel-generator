-- ============================================================
--  migrate-55-add-parser-delete-permission.sql
--  P4 业务 - 小说解析：新增 novel:parser:delete 权限码
--
--  背景：
--    - init-355 早期版本只注入了 6 条权限码（start/get/stream/review/confirm/list）
--    - 用户反馈：删除任务按钮无效（前端仅前端隐藏，未调后端）
--    - 新增 DELETE /api/client/parser/{jobId} 端点（仅 COMPLETED/FAILED 可删）
--    - 需要新增 novel:parser:delete 权限码（id=717）并绑定到 4 个角色
--
--  Idempotent: ON CONFLICT DO NOTHING；可重复执行。
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'migrate-55 小说解析 delete 权限码 start'; END $$;

-- ------------------------------------------------------------
-- §1 client 权限码（id=717）
-- ------------------------------------------------------------
INSERT INTO sys_client_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    (717, 'novel:parser:delete',  '删除解析任务',    1, NOW(), NOW(), 0, '软删除解析任务（仅 COMPLETED/FAILED 可删，释放同名文件唯一约束）')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- §2 admin 权限码（id=717）
-- ------------------------------------------------------------
INSERT INTO sys_admin_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    (717, 'novel:parser:delete',  '管理员视角：删除解析任务',    1, NOW(), NOW(), 0, '软删除任意用户的解析任务（仅 COMPLETED/FAILED 可删）')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- §3 client 角色绑定（USER id=1 / VIP id=2 各 1 条）
-- ------------------------------------------------------------
INSERT INTO sys_client_role_permission (id, role_id, permission_id, status, create_time, update_time, deleted)
VALUES
    (700117, 1, 717, 1, NOW(), NOW(), 0),
    (700217, 2, 717, 1, NOW(), NOW(), 0)
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------
-- §4 admin 角色绑定（SUPER_ADMIN id=1 / ADMIN id=2 各 1 条）
-- ------------------------------------------------------------
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, status, create_time, update_time, deleted)
VALUES
    (710117, 1, 717, 1, NOW(), NOW(), 0),
    (710217, 2, 717, 1, NOW(), NOW(), 0)
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------
-- §5 验证输出
-- ------------------------------------------------------------
DO $$
DECLARE
    client_count INTEGER;
    admin_count INTEGER;
    client_bind_count INTEGER;
    admin_bind_count INTEGER;
BEGIN
    SELECT COUNT(*) INTO client_count
    FROM sys_client_permission
    WHERE code LIKE 'novel:parser:%' AND deleted = 0;

    SELECT COUNT(*) INTO admin_count
    FROM sys_admin_permission
    WHERE code LIKE 'novel:parser:%' AND deleted = 0;

    SELECT COUNT(*) INTO client_bind_count
    FROM sys_client_role_permission rp
    JOIN sys_client_permission p ON p.id = rp.permission_id
    WHERE p.code LIKE 'novel:parser:%' AND rp.deleted = 0;

    SELECT COUNT(*) INTO admin_bind_count
    FROM sys_admin_role_permission rp
    JOIN sys_admin_permission p ON p.id = rp.permission_id
    WHERE p.code LIKE 'novel:parser:%' AND rp.deleted = 0;

    RAISE NOTICE 'migrate-55 小说解析 delete 权限码 OK';
    RAISE NOTICE '  client permission codes: % (期望 7)', client_count;
    RAISE NOTICE '  admin  permission codes: % (期望 7)', admin_count;
    RAISE NOTICE '  client role bindings:   % (期望 14)', client_bind_count;
    RAISE NOTICE '  admin  role bindings:   % (期望 14)', admin_bind_count;
END $$;
