-- ============================================================
--  migrate-27-mark-old-tables-deprecated.sql
--  Phase 0 / Step 3 — 标记老表 deprecated（不改 schema,只加 COMMENT）
--
--  目的：
--    1. 让所有 DBA / 开发者一眼看到老表已被废弃，避免误用
--    2. 保留老表作 fallback：Phase 4 之前不可删除
--    3. 给 Phase 4 删除老表提供时间戳依据
--
--  [P3-2026-08-16 v2] 修复 v1: PL/pgSQL DO 块里 DDL (COMMENT) 不支持变量替换，
--   改为 10 条直接 COMMENT ON TABLE 语句
--
--  不破坏现状：
--    只执行 COMMENT ON TABLE
--    不动数据 / 不改 DDL / 不加列
--
--  执行：
--    psql -d novel_generator -f src/main/resources/db/migrate/migrate-27-mark-old-tables-deprecated.sql
--
--  回滚：
--    COMMENT ON TABLE sys_admin_user IS 'admin user table';
-- ============================================================

-- admin 端 5 张
COMMENT ON TABLE sys_admin_user             IS '[DEPRECATED 2026-08-16] replaced by sys_user (P3 RBAC v2 refactor). Will be DROPPED in Phase 4. DO NOT USE in new code.';
COMMENT ON TABLE sys_admin_role             IS '[DEPRECATED 2026-08-16] replaced by sys_role (P3 RBAC v2 refactor). Will be DROPPED in Phase 4. DO NOT USE in new code.';
COMMENT ON TABLE sys_admin_permission       IS '[DEPRECATED 2026-08-16] replaced by sys_permission (P3 RBAC v2 refactor). Will be DROPPED in Phase 4. DO NOT USE in new code.';
COMMENT ON TABLE sys_admin_user_role        IS '[DEPRECATED 2026-08-16] replaced by sys_user_role (P3 RBAC v2 refactor). Will be DROPPED in Phase 4. DO NOT USE in new code.';
COMMENT ON TABLE sys_admin_role_permission  IS '[DEPRECATED 2026-08-16] replaced by sys_role_permission (P3 RBAC v2 refactor). Will be DROPPED in Phase 4. DO NOT USE in new code.';

-- client 端 5 张
COMMENT ON TABLE sys_client_user            IS '[DEPRECATED 2026-08-16] replaced by sys_user (P3 RBAC v2 refactor). Will be DROPPED in Phase 4. DO NOT USE in new code.';
COMMENT ON TABLE sys_client_role            IS '[DEPRECATED 2026-08-16] replaced by sys_role (P3 RBAC v2 refactor). Will be DROPPED in Phase 4. DO NOT USE in new code.';
COMMENT ON TABLE sys_client_permission      IS '[DEPRECATED 2026-08-16] replaced by sys_permission (P3 RBAC v2 refactor). Will be DROPPED in Phase 4. DO NOT USE in new code.';
COMMENT ON TABLE sys_client_user_role       IS '[DEPRECATED 2026-08-16] replaced by sys_user_role (P3 RBAC v2 refactor). Will be DROPPED in Phase 4. DO NOT USE in new code.';
COMMENT ON TABLE sys_client_role_permission IS '[DEPRECATED 2026-08-16] replaced by sys_role_permission (P3 RBAC v2 refactor). Will be DROPPED in Phase 4. DO NOT USE in new code.';

-- ============================================================
--  自检
-- ============================================================
-- SELECT tablename, obj_description(c.oid) AS comment
-- FROM pg_tables t
-- JOIN pg_class c ON c.relname = t.tablename
--   AND c.relnamespace = (SELECT oid FROM pg_namespace WHERE nspname = t.schemaname)
-- WHERE (tablename LIKE 'sys_admin_%' OR tablename LIKE 'sys_client_%')
--   AND schemaname = 'public'
-- ORDER BY tablename;
--   预期：10 行，每行 comment 含 '[DEPRECATED 2026-08-16]'
-- ============================================================