-- =====================================================================
-- P2-now：AI 配置用户级数据隔离（2026-07-26）
-- ---------------------------------------------------------------------
-- 目标：
--   1. ai_provider_config / ai_model_config 加 scope_type + owner_user_id
--   2. 全局（GLOBAL/owner=0）与用户私有（USER/owner=userId）共存于同一张表
--   3. (scope_type, owner_user_id, code) 联合唯一：全局内部 code 唯一、
--      用户私有在其 owner 下 code 唯一（同一用户不能创两个同名 model）
--   4. (owner_user_id, code) 部分唯一索引（仅 USER 行）按用户隔离
--
-- 执行：幂等，可重复运行
-- 范围：仅 ai 模块两张表，不动 sys_* 与 ai_skill_definition
-- =====================================================================

-- ──────────────────────────────────────────────────────────────────────
-- ai_provider_config 加列
-- ──────────────────────────────────────────────────────────────────────
ALTER TABLE ai_provider_config
    ADD COLUMN IF NOT EXISTS scope_type    SMALLINT     NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS owner_user_id BIGINT       NOT NULL DEFAULT 0;

COMMENT ON COLUMN ai_provider_config.scope_type    IS '隔离类型：0=全局（GLOBAL） 1=用户私有（USER）';
COMMENT ON COLUMN ai_provider_config.owner_user_id IS '归属用户：GLOBAL=0；USER=sys_client_user.id';

-- ──────────────────────────────────────────────────────────────────────
-- ai_model_config 加列
-- ──────────────────────────────────────────────────────────────────────
ALTER TABLE ai_model_config
    ADD COLUMN IF NOT EXISTS scope_type    SMALLINT     NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS owner_user_id BIGINT       NOT NULL DEFAULT 0;

COMMENT ON COLUMN ai_model_config.scope_type    IS '隔离类型：0=全局（GLOBAL） 1=用户私有（USER）';
COMMENT ON COLUMN ai_model_config.owner_user_id IS '归属用户：GLOBAL=0；USER=sys_client_user.id';

-- ──────────────────────────────────────────────────────────────────────
-- 唯一索引：(scope_type, owner_user_id, provider_code / model_code)
-- 全局内部 code 唯一；用户私有在其 owner 下 code 唯一
-- 已有 seed 数据（如未指定 scope_type）默认 0=GLOBAL+owner=0，不冲突
-- ──────────────────────────────────────────────────────────────────────
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_provider_scope_owner_code
    ON ai_provider_config (scope_type, owner_user_id, provider_code)
    WHERE deleted = 0;

CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_model_scope_owner_code
    ON ai_model_config (scope_type, owner_user_id, model_code)
    WHERE deleted = 0;

-- ──────────────────────────────────────────────────────────────────────
-- 覆盖已有遗留 UK：原有的 uk_ai_provider_code / uk_ai_model_code 是按
-- provider_code / model_code 全表唯一，会在引入用户私有后冲突（USER 行也
-- 受其约束），必须替换为"全局内部唯一"。先 DROP 旧 UK（若存在），
-- 再让上面的 uk_ai_*_scope_owner_code 接管。
-- ──────────────────────────────────────────────────────────────────────
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conname = 'uk_ai_provider_code'
    ) THEN
        ALTER TABLE ai_provider_config DROP CONSTRAINT uk_ai_provider_code;
    END IF;

    IF EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conname = 'uk_ai_model_code'
    ) THEN
        ALTER TABLE ai_model_config DROP CONSTRAINT uk_ai_model_code;
    END IF;
END $$;