-- ============================================================
--  P3 Day 3.5 (2026-08-01) - character + outline CRUD 权限码
--
--  增量 10 条权限码（5 character + 5 outline），跟随现有 601+ 模式手动指定 id
--  段位分配：
--    601-612 : project (12)
--    613-624 : character (12) ← 本次 5 条 613-617
--    625-636 : outline (12) ← 本次 5 条 625-629
--  实际本次只添加 list/create/update/delete + get 复用 list
-- ============================================================

INSERT INTO sys_admin_permission (id, code, name, status, created_by, updated_by, version)
SELECT * FROM (VALUES
    (613::bigint, 'novel:character:list',    '查看角色列表', 1::smallint, 0::bigint, 0::bigint, 0),
    (614::bigint, 'novel:character:create',  '创建角色',     1::smallint, 0::bigint, 0::bigint, 0),
    (615::bigint, 'novel:character:update',  '更新角色',     1::smallint, 0::bigint, 0::bigint, 0),
    (616::bigint, 'novel:character:delete',  '删除角色',     1::smallint, 0::bigint, 0::bigint, 0),
    (617::bigint, 'novel:character:export',  '导出角色卡',   1::smallint, 0::bigint, 0::bigint, 0),
    (625::bigint, 'novel:outline:list',      '查看大纲列表', 1::smallint, 0::bigint, 0::bigint, 0),
    (626::bigint, 'novel:outline:create',    '创建大纲',     1::smallint, 0::bigint, 0::bigint, 0),
    (627::bigint, 'novel:outline:update',    '更新大纲',     1::smallint, 0::bigint, 0::bigint, 0),
    (628::bigint, 'novel:outline:delete',    '删除大纲',     1::smallint, 0::bigint, 0::bigint, 0),
    (629::bigint, 'novel:outline:export',    '导出大纲',     1::smallint, 0::bigint, 0::bigint, 0)
) AS v(id, code, name, status, created_by, updated_by, version)
WHERE NOT EXISTS (
    SELECT 1 FROM sys_admin_permission WHERE code = v.code AND deleted = 0
);