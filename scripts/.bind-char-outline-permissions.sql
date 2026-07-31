-- ============================================================
--  P3 Day 3.5 (2026-08-01) - 绑定 character + outline 权限到角色
--
--  v2 修复：v1 硬编码 permission_id=613/625 是错的（实际是 605/609）
--  v2 改用 code 子查询自动取 id
--
--  角色权限矩阵：
--    SUPER_ADMIN (id=1)  全部 10 条
--    ADMIN       (id=2)  全部 10 条
--    AUDITOR     (id=3)  只读 list + export（4 条）
-- ============================================================

-- 同步 role_permission sequence
SELECT setval(
    pg_get_serial_sequence('sys_admin_role_permission', 'id'),
    GREATEST(COALESCE((SELECT MAX(id) FROM sys_admin_role_permission), 1), 1),
    false
);

INSERT INTO sys_admin_role_permission (id, role_id, permission_id, status, created_by, updated_by, version)
SELECT
    (SELECT COALESCE(MAX(id), 9000) FROM sys_admin_role_permission) + ROW_NUMBER() OVER (),
    v.role_id,
    p.id AS permission_id,
    v.status,
    v.created_by,
    v.updated_by,
    v.version
FROM (VALUES
    -- SUPER_ADMIN 全部
    (1::bigint, 'novel:character:list',    1::smallint, 0::bigint, 0::bigint, 0),
    (1::bigint, 'novel:character:create',  1::smallint, 0::bigint, 0::bigint, 0),
    (1::bigint, 'novel:character:update',  1::smallint, 0::bigint, 0::bigint, 0),
    (1::bigint, 'novel:character:delete',  1::smallint, 0::bigint, 0::bigint, 0),
    (1::bigint, 'novel:character:export',  1::smallint, 0::bigint, 0::bigint, 0),
    (1::bigint, 'novel:outline:list',      1::smallint, 0::bigint, 0::bigint, 0),
    (1::bigint, 'novel:outline:create',    1::smallint, 0::bigint, 0::bigint, 0),
    (1::bigint, 'novel:outline:update',    1::smallint, 0::bigint, 0::bigint, 0),
    (1::bigint, 'novel:outline:delete',    1::smallint, 0::bigint, 0::bigint, 0),
    (1::bigint, 'novel:outline:export',    1::smallint, 0::bigint, 0::bigint, 0),
    -- ADMIN 全部
    (2::bigint, 'novel:character:list',    1::smallint, 0::bigint, 0::bigint, 0),
    (2::bigint, 'novel:character:create',  1::smallint, 0::bigint, 0::bigint, 0),
    (2::bigint, 'novel:character:update',  1::smallint, 0::bigint, 0::bigint, 0),
    (2::bigint, 'novel:character:delete',  1::smallint, 0::bigint, 0::bigint, 0),
    (2::bigint, 'novel:character:export',  1::smallint, 0::bigint, 0::bigint, 0),
    (2::bigint, 'novel:outline:list',      1::smallint, 0::bigint, 0::bigint, 0),
    (2::bigint, 'novel:outline:create',    1::smallint, 0::bigint, 0::bigint, 0),
    (2::bigint, 'novel:outline:update',    1::smallint, 0::bigint, 0::bigint, 0),
    (2::bigint, 'novel:outline:delete',    1::smallint, 0::bigint, 0::bigint, 0),
    (2::bigint, 'novel:outline:export',    1::smallint, 0::bigint, 0::bigint, 0),
    -- AUDITOR 只读 list + export
    (3::bigint, 'novel:character:list',    1::smallint, 0::bigint, 0::bigint, 0),
    (3::bigint, 'novel:character:export',  1::smallint, 0::bigint, 0::bigint, 0),
    (3::bigint, 'novel:outline:list',      1::smallint, 0::bigint, 0::bigint, 0),
    (3::bigint, 'novel:outline:export',    1::smallint, 0::bigint, 0::bigint, 0)
) AS v(role_id, perm_code, status, created_by, updated_by, version)
JOIN sys_admin_permission p ON p.code = v.perm_code AND p.deleted = 0
WHERE NOT EXISTS (
    SELECT 1 FROM sys_admin_role_permission rp
    WHERE rp.role_id = v.role_id AND rp.permission_id = p.id AND rp.deleted = 0
);

SELECT setval(
    pg_get_serial_sequence('sys_admin_role_permission', 'id'),
    GREATEST(COALESCE((SELECT MAX(id) FROM sys_admin_role_permission), 1), 1),
    false
);