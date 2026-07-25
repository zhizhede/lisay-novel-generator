-- ============================================================
--  init-83-add-ai-model-remark.sql
--  AI Model config table add remark column (2026-07-26)
--
--  Reason: AiModelConfigDO.java has a `remark` field, but init-70 DDL
--          missed it (provider had remark, model didn't). MP auto INSERT
--          tries to insert remark -> ERROR: column "remark" does not exist.
--
--  Idempotent: ADD COLUMN IF NOT EXISTS.
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-83 add ai_model_config.remark start'; END $$;

ALTER TABLE ai_model_config
    ADD COLUMN IF NOT EXISTS remark VARCHAR(256);

COMMENT ON COLUMN ai_model_config.remark IS
    'Free-form note (P2-now plaintext; admin-only edit; P2.5 may add audit log link)';