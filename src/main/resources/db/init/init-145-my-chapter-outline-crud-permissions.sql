-- =============================================================================
--  init-145-my-chapter-outline-crud-permissions.sql
--  P2 Day 1 (2026-08-13) 补漏
--
--  背景：一键 AI 生成向导之前没有 createMyChapterOutline 端点，
--        fallback 用大纲 ID 占位，导致 ChapterGenContextLoader
--        查不到细纲 → RAG 上下文静默丢字段。
--  方案：补 client 端 4 个 CRUD 端点（create/update/delete + 已有的 list）。
--  本脚本负责把这 4 个权限码加进 sys_client_permission 并绑给 USER / VIP。
--
--  依赖：init-30-sys-dict.sql (sys_client_role USER/VIP 必须已存在)
--  依赖：init-110-novel-permissions.sql (基础码已就绪)
--  依赖：init-130-novel-crud-permissions.sql (其他 5 库 CRUD 已就绪)
--  依赖：init-140-client-generation-permissions.sql (已包含 :list + :generate + :resume)
--
--  模式完全照抄 init-140：
--    - id 用 next_perm_id + offset 动态分配
--    - 角色绑定用 NOT EXISTS 防重，可重复执行
-- =============================================================================

DO $$ BEGIN RAISE NOTICE 'init-145 client 端细纲 CRUD 权限码 start'; END $$;

-- =============================================================================
-- §1 新增 4 条缺失的细纲 CRUD 权限码
-- =============================================================================
DO $$
DECLARE
    next_perm_id bigint := (SELECT COALESCE(MAX(id), 0) FROM sys_client_permission) + 1;
BEGIN
    INSERT INTO sys_client_permission (id, code, name, status, description, deleted, create_time, update_time, created_by, updated_by, version)
    VALUES
        (next_perm_id + 0, 'novel:my-chapter-outline:create', '新建细纲',  1, '手工创建我的细纲（一键生成向导自动建细纲的关键）', 0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 1, 'novel:my-chapter-outline:update', '编辑细纲',  1, '更新我的细纲',                                          0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 2, 'novel:my-chapter-outline:delete', '删除细纲',  1, '软删除我的细纲',                                          0, NOW(), NOW(), 1, 1, 0)
        -- list 已在 init-140 §1 第 2 条补齐，本脚本不再重复
    ON CONFLICT DO NOTHING;
END $$;

-- =============================================================================
-- §2 把 4 条权限码（create + update + delete + 已存在的 list）绑给 USER + VIP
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
            'novel:my-chapter-outline:create',
            'novel:my-chapter-outline:update',
            'novel:my-chapter-outline:delete',
            'novel:my-chapter-outline:list'
        ) AND p.deleted = 0
    WHERE r.code IN ('USER', 'VIP') AND r.deleted = 0
    AND NOT EXISTS (
        SELECT 1 FROM sys_client_role_permission rp
        WHERE rp.role_id = r.id AND rp.permission_id = p.id AND rp.deleted = 0
    );
END $$;

-- =============================================================================
-- §3 验证输出
-- =============================================================================
DO $$
DECLARE
    perm_count INTEGER;
    user_binding_count INTEGER;
    vip_binding_count INTEGER;
BEGIN
    SELECT COUNT(*) INTO perm_count
    FROM sys_client_permission
    WHERE code IN (
        'novel:my-chapter-outline:create',
        'novel:my-chapter-outline:update',
        'novel:my-chapter-outline:delete',
        'novel:my-chapter-outline:list'
    ) AND deleted = 0;

    SELECT COUNT(*) INTO user_binding_count
    FROM sys_client_role_permission rp
    JOIN sys_client_permission p ON p.id = rp.permission_id
    JOIN sys_client_role r ON r.id = rp.role_id
    WHERE r.code = 'USER' AND r.deleted = 0
      AND p.code IN (
        'novel:my-chapter-outline:create',
        'novel:my-chapter-outline:update',
        'novel:my-chapter-outline:delete',
        'novel:my-chapter-outline:list'
      ) AND rp.deleted = 0 AND p.deleted = 0;

    SELECT COUNT(*) INTO vip_binding_count
    FROM sys_client_role_permission rp
    JOIN sys_client_permission p ON p.id = rp.permission_id
    JOIN sys_client_role r ON r.id = rp.role_id
    WHERE r.code = 'VIP' AND r.deleted = 0
      AND p.code IN (
        'novel:my-chapter-outline:create',
        'novel:my-chapter-outline:update',
        'novel:my-chapter-outline:delete',
        'novel:my-chapter-outline:list'
      ) AND rp.deleted = 0 AND p.deleted = 0;

    RAISE NOTICE 'init-145 my-chapter-outline CRUD 权限码 OK';
    RAISE NOTICE '  4 条权限码总数: % (期望 4)', perm_count;
    RAISE NOTICE '  USER 角色绑定数: % (期望 4)', user_binding_count;
    RAISE NOTICE '  VIP  角色绑定数: % (期望 4)', vip_binding_count;
END $$;