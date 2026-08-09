-- ============================================================
--  init-360-parser-permissions.sql  ⚠️ 已废弃 ⚠️
--
--  本文件历史：初版打算用通用 sys_role / sys_permission 表做权限码绑定。
--  问题：sys_role / sys_permission 这两张表从未在 init-20 中被 CREATE，
--        且全代码库无任何 Java 引用（纯死表）。
--  因此本文件即使被执行也会因 "relation does not exist" 报错。
--
--  替代文件：init-355-parser-permissions.sql
--    - 使用项目实际的 sys_admin_* / sys_client_* 表
--    - admin 段 SUPER_ADMIN + ADMIN 全绑定（6 条）
--    - client 段 USER + VIP 全绑定（6 条）
--    - AUDITOR 不绑（仅做内容 review，无业务操作）
--
--  本文件保留用于：
--    1. 历史记录与决策审计
--    2. 防止后续开发者误以为 "init-360 是正确的 parser 权限脚本"
--
--  ⚠️ 不要在本文件中添加任何新逻辑。修改请改 init-355-parser-permissions.sql。
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-360-parser-permissions.sql SKIPPED (已废弃，请使用 init-355-parser-permissions.sql)'; END $$;

-- 以下为历史内容，已废弃，保留供对照参考：
--
-- INSERT INTO sys_permission (id, type, code, name, ...)
-- ...
-- ============================================================

-- 旧代码已禁用，避免误运行
/*
INSERT INTO sys_permission (id, type, code, name, category, sort_order, status, create_time, update_time)
VALUES
    (1, 'CLIENT', 'novel:parser:start',   '启动解析',        'parser', 1, 1, NOW(), NOW()),
    ...
*/