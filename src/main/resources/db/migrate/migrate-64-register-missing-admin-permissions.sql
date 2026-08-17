-- ============================================================
--  migrate-64-register-missing-admin-permissions.sql
--  补注册 admin 端从未落库的权限码（菜单引用 + 后端 @RequiresPermission 强制）
--
--  ⚠️  背景（2026-08-17 排查结论）：
--      init-120 注释"实际权限码定义在 P3/P4 各 controller 提交时已经写好"
--      是虚假承诺 —— sys_admin_permission / sys_permission 里 613-635 / 701-702
--      从未真正 INSERT 过。导致：
--        a) 前端 Layout ALL_MENUS 声明了码 → 数据库无此码 → 菜单永远被过滤
--        b) 后端 @RequiresPermission 强制 outline CRUD / chapter generate /
--           chapter-outline generate → 数据库无此码 → 任何 admin 调用都 403
--        c) init-120 §1.1-1.4 在旧表插的 role_permission 全是"孤儿绑定"
--           （permission_id 引用不存在的行），migrate-26 复制新表时被忽略
--
--  本脚本做两件事：
--    §1 补注册权限码（旧表 sys_admin_permission + 新表 sys_permission 同时写）
--    §2 补绑定 role 1 (SUPER_ADMIN) 全部 + role 2 (ADMIN) 读/生成子集
--        （旧表 sys_admin_role_permission + 新表 sys_role_permission 同时写）
--    §3 验证：报告新注册码的 role 绑定，孤儿绑定数应为 0
--
--  段位（沿用 init-120 规划注释，仅取真实被引用的码）：
--    613  novel:worldbuilding:list      世界观库（菜单）
--    614  novel:chapter-outline:list    细纲库（菜单；后端生成用 702）
--    615  novel:material:list           素材库（菜单）
--    616  novel:material:create         素材库（规划 CRUD）
--    617  novel:material:update         素材库（规划 CRUD）
--    618  novel:material:delete         素材库（规划 CRUD）
--    619  novel:character:generate-stream  角色档案流式（规划）
--    620  novel:template:list           模板库（菜单）
--    621  novel:template:save           模板库（规划 CRUD）
--    622  novel:template:delete         模板库（规划 CRUD）
--    623  novel:template:reload         模板库（规划 CRUD）
--    626  novel:outline:create          大纲库（后端强制 @RequiresPermission）
--    627  novel:outline:update          大纲库（后端强制）
--    628  novel:outline:delete          大纲库（后端强制）
--    630  ai:skill:list                 Skill 库（菜单）
--    631  ai:skill:read                 Skill 库（规划）
--    632  ai:skill:update               Skill 库（规划）
--    633  ai:skill:delete               Skill 库（规划）
--    634  ai:skill:reload               Skill 库（规划）
--    635  ai:skill:audit                Skill 库（规划）
--    701  novel:chapter:generate        成品库（后端强制）
--    702  novel:chapter-outline:generate 细纲库（后端强制）
--
--  执行后必须热重载 AOP 缓存：
--    curl -X POST /api/sys/role/reload  （仅 SUPER_ADMIN，否则需重启后端）
--
--  前端 localStorage 缓存的 admin_permissions 也要刷新（重新登录即可）。
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'migrate-64 补注册缺失 admin 权限码 start'; END $$;

-- ===========================================================
-- §1 补注册权限码（新旧表同时写）
-- ===========================================================

-- 1a. 旧表 sys_admin_permission（角色管理 UI 数据源）
INSERT INTO sys_admin_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    (613, 'novel:worldbuilding:list',       'list worldbuilding',           1, NOW(), NOW(), 0, 'List worldbuilding entries under a project'),
    (614, 'novel:chapter-outline:list',     'list chapter outlines',        1, NOW(), NOW(), 0, 'List chapter-outline tree under a project'),
    (615, 'novel:material:list',            'list materials',               1, NOW(), NOW(), 0, 'List material/素材 entries'),
    (616, 'novel:material:create',          'create material',              1, NOW(), NOW(), 0, 'Create a material/素材 entry'),
    (617, 'novel:material:update',          'update material',              1, NOW(), NOW(), 0, 'Update a material/素材 entry'),
    (618, 'novel:material:delete',          'delete material',              1, NOW(), NOW(), 0, 'Soft-delete a material/素材 entry'),
    (619, 'novel:character:generate-stream','generate character stream',     1, NOW(), NOW(), 0, 'Trigger 5-layer streaming character generation'),
    (620, 'novel:template:list',            'list templates',               1, NOW(), NOW(), 0, 'List generation templates'),
    (621, 'novel:template:save',            'save template',                1, NOW(), NOW(), 0, 'Create/update a generation template'),
    (622, 'novel:template:delete',          'delete template',              1, NOW(), NOW(), 0, 'Soft-delete a generation template'),
    (623, 'novel:template:reload',          'reload template',              1, NOW(), NOW(), 0, 'Reload template registry'),
    (626, 'novel:outline:create',           'create outline',               1, NOW(), NOW(), 0, 'Create an outline node'),
    (627, 'novel:outline:update',           'update outline',               1, NOW(), NOW(), 0, 'Update an outline node'),
    (628, 'novel:outline:delete',           'delete outline',               1, NOW(), NOW(), 0, 'Soft-delete an outline node'),
    (630, 'ai:skill:list',                  'list AI skills',               1, NOW(), NOW(), 0, 'List AI skill definitions'),
    (631, 'ai:skill:read',                  'read AI skill',                1, NOW(), NOW(), 0, 'Read AI skill detail'),
    (632, 'ai:skill:update',                'update AI skill',              1, NOW(), NOW(), 0, 'Update AI skill definition'),
    (633, 'ai:skill:delete',                'delete AI skill',              1, NOW(), NOW(), 0, 'Soft-delete AI skill definition'),
    (634, 'ai:skill:reload',                'reload AI skill registry',     1, NOW(), NOW(), 0, 'Reload skill registry from DB'),
    (635, 'ai:skill:audit',                 'audit AI skill',               1, NOW(), NOW(), 0, 'Audit AI skill usage/logs'),
    (701, 'novel:chapter:generate',         'generate chapter',             1, NOW(), NOW(), 0, 'Trigger AI chapter generation'),
    (702, 'novel:chapter-outline:generate', 'generate chapter outline',     1, NOW(), NOW(), 0, 'Trigger AI chapter-outline generation')
ON CONFLICT (id) DO NOTHING;

-- 1b. 新表 sys_permission（SysPermissionAspect + /admin/me/permissions 数据源）
--     仅插入 §1a 中真正新增的行（新表可能已存在部分旧码，用 NOT EXISTS 防 code 撞）
INSERT INTO sys_permission (
    id, code, name, type, description, status,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT a.id, a.code, a.name, 'ADMIN', a.description, a.status,
       0, a.create_time, a.update_time, 0, NULL, NULL
FROM sys_admin_permission a
WHERE a.id IN (613, 614, 615, 616, 617, 618, 619, 620, 621, 622, 623,
               626, 627, 628, 630, 631, 632, 633, 634, 635, 701, 702)
  AND a.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM sys_permission p
                   WHERE p.code = a.code AND p.deleted = 0)
ON CONFLICT (id) DO NOTHING;

-- ===========================================================
-- §2 补绑定 role（新旧表同时写）
--    role 1 = SUPER_ADMIN 绑全部 22 条
--    role 2 = ADMIN      绑读/生成子集 8 条（613/614/615/620/630/631/701/702）
-- ===========================================================

-- 2a. 旧表 sys_admin_role_permission
--     role 1 绑定 id 沿用 role_id*10000 + perm_id 约定（10613..10702）
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT 10000 + p.id, 1, p.id, NOW()
FROM sys_admin_permission p
WHERE p.id IN (613, 614, 615, 616, 617, 618, 619, 620, 621, 622, 623,
               626, 627, 628, 630, 631, 632, 633, 634, 635, 701, 702)
  AND p.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM sys_admin_role_permission rp
                   WHERE rp.role_id = 1 AND rp.permission_id = p.id AND rp.deleted = 0)
ON CONFLICT DO NOTHING;

--     role 2 绑定子集
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT 20000 + p.id, 2, p.id, NOW()
FROM sys_admin_permission p
WHERE p.id IN (613, 614, 615, 620, 630, 631, 701, 702)
  AND p.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM sys_admin_role_permission rp
                   WHERE rp.role_id = 2 AND rp.permission_id = p.id AND rp.deleted = 0)
ON CONFLICT DO NOTHING;

-- 2b. 新表 sys_role_permission（id/role_id/permission_id 不偏移，与 migrate-26 约定一致）
INSERT INTO sys_role_permission (
    id, role_id, permission_id,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT 10000 + p.id, 1, p.id, 0, NOW(), NOW(), 0, NULL, NULL
FROM sys_permission p
WHERE p.id IN (613, 614, 615, 616, 617, 618, 619, 620, 621, 622, 623,
               626, 627, 628, 630, 631, 632, 633, 634, 635, 701, 702)
  AND p.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM sys_role_permission rp
                   WHERE rp.role_id = 1 AND rp.permission_id = p.id AND rp.deleted = 0)
ON CONFLICT (role_id, permission_id) WHERE deleted = 0 DO NOTHING;

INSERT INTO sys_role_permission (
    id, role_id, permission_id,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT 20000 + p.id, 2, p.id, 0, NOW(), NOW(), 0, NULL, NULL
FROM sys_permission p
WHERE p.id IN (613, 614, 615, 620, 630, 631, 701, 702)
  AND p.deleted = 0
  AND NOT EXISTS (SELECT 1 FROM sys_role_permission rp
                   WHERE rp.role_id = 2 AND rp.permission_id = p.id AND rp.deleted = 0)
ON CONFLICT (role_id, permission_id) WHERE deleted = 0 DO NOTHING;

-- ===========================================================
-- §3 验证：新注册码必须全部有绑定，且新表无孤儿绑定
-- ===========================================================
DO $$
DECLARE
    rec RECORD;
    cnt_missing INT := 0;
    cnt_orphan INT := 0;
    ids INT[] := ARRAY[613, 614, 615, 616, 617, 618, 619, 620, 621, 622, 623,
                       626, 627, 628, 630, 631, 632, 633, 634, 635, 701, 702];
    i INT;
BEGIN
    RAISE NOTICE '=== §3 新注册 admin 权限码绑定报告（新表 sys_role_permission） ===';
    FOREACH i IN ARRAY ids
    LOOP
        SELECT COALESCE(string_agg(r.code, ',' ORDER BY r.code), '<UNBOUND>')
        INTO rec
        FROM sys_role_permission rp
        JOIN sys_role r ON r.id = rp.role_id
        WHERE rp.permission_id = i AND rp.deleted = 0 AND r.deleted = 0;

        IF rec IS NULL THEN
            RAISE NOTICE 'perm % -> <UNBOUND>', i;
            cnt_missing := cnt_missing + 1;
        ELSE
            RAISE NOTICE 'perm % -> roles=[%]', i, rec;
        END IF;
    END LOOP;

    -- 孤儿绑定检查：新表 sys_role_permission 引用不存在的 permission
    SELECT COUNT(*) INTO cnt_orphan
    FROM sys_role_permission rp
    WHERE rp.deleted = 0
      AND NOT EXISTS (SELECT 1 FROM sys_permission p WHERE p.id = rp.permission_id AND p.deleted = 0);

    RAISE NOTICE '=== 未绑定 role 的权限码 % 条，孤儿 role_permission % 条 ===', cnt_missing, cnt_orphan;
    IF cnt_missing > 0 THEN
        RAISE WARNING '存在 % 条权限码未绑定任何 role', cnt_missing;
    END IF;
    IF cnt_orphan > 0 THEN
        RAISE WARNING '新表存在 % 条孤儿 role_permission（引用不存在的 permission_id）', cnt_orphan;
    END IF;
END $$;

DO $$ BEGIN RAISE NOTICE 'migrate-64 补注册缺失 admin 权限码 OK'; END $$;
