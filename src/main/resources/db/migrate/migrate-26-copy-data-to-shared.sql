-- ============================================================
--  migrate-26-copy-data-to-shared.sql  v3 (FINAL)
--  Phase 0 / Step 2 — 把老 sys_admin_* + sys_client_* 复制到 sys_*
--
--  [P3-2026-08-16 v3 — FINAL] 修复历史 3 个 bug:
--    v1: 老 admin / client 表 id 都从 1 开始 → 合并时 PK 撞
--    v2: 共享 code (novel:parser:*) 让 sys_permission 复制 2 行 → unique constraint 撞
--    v3: 老 admin role_permission id 范围 [10101, 710217],与 client 端 +10000 偏移后撞
--        → 最终用 +100000 偏移 (client role_permission id)
--        而 client user_role 用 +10000 偏移（user_role.id 范围小）
--
--  命名空间约定:
--    sys_user.id      : admin [1, ∞)          | client [10001, ∞)
--    sys_role.id      : admin [1, ∞)          | client [10001, ∞)
--    sys_permission.id: admin [1, ∞)          | client [10001, ∞)
--    sys_user_role.id : admin [1, ∞)          | client [10001, ∞)
--    sys_role_permission.id: admin [1, ∞)    | client [100001, ∞)  -- +100000 偏移
--
--  共享 code 策略:
--    admin / client 端都有的 code (如 novel:parser:*)
--    sys_permission 只保留 1 行 (admin 那行代行),type='SHARED' (由 §3c 改)
--    sys_role_permission FK → 共享 code 用 admin permission id (不偏移)
--
--  执行流程:
--    1. psql ... < migrate-25  (建 5 张表)
--    2. psql ... < migrate-26  (本文件 §1-§4 + §3c)
--    3. psql ... -c §5a SQL    (admin role_permission,id 不偏移)
--    4. psql ... -c §5b SQL    (client role_permission,id + 100000)
--    5. psql ... < migrate-27  (标记老表 deprecated)
--
--  执行（必须先跑 migrate-25）:
--    psql -d novel_generator -f src/main/resources/db/migrate/migrate-26-copy-data-to-shared.sql
--
--  期待结果:
--    sys_role_permission 行数 = 81 (admin) + 107 (client) = 188
--    11 个 admin 孤儿 role_permission (引用不存在的 permission_id) 被合理忽略
-- ============================================================

BEGIN;

DO $$ BEGIN RAISE NOTICE 'migrate-26 v3 (FINAL) start'; END $$;

-- ============================================================
-- §1. sys_admin_user → sys_user (user_type='ADMIN',id 不偏移)
-- ============================================================
INSERT INTO sys_user (
    id, username, password_hash, nickname, email, phone, avatar,
    user_type, status, last_login_time, last_login_ip,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT
    id, username, password_hash, nickname, email, phone, avatar,
    'ADMIN', status, last_login_time, last_login_ip,
    COALESCE(version, 0), create_time, COALESCE(update_time, NOW()), deleted,
    COALESCE(created_by::varchar, NULL), COALESCE(updated_by::varchar, NULL)
FROM sys_admin_user
WHERE deleted = 0
ON CONFLICT (id) DO NOTHING;

-- §1b. sys_client_user → sys_user (user_type='CLIENT',id + 10000)
INSERT INTO sys_user (
    id, username, password_hash, nickname, email, phone, avatar,
    user_type, status, last_login_time, last_login_ip,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT
    id + 10000, username, password_hash, nickname, email, phone, avatar,
    'CLIENT', status, last_login_time, last_login_ip,
    COALESCE(version, 0), create_time, COALESCE(update_time, NOW()), deleted,
    COALESCE(created_by::varchar, NULL), COALESCE(updated_by::varchar, NULL)
FROM sys_client_user
WHERE deleted = 0
ON CONFLICT (id) DO NOTHING;

-- ============================================================
-- §2. sys_admin_role → sys_role (id 不偏移)
-- ============================================================
INSERT INTO sys_role (
    id, code, name, description, user_type, sort_order, status,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT
    id, code, name, description, 'ADMIN', sort_order, status,
    COALESCE(version, 0), create_time, COALESCE(update_time, NOW()), deleted,
    COALESCE(created_by::varchar, NULL), COALESCE(updated_by::varchar, NULL)
FROM sys_admin_role
WHERE deleted = 0
ON CONFLICT (id) DO NOTHING;

-- §2b. sys_client_role → sys_role (id + 10000)
INSERT INTO sys_role (
    id, code, name, description, user_type, sort_order, status,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT
    id + 10000, code, name, description, 'CLIENT', sort_order, status,
    COALESCE(version, 0), create_time, COALESCE(update_time, NOW()), deleted,
    COALESCE(created_by::varchar, NULL), COALESCE(updated_by::varchar, NULL)
FROM sys_client_role
WHERE deleted = 0
ON CONFLICT (id) DO NOTHING;

-- ============================================================
-- §3. sys_admin_permission → sys_permission (id 不偏移)
-- ============================================================
INSERT INTO sys_permission (
    id, code, name, type, description, status,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT
    id, code, name, 'ADMIN', COALESCE(description, ''), status,
    COALESCE(version, 0), create_time, COALESCE(update_time, NOW()), deleted,
    COALESCE(created_by::varchar, NULL), COALESCE(updated_by::varchar, NULL)
FROM sys_admin_permission
WHERE deleted = 0
ON CONFLICT (id) DO NOTHING;

-- §3b. sys_client_permission → sys_permission (仅 client 独有 code, id + 10000)
-- 共享 code 让 admin 那行代行(type='SHARED' via §3c)，
-- 这里只插入 client 独有 code,避免 unique constraint uk_sys_permission_code_active 撞
INSERT INTO sys_permission (
    id, code, name, type, description, status,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT
    id + 10000, code, name, 'CLIENT', COALESCE(description, ''), status,
    COALESCE(version, 0), create_time, COALESCE(update_time, NOW()), deleted,
    COALESCE(created_by::varchar, NULL), COALESCE(updated_by::varchar, NULL)
FROM sys_client_permission c
WHERE c.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM sys_admin_permission a
                   WHERE a.code = c.code AND a.deleted = 0)
ON CONFLICT (id) DO NOTHING;

-- §3c. 把 admin 端共享 code 也标记为 SHARED(让两端语义对称)
UPDATE sys_permission
SET type = 'SHARED'
WHERE type = 'ADMIN'
  AND code IN (SELECT DISTINCT code FROM sys_client_permission WHERE deleted = 0)
  AND deleted = 0;

-- ============================================================
-- §4. sys_admin_user_role → sys_user_role (id/user_id/role_id 都不偏移)
-- ============================================================
INSERT INTO sys_user_role (
    id, user_id, role_id,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT
    rp.id, rp.user_id, rp.role_id,
    0, COALESCE(rp.create_time, NOW()), COALESCE(rp.update_time, NOW()), rp.deleted,
    NULL, NULL
FROM sys_admin_user_role rp
WHERE rp.deleted = 0
  AND EXISTS (SELECT 1 FROM sys_user u WHERE u.id = rp.user_id AND u.user_type = 'ADMIN' AND u.deleted = 0)
  AND EXISTS (SELECT 1 FROM sys_role r WHERE r.id = rp.role_id AND r.user_type = 'ADMIN' AND r.deleted = 0)
ON CONFLICT (user_id, role_id) WHERE deleted = 0 DO NOTHING;

-- §4b. sys_client_user_role → sys_user_role (id/user_id/role_id 全部 + 10000)
INSERT INTO sys_user_role (
    id, user_id, role_id,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT
    rp.id + 10000, rp.user_id + 10000, rp.role_id + 10000,
    0, COALESCE(rp.create_time, NOW()), COALESCE(rp.update_time, NOW()), rp.deleted,
    NULL, NULL
FROM sys_client_user_role rp
WHERE rp.deleted = 0
  AND EXISTS (SELECT 1 FROM sys_user u WHERE u.id = rp.user_id + 10000 AND u.user_type = 'CLIENT' AND u.deleted = 0)
  AND EXISTS (SELECT 1 FROM sys_role r WHERE r.id = rp.role_id + 10000 AND r.user_type = 'CLIENT' AND r.deleted = 0)
ON CONFLICT (user_id, role_id) WHERE deleted = 0 DO NOTHING;

COMMIT;

DO $$ BEGIN RAISE NOTICE 'migrate-26 v3 §1-§4 OK; now run §5a + §5b separately'; END $$;

-- ============================================================
-- §5a. sys_admin_role_permission → sys_role_permission (id/role_id/permission_id 都不偏移)
--      [v3] admin role 可绑定 ADMIN 也可绑定 SHARED code → type 过滤要扩
--      必须单独 psql -c 执行(不能在 BEGIN 块里:会和 §5b 的 ON CONFLICT 不同 unique 撞)
-- ============================================================
-- SELECT '=== run §5a ===';
-- INSERT INTO sys_role_permission (id, role_id, permission_id, version, create_time, update_time, deleted, created_by, updated_by)
-- SELECT rp.id, rp.role_id, rp.permission_id, 0, COALESCE(rp.create_time, NOW()), COALESCE(rp.update_time, NOW()), rp.deleted, NULL, NULL
-- FROM sys_admin_role_permission rp
-- WHERE rp.deleted = 0
--   AND EXISTS (SELECT 1 FROM sys_role       r WHERE r.id = rp.role_id       AND r.user_type = 'ADMIN' AND r.deleted = 0)
--   AND EXISTS (SELECT 1 FROM sys_permission p WHERE p.id = rp.permission_id AND p.type IN ('ADMIN','SHARED') AND p.deleted = 0)
-- ON CONFLICT (role_id, permission_id) WHERE deleted = 0 DO NOTHING;

-- ============================================================
-- §5b. sys_client_role_permission → sys_role_permission (id + 100000 偏移)
--      role_id + 10000 偏移（指向 client role）
--      permission_id 通过 sys_permission.code 反查（共享 code → admin id, 独有 code → client id）
-- ============================================================
-- SELECT '=== run §5b ===';
-- INSERT INTO sys_role_permission (id, role_id, permission_id, version, create_time, update_time, deleted, created_by, updated_by)
-- SELECT rp.id + 100000, rp.role_id + 10000,
--        (SELECT p.id FROM sys_permission p WHERE p.code = c.code AND p.deleted = 0 LIMIT 1),
--        0, COALESCE(rp.create_time, NOW()), COALESCE(rp.update_time, NOW()), rp.deleted, NULL, NULL
-- FROM sys_client_role_permission rp
-- JOIN sys_client_permission c ON c.id = rp.permission_id AND c.deleted = 0
-- WHERE rp.deleted = 0
--   AND EXISTS (SELECT 1 FROM sys_role r WHERE r.id = rp.role_id + 10000 AND r.user_type = 'CLIENT' AND r.deleted = 0)
-- ON CONFLICT (role_id, permission_id) WHERE deleted = 0 DO NOTHING;

-- ============================================================
--  自检（跑完 §5a + §5b 后）
-- ============================================================
--
-- 1) sys_user 行数
-- SELECT (SELECT COUNT(*) FROM sys_admin_user  WHERE deleted = 0) AS old_admin_users,
--        (SELECT COUNT(*) FROM sys_client_user WHERE deleted = 0) AS old_client_users,
--        (SELECT COUNT(*) FROM sys_user        WHERE deleted = 0) AS new_users;
--   预期：new_users = old_admin_users + old_client_users
--
-- 2) sys_role 跨端 code 不撞
-- SELECT code, COUNT(*) FROM sys_role WHERE deleted = 0 GROUP BY code HAVING COUNT(*) > 1;
--   预期：0 行
--
-- 3) sys_permission 跨端 code 不撞
-- SELECT code, COUNT(*) FROM sys_permission WHERE deleted = 0 GROUP BY code HAVING COUNT(*) > 1;
--   预期：0 行
--
-- 4) sys_user_role 行数匹配
-- SELECT (SELECT COUNT(*) FROM sys_admin_user_role       WHERE deleted = 0) AS old_admin_ur,
--        (SELECT COUNT(*) FROM sys_client_user_role      WHERE deleted = 0) AS old_client_ur,
--        (SELECT COUNT(*) FROM sys_user_role              WHERE deleted = 0) AS new_ur;
--   预期：new_ur = old_admin_ur + old_client_ur
--
-- 5) sys_role_permission 行数（81 admin + 107 client = 188）
-- SELECT (SELECT COUNT(*) FROM sys_admin_role_permission  WHERE deleted = 0) AS old_admin_rp,
--        (SELECT COUNT(*) FROM sys_client_role_permission WHERE deleted = 0) AS old_client_rp,
--        (SELECT COUNT(*) FROM sys_role_permission        WHERE deleted = 0) AS new_rp;
--   预期：new_rp = 188(11 个孤儿 admin role_permission 被合理忽略)
--
-- 6) sys_role 按 user_type 分布
-- SELECT user_type, COUNT(*) FROM sys_role WHERE deleted = 0 GROUP BY user_type;
--   预期：ADMIN ≥1 + CLIENT ≥1
--
-- 7) sys_permission 按 type 分布
-- SELECT type, COUNT(*) FROM sys_permission WHERE deleted = 0 GROUP BY type ORDER BY type;
--   预期：ADMIN + CLIENT + SHARED 都有
--
-- 8) 老表 DEPRECATED（跑完 migrate-27 再查）
-- ============================================================