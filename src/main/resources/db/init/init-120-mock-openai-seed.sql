-- ============================================================
-- init-120-mock-openai-seed.sql
-- Mock OpenAI 服务器种子数据（P3 Day 3 client-ui 测试用，2026-07-29）
--
-- 目的：
--   让 client-ui "AI 对话实验室" 在 dev 环境无需真实 OpenAI key 也能
--   跑通完整 LLM 调用链路（RemoteLlmClient → 真 HTTP 调用 →
--   MockOpenAiServer → ai_audit_log 真写入）。
--
-- 触发条件：application.yml 设 ai.mock-openai.enabled=true
-- MockOpenAiServer 监听 9999 端口，实现 OpenAI Chat Completions 协议子集。
--
-- 切到真实 AI：仅需修改 ai_model_config.mock-gpt 的 provider_code
-- 指向真实 provider（如 openai-compatible），无需改任何代码。
-- ============================================================

-- 1. Mock provider（base_url 指向本地 9999）
INSERT INTO ai_provider_config (
    id, provider_code, base_url, api_key, default_model,
    timeout_millis, status, scope_type, owner_user_id,
    created_by, updated_by, create_time, update_time, deleted, version,
    remark
) VALUES (
    10, 'mock-openai-server', 'http://localhost:9999/v1',
    'mock-api-key', 'mock-gpt',
    10000, 1, 0, 0,
    0, 0, NOW(), NOW(), 0, 0,
    'Mock OpenAI 兼容服务器（嵌入式 9999 端口）'
) ON CONFLICT (id) DO NOTHING;

-- 2. Mock model（指向 mock-openai-server，设为默认 CHAT）
-- 注意：先清掉其它 is_default=1 的 CHAT 模型（uk_ai_model_default_per_type 唯一约束）
UPDATE ai_model_config SET is_default=0
WHERE model_type='CHAT' AND is_default=1 AND deleted=0;

INSERT INTO ai_model_config (
    id, provider_code, model_code, model_name, model_type,
    extra_params, remark,
    is_default, priority, max_tokens,
    status, scope_type, owner_user_id,
    created_by, updated_by, create_time, update_time, deleted, version
) VALUES (
    10, 'mock-openai-server', 'mock-gpt', 'Mock GPT (本地 9999)', 'CHAT',
    NULL, 'dev 测试用 MockOpenAiServer，无需真 API key',
    1, 100, 4096,
    1, 0, 0,
    0, 0, NOW(), NOW(), 0, 0
) ON CONFLICT (id) DO NOTHING;

-- 3. 切回真模型（取消 mock-gpt 的 is_default，让真模型成为默认）
-- UPDATE ai_model_config SET is_default=1 WHERE model_code='gpt-4o-mini' AND deleted=0;
-- UPDATE ai_model_config SET is_default=0 WHERE model_code='mock-gpt' AND deleted=0;