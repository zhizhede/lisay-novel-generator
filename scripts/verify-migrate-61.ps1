$sql = @"
-- 验证 1: 镜像 perm 数
SELECT COUNT(*) AS mirror_perms FROM sys_admin_permission WHERE id BETWEEN 1901 AND 1950;
-- 验证 2: role binding 总数
SELECT COUNT(*) AS total_bindings FROM sys_admin_role_permission WHERE permission_id BETWEEN 1901 AND 1950;
-- 验证 3: 按 role 分组
SELECT r.code, COUNT(*) AS perm_count
FROM sys_admin_role r
JOIN sys_admin_role_permission rp ON rp.role_id = r.id
JOIN sys_admin_permission p ON p.id = rp.permission_id
WHERE p.id BETWEEN 1901 AND 1950
GROUP BY r.code
ORDER BY r.code;
-- 验证 4: 全部镜像 code
SELECT code FROM sys_admin_permission WHERE id BETWEEN 1901 AND 1950 ORDER BY id;
-- 验证 5: 客户端 code 完整度
SELECT COUNT(*) AS client_perm_total FROM sys_client_permission WHERE code LIKE 'novel:my-%' OR code LIKE 'ai:client-%';
"@
$sql | docker exec -i pg-vector psql -U postgres -d novel_generator 2>&1 | Out-Host