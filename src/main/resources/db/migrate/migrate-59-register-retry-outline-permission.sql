-- ============================================================
--  migrate-59: register retry-outline permission
--  P4 业务 - 新增"以章节为单位重试章纲"权限码（前端重试按钮）
--
--  范围：
--    1 条 novel:parser:retry-outline 权限码（id=718）
--    + client 段 2 角色 × 1 = 2 条角色绑定 (id=700118 / 700218)
--    + admin  段 2 角色 × 1 = 2 条角色绑定 (id=710118 / 710218)
--
--  触发场景：
--    章节解析失败（outline_status=3）时，前端 ParseProgress.vue 章节列表
--    显示"重试"按钮，点击调用 POST /api/client/parser/{jobId}/chapters/{chapterId}/retry-outline
--
--  绑定策略：与 init-355 一致，admin (SUPER_ADMIN / ADMIN) + client (USER / VIP) 全开放。
--
--  Idempotent: ON CONFLICT DO NOTHING；可重复执行。
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'migrate-59 章节重试权限码 start'; END $$;

-- ------------------------------------------------------------
-- §1 client 权限码（1 条，id=718）
-- ------------------------------------------------------------
INSERT INTO sys_client_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    (718, 'novel:parser:retry-outline', '单章重试章纲', 1, NOW(), NOW(), 0,
     '以章节为单位重试章纲生成（仅 outline_status=3 可触发；异步执行；通过 SSE chapter_retry 事件回推）')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- §2 admin 权限码（1 条，id=718）
-- ------------------------------------------------------------
INSERT INTO sys_admin_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    (718, 'novel:parser:retry-outline', '单章重试章纲', 1, NOW(), NOW(), 0,
     '管理员视角：以章节为单位重试章纲生成（异步）')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- §3 角色绑定（client 段：USER / VIP 各加 1 条）
-- ------------------------------------------------------------
INSERT INTO sys_client_role_permission (id, role_id, permission_id, status, create_time, update_time, deleted)
VALUES
    (700118, 1, 718, 1, NOW(), NOW(), 0),  -- USER
    (700218, 2, 718, 1, NOW(), NOW(), 0)   -- VIP
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------
-- §4 角色绑定（admin 段：SUPER_ADMIN / ADMIN 各加 1 条）
-- ------------------------------------------------------------
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, status, create_time, update_time, deleted)
VALUES
    (710118, 1, 718, 1, NOW(), NOW(), 0),  -- SUPER_ADMIN
    (710218, 2, 718, 1, NOW(), NOW(), 0)   -- ADMIN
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
    WHERE code = 'novel:parser:retry-outline' AND deleted = 0;

    SELECT COUNT(*) INTO admin_count
    FROM sys_admin_permission
    WHERE code = 'novel:parser:retry-outline' AND deleted = 0;

    SELECT COUNT(*) INTO client_bind_count
    FROM sys_client_role_permission rp
    JOIN sys_client_permission p ON p.id = rp.permission_id
    WHERE p.code = 'novel:parser:retry-outline' AND rp.deleted = 0;

    SELECT COUNT(*) INTO admin_bind_count
    FROM sys_admin_role_permission rp
    JOIN sys_admin_permission p ON p.id = rp.permission_id
    WHERE p.code = 'novel:parser:retry-outline' AND rp.deleted = 0;

    RAISE NOTICE 'migrate-59 章节重试权限码 OK';
    RAISE NOTICE '  client permission codes: % (期望 1)', client_count;
    RAISE NOTICE '  admin  permission codes: % (期望 1)', admin_count;
    RAISE NOTICE '  client role bindings:   % (期望 2)', client_bind_count;
    RAISE NOTICE '  admin  role bindings:   % (期望 2)', admin_bind_count;
END $$;