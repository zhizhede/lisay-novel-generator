-- ============================================================
--  migrate-23-rename-client-ai-permissions.sql
--  重命名已部署环境中的 client AI 权限码：
--    ai:client-provider:*  → ai:provider:*
--    ai:client-model:*     → ai:model:*
--
--  目的：[P3-2026-08-16] 统一权限码命名，使 admin 端与 client 端共享同一字符串。
--  RBAC 决定谁能调（不再以端为维度命名权限码）。
--
--  适用：
--    1. 已部署 init-81 / migrate-21 的环境，权限码列里残留 ai:client-* 命名
--    2. 已绑定 USER/VIP 角色到 ai:client-* 权限的环境
--
--  不需要迁移：
--    1. 全新环境（未跑过 init-81 / migrate-21）：直接用最新 init-81，code 已正确
--    2. 老 init-21（兼容 redirect alias）的环境：init-21 没建 ai:client-* 码，无需迁移
--
--  关键技术点：sys_client_permission 有 partial unique 索引
--    CREATE UNIQUE INDEX uk_sys_client_permission_code_active
--    ON sys_client_permission (code) WHERE deleted = 0;
--  直接 UPDATE code 会因为「同 deleted=0 行有重复 code」而撞 unique 冲突。
--
--  解决思路（两阶段迁移）：
--    §1 把老 ai:client-* 行的 deleted 置 1（软删除，释放 unique 占位）
--    §2 INSERT 新 ai:* 行（partial unique 接受）
--    §3 把 sys_client_role_permission 中指向老 permission_id 的绑定迁移到新 permission_id
--       （按 code 字符串映射，但保留原 permission_id ↔ 新 permission_id 的对应关系）
--
--  完全 idempotent：每次重跑效果相同（只有 §1 会更新 deleted 状态）
--
--  执行：
--    psql -d novel_generator -f src/main/resources/db/migrate/migrate-23-rename-client-ai-permissions.sql
--
--  回滚（手动，不推荐：会丢失新数据）：
--    UPDATE sys_client_permission SET deleted = 0
--    WHERE code LIKE 'ai:client-%' AND deleted = 1;
--    DELETE FROM sys_client_permission WHERE code LIKE 'ai:provider:%' OR code LIKE 'ai:model:%';
-- ============================================================

BEGIN;

-- ============================================================
-- §1. 软删除老 ai:client-* 权限码（释放 partial unique 占位）
-- ============================================================
UPDATE sys_client_permission
SET deleted = 1, update_time = NOW()
WHERE deleted = 0
  AND code IN (
    'ai:client-provider:list',  'ai:client-provider:create',
    'ai:client-provider:update','ai:client-provider:delete',
    'ai:client-provider:toggle','ai:client-provider:test',
    'ai:client-model:list',     'ai:client-model:create',
    'ai:client-model:update',   'ai:client-model:delete',
    'ai:client-model:toggle',   'ai:client-model:test'
  );

-- ============================================================
-- §2. 插入新 ai:* 权限码（idempotent：已存在且 deleted=0 跳过）
-- ============================================================
INSERT INTO sys_client_permission (id, code, name, status, created_by, create_time, update_time, deleted, description)
VALUES
    (513, 'ai:provider:list',   'list own providers',          1, 0, NOW(), NOW(), 0, 'List my own AI providers (global + self)'),
    (514, 'ai:provider:create', 'create own provider',         1, 0, NOW(), NOW(), 0, 'Create my own private AI provider (apiKey etc.)'),
    (515, 'ai:provider:update', 'update own provider',         1, 0, NOW(), NOW(), 0, 'Update my own private AI provider'),
    (516, 'ai:provider:delete', 'delete own provider',         1, 0, NOW(), NOW(), 0, 'Soft-delete my own private AI provider'),
    (517, 'ai:model:list',      'list own models',             1, 0, NOW(), NOW(), 0, 'List my own AI models (global read-only + self private)'),
    (518, 'ai:model:create',    'create own model',            1, 0, NOW(), NOW(), 0, 'Create my own private AI model'),
    (519, 'ai:model:update',    'update own model',            1, 0, NOW(), NOW(), 0, 'Update my own private AI model'),
    (520, 'ai:model:delete',    'delete own model',            1, 0, NOW(), NOW(), 0, 'Soft-delete my own private AI model'),
    (521, 'ai:model:test',      'test own model connectivity', 1, 0, NOW(), NOW(), 0, 'Connectivity test my own private AI model')
ON CONFLICT (id) DO NOTHING;

-- 防御：§2 用固定 id 513-521（与 init-81 一致），但 migrate-21 用 513-523。
-- 如果 migrate-21 已先跑过，§2 会因 id 冲突什么都不做。补 522/523 用 ON CONFLICT (code) 防御性插入。
INSERT INTO sys_client_permission (id, code, name, description, type, status, create_time, update_time, deleted, created_by, updated_by)
VALUES
    (522, 'ai:model:delete', '删除 AI 模型',   'delete my ai model',     'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL),
    (523, 'ai:model:toggle', '启用/禁用 AI 模型',   'toggle model status',    'CLIENT', 1, NOW(), NOW(), 0, NULL, NULL)
ON CONFLICT (code) WHERE deleted = 0 DO NOTHING;

-- ============================================================
-- §3. 把指向老 permission_id 的 role-permission 绑定迁移到新 permission_id
--     用 CTE 做一次性映射：老 id (513-523 任意 code LIKE 'ai:client-%') → 新 id (按 code 字符串匹配)
-- ============================================================

-- 3.1 找出 (old_perm_id → new_perm_id) 映射
--     关键：基于「name 字段」做匹配（init-81 的 name 没改）
WITH mapping AS (
    SELECT old.id AS old_id, new.id AS new_id
    FROM sys_client_permission old
    JOIN sys_client_permission new
      ON new.code = REPLACE(REPLACE(old.code, 'ai:client-provider:', 'ai:provider:'), 'ai:client-model:', 'ai:model:')
     AND new.deleted = 0
    WHERE old.deleted = 1
      AND old.code LIKE 'ai:client-%'
),
-- 3.2 用 role_id + new permission_id 去重，保留一个 binding（防止重复绑定）
dedup AS (
    SELECT role_id, new_id AS permission_id, MIN(id) AS keep_id
    FROM sys_client_role_permission rp
    JOIN mapping m ON m.old_id = rp.permission_id
    WHERE rp.deleted = 0
    GROUP BY role_id, new_id
)
-- 3.3 软删除重复绑定（指向老 permission_id 的）
UPDATE sys_client_role_permission rp
SET deleted = 1, update_time = NOW()
FROM mapping m
WHERE rp.permission_id = m.old_id
  AND rp.deleted = 0;

-- 3.4 插入新 binding（用原 binding 的 id 范围，确保不撞）
--     用 min(id) + 7000 偏移避免和老 binding 冲突
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
SELECT
    (SELECT COALESCE(MAX(id), 0) FROM sys_client_role_permission) + row_number() OVER () + 7000,
    rp.role_id,
    m.new_id,
    NOW()
FROM sys_client_role_permission rp
JOIN mapping m ON m.old_id = rp.permission_id
WHERE rp.deleted = 1
ON CONFLICT DO NOTHING;

COMMIT;

-- ============================================================
--  自检（跑完上面再跑这 3 段确认）
-- ============================================================
--
-- 1) 老 ai:client-* 应 0 行 active
-- SELECT code FROM sys_client_permission WHERE code LIKE 'ai:client-%' AND deleted = 0;
--   预期：0 行
--
-- 2) 新 ai:* 应 11 行 active
-- SELECT code FROM sys_client_permission
-- WHERE (code LIKE 'ai:provider:%' OR code LIKE 'ai:model:%') AND deleted = 0
-- ORDER BY code;
--   预期：11 行
--
-- 3) USER 角色应绑满 11 个 ai:*
-- SELECT p.code
-- FROM sys_client_role_permission rp
-- JOIN sys_client_role r ON r.id = rp.role_id AND r.deleted = 0
-- JOIN sys_client_permission p ON p.id = rp.permission_id AND p.deleted = 0
-- WHERE r.code = 'USER' AND rp.deleted = 0
--   AND (p.code LIKE 'ai:provider:%' OR p.code LIKE 'ai:model:%')
-- ORDER BY p.code;
--   预期：11 行
-- ============================================================