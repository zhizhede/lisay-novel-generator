-- 增量新增章节生成相关权限码（P3 Day 3 2026-08-01）
-- 适用于 sys_admin_permission（已存在项目下，id 须手动提供，遵循现有 601+ 模式）

INSERT INTO sys_admin_permission (id, code, name, status, created_by, updated_by, version)
SELECT * FROM (VALUES
    (701::bigint, 'novel:chapter:generate',         'AI 生成章节正文', 1::smallint, 0::bigint, 0::bigint, 0),
    (702::bigint, 'novel:chapter-outline:generate', 'AI 生成章节细纲', 1::smallint, 0::bigint, 0::bigint, 0)
) AS v(id, code, name, status, created_by, updated_by, version)
WHERE NOT EXISTS (
    SELECT 1 FROM sys_admin_permission WHERE code = v.code AND deleted = 0
);