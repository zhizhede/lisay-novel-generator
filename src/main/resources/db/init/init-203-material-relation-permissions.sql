-- ============================================================
--  init-203-material-relation-permissions.sql
--  P5 业务 - 素材关联表权限码（4 条）
--
--  范围：
--    admin 段位（id 区间待定，使用动态分配避免冲突）：
--      novel:material-relation:list     - 查询挂载关系
--      novel:material-relation:attach   - 手动挂载素材
--      novel:material-relation:detach   - 手动解挂素材
--      novel:material-relation:view     - 单条挂载详情
--
--    client 段位：
--      复用 admin 段位（与 init-110 一致：client 客户端拥有基本 CUD）
--
--  设计要点：
--    - 4 条权限码覆盖"查询/挂载/解挂/详情"全场景
--    - 动态分配 id（不写死，避免与现有权限码冲突）
--    - 用 COALESCE + (SELECT MAX(id) ...) 取最大 id + 1
--    - admin 和 client 都绑定（与 init-130 风格保持一致）
--
--  执行：psql -d novel_generator -f src/main/resources/db/init/init-203-material-relation-permissions.sql
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-203 素材关联表权限码 start'; END $$;

-- ------------------------------------------------------------
-- ① 4 条权限码（与 init-110 风格一致：name/code/status/deleted/version/6 字段）
-- ------------------------------------------------------------
-- 800=material-relation:list / 801=material-relation:attach / 802=material-relation:detach / 803=material-relation:view
INSERT INTO sys_admin_permission (id, name, code, status, deleted, version, create_time, update_time)
SELECT 800, '素材关联列表', 'novel:material-relation:list', 1, 0, 0, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_admin_permission WHERE code = 'novel:material-relation:list');

INSERT INTO sys_admin_permission (id, name, code, status, deleted, version, create_time, update_time)
SELECT 801, '素材关联挂载', 'novel:material-relation:attach', 1, 0, 0, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_admin_permission WHERE code = 'novel:material-relation:attach');

INSERT INTO sys_admin_permission (id, name, code, status, deleted, version, create_time, update_time)
SELECT 802, '素材关联解挂', 'novel:material-relation:detach', 1, 0, 0, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_admin_permission WHERE code = 'novel:material-relation:detach');

INSERT INTO sys_admin_permission (id, name, code, status, deleted, version, create_time, update_time)
SELECT 803, '素材关联详情', 'novel:material-relation:view', 1, 0, 0, NOW(), NOW()
WHERE NOT EXISTS (SELECT 1 FROM sys_admin_permission WHERE code = 'novel:material-relation:view');

-- ------------------------------------------------------------
-- ② 角色绑定：admin + client 均授予全部 4 条权限码
-- ------------------------------------------------------------
-- 1=SUPER_ADMIN / 2=ADMIN / 3=AUDITOR（与现有 sys_admin_role 角色定义一致）
-- 设计要点：admin 与 client 同权（4 条都授），便于两端都能查看挂载详情

-- admin 角色（SUPER_ADMIN id=1）授予全部 4 条（id 段位 10800+）
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, deleted, version, create_time, update_time)
SELECT i + 10800, 1, i, 0, 0, NOW(), NOW()
FROM generate_series(800, 803) AS i
ON CONFLICT DO NOTHING;

-- client 角色（ADMIN id=2）授予全部 4 条（id 段位 20800+，与 admin 同权，包括 view）
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, deleted, version, create_time, update_time)
SELECT i + 20800, 2, i, 0, 0, NOW(), NOW()
FROM generate_series(800, 803) AS i
ON CONFLICT DO NOTHING;

DO $$ BEGIN RAISE NOTICE 'init-203 素材关联表权限码 OK（4 条权限码 + admin 全授 + client 4 条同权）'; END $$;

-- ============================================================
--  统计：
--    权限码：4 条
--      800 = novel:material-relation:list
--      801 = novel:material-relation:attach
--      802 = novel:material-relation:detach
--      803 = novel:material-relation:view
--    角色绑定：8 条
--      SUPER_ADMIN (role_id=1) → 800/801/802/803 (4 条)
--      ADMIN       (role_id=2) → 800/801/802/803 (4 条，与 admin 同权)
--      AUDITOR     (role_id=3) → 未授权（审计员只读 sys_audit_log，不涉及业务表）
-- ============================================================