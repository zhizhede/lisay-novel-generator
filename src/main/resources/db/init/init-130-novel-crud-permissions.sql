-- =============================================================================
--  init-130-novel-crud-permissions.sql
--  P4 CRUD 客户端权限补齐（我的 5 库增 / 改 / 删）
--  适用：脚本仅在脚本模式或新部署使用；已有库通过 init-110 / init-120 已就绪的
--       my-project / my-character / my-material 的 create/update/delete 不重复。
--
--  本脚本补齐 init-110 漏掉的：
--    novel:my-outline:create / update / delete
--    novel:my-chapter:create / update / delete
--
--  包含 USER + VIP 角色绑定（与既有"我的库"清单保持一致）。
-- =============================================================================

DO $$
DECLARE
    next_perm_id bigint := (SELECT COALESCE(MAX(id), 0) FROM sys_client_permission) + 1;
    next_role_perm_id bigint := (SELECT COALESCE(MAX(id), 0) FROM sys_client_role_permission) + 1;
BEGIN
    INSERT INTO sys_client_permission (id, code, name, status, description, deleted, create_time, update_time, created_by, updated_by, version)
    VALUES
        (next_perm_id + 0, 'novel:my-outline:create', '新建大纲', 1, '创建我的大纲',         0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 1, 'novel:my-outline:update', '编辑大纲', 1, '更新我的大纲',         0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 2, 'novel:my-outline:delete', '删除大纲', 1, '软删除我的大纲',       0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 3, 'novel:my-chapter:create', '新建章节', 1, '创建我的章节（草稿）', 0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 4, 'novel:my-chapter:update', '编辑章节', 1, '更新我的章节',         0, NOW(), NOW(), 1, 1, 0),
        (next_perm_id + 5, 'novel:my-chapter:delete', '删除章节', 1, '软删除我的章节',       0, NOW(), NOW(), 1, 1, 0)
    ON CONFLICT DO NOTHING;

    INSERT INTO sys_client_role_permission (id, role_id, permission_id, status, deleted, create_time, update_time, created_by, updated_by, version)
    SELECT
        next_role_perm_id + row_number() OVER () - 1,
        r.id, p.id, 1, 0, NOW(), NOW(), 1, 1, 0
    FROM sys_client_role r
    JOIN sys_client_permission p ON p.code IN (
            'novel:my-outline:create', 'novel:my-outline:update', 'novel:my-outline:delete',
            'novel:my-chapter:create', 'novel:my-chapter:update', 'novel:my-chapter:delete'
        ) AND p.deleted = 0
    WHERE r.code IN ('USER', 'VIP') AND r.deleted = 0
    AND NOT EXISTS (
        SELECT 1 FROM sys_client_role_permission rp
        WHERE rp.role_id = r.id AND rp.permission_id = p.id AND rp.deleted = 0
    );
END $$;