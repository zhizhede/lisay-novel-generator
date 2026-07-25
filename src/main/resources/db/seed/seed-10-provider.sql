-- ============================================================
--  seed-10-provider.sql
--  AI Provider seed (default 1 OpenAI-compatible Provider)
--
--  Depends on: init-70-ai-config-tables.sql
--  Idempotent: ON CONFLICT (provider_code) DO NOTHING
--
--  USAGE (important!):
--  1. find-replace sk-test-validation-only-do-not-use-as-real-key-XYZ123  ->  your real key
--  2. select the whole block -> execute
--  3. placeholder guard at the end validates api_key was replaced
--
--  Encryption deferred to P2.5: api_key plaintext (VARCHAR(512))
--  After deployment, change DB via SQL or future Admin UI
-- ============================================================

INSERT INTO ai_provider_config (
    provider_code, base_url, api_key, default_model, timeout_millis, status, remark
) VALUES (
    'openai-compatible',
    'https://api.openai.com/v1',
    'sk-test-validation-only-do-not-use-as-real-key-XYZ123',
    'gpt-4o-mini',
    60000,
    1,
    'OpenAI-compatible Provider (use as needed for dev/prod)'
) ON CONFLICT (scope_type, owner_user_id, provider_code) WHERE deleted = 0 DO NOTHING;

-- Placeholder guard (rejects unreplaced sk-test-validation-only-do-not-use-as-real-key-XYZ123)
DO $seed_check$
DECLARE
    bad_count INTEGER;
BEGIN
    SELECT COUNT(*) INTO bad_count
      FROM ai_provider_config
     WHERE api_key = '<YOUR_REAL_API_KEY>';
    IF bad_count > 0 THEN
        RAISE EXCEPTION 'seed-10 REFUSED: % row(s) api_key still placeholder <YOUR_REAL_API_KEY>, edit this script to replace with real key', bad_count;
    ELSE
        RAISE NOTICE 'seed-10 placeholder guard OK api_key replaced';
    END IF;
END $seed_check$;

DO $$ BEGIN RAISE NOTICE 'seed-10 1 Provider seed OK'; END $$;
