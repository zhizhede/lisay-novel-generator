-- ============================================================
--  seed-20-model.sql
--  AI Model seed (default 3 Models: 2 CHAT + 1 EMBED)
--
--  Depends on: init-70-ai-config-tables.sql + seed-10-provider.sql
--  Idempotent: ON CONFLICT (model_code) DO NOTHING
--
--  After run, verify default_chat_models=1, default_embed_models=1
-- ============================================================

INSERT INTO ai_model_config (
    model_code, model_name, provider_code, model_type, max_tokens, priority, status, is_default
) VALUES
    -- default CHAT (at most 1 row is_default=1 per model_type, partial unique enforced)
    ('gpt-4o-mini',              'gpt-4o-mini',              'openai-compatible', 'CHAT', 16384, 10, 1, 1),
    -- backup CHAT (priority 20 = lower priority)
    ('gpt-4o',                   'gpt-4o',                   'openai-compatible', 'CHAT', 8192,  20, 1, 0),
    -- default EMBED
    ('text-embedding-3-small',   'text-embedding-3-small',   'openai-compatible', 'EMBED', 8192, 10, 1, 1)
ON CONFLICT (scope_type, owner_user_id, model_code) WHERE deleted = 0 DO NOTHING;

-- Verification: models_enabled=3, default_chat_models=1, default_embed_models=1
SELECT 'models_total'                 AS metric, COUNT(*) AS value FROM ai_model_config     WHERE deleted = 0
UNION ALL
SELECT 'models_enabled',                        COUNT(*)              FROM ai_model_config     WHERE status = 1 AND deleted = 0
UNION ALL
SELECT 'default_chat_models',                   COUNT(*)              FROM ai_model_config     WHERE model_type = 'CHAT'  AND is_default = 1 AND deleted = 0
UNION ALL
SELECT 'default_embed_models',                  COUNT(*)              FROM ai_model_config     WHERE model_type = 'EMBED' AND is_default = 1 AND deleted = 0;

DO $$ BEGIN RAISE NOTICE 'seed-20 3 Models seed OK'; END $$;