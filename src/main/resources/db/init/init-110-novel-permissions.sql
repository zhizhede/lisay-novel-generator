-- ============================================================
--  init-110-novel-permissions.sql
--  小说业务模块 - 权限码（admin 12 + client 12 = 24 codes）
--
--  段位：
--    601-612  admin 侧（管理后台可看所有用户项目）
--    621-632  client 侧（普通用户只看自己的项目）
--
--  依赖：init-30-sys-dict.sql（sys_admin_permission + roles 必须存在）
--  依赖：init-40-sys-bindings.sql（SUPER_ADMIN 已绑全）
--  依赖：init-81-client-ai-config-permissions.sql（CLIENT 角色结构）
--  设计：docs/plans/p3/2026-07-26-novel-business-design.md §4
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-110 小说业务权限码 start'; END $$;

-- ------------------------------------------------------------
-- §1 admin 权限码（601-612，共 12 条）
-- ------------------------------------------------------------
INSERT INTO sys_admin_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    (601, 'novel:project:list',        'list projects',           1, NOW(), NOW(), 0, 'List all novel projects (admin scope)'),
    (602, 'novel:project:create',      'create project',          1, NOW(), NOW(), 0, 'Create a novel project'),
    (603, 'novel:project:update',      'update project',          1, NOW(), NOW(), 0, 'Update a novel project (title/description/style_guide_id)'),
    (604, 'novel:project:delete',      'delete project',          1, NOW(), NOW(), 0, 'Soft-delete a novel project'),
    (605, 'novel:character:list',      'list characters',         1, NOW(), NOW(), 0, 'List characters under a project (admin scope)'),
    (606, 'novel:character:create',    'create character',        1, NOW(), NOW(), 0, 'Create a character under a project'),
    (607, 'novel:character:update',    'update character',        1, NOW(), NOW(), 0, 'Update character settings (name/personality/speech_style)'),
    (608, 'novel:character:delete',    'delete character',        1, NOW(), NOW(), 0, 'Soft-delete a character'),
    (609, 'novel:outline:list',        'list outlines',           1, NOW(), NOW(), 0, 'List outlines under a project'),
    (610, 'novel:outline:generate',    'generate outline',        1, NOW(), NOW(), 0, 'Trigger AI outline generation (calls Skill novel.outline.v1)'),
    (611, 'novel:chapter:list',        'list chapters',           1, NOW(), NOW(), 0, 'List chapters under a project (status filtering)'),
    (612, 'novel:chapter:publish',     'publish chapter',         1, NOW(), NOW(), 0, 'Mark a chapter as published (status 0→4, locks content)')
ON CONFLICT (id) DO NOTHING;

-- SUPER_ADMIN (role 1) 绑全 12 条 601-612
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT i + 10600, 1, i, NOW() FROM generate_series(601, 612) AS i
ON CONFLICT DO NOTHING;

-- ADMIN (role 2) 绑 list/publish 4 条：601 / 609 / 611 / 612
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES
    (20601, 2, 601, NOW()),  -- list projects
    (20609, 2, 609, NOW()),  -- list outlines
    (20611, 2, 611, NOW()),  -- list chapters
    (20612, 2, 612, NOW())   -- publish chapter
ON CONFLICT DO NOTHING;

-- ------------------------------------------------------------
-- §2 client 权限码（621-632，共 12 条）
-- ------------------------------------------------------------
INSERT INTO sys_client_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    (621, 'novel:my-project:list',        'list my projects',           1, NOW(), NOW(), 0, 'List current user projects (data-scope filtered)'),
    (622, 'novel:my-project:create',      'create my project',          1, NOW(), NOW(), 0, 'Create a novel project owned by current user'),
    (623, 'novel:my-project:update',      'update my project',          1, NOW(), NOW(), 0, 'Update own project (title/description/style_guide_id)'),
    (624, 'novel:my-project:delete',      'delete my project',          1, NOW(), NOW(), 0, 'Soft-delete own project'),
    (625, 'novel:my-character:list',      'list my characters',         1, NOW(), NOW(), 0, 'List characters under own projects'),
    (626, 'novel:my-character:create',    'create my character',        1, NOW(), NOW(), 0, 'Create a character under own project'),
    (627, 'novel:my-character:update',    'update my character',        1, NOW(), NOW(), 0, 'Update own character settings'),
    (628, 'novel:my-character:delete',    'delete my character',        1, NOW(), NOW(), 0, 'Soft-delete own character'),
    (629, 'novel:my-outline:list',        'list my outlines',           1, NOW(), NOW(), 0, 'List outlines under own projects'),
    (630, 'novel:my-outline:generate',    'generate my outline',        1, NOW(), NOW(), 0, 'Trigger AI outline generation for own project'),
    (631, 'novel:my-chapter:list',        'list my chapters',           1, NOW(), NOW(), 0, 'List chapters under own projects'),
    (632, 'novel:my-chapter:publish',     'publish my chapter',         1, NOW(), NOW(), 0, 'Mark own chapter as published')
ON CONFLICT (id) DO NOTHING;

-- 假设普通用户角色 role_id = 1（按 init-40-sys-bindings.sql 约定）
-- 普通用户绑全 12 条 621-632
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
SELECT i + 10620, 1, i, NOW() FROM generate_series(621, 632) AS i
ON CONFLICT DO NOTHING;

DO $$ BEGIN RAISE NOTICE 'init-110 小说业务权限码 OK（admin 12 + client 12 = 24 codes）'; END $$;

-- ============================================================
--  统计：
--    admin 段：601-612（12 条）
--      - SUPER_ADMIN 绑 12 条（全权限）
--      - ADMIN      绑  4 条（list/publish）
--    client 段：621-632（12 条）
--      - 普通用户   绑 12 条（全权限，自己项目）
-- ============================================================