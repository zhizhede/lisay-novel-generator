-- ============================================================
--  migrate-61-mirror-client-permissions-to-admin.sql
--  镜像 50 个 client permission code 到 sys_admin_permission，
--  并绑给 SUPER_ADMIN (role_id=1) 与 ADMIN (role_id=2)。
--
--  依据：docs/lisay-govel-generator开发规约.md §0 最高设计宗旨
--        "开发阶段 admin 端与 client 端权限要完全一致"
--
--  范围：当前 sys_client_permission 中以 novel:my-* 或 ai:client-* 开头的全部 code
--        （共 50 条；详见 init-81 / init-110 / init-120 / init-130 / init-140 /
--          init-145 / init-355）
--
--  设计取舍（按用户 2026-08-14 拍板）：
--    - 不合并 sys_admin_permission / sys_client_permission 两张表
--    - 不改前端 router/API 文件
--    - 不改 @RequiresPermission 注解
--    - 仅在 sys_admin_permission 里增加 50 条"镜像"code（id 段 1901-1950）
--    - 把这 50 条绑给 SUPER_ADMIN + ADMIN 两个 admin 角色
--    - USER（client role 1）已经通过 init-81/110/120/130/140/145/355 绑过全部
--      client permission（无需在 sys_admin_role_permission 表里再加）
--    - 由此：admin 端用户拿到"客户端全套业务 + AI 个人配置"的完整权限，
--      可以调任何 /api/client/* 接口（PermissionAspect 仅校验 code 是否在
--      用户权限集合里，不区分 admin/client 表）
--    - URL 前缀保留差异（按用户拍板：/api/admin/... vs /api/client/...）
--
--  幂等：ON CONFLICT DO NOTHING（PK 是 id）
--
--  验证：
--    SELECT COUNT(*) FROM sys_admin_permission WHERE id BETWEEN 1901 AND 1950;
--    -- 期望：50
--    SELECT COUNT(*) FROM sys_admin_role_permission
--    WHERE permission_id BETWEEN 1901 AND 1950;
--    -- 期望：100（50 × 2 个 admin role）
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'migrate-61 mirror client perms to admin start'; END $$;

-- ============================================================
--  1) 镜像 50 个 client permission code 到 sys_admin_permission
--  id 段 1901-1950（避开现有最大 id 906 + parser 段 711-718 + ai:skill 901-906）
--  description 标 "MIRROR of client perm:" 前缀便于追溯
-- ============================================================

INSERT INTO sys_admin_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    -- ---- novel:my-project (4) ----
    (1901, 'novel:my-project:list',   'list my projects',     1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-project:list'),
    (1902, 'novel:my-project:create', 'create my project',    1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-project:create'),
    (1903, 'novel:my-project:update', 'update my project',    1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-project:update'),
    (1904, 'novel:my-project:delete', 'delete my project',    1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-project:delete'),
    -- ---- novel:my-character (5，含 generate-stream) ----
    (1905, 'novel:my-character:list',           'list my characters',  1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-character:list'),
    (1906, 'novel:my-character:create',         'create my character', 1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-character:create'),
    (1907, 'novel:my-character:update',         'update my character', 1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-character:update'),
    (1908, 'novel:my-character:delete',         'delete my character', 1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-character:delete'),
    (1909, 'novel:my-character:generate-stream','stream gen character',1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-character:generate-stream'),
    -- ---- novel:my-outline (5) ----
    (1910, 'novel:my-outline:list',     'list my outlines',    1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-outline:list'),
    (1911, 'novel:my-outline:create',   'create my outline',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-outline:create'),
    (1912, 'novel:my-outline:update',   'update my outline',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-outline:update'),
    (1913, 'novel:my-outline:delete',   'delete my outline',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-outline:delete'),
    (1914, 'novel:my-outline:generate', 'generate my outline', 1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-outline:generate'),
    -- ---- novel:my-chapter-outline (6) ----
    (1915, 'novel:my-chapter-outline:list',     'list my chap outlines',    1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter-outline:list'),
    (1916, 'novel:my-chapter-outline:create',   'create my chap outline',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter-outline:create'),
    (1917, 'novel:my-chapter-outline:update',   'update my chap outline',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter-outline:update'),
    (1918, 'novel:my-chapter-outline:delete',   'delete my chap outline',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter-outline:delete'),
    (1919, 'novel:my-chapter-outline:generate', 'generate my chap outline', 1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter-outline:generate'),
    (1920, 'novel:my-chapter-outline:resume',   'resume my chap outline',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter-outline:resume'),
    -- ---- novel:my-chapter (7) ----
    (1921, 'novel:my-chapter:list',     'list my chapters',    1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter:list'),
    (1922, 'novel:my-chapter:create',   'create my chapter',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter:create'),
    (1923, 'novel:my-chapter:update',   'update my chapter',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter:update'),
    (1924, 'novel:my-chapter:delete',   'delete my chapter',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter:delete'),
    (1925, 'novel:my-chapter:generate', 'generate my chapter', 1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter:generate'),
    (1926, 'novel:my-chapter:resume',   'resume my chapter',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter:resume'),
    (1927, 'novel:my-chapter:publish',  'publish my chapter',  1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-chapter:publish'),
    -- ---- novel:my-material (5) ----
    (1928, 'novel:my-material:list',     'list my materials',    1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-material:list'),
    (1929, 'novel:my-material:create',   'create my material',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-material:create'),
    (1930, 'novel:my-material:update',   'update my material',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-material:update'),
    (1931, 'novel:my-material:delete',   'delete my material',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-material:delete'),
    (1932, 'novel:my-material:generate', 'generate my material', 1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-material:generate'),
    -- ---- novel:my-template (3) ----
    (1933, 'novel:my-template:list',   'list my templates',  1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-template:list'),
    (1934, 'novel:my-template:save',   'save my template',   1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-template:save'),
    (1935, 'novel:my-template:delete', 'delete my template', 1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-template:delete'),
    -- ---- novel:my-skill (2) + my-ai-chat (1) ----
    (1936, 'novel:my-skill:list',     'list my skills',    1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-skill:list'),
    (1937, 'novel:my-skill:read',     'read my skill',     1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-skill:read'),
    (1938, 'novel:my-ai-chat:invoke', 'invoke my ai-chat', 1, NOW(), NOW(), 0, 'MIRROR of client perm: novel:my-ai-chat:invoke'),
    -- ---- ai:client-provider (6) ----
    (1939, 'ai:client-provider:list',   'list my providers',  1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-provider:list'),
    (1940, 'ai:client-provider:create', 'create my provider', 1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-provider:create'),
    (1941, 'ai:client-provider:update', 'update my provider', 1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-provider:update'),
    (1942, 'ai:client-provider:delete', 'delete my provider', 1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-provider:delete'),
    (1943, 'ai:client-provider:test',   'test my provider',   1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-provider:test'),
    (1944, 'ai:client-provider:toggle', 'toggle my provider', 1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-provider:toggle'),
    -- ---- ai:client-model (6) ----
    (1945, 'ai:client-model:list',   'list my models',   1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-model:list'),
    (1946, 'ai:client-model:create', 'create my model',  1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-model:create'),
    (1947, 'ai:client-model:update', 'update my model',  1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-model:update'),
    (1948, 'ai:client-model:delete', 'delete my model',  1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-model:delete'),
    (1949, 'ai:client-model:test',   'test my model',    1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-model:test'),
    (1950, 'ai:client-model:toggle', 'toggle my model',  1, NOW(), NOW(), 0, 'MIRROR of client perm: ai:client-model:toggle')
ON CONFLICT (id) DO NOTHING;

-- ============================================================
--  2) 绑给 SUPER_ADMIN (sys_admin_role id=1)
--  role_permission id 段 5001901-5001950（避开 init-40 用的 10500+，
--  也避开任何 audit/refresh token 业务的高位段）
-- ============================================================

INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT i + 5000000, 1, i, NOW()
FROM generate_series(1901, 1950) AS i
ON CONFLICT DO NOTHING;

-- ============================================================
--  3) 绑给 ADMIN (sys_admin_role id=2)
--  role_permission id 段 6001901-6001950（避免与 SUPER_ADMIN 段冲突）
-- ============================================================

INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
SELECT i + 6000000, 2, i, NOW()
FROM generate_series(1901, 1950) AS i
ON CONFLICT DO NOTHING;

-- ============================================================
--  4) USER (sys_client_role id=1) 不需要在 sys_admin_role_permission 表里加
--     —— init-81/110/120/130/140/145/355 已经把全部 50 条绑到 USER。
--     §0 "USER 也绑" 在 client 侧已天然满足。
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'migrate-61 mirror client perms OK (50 perms + 100 admin role bindings)'; END $$;