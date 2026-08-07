-- ============================================================
--  init-360-parser-permissions.sql
--  P4 - M2.7 解析 Controller 权限码注入
--
--  6 个 client 角色权限码（USER/VIP 全部已绑）：
--    novel:parser:start    启动解析（上传文件）
--    novel:parser:get      查询任务详情
--    novel:parser:stream   SSE 订阅（含断线重放）
--    novel:parser:review   提交审核指令（MERGE/SPLIT/RENAME/DELETE/APPROVE）
--    novel:parser:confirm  用户确认（推下一阶段）
--    novel:parser:list     任务列表（按项目筛选）
--
--  执行：psql -d novel_generator -f src/main/resources/db/init/init-360-parser-permissions.sql
-- ============================================================

-- 先清理（幂等）
DELETE FROM sys_role_permission
WHERE permission_code IN (
    'novel:parser:start',
    'novel:parser:get',
    'novel:parser:stream',
    'novel:parser:review',
    'novel:parser:confirm',
    'novel:parser:list'
);

DELETE FROM sys_permission
WHERE code IN (
    'novel:parser:start',
    'novel:parser:get',
    'novel:parser:stream',
    'novel:parser:review',
    'novel:parser:confirm',
    'novel:parser:list'
);

-- 插入权限码（client 端）
INSERT INTO sys_permission (code, name, type, module, sort, status, created_at, updated_at)
VALUES
    ('novel:parser:start',   '启动解析',        'CLIENT', 'parser', 1, 1, NOW(), NOW()),
    ('novel:parser:get',     '查询解析详情',    'CLIENT', 'parser', 2, 1, NOW(), NOW()),
    ('novel:parser:stream',  '解析 SSE 订阅',   'CLIENT', 'parser', 3, 1, NOW(), NOW()),
    ('novel:parser:review',  '提交审核指令',    'CLIENT', 'parser', 4, 1, NOW(), NOW()),
    ('novel:parser:confirm', '解析确认推进',    'CLIENT', 'parser', 5, 1, NOW(), NOW()),
    ('novel:parser:list',    '解析任务列表',    'CLIENT', 'parser', 6, 1, NOW(), NOW())
ON CONFLICT (code) DO NOTHING;

-- 绑定到 client 角色（USER + VIP）
-- 假设 client 角色 id=2（USER）、id=3（VIP）；具体 id 按实际 sys_role 表调整
INSERT INTO sys_role_permission (role_id, permission_code, created_at)
SELECT r.id, p.code, NOW()
FROM sys_role r, sys_permission p
WHERE r.code IN ('CLIENT_USER', 'CLIENT_VIP')
  AND p.code IN (
    'novel:parser:start',
    'novel:parser:get',
    'novel:parser:stream',
    'novel:parser:review',
    'novel:parser:confirm',
    'novel:parser:list'
  )
ON CONFLICT (role_id, permission_code) DO NOTHING;