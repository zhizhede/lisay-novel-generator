$sql = @"
-- 关键验证：admin 用户 (username='admin') 是否真正拥有全部 50 个 my-* / ai:client-* code?
SELECT
  COUNT(*) AS total,
  COUNT(*) FILTER (WHERE p.code LIKE 'novel:my-%' OR p.code LIKE 'ai:client-%') AS mirror_perms
FROM sys_admin_user u
JOIN sys_admin_user_role ur ON ur.user_id = u.id
JOIN sys_admin_role_permission rp ON rp.role_id = ur.role_id
JOIN sys_admin_permission p ON p.id = rp.permission_id
WHERE u.username = 'admin' AND p.deleted = 0;

-- admin 用户拥有的前 20 个 my-* code
SELECT p.code
FROM sys_admin_user u
JOIN sys_admin_user_role ur ON ur.user_id = u.id
JOIN sys_admin_role_permission rp ON rp.role_id = ur.role_id
JOIN sys_admin_permission p ON p.id = rp.permission_id
WHERE u.username = 'admin' AND p.deleted = 0
  AND (p.code LIKE 'novel:my-%' OR p.code LIKE 'ai:client-%')
ORDER BY p.code
LIMIT 20;

-- 反向：client USER 角色拥有的 admin-only code 数（应该 = 0，证明 §0 未越界污染 client）
SELECT COUNT(*) AS admin_codes_in_user
FROM sys_client_role_permission rp
JOIN sys_client_permission p ON p.id = rp.permission_id
JOIN sys_client_role r ON r.id = rp.role_id
WHERE p.code NOT LIKE 'novel:my-%' AND p.code NOT LIKE 'ai:client-%';

-- 反向：client USER 角色拥有的 client code 数（应该 = 50）
SELECT COUNT(*) AS client_codes_in_user
FROM sys_client_role_permission rp
JOIN sys_client_permission p ON p.id = rp.permission_id
JOIN sys_client_role r ON r.id = rp.role_id
WHERE r.code = 'USER';
"@
$sql | docker exec -i pg-vector psql -U postgres -d novel_generator 2>&1 | Out-Host