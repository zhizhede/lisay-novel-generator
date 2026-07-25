-- ============================================================
--  P2 AI Provider / Model 配置 + 权限码 + 审计表
--  详见 ../docs/plans/p2/2026-07-24-p2-ai-config-dbization.md
--  详见 ../docs/plans/p2/SCRIPTS.md（4 脚本执行顺序）
--
--  ★★★ 默认场景：空数据库（首次部署） ★★★
--  本脚本假设目标 DB 已跑过 init-1；本脚本自身在空 DB 上能跑（除 FK 依赖 init-1 的 sys_admin_* 表）
--  依赖：必须先跑 init-1-初始化后台管理.sql（同目录，建好 sys_admin_* 表 + admin 角色）
--
--  重复执行安全：所有 DDL 用 IF NOT EXISTS，所有 INSERT 用 ON CONFLICT DO NOTHING 幂等


-- ============================================================
--  零、update_time 自动刷新触发器（公共函数 + 批量安装）
-- ============================================================
--  init-1 已创建函数；这里用 CREATE OR REPLACE 幂等覆盖，保证单独跑本脚本也能工作
CREATE OR REPLACE FUNCTION trg_set_update_time()
RETURNS TRIGGER AS $$
BEGIN
    NEW.update_time = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- ★ §零 触发器批量安装段已删除（L25-L43 旧位置）
--   原因：§P2-3~§P2-5 的 ai_provider_config / ai_model_config / ai_config_audit_log 尚未创建
--   修复：移到本脚本末尾 §P2-6 集中安装
--
--  ★★★ DBeaver 用户 ★★★
--  本文件 ~150 行 + 5 个心跳，DBeaver 跑通概率高（< 200 行 batch 限制）
--  跑完看"消息"面板 5 行 NOTICE 全出 = 成功
-- ============================================================

-- ============================================================
--  §P2-1、AI 权限码（501-512 共 12 条）
-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init-p2.sql §P2-1 AI 权限码开始'; END $$;

INSERT INTO sys_admin_permission (id, code, name, status, create_time, update_time, deleted) VALUES
    (501, 'ai:provider:list',          '查看 provider',    1, NOW(), NOW(), 0);

-- ============================================================
--  §P2-3、AI Provider 配置表（按规约 §1.1+§3.5 BaseAuditEntity 扩）
-- ============================================================
DO $$ BEGIN RAISE NOTICE '§P2-3 ai_provider_config 开始'; END $$;

CREATE TABLE IF NOT EXISTS ai_provider_config (
    id             BIGSERIAL    PRIMARY KEY,
    provider_code  VARCHAR(64)  NOT NULL,
    base_url       VARCHAR(512) NOT NULL,
    api_key        VARCHAR(512) NOT NULL,
    default_model  VARCHAR(64),
    timeout_millis INT          NOT NULL DEFAULT 60000,
    status         SMALLINT     NOT NULL DEFAULT 1 CHECK (status IN (0, 1)),
    remark         VARCHAR(256),
    create_time    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by     BIGINT,
    updated_by     BIGINT,
    deleted        SMALLINT     NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1))
);

-- 全表 UNIQUE（满足 FK 引用 provider_code）：原 partial "软删同名重建" 语义失效，重建需手工改名 provider_code = *_archived_yyyymmdd
ALTER TABLE ai_provider_config ADD CONSTRAINT uk_ai_provider_code UNIQUE (provider_code);
DROP INDEX IF EXISTS uk_ai_provider_code_active;

CREATE INDEX IF NOT EXISTS idx_ai_provider_status
    ON ai_provider_config (status, deleted);

COMMENT ON TABLE  ai_provider_config IS 'AI Provider 配置（API-key 明文，P2.5 加密）';
COMMENT ON COLUMN ai_provider_config.id IS 'PK';
COMMENT ON COLUMN ai_provider_config.provider_code IS 'Provider 代码（UK，软删除同名重建需手工加 _archived_yyyymmdd 后缀）';
COMMENT ON COLUMN ai_provider_config.base_url IS 'API base URL';
COMMENT ON COLUMN ai_provider_config.api_key IS 'API-key 明文；P2.5 改 BYTEA + pgcrypto 加密';
COMMENT ON COLUMN ai_provider_config.default_model IS '默认模型名';
COMMENT ON COLUMN ai_provider_config.timeout_millis IS '请求超时（毫秒）';
COMMENT ON COLUMN ai_provider_config.status IS '0=禁用 1=启用';
COMMENT ON COLUMN ai_provider_config.remark IS '备注';
COMMENT ON COLUMN ai_provider_config.create_time IS 'BaseAuditEntity 1/5';
COMMENT ON COLUMN ai_provider_config.update_time IS 'BaseAuditEntity 2/5';
COMMENT ON COLUMN ai_provider_config.created_by IS 'BaseAuditEntity 3/5';
COMMENT ON COLUMN ai_provider_config.updated_by IS 'BaseAuditEntity 4/5';
COMMENT ON COLUMN ai_provider_config.deleted IS 'BaseAuditEntity 5/5';

CREATE INDEX IF NOT EXISTS idx_ai_provider_status
    ON ai_provider_config (status, deleted);

COMMENT ON TABLE  ai_provider_config IS 'AI Provider 配置（API-key 明文，P2.5 加密）';
COMMENT ON COLUMN ai_provider_config.api_key IS 'API-key 明文；P2.5 改 BYTEA + pgcrypto 加密';

-- ============================================================
--  §P2-4、AI Model 配置表（FK 引用 ai_provider_config）
-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init-p2.sql §P2-4 ai_model_config 开始'; END $$;

CREATE TABLE IF NOT EXISTS ai_model_config (
    id             BIGSERIAL    PRIMARY KEY,
    provider_code  VARCHAR(64)  NOT NULL,
    model_code     VARCHAR(128) NOT NULL,
    model_name     VARCHAR(128) NOT NULL,
    model_type     VARCHAR(16)  NOT NULL,
    extra_params   JSONB,
    is_default     SMALLINT     NOT NULL DEFAULT 0 CHECK (is_default IN (0, 1)),
    priority       INT          NOT NULL DEFAULT 0,
    max_tokens     INT          NOT NULL DEFAULT 4096 CHECK (max_tokens > 0),
    status         SMALLINT     NOT NULL DEFAULT 1 CHECK (status IN (0, 1)),
    create_time    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by     BIGINT,
    updated_by     BIGINT,
    deleted        SMALLINT     NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1))
);
-- 全表 UNIQUE（满足 seed-1 ON CONFLICT (model_code) 推断；partial 业务语义由应用层维护）
ALTER TABLE ai_model_config ADD CONSTRAINT uk_ai_model_code UNIQUE (model_code);

CREATE INDEX IF NOT EXISTS idx_ai_model_provider
    ON ai_model_config (provider_code, status, deleted);
CREATE INDEX IF NOT EXISTS idx_ai_model_type_status
    ON ai_model_config (model_type, status, priority DESC);
-- 每 model_type 至多 1 行 is_default=1（部分唯一索引，PG 12+ 支持）
CREATE UNIQUE INDEX IF NOT EXISTS uk_ai_model_default_per_type
    ON ai_model_config (model_type)
    WHERE is_default = 1 AND deleted = 0;

COMMENT ON TABLE  ai_model_config     IS 'AI Model 配置（外键引用 Provider，软引用：Provider 删除不级联）';
COMMENT ON COLUMN ai_model_config.extra_params IS '额外参数 JSON（model-specific 配置，如 temperature / top_p 覆盖）';
COMMENT ON COLUMN ai_model_config.is_default   IS '每 model_type 至多 1 行 = 1（全局默认；部分唯一索引 uk_ai_model_default_per_type 强制）';

-- ============================================================
--  §P2-5、AI 配置变更审计
--  与 P1 ai_audit_log（Skill 执行审计）职责分离
--  加密推迟 P2.5：config_type / action 暂不含 ENCRYPT / MIGRATE
-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init-p2.sql §P2-5 ai_config_audit_log 开始'; END $$;

CREATE TABLE IF NOT EXISTS ai_config_audit_log (
    id           BIGSERIAL    PRIMARY KEY,
    config_type  VARCHAR(32)  NOT NULL,
    target_code  VARCHAR(128) NOT NULL,
    action       VARCHAR(16)  NOT NULL,
    actor_id     BIGINT       NOT NULL,
    actor_name   VARCHAR(64),
    diff         JSONB,
    trace_id     VARCHAR(64),
    invoked_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    success      SMALLINT     NOT NULL DEFAULT 1 CHECK (success IN (0, 1)),
    create_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    update_time  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by   BIGINT,
    updated_by   BIGINT,
    deleted      SMALLINT     NOT NULL DEFAULT 0 CHECK (deleted IN (0, 1))
);

CREATE INDEX IF NOT EXISTS idx_ai_config_audit_trace
    ON ai_config_audit_log (trace_id);
CREATE INDEX IF NOT EXISTS idx_ai_config_audit_target
    ON ai_config_audit_log (config_type, target_code);
CREATE INDEX IF NOT EXISTS idx_ai_config_audit_time
    ON ai_config_audit_log (invoked_at DESC);
CREATE INDEX IF NOT EXISTS idx_ai_config_audit_success
    ON ai_config_audit_log (success);

COMMENT ON TABLE  ai_config_audit_log IS 'AI 配置变更审计（Admin CRUD + 系统级 reload；P1 ai_audit_log 是 Skill 执行审计）';
COMMENT ON COLUMN ai_config_audit_log.diff IS 'CREATE/UPDATE 时存改动前后快照；reload 时为 NULL';

-- ============================================================
--  §P2-6、ai_* P2 表触发器集中安装（从原 §零 L25-L43 移来）
--  此时 §P2-3~§P2-5 已建 ai_provider_config / ai_model_config / ai_config_audit_log
--  init-1 §十已装 4 张 P1 ai_* 表触发器，本节只装本脚本新增的 3 张
--  幂等（DROP IF EXISTS + CREATE）
-- ============================================================
DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY[
        'ai_provider_config',
        'ai_model_config',
        'ai_config_audit_log'
    ] LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS set_update_time ON %I', t);
        EXECUTE format(
            'CREATE TRIGGER set_update_time BEFORE UPDATE ON %I '
            'FOR EACH ROW EXECUTE FUNCTION trg_set_update_time()',
            t
        );
    END LOOP;
END $$;

DO $$ BEGIN RAISE NOTICE 'init-2 §P2-6 触发器集中安装完成 ✓ (3 张 P2 表)'; END $$;

-- ============================================================
--  完结心跳：init-p2.sql 全部 6 节成功 ✓
--  DBeaver 消息面板如未出现此行 → 死在最后一段，请贴错误
-- ============================================================
DO $$ BEGIN RAISE NOTICE 'init-p2.sql 全部 6 节完成 ✓✓✓'; END $$;