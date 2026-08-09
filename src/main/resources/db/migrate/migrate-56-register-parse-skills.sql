-- ============================================================
--  migrate-56-register-parse-skills.sql
--  P4 业务 - 小说解析：注册 4 个 novel.parse.* Skill 到 ai_skill_definition
--
--  背景（2026-08-09 用户反馈）：
--    - 解析 Pipeline 跑阶段②/③/④时，调用以下 4 个 skill code：
--      * novel.parse.chapter-outline.v1                (DefaultChapterOutlineService.SKILL_CODE)
--      * novel.parse.character-extract-per-chapter.v1  (DefaultCharacterExtractService.SKILL_CODE_PER_CHAPTER)
--      * novel.parse.character-aggregate.v1            (DefaultCharacterExtractService.SKILL_CODE_AGGREGATE)
--      * novel.parse.book-outline.v1                   (DefaultBookOutlineService.SKILL_CODE)
--    - 但 init-90-ai-skill-seed.sql 只注册了 8 个 novel.* 系列 Skill，
--      完全没有 novel.parse.* 系列 → SkillEngine 抛 4113 "Skill 不存在或未启用"
--    - 现象：Pipeline 在阶段②之后立即失败 → "所有章节人物抽取失败"
--      (其实章节大纲 stage ② 也找不到 skill，但日志没暴露；最终阶段③聚合时报错)
--
--  本迁移注册上述 4 个 Skill，prompt 设计参照 init-90 的 8 个 P4 skill 风格：
--    - system_prompt 模板化（${var} 占位符）
--    - JSON 结构化输出（人物/章纲/全书大纲）
--    - temperature 0.7，max_tokens 2500-4000
--    - status=1 (active)，cache_version=1
--
--  Idempotent: ON CONFLICT (code) WHERE deleted=0 DO NOTHING；可重复执行。
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'migrate-56 小说解析 novel.parse.* Skill 注册 start'; END $$;

-- ------------------------------------------------------------
-- §1 novel.parse.chapter-outline.v1  章节细纲生成
-- ------------------------------------------------------------
INSERT INTO ai_skill_definition (
    code, name, description, system_prompt,
    enable_rag, rag_config, allow_tool_codes,
    model_constraint, llm_params,
    max_tool_loop, status, cache_version,
    create_time, update_time, created_by, updated_by
) VALUES (
    'novel.parse.chapter-outline.v1',
    '解析专用章节细纲生成',
    '从用户上传的整本 TXT 解析流水线阶段②：基于章节正文 + RAG 上下文 + 头尾切片，输出结构化章节细纲 JSON（场景级）。',
    'You are a chapter outline extractor for novel parsing. Chapter index: ${chapterIndex}. Chapter title: ${chapterTitle}. Character count: ${charCount}. Include head/tail: ${includeHeadTail}. RAG context (related prior chapters): ${ragContext}. Head lines (first 30 lines): ${headLines}. Tail lines (last 30 lines): ${tailLines}. === CHAPTER CONTENT === ${userInput} === TASK === Extract structured chapter outline JSON: { chapterNo, title, summary (50-150 chars), mainConflict (one sentence), emotionArc (start emotion → end emotion), keyScenes: [{scene, location, characters, action, transition}], charactersMentioned (name array), povCharacter (string or null), wordCountTarget (estimated) }. Output ONLY valid JSON, no markdown fences, no commentary.',
    false, '[]'::jsonb, '[]'::jsonb,
    '[]'::jsonb, '{"temperature":0.7,"max_tokens":2500}'::jsonb,
    2, 1, 1,
    NOW(), NOW(), 1, 1
)
ON CONFLICT (code) WHERE deleted = 0 DO NOTHING;

-- ------------------------------------------------------------
-- §2 novel.parse.character-extract-per-chapter.v1  单章人物抽取
-- ------------------------------------------------------------
INSERT INTO ai_skill_definition (
    code, name, description, system_prompt,
    enable_rag, rag_config, allow_tool_codes,
    model_constraint, llm_params,
    max_tool_loop, status, cache_version,
    create_time, update_time, created_by, updated_by
) VALUES (
    'novel.parse.character-extract-per-chapter.v1',
    '解析专用单章人物抽取',
    '解析流水线阶段③单章：基于单章正文抽取出现的人物（仅本章维度，跨章聚合由 aggregate skill 完成）。',
    'You are a character extractor for a single chapter. Chapter index: ${chapterIndex}. Chapter title: ${chapterTitle}. === CHAPTER CONTENT === ${userInput} === TASK === Extract characters that APPEAR or ARE REFERENCED in this chapter. Output JSON array: [{ name, aliases (string[]), appearances (string[] - chapter sections where they appear: "开头/中段/结尾" or specific scenes), importance (0=路人/1=配角/2=主角/3=核心), isProtagonist (boolean), description (50-200 chars based ONLY on what this chapter shows) }]. Rules: 1) Only include characters actually mentioned, 2) Do NOT infer beyond the text, 3) Merge obvious aliases (e.g. "小明"/"明"/"叶小明") into one entry, 4) importance reflects chapter role (not whole-book role). Output ONLY valid JSON array, no markdown fences.',
    false, '[]'::jsonb, '[]'::jsonb,
    '[]'::jsonb, '{"temperature":0.5,"max_tokens":2500}'::jsonb,
    2, 1, 1,
    NOW(), NOW(), 1, 1
)
ON CONFLICT (code) WHERE deleted = 0 DO NOTHING;

-- ------------------------------------------------------------
-- §3 novel.parse.character-aggregate.v1  跨章人物聚合
-- ------------------------------------------------------------
INSERT INTO ai_skill_definition (
    code, name, description, system_prompt,
    enable_rag, rag_config, allow_tool_codes,
    model_constraint, llm_params,
    max_tool_loop, status, cache_version,
    create_time, update_time, created_by, updated_by
) VALUES (
    'novel.parse.character-aggregate.v1',
    '解析专用跨章人物聚合',
    '解析流水线阶段③聚合：将各章抽取的人物列表合并去重，输出全书人物名单 + 重要性排序。',
    'You are a character aggregator. === PER-CHAPTER EXTRACTS === ${userInput} === TASK === Merge characters across chapters, dedup by canonical name (preserve aliases), and produce the FINAL book-level character roster. Output JSON array sorted by importance DESC then by first-appearance ASC: [{ name, aliases (merged from all chapters), appearances (flattened + deduped, sorted by chapter order), importance (max across chapters: 0=路人/1=配角/2=主角/3=核心), isProtagonist (true if any chapter marked true), description (comprehensive 100-300 chars synthesizing all chapters), firstChapter (first chapter index where mentioned) }]. Rules: 1) Same character across chapters MUST be merged, 2) Aliases MUST be unioned, 3) importance = max(per-chapter), 4) description MUST synthesize info from all mentions. Output ONLY valid JSON array.',
    false, '[]'::jsonb, '[]'::jsonb,
    '[]'::jsonb, '{"temperature":0.3,"max_tokens":4000}'::jsonb,
    2, 1, 1,
    NOW(), NOW(), 1, 1
)
ON CONFLICT (code) WHERE deleted = 0 DO NOTHING;

-- ------------------------------------------------------------
-- §4 novel.parse.book-outline.v1  全书大纲
-- ------------------------------------------------------------
INSERT INTO ai_skill_definition (
    code, name, description, system_prompt,
    enable_rag, rag_config, allow_tool_codes,
    model_constraint, llm_params,
    max_tool_loop, status, cache_version,
    create_time, update_time, created_by, updated_by
) VALUES (
    'novel.parse.book-outline.v1',
    '解析专用全书大纲生成',
    '解析流水线阶段④：基于章纲列表 + 人物列表，输出全书宏观大纲（主线/分卷/主题/核心冲突）。',
    'You are a book-level outline summarizer for a parsed novel. Chapter count: ${chapterCount}. Character count: ${characterCount}. === INPUT (chapter outlines + character roster) === ${userInput} === TASK === Generate a structured book-level outline JSON: { premise (1-2 sentences - core setup), theme (core theme), tone (overall tone), mainPlot (3-5 sentences - main storyline arc), volumes: [{volumeRange (e.g. "第1-5章"), title, summary (50-100 chars), mainCharacters (name[]), keyPlotPoints (string[])}], coreConflicts (3-5 items: each with type {person-vs-self/person-vs-person/person-vs-society/...} + description), characterArcs: [{characterName, startState, endState, arcType {positive/negative/flat/circular}}] }. Rules: 1) Volumes group consecutive chapters by narrative arc (typically 5-10 chapters per volume), 2) Character arcs MUST reflect chapter-end vs chapter-start state, 3) Output ONLY valid JSON, no markdown fences.',
    false, '[]'::jsonb, '[]'::jsonb,
    '[]'::jsonb, '{"temperature":0.7,"max_tokens":4000}'::jsonb,
    2, 1, 1,
    NOW(), NOW(), 1, 1
)
ON CONFLICT (code) WHERE deleted = 0 DO NOTHING;

-- ------------------------------------------------------------
-- §5 验证输出
-- ------------------------------------------------------------
DO $$
DECLARE
    parse_skill_count INTEGER;
    total_active INTEGER;
BEGIN
    SELECT COUNT(*) INTO parse_skill_count
    FROM ai_skill_definition
    WHERE code LIKE 'novel.parse.%' AND deleted = 0;

    SELECT COUNT(*) INTO total_active
    FROM ai_skill_definition
    WHERE deleted = 0;

    RAISE NOTICE 'migrate-56 小说解析 novel.parse.* Skill 注册 OK';
    RAISE NOTICE '  novel.parse.* active skills: % (期望 4)', parse_skill_count;
    RAISE NOTICE '  total active skills:        % (期望 13 = 9 已有 + 4 新增)', total_active;
END $$;
