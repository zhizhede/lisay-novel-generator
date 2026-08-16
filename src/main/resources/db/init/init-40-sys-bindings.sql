-- ============================================================
--  init-40-sys-bindings.sql
--  System bindings: role-permission + sample accounts + user-role
--
--  Depends on: init-30-sys-dict.sql (roles + permissions must exist)
--  P2 AI role-permission bindings loaded by init-80-ai-permissions.sql
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-40 system bindings start'; END $$;

-- SUPER_ADMIN (role 1): all admin permissions 101-106, 201-205, 301-302, 401
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT i + 10000, 1, i, NOW() FROM generate_series(101, 106) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT i + 10100, 1, i, NOW() FROM generate_series(201, 205) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT i + 10200, 1, i, NOW() FROM generate_series(301, 302) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES (10401, 1, 401, NOW())
ON CONFLICT DO NOTHING;
-- P2 SUPER_ADMIN bindings for 501-512 loaded by init-80-ai-permissions.sql

-- ADMIN (role 2): most perms except user-delete and role-delete
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES
    (20001, 2, 101, NOW()),
    (20002, 2, 102, NOW()),
    (20003, 2, 103, NOW()),
    (20005, 2, 105, NOW()),
    (20006, 2, 106, NOW()),
    (20007, 2, 201, NOW()),
    (20011, 2, 301, NOW()),
    (20012, 2, 302, NOW()),
    (20013, 2, 401, NOW())
ON CONFLICT DO NOTHING;
-- P2 ADMIN list 3-item set (20501/20506/20511) loaded by init-80-ai-permissions.sql

-- AUDITOR (role 3): review only
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES
    (30001, 3, 301, NOW()),
    (30002, 3, 302, NOW()),
    (30003, 3, 401, NOW())
ON CONFLICT DO NOTHING;

-- Admin sample accounts (password: 123456 BCrypt hash strength 10)
INSERT INTO sys_admin_user (id, username, password_hash, nickname, email, status, last_login_time, create_time, update_time, deleted)
VALUES
    (1, 'admin',   '$2b$10$HakK99RtyWbWGwB1TdCIv.tGaJnZHkNBdwGFiZ3aGFiA9DJ.7vdAa', 'super admin',  'admin@example.com',   1, NOW(), NOW(), NOW(), 0),
    (2, 'auditor', '$2b$10$gnMu7qiXka.PBLOeNPvNH.H9ARqa8LW4YZ8jvdPLI46qCtboZbywu', 'auditor',       'auditor@example.com', 1, NULL, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_admin_user_role (id, user_id, role_id, create_time)
VALUES
    (1, 1, 1, NOW()),
    (2, 2, 3, NOW())
ON CONFLICT DO NOTHING;

-- Client role-permission bindings
-- USER role: basic
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
SELECT i + 1000, 1, i, NOW() FROM generate_series(101, 106) AS i
ON CONFLICT DO NOTHING;

-- VIP role: USER all + VIP privileges
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
SELECT i + 2000, 2, i, NOW() FROM generate_series(101, 106) AS i
ON CONFLICT DO NOTHING;
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
VALUES
    (3001, 2, 201, NOW()),
    (3002, 2, 202, NOW()),
    (3003, 2, 203, NOW())
ON CONFLICT DO NOTHING;

-- Client sample accounts (password: 123456 BCrypt hash strength 10)
INSERT INTO sys_client_user (id, username, password_hash, nickname, email, status, last_login_time, create_time, update_time, deleted)
VALUES
    (1, 'user', '$2b$10$HakK99RtyWbWGwB1TdCIv.tGaJnZHkNBdwGFiZ3aGFiA9DJ.7vdAa', 'test user', 'user@example.com', 1, NULL, NOW(), NOW(), 0),
    (2, 'vip',  '$2b$10$HakK99RtyWbWGwB1TdCIv.tGaJnZHkNBdwGFiZ3aGFiA9DJ.7vdAa', 'VIP user',  'vip@example.com',  1, NULL, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_client_user_role (id, user_id, role_id, create_time)
VALUES
    (1, 1, 1, NOW()),
    (2, 2, 2, NOW())
ON CONFLICT DO NOTHING;

DO $$ BEGIN RAISE NOTICE 'init-40 bindings OK (role-perm + 4 sample accounts)'; END $$;