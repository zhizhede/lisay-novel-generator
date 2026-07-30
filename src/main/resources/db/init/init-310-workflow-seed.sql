-- ============================================================
--  init-310-workflow-seed.sql
--  P3 业务 - 工作流种子数据
--
--  预置 1 个 GLOBAL 定义：novel-outline-workflow
--    节点序列：outline → detail → chapter
--    type=GENERATE（每个节点 AI 生成后 → AWAITING_REVIEW 等评审）
--
--  执行：psql -d novel_generator -f src/main/resources/db/init/init-310-workflow-seed.sql
-- ============================================================

-- 预置「小说大纲生成流」定义（含 3 个 GENERATE 节点）
INSERT INTO workflow_definition (
    id, code, name, def_version, description,
    node_config, status, scope_type, owner_user_id,
    deleted, version, create_time, update_time, created_by, updated_by
) VALUES (
    1900010001,
    'novel-outline-workflow',
    '小说大纲生成流',
    '1.0.0',
    '从主题生成大纲，再细化场景，最后生成章节正文。V1 简化版：3 个 GENERATE 节点，全部 AWAITING_REVIEW 等用户评审。',
    '[
        {"key": "outline", "name": "主题生成大纲", "type": 0, "promptTemplate": "根据主题「${topic}」生成小说大纲（含主要情节和角色）"},
        {"key": "detail",  "name": "大纲细化为场景", "type": 0, "promptTemplate": "把大纲细化为 ${chapterCount} 个章节场景"},
        {"key": "chapter", "name": "生成章节正文", "type": 0, "promptTemplate": "基于场景 ${sceneKey} 生成章节正文（字数 ${wordCount}）"}
    ]'::jsonb,
    1,  -- PUBLISHED
    0,  -- SCOPE_GLOBAL
    NULL,
    0, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, NULL, NULL
)
ON CONFLICT (scope_type, owner_user_id, code) WHERE deleted = 0
DO NOTHING;

-- 预置第二个 GLOBAL 定义：小说全方位解析流（接入 P3 现有功能）
INSERT INTO workflow_definition (
    id, code, name, def_version, description,
    node_config, status, scope_type, owner_user_id,
    deleted, version, create_time, update_time, created_by, updated_by
) VALUES (
    1900010002,
    'novel-analyze-workflow',
    '小说全方位解析流',
    '1.0.0',
    '对现有小说做全方位解析（剧情 / 人物 / 结构 / 文笔 / 主题），每维度独立节点 AI 生成后用户评审。',
    '[
        {"key": "analyze-structure",   "name": "解析结构",   "type": 0, "promptTemplate": "分析小说的整体结构（三幕 / 英雄之旅 / ...）"},
        {"key": "analyze-character",   "name": "解析人物",   "type": 0, "promptTemplate": "分析小说主要人物的弧光、关系、动机"},
        {"key": "analyze-plot",        "name": "解析剧情",   "type": 0, "promptTemplate": "分析剧情走向、伏笔、张力曲线"},
        {"key": "analyze-style",       "name": "解析文笔",   "type": 0, "promptTemplate": "分析作者文笔特征、句式、用词"}
    ]'::jsonb,
    1,  -- PUBLISHED
    0,  -- SCOPE_GLOBAL
    NULL,
    0, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, NULL, NULL
)
ON CONFLICT (scope_type, owner_user_id, code) WHERE deleted = 0
DO NOTHING;

-- 验证种子
SELECT code, name, def_version, status,
       jsonb_array_length(node_config) AS node_count
FROM workflow_definition
WHERE deleted = 0
ORDER BY id;
