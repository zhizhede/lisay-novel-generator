-- ============================================================
--  init-30-sys-dict.sql
--  System dict data: 5 roles + 14 admin permissions + 9 client permissions
--
--  Depends on: init-20-sys-tables.sql
--  P2 AI permissions 501-512 loaded by init-80-ai-permissions.sql
--  Role-permission bindings loaded by init-40-sys-bindings.sql
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-30 system dict data start'; END $$;

-- Admin roles
INSERT INTO sys_admin_role (id, code, name, description, sort_order, status, create_time, update_time, deleted)
VALUES
    (1, 'SUPER_ADMIN', 'Super Admin',  'all permissions',                  1, 1, NOW(), NOW(), 0),
    (2, 'ADMIN',       'Admin',        'admin daily operations',           2, 1, NOW(), NOW(), 0),
    (3, 'AUDITOR',     'Auditor',      'content review only',              3, 1, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

-- Admin permissions
INSERT INTO sys_admin_permission (id, code, name, status, create_time, update_time, deleted)
VALUES
    (101, 'admin:user:list',           'list users',            1, NOW(), NOW(), 0),
    (102, 'admin:user:create',         'create user',           1, NOW(), NOW(), 0),
    (103, 'admin:user:update',         'update user',           1, NOW(), NOW(), 0),
    (104, 'admin:user:delete',         'delete user',           1, NOW(), NOW(), 0),
    (105, 'admin:user:reset-password', 'reset password',        1, NOW(), NOW(), 0),
    (106, 'admin:user:assign-role',    'assign role to user',   1, NOW(), NOW(), 0),
    (201, 'admin:role:list',           'list roles',            1, NOW(), NOW(), 0),
    (202, 'admin:role:create',         'create role',           1, NOW(), NOW(), 0),
    (203, 'admin:role:update',         'update role',           1, NOW(), NOW(), 0),
    (204, 'admin:role:delete',         'delete role',           1, NOW(), NOW(), 0),
    (205, 'admin:role:assign-permission', 'assign permission',  1, NOW(), NOW(), 0),
    (301, 'admin:novel:list',          'list all novels',       1, NOW(), NOW(), 0),
    (302, 'admin:novel:review',        'review content',        1, NOW(), NOW(), 0),
    (401, 'admin:dashboard',           'dashboard',             1, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

-- Client roles
INSERT INTO sys_client_role (id, code, name, description, sort_order, status, create_time, update_time, deleted)
VALUES
    (1, 'USER', 'Normal User', 'normal user permissions', 1, 1, NOW(), NOW(), 0),
    (2, 'VIP',  'VIP User',    'VIP privileges',          2, 1, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

-- Client permissions
INSERT INTO sys_client_permission (id, code, name, status, create_time, update_time, deleted)
VALUES
    (101, 'client:novel:list',     'list own novels',        1, NOW(), NOW(), 0),
    (102, 'client:novel:create',   'create novel',           1, NOW(), NOW(), 0),
    (103, 'client:novel:update',   'update novel',           1, NOW(), NOW(), 0),
    (104, 'client:novel:delete',   'delete novel',           1, NOW(), NOW(), 0),
    (105, 'client:chapter:list',   'list own chapters',      1, NOW(), NOW(), 0),
    (106, 'client:chapter:create', 'create chapter',         1, NOW(), NOW(), 0),
    (201, 'vip:priority',          'VIP priority generate',  1, NOW(), NOW(), 0),
    (202, 'vip:no_daily_limit',    'VIP no daily limit',     1, NOW(), NOW(), 0),
    (203, 'vip:advanced_model',    'VIP advanced model',     1, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

DO $$ BEGIN RAISE NOTICE 'init-30 dict data OK (5 roles + 23 permissions)'; END $$;