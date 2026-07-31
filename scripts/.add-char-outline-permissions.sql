-- ============================================================
--  P3 Day 3.5 (2026-08-01) - character + outline CRUD 权限码
--
--  v2 修复：v1 硬编码 ID 613-616/625 与其他 seed 冲突被静默跳过，
--  改用 SERIAL 自动分配（不指定 id 列）
--
--  添加 5+5=10 条权限码：
--    character: list / create / update / delete / export
--    outline:   list / create / update / delete / export
-- ============================================================

-- 让 SERIAL sequence 与表中 max(id) 同步（避免 PK 冲突）
SELECT setval(
    pg_get_serial_sequence('sys_admin_permission', 'id'),
    GREATEST(COALESCE(MAX(id), 0), 1) FROM sys_admin_permission,
    false
);

INSERT INTO sys_admin_permission (code, name, status, created_by, updated_by, version)
SELECT * FROM (VALUES
    ('novel:character:list',    '查看角色列表', 1::smallint, 0::bigint, 0::bigint, 0),
    ('novel:character:create',  '创建角色',     1::smallint, 0::bigint, 0::bigint, 0),
    ('novel:character:update',  '更新角色',     1::smallint, 0::bigint, 0::bigint, 0),
    ('novel:character:delete',  '删除角色',     1::smallint, 0::bigint, 0::bigint, 0),
    ('novel:character:export',  '导出角色卡',   1::smallint, 0::bigint, 0::bigint, 0),
    ('novel:outline:list',      '查看大纲列表', 1::smallint, 0::bigint, 0::bigint, 0),
    ('novel:outline:create',    '创建大纲',     1::smallint, 0::bigint, 0::bigint, 0),
    ('novel:outline:update',    '更新大纲',     1::smallint, 0::bigint, 0::bigint, 0),
    ('novel:outline:delete',    '删除大纲',     1::smallint, 0::bigint, 0::bigint, 0),
    ('novel:outline:export',    '导出大纲',     1::smallint, 0::bigint, 0::bigint, 0)
) AS v(code, name, status, created_by, updated_by, version)
WHERE NOT EXISTS (
    SELECT 1 FROM sys_admin_permission WHERE code = v.code AND deleted = 0
);

-- 同步 sequence 到 max(id)（让下一次 INSERT 不会冲突）
SELECT setval(
    pg_get_serial_sequence('sys_admin_permission', 'id'),
    GREATEST(COALESCE(MAX(id), 1), 1) FROM sys_admin_permission,
    false
);