-- ============================================================
--  init-80-ai-permissions.sql
--  AI permission codes (12 codes 501-512) + SUPER_ADMIN / ADMIN role bindings
--
--  Depends on: init-30-sys-dict.sql (sys_admin_permission + admin roles must exist)
--  Depends on: init-40-sys-bindings.sql (SUPER_ADMIN all-bound, this extends 501-512)
--  Design: docs/plans/p2/0009-admin-rbac-permission-codes.md
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-80 AI permission codes start'; END $$;

-- sec P2-1, 12 AI permission codes 501-512
-- Depends on: init-82-add-permission-description.sql (description column must exist)
INSERT INTO sys_admin_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    (501, 'ai:provider:list',         'list providers',                      1, NOW(), NOW(), 0, 'List all global AI providers'),
    (502, 'ai:provider:create',       'create provider',                     1, NOW(), NOW(), 0, 'Create a global AI provider (baseUrl + apiKey)'),
    (503, 'ai:provider:update',       'update provider',                     1, NOW(), NOW(), 0, 'Update a global AI provider'),
    (504, 'ai:provider:delete',       'delete provider',                     1, NOW(), NOW(), 0, 'Soft-delete a global AI provider'),
    (505, 'ai:model:list',            'list models',                         1, NOW(), NOW(), 0, 'List all global AI models'),
    (506, 'ai:model:create',          'create model',                        1, NOW(), NOW(), 0, 'Create a global AI model'),
    (507, 'ai:model:update',          'update model',                        1, NOW(), NOW(), 0, 'Update a global AI model'),
    (508, 'ai:model:delete',          'delete model',                        1, NOW(), NOW(), 0, 'Soft-delete a global AI model'),
    (509, 'ai:config:reload',         'hot reload config',                   1, NOW(), NOW(), 0, 'Trigger hot reload of ModelRouter in-memory index'),
    (510, 'ai:encrypt:status',        'view encrypt status',                 1, NOW(), NOW(), 0, 'View current encrypt layer status (P2.5 reserved)'),
    (511, 'ai:encrypt:migrate',       'trigger key version migrate (ops)',   1, NOW(), NOW(), 0, 'Trigger encryption key version migration (P2.5 reserved)'),
    (512, 'ai:audit:read',            'view config audit log',               1, NOW(), NOW(), 0, 'Read ai_config_audit_log table (P2.5 reserved)')
ON CONFLICT (id) DO NOTHING;

-- SUPER_ADMIN (role 1) binds all 501-512
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT i + 10500, 1, i, NOW() FROM generate_series(501, 512) AS i
ON CONFLICT DO NOTHING;

-- ADMIN (role 2) binds list 3-item set: 505 / 509 / 512
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES
    (20501, 2, 505, NOW()),
    (20506, 2, 509, NOW()),
    (20511, 2, 512, NOW())
ON CONFLICT DO NOTHING;

DO $$ BEGIN RAISE NOTICE 'init-80 AI permissions OK (12 codes + 12 SUPER_ADMIN + 3 ADMIN bindings)'; END $$;