-- =============================================================================
--  init-140-client-generation-permissions.sql
--  P4 client 端"生成 + 列表补漏"权限码
--
--  背景：init-110/120/130 漏定义了以下 11 条权限码：
--    1. novel:my-character:generate-stream   (MyCharacters 的 AI 生成角色)
--    2. novel:my-chapter-outline:list        (细纲库菜单路由 meta + 列表接口)
--    3. novel:my-chapter-outline:generate    (MyChapterOutlines 的 AI 生成细纲)
--    4. novel:my-chapter-outline:resume      (细纲流式断点续传)
--    5. novel:my-chapter:generate            (MyChapters 的 AI 生成章节正文 ★ 用户最关心)
--    6. novel:my-chapter:resume              (章节流式断点续传)
--    7. novel:my-material:list               (素材库菜单路由 meta + 列表接口)
--    8. novel:my-material:generate           (MyMaterials 的 AI 生成素材)
--    9. novel:my-ai-chat:invoke              (/ai-chat-lab 菜单路由 meta)
--   10. novel:my-skill:list                  (/my/skill 菜单路由 meta)
--
--  第二个问题：init-110 §2 第 71-73 行只给 USER (role_id=1) 绑 621-632，
--              没绑 VIP (role_id=2)。本脚本同时补齐 USER + VIP 两个角色。
--
--  模式完全照抄 init-130：
--    - id 用 next_perm_id + offset 动态分配（避免与 init-110/120/130 冲突）
--    - 角色绑定用 NOT EXISTS 防重，可重复执行
--    - sys_client_role 用 code IN ('USER','VIP') 双重绑定
--
--  依赖：init-30-sys-dict.sql (sys_client_role USER/VIP 必须已存在)
--  依赖：init-110-novel-permissions.sql (基础码已就绪，本脚本补充)
--  依赖：init-130-novel-crud-permissions.sql (CRUD 增删改已就绪)
-- =============================================================================

DO $$ BEGIN RAISE NOTICE 'init-140 client 生成 + 列表补漏 权限码 start'; END $$;

-- =============================================================================
-- §1 新增 10 条缺失的 client 端 permission code（id 动态分配，避开 init-110/120/130）
-- =============================================================================
DO $$
DECLARE
    next_perm_id bigint := (SELECT COALESCE(MAX(id), 0) FROM sys_client_permission) + 1;
BEGIN
    INSERT INTO sys_client_permission (id, code, name, status, description, deleted, create_time, update_time, created_by, updated_by, version)
    VALUES
        -- 角色档案 AI 生成
        (next_perm_id + 0,  'novel:my-character:generate-stream',  'AI 生成角色档案',  1, '流式生成我的角色档案（4 层结构 + SPI L1）',           0, NOW(), NOW(), 1, 1, 0),
        -- 细纲库三件套
        (next_perm_id + 1,  'novel:my-chapter-outline:list',       '查询我的细纲',    1, '查询当前用户的细纲列表（细纲库菜单）',                0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 2,  'novel:my-chapter-outline:generate',   'AI 生成细纲',      1, '流式生成我的细纲（场景级 JSON）',                    0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 3,  'novel:my-chapter-outline:resume',     '细纲续传',        1, '细纲流式生成的断点续传',                              0, NOW(), NOW(), 1, 1, 0),
        -- 章节正文生成 + 续传（用户最关心的入口）
        (next_perm_id + 4,  'novel:my-chapter:generate',           'AI 生成章节正文', 1, '流式生成我的章节正文（SPI L1/L2/L3 + 4 层角色卡）',    0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 5,  'novel:my-chapter:resume',             '章节续传',        1, '章节流式生成的断点续传',                              0, NOW(), NOW(), 1, 1, 0),
        -- 素材库两件套
        (next_perm_id + 6,  'novel:my-material:list',              '查询我的素材',    1, '查询当前用户的素材列表（素材库菜单）',                0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 7,  'novel:my-material:generate',          'AI 生成素材',      1, '流式生成我的素材',                                    0, NOW(), NOW(), 1, 1, 0),
        -- 路由 meta 引用但 controller 未建的占位权限（防止菜单永远不显示）
        (next_perm_id + 8,  'novel:my-ai-chat:invoke',             'AI 对话实验室',    1, 'AI 对话实验室入口（路由 meta 占位）',                0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 9,  'novel:my-skill:list',                 'Skill 库只读',    1, '查询 Skill 列表（只读，路由 meta 占位）',            0, NOW(), NOW(), 1, 1, 0)
    ON CONFLICT DO NOTHING;
END $$;

-- =============================================================================
-- §2 把新增的 10 条权限码绑给 USER + VIP
-- =============================================================================
DO $$
DECLARE
    next_role_perm_id bigint := (SELECT COALESCE(MAX(id), 0) FROM sys_client_role_permission) + 1;
BEGIN
    INSERT INTO sys_client_role_permission (id, role_id, permission_id, status, deleted, create_time, update_time, created_by, updated_by, version)
    SELECT
        next_role_perm_id + row_number() OVER () - 1,
        r.id, p.id, 1, 0, NOW(), NOW(), 1, 1, 0
    FROM sys_client_role r
    JOIN sys_client_permission p ON p.code IN (
            'novel:my-character:generate-stream',
            'novel:my-chapter-outline:list',
            'novel:my-chapter-outline:generate',
            'novel:my-chapter-outline:resume',
            'novel:my-chapter:generate',
            'novel:my-chapter:resume',
            'novel:my-material:list',
            'novel:my-material:generate',
            'novel:my-ai-chat:invoke',
            'novel:my-skill:list'
        ) AND p.deleted = 0
    WHERE r.code IN ('USER', 'VIP') AND r.deleted = 0
    AND NOT EXISTS (
        SELECT 1 FROM sys_client_role_permission rp
        WHERE rp.role_id = r.id AND rp.permission_id = p.id AND rp.deleted = 0
    );
END $$;

-- =============================================================================
-- §3 补 init-110 §2 的历史遗漏：621-632（基础 CRUD）也要绑给 VIP
-- =============================================================================
DO $$
DECLARE
    next_role_perm_id bigint := (SELECT COALESCE(MAX(id), 0) FROM sys_client_role_permission) + 1;
BEGIN
    INSERT INTO sys_client_role_permission (id, role_id, permission_id, status, deleted, create_time, update_time, created_by, updated_by, version)
    SELECT
        next_role_perm_id + row_number() OVER () - 1,
        r.id, p.id, 1, 0, NOW(), NOW(), 1, 1, 0
    FROM sys_client_role r
    JOIN sys_client_permission p ON p.code IN (
            'novel:my-project:list',
            'novel:my-project:create',
            'novel:my-project:update',
            'novel:my-project:delete',
            'novel:my-character:list',
            'novel:my-character:create',
            'novel:my-character:update',
            'novel:my-character:delete',
            'novel:my-outline:list',
            'novel:my-outline:generate',
            'novel:my-chapter:list',
            'novel:my-chapter:publish'
        ) AND p.deleted = 0
    WHERE r.code = 'VIP' AND r.deleted = 0
    AND NOT EXISTS (
        SELECT 1 FROM sys_client_role_permission rp
        WHERE rp.role_id = r.id AND rp.permission_id = p.id AND rp.deleted = 0
    );
END $$;

-- =============================================================================
-- §4 验证输出
-- =============================================================================
DO $$
DECLARE
    perm_count INTEGER;
    binding_count INTEGER;
    vip_binding_count INTEGER;
BEGIN
    -- 新增的 10 条权限码数
    SELECT COUNT(*) INTO perm_count
    FROM sys_client_permission
    WHERE code IN (
            'novel:my-character:generate-stream',
            'novel:my-chapter-outline:list',
            'novel:my-chapter-outline:generate',
            'novel:my-chapter-outline:resume',
            'novel:my-chapter:generate',
            'novel:my-chapter:resume',
            'novel:my-material:list',
            'novel:my-material:generate',
            'novel:my-ai-chat:invoke',
            'novel:my-skill:list'
        ) AND deleted = 0;

    -- USER 角色应该绑到这 10 条
    SELECT COUNT(*) INTO binding_count
    FROM sys_client_role_permission rp
    JOIN sys_client_permission p ON p.id = rp.permission_id
    JOIN sys_client_role r ON r.id = rp.role_id
    WHERE r.code = 'USER' AND r.deleted = 0
      AND p.code IN (
            'novel:my-character:generate-stream',
            'novel:my-chapter-outline:list',
            'novel:my-chapter-outline:generate',
            'novel:my-chapter-outline:resume',
            'novel:my-chapter:generate',
            'novel:my-chapter:resume',
            'novel:my-material:list',
            'novel:my-material:generate',
            'novel:my-ai-chat:invoke',
            'novel:my-skill:list'
        ) AND rp.deleted = 0 AND p.deleted = 0;

    -- VIP 角色绑到 init-110 §2 基础 CRUD 12 条
    SELECT COUNT(*) INTO vip_binding_count
    FROM sys_client_role_permission rp
    JOIN sys_client_permission p ON p.id = rp.permission_id
    JOIN sys_client_role r ON r.id = rp.role_id
    WHERE r.code = 'VIP' AND r.deleted = 0
      AND p.code IN (
            'novel:my-project:list', 'novel:my-project:create',
            'novel:my-project:update', 'novel:my-project:delete',
            'novel:my-character:list', 'novel:my-character:create',
            'novel:my-character:update', 'novel:my-character:delete',
            'novel:my-outline:list', 'novel:my-outline:generate',
            'novel:my-chapter:list', 'novel:my-chapter:publish'
        ) AND rp.deleted = 0 AND p.deleted = 0;

    RAISE NOTICE 'init-140 client 生成 + 列表补漏 OK';
    RAISE NOTICE '  新增权限码: % (期望 10)', perm_count;
    RAISE NOTICE '  USER 角色绑定新增 10 条: % (期望 10)', binding_count;
    RAISE NOTICE '  VIP  角色绑定基础 12 条: % (期望 12)', vip_binding_count;
END $$;