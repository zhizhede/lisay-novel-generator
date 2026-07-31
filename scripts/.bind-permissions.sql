INSERT INTO sys_admin_role_permission (id, role_id, permission_id, status, created_by, updated_by, version)
SELECT * FROM (VALUES
    (8001::bigint, 1::bigint, 701::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (8002::bigint, 1::bigint, 702::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (8003::bigint, 2::bigint, 701::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (8004::bigint, 2::bigint, 702::bigint, 1::smallint, 0::bigint, 0::bigint, 0)
) AS v(id, role_id, permission_id, status, created_by, updated_by, version)
WHERE NOT EXISTS (
    SELECT 1 FROM sys_admin_role_permission
    WHERE role_id = v.role_id AND permission_id = v.permission_id AND deleted = 0
);