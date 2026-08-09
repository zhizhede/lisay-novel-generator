-- ============================================================
--  init-355-parser-permissions.sql
--  P4 业务 - 小说解析权限码 + admin/client 双端全开放绑定
--
--  范围：
--    6 条 novel:parser:* 权限码（对应 ClientNovelParseController 6 个端点）
--    - start / get / stream / review / confirm / list
--
--  绑定策略（用户需求：admin 和 client 全开放）：
--    admin 段 711-716（6 条）：
--      - SUPER_ADMIN (role_id=1) 绑 6 条（全权限）
--      - ADMIN      (role_id=2) 绑 6 条（全权限）
--      - AUDITOR    (role_id=3) 不绑（仅做内容 review，无业务操作）
--    client 段 711-716（6 条，独立 ID 空间，与 admin 表 ID 一致仅是巧合）：
--      - USER (role_id=1) 绑 6 条（全权限）
--      - VIP  (role_id=2) 绑 6 条（全权限）
--
--  上下文：
--    - init-350 已创建 5 张 novel_parse_* 表（DDL 已就绪）
--    - ClientNovelParseController 已注册 @RequiresPermission 注解（代码已就绪）
--    - 旧 init-360-parser-permissions.sql 引用了 sys_role/sys_permission 死表，已废弃保留
--    - 本文件替换旧 init-360 的角色，使用项目实际的 sys_admin_*/sys_client_* 表
--
--  Idempotent: ON CONFLICT DO NOTHING；可重复执行。
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-355 小说解析权限码 start'; END $$;

-- ------------------------------------------------------------
-- §1 client 权限码（7 条，id=711-717）
-- ------------------------------------------------------------
INSERT INTO sys_client_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    (711, 'novel:parser:start',   '启动解析',        1, NOW(), NOW(), 0, '上传 TXT 文件并启动解析任务'),
    (712, 'novel:parser:get',     '查询解析详情',    1, NOW(), NOW(), 0, '查询解析任务详情（含切章/人物/章纲进度）'),
    (713, 'novel:parser:stream',  '解析 SSE 订阅',   1, NOW(), NOW(), 0, 'SSE 订阅解析进度（含断线重放）'),
    (714, 'novel:parser:review',  '提交审核指令',    1, NOW(), NOW(), 0, '人工审核指令：MERGE / SPLIT / RENAME / DELETE / APPROVE'),
    (715, 'novel:parser:confirm', '解析确认推进',    1, NOW(), NOW(), 0, '用户确认切章结果，推送至下一阶段'),
    (716, 'novel:parser:list',    '解析任务列表',    1, NOW(), NOW(), 0, '按项目筛选查询解析任务列表'),
    (717, 'novel:parser:delete',  '删除解析任务',    1, NOW(), NOW(), 0, '软删除解析任务（仅 COMPLETED/FAILED 可删，释放同名文件唯一约束）')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- §2 admin 权限码（7 条，id=711-717，与 client 同号段但表独立）
-- ------------------------------------------------------------
INSERT INTO sys_admin_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    (711, 'novel:parser:start',   '启动解析',        1, NOW(), NOW(), 0, '管理员视角：启动解析任务（含任意用户项目）'),
    (712, 'novel:parser:get',     '查询解析详情',    1, NOW(), NOW(), 0, '管理员视角：查询解析详情'),
    (713, 'novel:parser:stream',  '解析 SSE 订阅',   1, NOW(), NOW(), 0, '管理员视角：SSE 订阅解析进度'),
    (714, 'novel:parser:review',  '提交审核指令',    1, NOW(), NOW(), 0, '管理员视角：人工审核指令'),
    (715, 'novel:parser:confirm', '解析确认推进',    1, NOW(), NOW(), 0, '管理员视角：解析确认推进'),
    (716, 'novel:parser:list',    '解析任务列表',    1, NOW(), NOW(), 0, '管理员视角：跨用户解析任务列表'),
    (717, 'novel:parser:delete',  '删除解析任务',    1, NOW(), NOW(), 0, '管理员视角：软删除任意用户的解析任务')
ON CONFLICT (id) DO NOTHING;

-- ------------------------------------------------------------
-- §3 角色绑定（client 段）
-- ------------------------------------------------------------
INSERT INTO sys_client_role_permission (id, role_id, permission_id, status, create_time, update_time, deleted)
VALUES
    -- USER (role_id=1) 7 条（id 用 7001xx 系列，避开 init-110/120 已用 ID）
    (700111, 1, 711, 1, NOW(), NOW(), 0),
    (700112, 1, 712, 1, NOW(), NOW(), 0),
    (700113, 1, 713, 1, NOW(), NOW(), 0),
    (700114, 1, 714, 1, NOW(), NOW(), 0),
    (700115, 1, 715, 1, NOW(), NOW(), 0),
    (700116, 1, 716, 1, NOW(), NOW(), 0),
    (700117, 1, 717, 1, NOW(), NOW(), 0),
    -- VIP (role_id=2) 7 条
    (700211, 2, 711, 1, NOW(), NOW(), 0),
    (700212, 2, 712, 1, NOW(), NOW(), 0),
    (700213, 2, 713, 1, NOW(), NOW(), 0),
    (700214, 2, 714, 1, NOW(), NOW(), 0),
    (700215, 2, 715, 1, NOW(), NOW(), 0),
    (700216, 2, 716, 1, NOW(), NOW(), 0),
    (700217, 2, 717, 1, NOW(), NOW(), 0)
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------
-- §4 角色绑定（admin 段）
-- ------------------------------------------------------------
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, status, create_time, update_time, deleted)
VALUES
    -- SUPER_ADMIN (role_id=1) 7 条（id 用 7101xx 系列，避开 init-110/120 已用 ID）
    (710111, 1, 711, 1, NOW(), NOW(), 0),
    (710112, 1, 712, 1, NOW(), NOW(), 0),
    (710113, 1, 713, 1, NOW(), NOW(), 0),
    (710114, 1, 714, 1, NOW(), NOW(), 0),
    (710115, 1, 715, 1, NOW(), NOW(), 0),
    (710116, 1, 716, 1, NOW(), NOW(), 0),
    (710117, 1, 717, 1, NOW(), NOW(), 0),
    -- ADMIN (role_id=2) 7 条
    (710211, 2, 711, 1, NOW(), NOW(), 0),
    (710212, 2, 712, 1, NOW(), NOW(), 0),
    (710213, 2, 713, 1, NOW(), NOW(), 0),
    (710214, 2, 714, 1, NOW(), NOW(), 0),
    (710215, 2, 715, 1, NOW(), NOW(), 0),
    (710216, 2, 716, 1, NOW(), NOW(), 0),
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

    RAISE NOTICE 'init-355 小说解析权限码 OK';
    RAISE NOTICE '  client permission codes: % (期望 7)', client_count;
    RAISE NOTICE '  admin  permission codes: % (期望 7)', admin_count;
    RAISE NOTICE '  client role bindings:   % (期望 14 = 2 角色 × 7 权限)', client_bind_count;
    RAISE NOTICE '  admin  role bindings:   % (期望 14 = 2 角色 × 7 权限)', admin_bind_count;
END $$;