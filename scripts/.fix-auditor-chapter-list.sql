-- Bind AUDITOR (role_id=3) -> all novel:chapter:* read-only permissions
-- (excludes novel:chapter:generate which is admin-only)
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, status, created_by, updated_by, version)
SELECT (SELECT COALESCE(MAX(id), 9000) FROM sys_admin_role_permission) + ROW_NUMBER() OVER (),
       3, p.id, 1, 1, 1, 0
FROM sys_admin_permission p
WHERE p.code LIKE 'novel:chapter:%'
  AND p.code != 'novel:chapter:generate'
  AND p.deleted = 0
  AND NOT EXISTS (
    SELECT 1 FROM sys_admin_role_permission rp
    WHERE rp.role_id = 3 AND rp.permission_id = p.id AND rp.deleted = 0
  );