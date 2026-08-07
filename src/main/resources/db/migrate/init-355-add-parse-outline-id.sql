-- ============================================================
--  init-355-add-parse-outline-id.sql
--  P4 - M2.3 章纲生成支持
--
--  为 novel_parse_chapter 加 outline_id 字段，关联 material 表的章纲
--  （material.type = 'CHAPTER_OUTLINE'）。
--
--  为什么不直接复用 outline_content 字段 + 写双份：
--    1. outline_content 是冗余缓存（DB 内嵌），查询方便
--    2. outline_id 是真实主键，便于版本管理 / 跨表 JOIN
--    3. 解析阶段双写，MATERIAL_ID 反向追溯解析来源
--
--  执行：psql -d novel_generator -f src/main/resources/db/migrate/init-355-add-parse-outline-id.sql
-- ============================================================

ALTER TABLE novel_parse_chapter
    ADD COLUMN IF NOT EXISTS outline_id BIGINT;

COMMENT ON COLUMN novel_parse_chapter.outline_id IS '章纲 material.id 关联（material.type=CHAPTER_OUTLINE）';

-- 索引：按章纲 ID 反查章节（用于"从章纲跳回原章节"场景）
CREATE INDEX IF NOT EXISTS idx_novel_parse_chapter_outline_id
    ON novel_parse_chapter(outline_id)
    WHERE outline_id IS NOT NULL AND deleted = 0;