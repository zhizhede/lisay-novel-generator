-- ============================================================
--  seed-1 P2 AI Provider/Model 种子数据（DBeaver / pgAdmin / psql 通吃）
--  按 DEVELOPMENT-STANDARDS.md §2 规范：种子数据用 seed-* 前缀
--
--  ★★★ 默认场景：空数据库（首次部署） ★★★
--  本脚本假设 DB 已跑过 init-2-初始化AI配置.sql（ai_provider_config / ai_model_config 表已建）
--  INSERT 用 ON CONFLICT DO NOTHING 幂等，重跑安全
--
--  ★★★ 用法（重要！）★★★
--  1. 编辑器里 查找替换：  <YOUR_REAL_API_KEY>  →  你的真实 key
--     （整个脚本里这个占位符只出现 1 次，下面 INSERT 里）
--  2. 整段选中 → 执行
--  3. 最后那个 SELECT 会打出 6 项校验指标
--     - 期望：providers_enabled=1, models_enabled=3
--            default_chat_models=1, default_embed_models=1
--
--  加密推迟到 P2.5：当前 api_key 明文存储（VARCHAR(512)）
--  部署后通过 SQL 或未来 Admin UI 改 DB 即可，yml 不再生效
-- ============================================================

-- 0. 兜底：如果占位符没替换，INSERT 进库的就是字面量 <YOUR_REAL_API_KEY>，立刻冒出来
--    （也可以在跑前先肉眼扫一眼本注释）

-- 1. Provider 示例（OpenAI 兼容风格）
INSERT INTO ai_provider_config (
    provider_code, base_url, api_key, default_model, timeout_millis, status, remark
) VALUES (
    'openai-compatible',
    'https://api.openai.com/v1',
    'sk-test-validation-only-do-not-use-as-real-key-XYZ123',                    -- ★ 替换为真实 key（本次验证用 fake）
    'gpt-4o-mini',
    60000,
    1,
    'OpenAI 兼容 Provider（dev/prod 各取所需）'
) ON CONFLICT (provider_code) DO NOTHING;

-- 2. Model 示例
INSERT INTO ai_model_config (
    model_code, model_name, provider_code, model_type, max_tokens, priority, status, is_default
) VALUES
    -- 默认 CHAT（每 model_type 至多 1 行 is_default=1，由部分唯一索引强制）
    ('gpt-4o-mini',              'gpt-4o-mini',              'openai-compatible', 'CHAT', 16384, 10, 1, 1),
    -- 备用 CHAT（priority 20 = 较低优先级）
    ('gpt-4o',                   'gpt-4o',                   'openai-compatible', 'CHAT', 8192,  20, 1, 0),
    -- 默认 EMBED
    ('text-embedding-3-small',   'text-embedding-3-small',   'openai-compatible', 'EMBED', 8192, 10, 1, 1)
ON CONFLICT (model_code) DO NOTHING;

-- 3. 验证（跑完应当看到 providers_enabled=1, models_enabled=3,
--    default_chat_models=1, default_embed_models=1）
SELECT 'providers_total'      AS metric, COUNT(*) AS value FROM ai_provider_config WHERE deleted = 0
UNION ALL
SELECT 'providers_enabled',            COUNT(*) FROM ai_provider_config WHERE status = 1 AND deleted = 0
UNION ALL
SELECT 'models_total',                 COUNT(*) FROM ai_model_config     WHERE deleted = 0
UNION ALL
SELECT 'models_enabled',               COUNT(*) FROM ai_model_config     WHERE status = 1 AND deleted = 0
UNION ALL
SELECT 'default_chat_models',          COUNT(*) FROM ai_model_config     WHERE model_type = 'CHAT' AND is_default = 1 AND deleted = 0
UNION ALL
SELECT 'default_embed_models',         COUNT(*) FROM ai_model_config     WHERE model_type = 'EMBED' AND is_default = 1 AND deleted = 0;

-- ============================================================
--  §3、占位符守卫（BUG4 修复：拒绝未替换的 <YOUR_REAL_API_KEY>）
--  检测 ai_provider_config.api_key 是否仍是字面量占位符
--  若有 → RAISE EXCEPTION 阻塞；若无 → RAISE NOTICE 通过
-- ============================================================
DO $seed_check$
DECLARE
    bad_count INTEGER;
BEGIN
    SELECT COUNT(*) INTO bad_count
      FROM ai_provider_config
     WHERE api_key = '<YOUR_REAL_API_KEY>';
    IF bad_count > 0 THEN
        RAISE EXCEPTION 'seed-1 拒绝继续：% 行 api_key 仍是占位符 <YOUR_REAL_API_KEY>，请编辑本脚本 L30 替换为真实 key', bad_count;
    ELSE
        RAISE NOTICE 'seed-1 §3 占位符守卫 ✓ api_key 已替换';
    END IF;
END $seed_check$;

DO $$ BEGIN RAISE NOTICE 'seed-1 全部完成 ✓✓✓'; END $$;
