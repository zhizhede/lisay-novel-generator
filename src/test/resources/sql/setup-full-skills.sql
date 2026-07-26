-- 全量重建 Skill 表（用于 Admin API 集成测试）
-- 同时包含 novel.* 种子 + test.* 测试
-- 在测试前 TRUNCATE + INSERT，模拟干净环境

INSERT INTO ai_skill_definition (code, name, description, system_prompt, enable_rag, rag_config, allow_tool_codes, model_constraint, llm_params, max_tool_loop, status, cache_version, create_time, update_time, created_by, updated_by)
VALUES
    ('novel.outline', 'Outline', 'Generate fantasy outline', 'You are a fantasy outline expert. Genre: ${genre}.', false, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb, 3, 1, 1, NOW(), NOW(), 1, 1),
    ('novel.chapter', 'Chapter', 'Generate chapter', 'You are a chapter writer. Outline: ${outline}.', false, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb, 3, 1, 1, NOW(), NOW(), 1, 1),
    ('novel.polish', 'Polish', 'Polish text', 'Polish this text: ${text}.', false, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb, 1, 1, 1, NOW(), NOW(), 1, 1),
    ('test.full', 'Full Path Test', 'For full path test', 'You are a helpful assistant. Topic: ${topic}.', false, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb, '[]'::jsonb, 3, 1, 1, NOW(), NOW(), 1, 1)
ON CONFLICT (code) WHERE deleted = 0 DO UPDATE SET status = 1, system_prompt = EXCLUDED.system_prompt, cache_version = 1, update_time = NOW();
