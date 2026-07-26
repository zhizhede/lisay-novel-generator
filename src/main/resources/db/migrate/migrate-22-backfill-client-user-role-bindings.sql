-- ============================================================
--  migrate-22-backfill-client-user-role-bindings.sql
--  回填历史 client 用户（register() 上线前已创建但没绑角色的用户）→ USER 角色
--
--  适用场景：
--    之前手工 insert / 通过旧代码注册的 client 用户，sys_client_user_role 没记录
--    跑完这条后他们能正常登录并访问 ai:client-* 端点
--
--  完全 idempotent：NOT EXISTS 子句保证只补缺失的
--  不会重复绑定已有 user_role
--
--  前置：migrate-21-ensure-client-default-role-and-permission-bindings.sql 已执行
--  执行：psql -d novel_generator -f src/main/resources/db/migrate/migrate-22-backfill-client-user-role-bindings.sql
-- ============================================================

INSERT INTO sys_client_user_role (user_id, role_id, status, create_time, update_time, deleted, created_by, updated_by)
SELECT u.id, r.id, 1, NOW(), NOW(), 0, NULL, NULL
FROM sys_client_user u
CROSS JOIN sys_client_role r
WHERE r.code = 'USER'
  AND r.deleted = 0
  AND u.deleted = 0
  AND NOT EXISTS (
      SELECT 1
      FROM sys_client_user_role ur
      WHERE ur.user_id = u.id
        AND ur.role_id = r.id
        AND ur.deleted = 0
  );

-- 自检：绑定数量
-- SELECT COUNT(*) FROM sys_client_user_role ur
-- JOIN sys_client_user u ON u.id = ur.user_id AND u.deleted = 0
-- JOIN sys_client_role r ON r.id = ur.role_id AND r.deleted = 0
-- WHERE r.code = 'USER' AND ur.deleted = 0;
-- 预期：= 未回填前的活跃 client 用户数