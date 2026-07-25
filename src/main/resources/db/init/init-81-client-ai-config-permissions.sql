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
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-81 client AI permissions start'; END $$;

-- sec P2-2, 9 client AI permission codes 513-521
INSERT INTO sys_client_permission (id, code, name, status, created_by, create_time, update_time, deleted, description)
VALUES
    (513, 'ai:client-provider:list',   'list own providers',          1, 0, NOW(), NOW(), 0, 'List my own AI providers (global + self)'),
    (514, 'ai:client-provider:create', 'create own provider',         1, 0, NOW(), NOW(), 0, 'Create my own private AI provider (apiKey etc.)'),
    (515, 'ai:client-provider:update', 'update own provider',         1, 0, NOW(), NOW(), 0, 'Update my own private AI provider'),
    (516, 'ai:client-provider:delete', 'delete own provider',         1, 0, NOW(), NOW(), 0, 'Soft-delete my own private AI provider'),
    (517, 'ai:client-model:list',      'list own models',             1, 0, NOW(), NOW(), 0, 'List my own AI models (global read-only + self private)'),
    (518, 'ai:client-model:create',    'create own model',            1, 0, NOW(), NOW(), 0, 'Create my own private AI model'),
    (519, 'ai:client-model:update',    'update own model',            1, 0, NOW(), NOW(), 0, 'Update my own private AI model'),
    (520, 'ai:client-model:delete',    'delete own model',            1, 0, NOW(), NOW(), 0, 'Soft-delete my own private AI model'),
    (521, 'ai:client-model:test',      'test own model connectivity', 1, 0, NOW(), NOW(), 0, 'Connectivity test my own private AI model')
ON CONFLICT (id) DO NOTHING;

-- USER (role 1) gets all 513-521 (id+5000 to avoid collision with existing 1000-range)
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
SELECT i + 5000, 1, i, NOW() FROM generate_series(513, 521) AS i
ON CONFLICT DO NOTHING;

-- VIP (role 2) gets all 513-521 (id+6000)
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
SELECT i + 6000, 2, i, NOW() FROM generate_series(513, 521) AS i
ON CONFLICT DO NOTHING;

DO $$ BEGIN RAISE NOTICE 'init-81 client AI permissions OK (9 codes + 9 USER + 9 VIP bindings)'; END $$;