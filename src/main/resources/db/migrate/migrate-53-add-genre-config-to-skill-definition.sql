-- ============================================================================
-- P4 D-7: ai_skill_definition 加 genre_config JSONB 字段
-- ============================================================================
-- 用途：每个 Skill 可绑定题材配置（base + 7 题材 override），
--       批量生成时自动叠加题材专属修饰规则。
-- 上游：docs/plans/p4-character-template-design.md §D-7
-- ============================================================================

ALTER TABLE ai_skill_definition
    ADD COLUMN IF NOT EXISTS genre_config JSONB DEFAULT NULL;

COMMENT ON COLUMN ai_skill_definition.genre_config IS
    'P4 D-7：题材配置层 JSON。结构：{"base": {...}, "overrides": [{"genre": "xianxia", "add": {...}}]}';

-- 加 GIN 索引支持 JSONB 查询
CREATE INDEX IF NOT EXISTS idx_ai_skill_genre_config_gin
    ON ai_skill_definition
    USING GIN (genre_config)
    WHERE genre_config IS NOT NULL;

-- ============================================================================
-- 验证
-- ============================================================================
SELECT column_name, data_type, is_nullable
FROM information_schema.columns
WHERE table_name = 'ai_skill_definition'
  AND column_name = 'genre_config';