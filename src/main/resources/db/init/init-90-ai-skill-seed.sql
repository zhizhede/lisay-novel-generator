-- ============================================================
--  init-90-ai-skill-seed.sql
--  AI Skill seed data (3 default Skills: outline / chapter / polish)
--
--  Depends on: init-60-ai-meta-tables.sql (ai_skill_definition must exist)
--  Design: all Skills status = ACTIVE, version = 1
--  Idempotent: ON CONFLICT (code) WHERE deleted = 0 DO NOTHING
--              (PG 12+ supports ON CONFLICT WHERE for partial unique)
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-90 AI Skill seed start'; END $$;

INSERT INTO ai_skill_definition (
    code, name, description, system_prompt,
    enable_rag, rag_config, allow_tool_codes,
    model_constraint, llm_params,
    max_tool_loop, status, version,
    create_time, update_time, created_by, updated_by
) VALUES
('novel.outline', 'Outline Generator', 'Generate fantasy short-drama outline',
 'You are a fantasy short-drama outline expert. Genre: ${genre}. Target chapters: ${chapters}.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('novel.chapter', 'Chapter Generator', 'Generate single chapter from outline',
 'You are a fantasy short-drama chapter writer. Outline: ${outline}. Chapter index: ${index}.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('novel.polish', 'Text Polisher', 'Polish short-drama dialogue',
 'You are a short-drama dialogue polisher. Tone: ${tone}. Text: ${text}.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 1, 1, 1,
 NOW(), NOW(), 1, 1)

ON CONFLICT (code) WHERE deleted = 0 DO NOTHING;

DO $$ BEGIN RAISE NOTICE 'init-90 AI Skill seed OK (3 default skills)'; END $$;