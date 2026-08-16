-- ============================================================
--  init-81-client-ai-config-permissions.sql
--  Client-side AI config permissions (9 codes 513-521) + USER/VIP role bindings
--
--  Depends on: init-30-sys-dict.sql (sys_client_permission + sys_client_role must exist)
--  Depends on: init-80-ai-permissions.sql (admin AI perms already loaded)
--  Design: docs/plans/p2/0009-admin-rbac-permission-codes.md
--
--  Note: sys_client_permission table does NOT have a `description` column
--        (verified against init-20-sys-tables.sql line 168-178). Use 7-col INSERT.
--
--  Note: id 513-521 is independent from admin id space (501-512) — different table.
--        init-30 used 101-106 / 201-203; AI client perms continue from 513.
--
--  [P3-2026-08-16] 统一权限码命名：去掉 client- 前缀，与 admin 端共享同一字符串。
--    - ai:client-provider:*  → ai:provider:*
--    - ai:client-model:*     → ai:model:*
--    - 含义：权限码只表达「做什么」，端维度由 RBAC 角色层区分。
--    - 历史命名见 migrate-23-rename-client-ai-permissions.sql，已部署环境需先跑迁移。
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-81 client AI permissions start'; END $$;

-- sec P2-2, 9 client AI permission codes 513-521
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

-- USER (role 1) gets all 513-523 (id+5000 to avoid collision with existing 1000-range)
-- [P3-2026-08-16] 修复 init-81 原 bug：generate_series(513, 521) 漏了 522/523 (model:delete, model:toggle)
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
SELECT i + 5000, 1, i, NOW() FROM generate_series(513, 523) AS i
ON CONFLICT DO NOTHING;

-- VIP (role 2) gets all 513-523 (id+6000)
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
SELECT i + 6000, 2, i, NOW() FROM generate_series(513, 523) AS i
ON CONFLICT DO NOTHING;

DO $$ BEGIN RAISE NOTICE 'init-81 client AI permissions OK (11 codes + 11 USER + 11 VIP bindings)'; END $$;