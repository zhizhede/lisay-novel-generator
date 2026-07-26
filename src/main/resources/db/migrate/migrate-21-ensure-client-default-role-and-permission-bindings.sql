-- ============================================================
--  migrate-21-ensure-client-default-role-and-permission-bindings.sql
--  兜底保证 client 端 default USER 角色 + 9 个 ai:client-* 权限绑定存在
--  （新注册用户能立即访问 /api/client/ai/provider 等端点）
--
--  适用场景：
--    1. init-30 没跑过（sys_client_role 为空）→ §1 会补
--    2. init-81 没跑过（sys_client_role_permission 为空）→ §2/§3 会补
--    3. init-30 / init-81 跑过但被误删 → §1/§2/§3 都会补
--
--  完全 idempotent：所有 INSERT 都用 ON CONFLICT DO NOTHING
--  可重复执行，不会破坏已有数据
--
--  执行：psql -d novel_generator -f src/main/resources/db/migrate/migrate-21-ensure-client-default-role-and-permission-bindings.sql
-- ============================================================

BEGIN;

-- §1. 兜底 USER 角色定义（仅当 init-30 没跑过时生效）
INSERT INTO sys_client_role (id, code, name, description, sort_order, status, create_time, update_time, deleted, created_by, updated_by)
VALUES (1, 'USER', 'Normal User', 'normal user permissions', 1, 1, NOW(), NOW(), 0, NULL, NULL)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_client_role (id, code, name, description, sort_order, status, create_time, update_time, deleted, created_by, updated_by)
VALUES (2, 'VIP', 'VIP User', 'vip user extended permissions', 2, 1, NOW(), NOW(), 0, NULL, NULL)
ON CONFLICT (id) DO NOTHING;

-- §2. 兜底 9 个权限码定义（仅当 init-80/81 没跑过时生效）
--    provider: list / create / update / delete / toggle / test
--    model:    list / create / update / delete / toggle
INSERT INTO sys_client_permission (id, code, name, description, type, status, create_time, update_time, deleted, created_by, updated_by)
VALUES
    (513, 'ai:client-provider:list',   '查询客户端 AI 服务商', 'list my ai providers',   'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL),
    (514, 'ai:client-provider:create', '创建客户端 AI 服务商', 'create my ai provider',  'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL),
    (515, 'ai:client-provider:update', '更新客户端 AI 服务商', 'update my ai provider',  'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL),
    (516, 'ai:client-provider:delete', '删除客户端 AI 服务商', 'delete my ai provider',  'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL),
    (517, 'ai:client-provider:toggle', '启用/禁用 AI 服务商', 'toggle provider status', 'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL),
    (518, 'ai:client-provider:test',   '测试客户端 AI 服务商', 'test provider connectivity','CLIENT', 1, NOW(), NOW(), 0, NULL, NULL),
    (519, 'ai:client-model:list',      '查询客户端 AI 模型',   'list my ai models',      'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL),
    (520, 'ai:client-model:create',    '创建客户端 AI 模型',   'create my ai model',     'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL),
    (521, 'ai:client-model:update',    '更新客户端 AI 模型',   'update my ai model',     'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL),
    (522, 'ai:client-model:delete',    '删除客户端 AI 模型',   'delete my ai model',     'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL),
    (523, 'ai:client-model:toggle',    '启用/禁用 AI 模型',   'toggle model status',    'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL)
ON CONFLICT (id) DO NOTHING;

-- §3. 兜底 USER 角色绑定 11 个 ai:client-* 权限（仅当 init-81 没跑过时生效）
--    id 用 i+5000 跟 init-81 保持一致，重复执行 ON CONFLICT DO NOTHING 不会冲突
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time, update_time, deleted, created_by, updated_by)
SELECT i + 5000, 1, i, NOW(), NOW(), 0, NULL, NULL
FROM generate_series(513, 523) AS i
ON CONFLICT (id) DO NOTHING;

COMMIT;

-- ============================================================
--  自检（可选，跑完上面再跑这 2 条确认）
-- ============================================================
--
-- SELECT code FROM sys_client_role WHERE deleted = 0 ORDER BY id;
--   预期：USER, VIP
--
-- SELECT p.code
-- FROM sys_client_role_permission rp
-- JOIN sys_client_role r ON r.id = rp.role_id AND r.deleted = 0
-- JOIN sys_client_permission p ON p.id = rp.permission_id AND p.deleted = 0
-- WHERE r.code = 'USER' AND rp.deleted = 0
-- ORDER BY p.code;
--   预期：11 行（含 ai:client-provider:list/create/update/delete/toggle/test
--         + ai:client-model:list/create/update/delete/toggle）
-- ============================================================