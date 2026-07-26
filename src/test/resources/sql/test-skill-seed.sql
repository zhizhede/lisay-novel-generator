-- ============================================================
-- 测试用 Skill 种子数据（@Sql BEFORE_TEST_METHOD）
-- ============================================================
-- 集成测试使用真实 PostgreSQL，测试前插入以下数据：
--   test.reload       - 用于热加载测试
--   test.health       - 用于 Admin Health 测试
--   test.e2e          - 用于端到端 Skill 调用测试
--   test.cn           - 用于中文 prompt 端到端测试
--   test.timeout      - 用于超时测试
--   test.full         - 用于全链路测试
-- ============================================================

INSERT INTO ai_skill_definition (
    code, name, description, system_prompt,
    enable_rag, rag_config, allow_tool_codes,
    model_constraint, llm_params,
    max_tool_loop, status, cache_version,
    create_time, update_time, created_by, updated_by
) VALUES
('test.reload', 'Reload Test', 'For hot reload e2e', 'You are helpful.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('test.health', 'Health Test', 'For admin health', 'p',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('test.e2e', 'E2E Test', 'For end-to-end invocation', 'You are a helpful assistant.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('test.cn', 'Chinese Test', 'For UTF-8 prompt', 'You handle Chinese well.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('test.timeout', 'Timeout Test', 'For timeout test', 'p',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('test.full', 'Full Path Test', 'For full path test', 'You are a helpful assistant. Topic: ${topic}',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('test.disabled', 'Disabled Test', 'For disabled status', 'p',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('test.gone', 'Gone Test', 'For absent test', 'p',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1),

('test.prompt', 'Prompt Test', 'For prompt change test', 'p',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 1, 1,
 NOW(), NOW(), 1, 1)
ON CONFLICT (code) WHERE deleted = 0 DO UPDATE SET
    system_prompt = EXCLUDED.system_prompt,
    status = EXCLUDED.status,
    cache_version = 1,
    update_time = NOW();

-- ============================================================
-- test-model 注入（ai_model_config）
-- 为 SkillEngineIntegrationTest.shouldWireAllBeans 提供期望的模型
-- ModelRouter 启动时从 ai_model_config selectAllEnabled() 读取，
-- 该测试期望模型列表包含 'test-model'
-- ============================================================
INSERT INTO ai_model_config (
    model_code, model_name, provider_code, model_type,
    max_tokens, priority, status, is_default
) VALUES (
    'test-model', 'test-model', 'openai-compatible', 'CHAT',
    4096, 5, 1, 0
) ON CONFLICT (scope_type, owner_user_id, model_code) WHERE deleted = 0 DO NOTHING;
