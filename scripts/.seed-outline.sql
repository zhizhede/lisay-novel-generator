-- novel_outline 表没有 parent_id/level/outline_no（仅 title/summary，Day 0 简化版）
-- 改用最简字段
INSERT INTO novel_outline (id, project_id, title, status, created_by, updated_by, version)
VALUES (7000000000000000001, 2081796053283635201, 'story-outline', 0, 0, 0, 0)
ON CONFLICT (id) DO NOTHING;