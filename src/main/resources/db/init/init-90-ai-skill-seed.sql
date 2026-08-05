-- ============================================================
--  init-90-ai-skill-seed.sql
--  AI Skill seed data (P4 模板化小说生成 · 8 个 Skill)
--
--  Depends on: init-60-ai-meta-tables.sql (ai_skill_definition must exist)
--  Design: all Skills status = 1 (active), cache_version = 1
--  Idempotent: ON CONFLICT (code) WHERE deleted = 0 DO NOTHING
--
--  P4 Skill 清单：
--    1. novel.outline.v1            大纲生成（项目→卷→情节点）
--    2. novel.chapter-outline.v1    细纲生成（场景级 JSON）
--    3. novel.chapter-gen.v1        章节正文生成（含 SPI 上下文 + 4层角色卡 + 写作禁令）
--    4. novel.worldview.v1          世界观生成（7 维度）
--    5. novel.character.v1          角色生成（4 层结构 Full/Simple/Lite）
--    6. novel.chapter-extend.v1     章节扩写
--    7. novel.postscript.v1         后记/尾声生成
--    8. character.profile.validate.v1  角色卡写作禁令反向校验
--
--  与 NovelConstants §2 业务 Skill code 对齐。
--  历史遗留 novel.outline / novel.chapter / novel.polish 已在 P3-now 被替换为带 .v1 后缀的版本。
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-90 AI Skill seed (P4 · 8 skills) start'; END $$;

INSERT INTO ai_skill_definition (
    code, name, description, system_prompt,
    enable_rag, rag_config, allow_tool_codes,
    model_constraint, llm_params,
    max_tool_loop, status, cache_version,
    create_time, update_time, created_by, updated_by
) VALUES

-- ============================================================
-- 1. novel.outline.v1 大纲生成
-- ============================================================
('novel.outline.v1',
 '大纲生成（P4 模板化）',
 '基于项目题材、世界观 7 维度、角色 4 层结构，输出大纲 meta + 卷列表 + 情节点。结构化 JSON 输出。',
 'You are a novel outline architect for a ${genre} project titled "${title}". Total chapters: ${totalChapters}. Total volumes: ${totalVolumes}. World summary: ${worldSummary}. Main characters: ${mainCharacters}. Generate a structured outline JSON with: { meta: {premise, theme, tone}, volumes: [{volumeNo, title, description, mainPlot, chapterStart, chapterEnd}], plotNodes: [{volumeNo, nodeOrder, title, nodeType, description, expectedChapter}] }. Output ONLY valid JSON, no markdown fences.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '{"temperature":0.7,"max_tokens":4000}'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

-- ============================================================
-- 2. novel.chapter-outline.v1 细纲生成
-- ============================================================
('novel.chapter-outline.v1',
 '细纲生成（P4 模板化）',
 '基于大纲、章节上下文、4 层角色卡，输出场景级 JSON 细纲。含出场角色、情感弧线、关键场景。',
 'You are a chapter outline writer. Outline context: ${outlineContext}. Target chapter: ${chapterNo}. Chapter title: ${chapterTitle}. Word count target: ${wordCountTarget}. Characters in scene: ${charactersMentioned}. POV: ${povCharacterName}. Previous chapter end: ${previousChapterEnd}. Generate structured JSON: { chapterNo, title, summary, conflict, emotionArc, keyScenes: [{scene, location, characters, action, transition}], charactersMentioned, povCharacterId, wordCountTarget }. Output ONLY valid JSON.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '{"temperature":0.7,"max_tokens":2500}'::jsonb,
 2, 1, 1,
 NOW(), NOW(), 1, 1),

-- ============================================================
-- 3. novel.chapter-gen.v1 章节正文生成（含 SPI 上下文 + 写作禁令）
-- ============================================================
('novel.chapter-gen.v1',
 '章节正文生成（P4 模板化 + 写作禁令硬约束）',
 '基于细纲 + SPI L1/L2/L3 上下文摘要 + 4 层角色卡 + 写作禁令，输出 3000-5000 字正文。',
 'You are a ${genre} chapter writer. Genre style: ${genreStyle}. POV: ${povCharacterName}. Target: ${wordCountTarget} words in Simplified Chinese. === L1 当前章节上下文 === ${chapterOutline}. === L2 前 N 章摘要 === ${previousChapterSummaries}. === L3 全文宏观 === ${macroContext}. === 4 层角色卡（出场） === ${activeCharacterProfiles}. <WRITING_PROHIBITIONS count="${prohibitionCount}"> ${writingProhibitions} </WRITING_PROHIBITIONS>. 严格执行写作禁令；冲突场景嵌套细节；信息优先级：内核>行为机制>表层>附属细节。',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '{"temperature":0.8,"max_tokens":6000}'::jsonb,
 2, 1, 1,
 NOW(), NOW(), 1, 1),

-- ============================================================
-- 4. novel.worldview.v1 世界观生成（7 维度）
-- ============================================================
('novel.worldview.v1',
 '世界观生成（P4 7 维度）',
 '基于项目题材，输出 7 维度世界观：time/location/rules/organizations/power_system/races/artifacts。',
 'You are a worldbuilding architect for a ${genre} project. Setting hint: ${settingHint}. Generate a JSON covering 7 dimensions: { time: {eraName, startYear, endYear, keyEvents}, location: [{name, type, description, parentName}], rules: [{category, title, content, priority}], organizations: [{name, type, leader, alignment, description}], powerSystem: {systemName, tiers, source, restrictions}, races: [{name, traits, lifespan, homeland}], artifacts: [{name, type, powerLevel, owner, description}] }. Output ONLY valid JSON.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '{"temperature":0.8,"max_tokens":5000}'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

-- ============================================================
-- 5. novel.character.v1 角色生成（4 层结构）
-- ============================================================
('novel.character.v1',
 '角色生成（P4 4 层结构化）',
 '基于项目 + 世界观，输出 4 层结构角色卡（Full / Simple / Lite 三级模板）。',
 'You are a character designer for a ${genre} project. World summary: ${worldSummary}. Character type: ${characterType} (L1 PROTAGONIST / L2 SUPPORTING / L3 NAMED_GROUP / L4 EXTRA). Blank permission: ${blankPermission}. Core type: ${coreType}. Source work: ${sourceWork}. Role: ${roleHint}. Generate structured JSON. Use template_level "Full" for L1/L2 with: {metadata, externalImpression, innerCore, behaviorRules, detailPool, writingProhibitions (5-6 items), acceptanceCriteria, extensions}. Use "Lite" for L3/L4 with: {metadata, functionTags, mustHaveReactions (array)}. Information priority: innerCore > behaviorRules > externalImpression > casualDetails. Output ONLY valid JSON.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '{"temperature":0.8,"max_tokens":3500}'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

-- ============================================================
-- 6. novel.chapter-extend.v1 章节扩写
-- ============================================================
('novel.chapter-extend.v1',
 '章节扩写（P4 模板化）',
 '基于已生成正文 + 用户指定方向，输出扩展版本（不破坏 4 层角色一致性）。',
 'You are a chapter extension specialist. Original chapter (${originalWordCount} words): ${originalChapter}. Extension direction: ${extensionDirection} (e.g. "expand psychological depth", "add L3 group interaction", "deepen setting reveal"). POV: ${povCharacterName}. Writing prohibitions: ${writingProhibitions}. Output ONLY the extended chapter text in Simplified Chinese, preserving original plot beats while elaborating. Target additional ${extensionTargetWords} words.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '{"temperature":0.7,"max_tokens":6000}'::jsonb,
 2, 1, 1,
 NOW(), NOW(), 1, 1),

-- ============================================================
-- 7. novel.postscript.v1 后记/尾声生成
-- ============================================================
('novel.postscript.v1',
 '后记/尾声生成（P4 模板化）',
 '基于章节正文（最后一章）+ 全书主题，输出后记/尾声。',
 'You are a postscript writer. Last chapter content: ${lastChapter}. Full theme: ${theme}. Tone: ${tone}. Length target: ${lengthTarget} words. Generate a postscript in Simplified Chinese that: 1) Reflects on key character arcs, 2) Echoes opening motifs, 3) Provides narrative closure. Use ${povStyle} (POV-first-person-character / omniscient-narrator / author-voice). Output ONLY the postscript text.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '{"temperature":0.7,"max_tokens":2000}'::jsonb,
 2, 1, 1,
 NOW(), NOW(), 1, 1),

-- ============================================================
-- 8. character.profile.validate.v1 角色卡写作禁令反向校验
-- ============================================================
('character.profile.validate.v1',
 '角色卡写作禁令反向校验',
 '基于生成内容 + 角色卡 + 写作禁令，输出违规列表与建议。修复 T-2 写作禁令硬约束第三层。',
 'You are a character consistency validator. Character card (4-layer JSON): ${characterCard}. Writing prohibitions (5-6 items): ${writingProhibitions}. Generated content: ${generatedContent}. Validate the generated content against prohibitions AND the 4-layer structure (innerCore / behaviorRules / externalImpression / detailPool). Output JSON: { violations: [{prohibition, evidence, severity}], passed: boolean, suggestions: [string], characterConsistencyScore: 0-100 }. Be strict but reasonable.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '{"temperature":0.1,"max_tokens":1500}'::jsonb,
 1, 1, 1,
 NOW(), NOW(), 1, 1)

ON CONFLICT (code) WHERE deleted = 0 DO NOTHING;

-- ============================================================
-- 已废弃 Skill 软删除（P3-now 历史遗留清理）
-- 保留旧 record（deleted=1）便于审计回溯；不再 active
-- ============================================================
UPDATE ai_skill_definition SET deleted = 1, updated_by = 1, update_time = NOW()
    WHERE code IN ('novel.outline', 'novel.chapter', 'novel.polish')
      AND deleted = 0;

DO $$ BEGIN RAISE NOTICE 'init-90 AI Skill seed OK (P4 · 8 active skills, 3 deprecated)'; END $$;