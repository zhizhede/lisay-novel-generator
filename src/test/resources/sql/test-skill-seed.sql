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
    max_tool_loop, status, version,
    created_at, updated_at, created_by, updated_by
) VALUES
('test.reload', 'Reload Test', 'For hot reload e2e', 'You are helpful.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1),

('test.health', 'Health Test', 'For admin health', 'p',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1),

('test.e2e', 'E2E Test', 'For end-to-end invocation', 'You are a helpful assistant.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1),

('test.cn', 'Chinese Test', 'For UTF-8 prompt', 'You handle Chinese well.',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1),

('test.timeout', 'Timeout Test', 'For timeout test', 'p',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1),

('test.full', 'Full Path Test', 'For full path test', 'You are a helpful assistant. Topic: ${topic}',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1),

('test.disabled', 'Disabled Test', 'For disabled status', 'p',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1),

('test.gone', 'Gone Test', 'For absent test', 'p',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1),

('test.prompt', 'Prompt Test', 'For prompt change test', 'p',
 false, '[]'::jsonb, '[]'::jsonb,
 '[]'::jsonb, '[]'::jsonb,
 3, 'ACTIVE', 1,
 NOW(), NOW(), 1, 1)
ON CONFLICT (code) DO UPDATE SET
    system_prompt = EXCLUDED.system_prompt,
    status = EXCLUDED.status,
    version = 1,
    updated_at = NOW();
