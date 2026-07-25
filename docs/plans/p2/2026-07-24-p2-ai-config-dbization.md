# P2 计划：AI 配置 yml→DB 化

- **制定日期**：2026-07-24
- **决策方式**：grilling 7 轮 + 5 个 ADR 落档
- **关联决策存档**：`ID:37122814`（2026-07-23 用户确认）
- **关联 ADR**：
  - [ADR-0004](./0004-p2-scope-boundary.md) — P2 范围边界
  - [ADR-0006](./0006-immutable-vo-style.md) — 不可变 VO 风格
  - [ADR-0007](./0007-llm-chat-result-token-fields.md) — LlmChatResult token 字段保留现状
  - [ADR-0008](./0008-ai-config-loader-policy.md) — Loader 完整机制（数据源 + 加密 + fallback）
  - [ADR-0009](./0009-admin-rbac-permission-codes.md) — Admin 12 个细粒度权限码
- **关联 Addendum**：[附录 F：演进留痕](./appendix-f-evolution-log.md)（待追加到设计文档末尾）

---

## 1. 背景与约束

### 1.1 P0/P1 已完成

- **P0**：基础脚手架 + 设计文档 6 轮评审定稿 + 13 条铁律自检 + README/PR 模板
- **P1**：AI 框架骨架（SkillEngine 9 状态机 + SkillRegistryInitializer 热重载 + AuditLogService + 12 个 AI 错误码 + ai_skill_definition / ai_audit_log / ai_tool_definition / ai_knowledge_chunk 4 张表 + LlmClient + ModelRouter yml 装配）
- **P0/P1 校验**：8 个修复缺口全部闭合（P0.5 / P0.6 / P0.7 / P1.6 缺口 1 / P1.11 缺口 2），决策存档 1 个（P1.6 缺口 3）

### 1.2 P1 阶段遗留（决策存档 ID:37122814）

> api-key 是敏感凭证，DB 化需要加密设计（KMS/Vault/pgcrypto）—— 这是 P2 工作量级而非 P1。
>
> P1 阶段遗留的小问题：`ModelConfig` / `ProviderConfig` 用 `@Data` 而非 `@Value`（Lombok）以保留 yml setter 绑定，将在 P2 拆出不可变值对象 `ModelConfigVO` / `ProviderConfigVO` 时升级。

### 1.3 约束

- **项目定位**：README L382 写"仅供学习演示"——P2 加密不能引入 Vault HA 集群或 KMS 云厂商绑定
- **工时**：决策存档估 ≈2 天（不含文档与 ADR），实际 ≈3.5 天（含文档 + 5 个 ADR）
- **发版策略**：P2.1+P2.2 一次性交付，避免中间态运维混乱

## 2. 目标与不在范围

### 2.1 目标（在范围内）

✅ 模型配置从 yml 搬到 DB（`ai_provider_config` / `ai_model_config`）
✅ apiKey 加密（应用层 AES-GCM + 开关模式 + 默认关闭）
✅ 不可变值对象 `ProviderConfigVO` / `ModelConfigVO` 拆分（Lombok `@Value @Builder(toBuilder = true)`）
✅ `ProviderConfigLoader` 从 P1 哨兵升级为真实装配器
✅ Admin CRUD 14 个端点（12 个细粒度权限码）
✅ DB 不可用兜底策略（fallback 开关 + 默认 ③）
✅ 审计（`ai_config_audit_log` 表 + AuditLogService 复用）
✅ 设计文档 Addendum 附录 F（偏差留痕 + P2 决策摘要 + P3+ 演进路径）

### 2.2 不在范围（推迟到 P2.x / P3+）

❌ ToolDispatcher 工具栏骨架（独立 plan，需设计评审）
❌ KMS / Vault 注入层（P3+）
❌ RAG 模块（EmbeddingClient + VectorStore + ParagraphChunker，P3+）
❌ `LlmChatResult` token 字段合并为单一 `totalTokens`（已确认不改，见 ADR-0007）
❌ DB fallback 自动恢复（当前单向降级，P3+ 引入健康检查）

## 3. DDL（3 张表）

### 3.1 `ai_provider_config`

```sql
CREATE TABLE ai_provider_config (
    id              BIGSERIAL PRIMARY KEY,
    code            VARCHAR(64) NOT NULL UNIQUE,
    display_name    VARCHAR(128) NOT NULL,
    base_url        VARCHAR(512) NOT NULL,
    -- 加密三件套（详见 ADR-0008 章节 2）
    encrypted_api_key BYTEA,                          -- 关闭时存明文字节，开启时存密文
    iv               BYTEA,                          -- 关闭时存 NULL，开启时存 12 字节
    key_version      INT NOT NULL DEFAULT 0,         -- 0=明文/未迁移；1+=加密版本
    aad              VARCHAR(64) NOT NULL DEFAULT '',-- 始终存 provider.code，防错位
    -- 业务字段
    default_headers  JSONB NOT NULL DEFAULT '{}',
    timeout_ms       INT NOT NULL DEFAULT 60000,
    max_retries      INT NOT NULL DEFAULT 2,
    status           VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    version          INT NOT NULL DEFAULT 1,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by       BIGINT,
    updated_by       BIGINT,
    CONSTRAINT ai_provider_status_chk CHECK (status IN ('ACTIVE','DISABLED'))
);

CREATE INDEX idx_ai_provider_status ON ai_provider_config(status);
CREATE INDEX idx_ai_provider_updated ON ai_provider_config(updated_at DESC);
```

### 3.2 `ai_model_config`

```sql
CREATE TABLE ai_model_config (
    id              BIGSERIAL PRIMARY KEY,
    code            VARCHAR(64) NOT NULL UNIQUE,
    provider_code   VARCHAR(64) NOT NULL,
    display_name    VARCHAR(128) NOT NULL,
    type            VARCHAR(16) NOT NULL,            -- CHAT / EMBED / RERANK
    enabled         BOOLEAN NOT NULL DEFAULT TRUE,
    priority        INT NOT NULL DEFAULT 100,
    max_tokens      INT NOT NULL DEFAULT 4096,
    params          JSONB NOT NULL DEFAULT '{}',
    version         INT NOT NULL DEFAULT 1,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ai_model_type_chk CHECK (type IN ('CHAT','EMBED','RERANK')),
    CONSTRAINT ai_model_provider_fk FOREIGN KEY (provider_code)
        REFERENCES ai_provider_config(code) ON UPDATE CASCADE
);

CREATE INDEX idx_ai_model_enabled ON ai_model_config(enabled);
CREATE INDEX idx_ai_model_priority ON ai_model_config(priority DESC);
CREATE INDEX idx_ai_model_provider ON ai_model_config(provider_code);
```

### 3.3 `ai_config_audit_log`

```sql
CREATE TABLE ai_config_audit_log (
    id            BIGSERIAL PRIMARY KEY,
    trace_id      VARCHAR(64),
    config_type   VARCHAR(32) NOT NULL,             -- PROVIDER / MODEL / ENCRYPT / RELOAD
    action        VARCHAR(32) NOT NULL,             -- CREATE / UPDATE / DELETE / RELOAD / MIGRATE
    target_code   VARCHAR(64),
    operator_id   BIGINT,
    operator_type VARCHAR(16),                      -- ADMIN / SYSTEM / CLI
    diff          JSONB,                           -- 改动前后对比
    success       BOOLEAN NOT NULL,
    error_code    INT,
    error_message VARCHAR(512),
    invoked_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ai_config_audit_trace ON ai_config_audit_log(trace_id);
CREATE INDEX idx_ai_config_audit_target ON ai_config_audit_log(config_type, target_code);
CREATE INDEX idx_ai_config_audit_time ON ai_config_audit_log(invoked_at DESC);
CREATE INDEX idx_ai_config_audit_success ON ai_config_audit_log(success);
```

### 3.4 `sys_permission` 新增 12 条（详见 ADR-0009）

```sql
INSERT INTO sys_permission (id, code, name, status, created_at, updated_at, deleted) VALUES
    (501, 'ai:provider:list',         '查看 provider 列表',         1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    (502, 'ai:provider:create',       '创建 provider',              1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 0),
    -- ... 共 12 条，详见 ADR-0009 第 4 节
    ON CONFLICT (id) DO NOTHING;
```

## 4. 加密方案与密钥轮转策略

详见 [ADR-0008 第 2 章节](./0008-ai-config-loader-policy.md#第-2-章节配置加密方案)。

要点：
- 应用层 AES-256-GCM（master key 来自 env `AI_ENCRYPTION_MASTER_KEY`）
- 开关模式：`ai.provider.encrypt.enabled`（默认 false）
- 借鉴现有 `password.encrypt.enabled` + `PasswordUtil.isEncryptEnabled()` + `PublicKeyController.getEncryptStatus()` 三件套
- 轮转：master key 版本化（`key_version` 字段），老记录用老 key 解密
- DB 列设计：4 列（`encrypted_api_key` + `iv` + `key_version` + `aad`）关闭/开启都兼容

## 5. 不可变值对象 VO

详见 [ADR-0006](./0006-immutable-vo-style.md)。

要点：
- Lombok `@Value @Builder(toBuilder = true)`（沿用项目风格）
- 不可变三铁律 Javadoc（参考 `SkillDefinition.java:11-26`）
- 新增：`ProviderConfigVO` / `ModelConfigVO` / `EncryptedApiKey`

## 6. Loader 装配

详见 [ADR-0008 第 1 章节](./0008-ai-config-loader-policy.md#第-1-章节loader-数据源策略)。

要点：
- DB 唯一源 + yml 兜底
- 启动期流程：`@PostConstruct` → 读 `ai.provider.source` → DB/yml 路径选择 → fallback 兜底
- 运行期：Admin CRUD 改动 DB（不重启热生效）

## 7. Admin CRUD + 鉴权

详见 [ADR-0009](./0009-admin-rbac-permission-codes.md)。

要点：
- 14 个端点 + 12 个权限码（ID 段 500）
- 复用 `@RequiresPermission` 注解 + `AuthInterceptor` 拦截
- 端点位于 `/api/admin/ai/provider/*` / `/api/admin/ai/model/*` / `/api/admin/ai/config/*` / `/api/admin/ai/encrypt/*` / `/api/admin/ai/audit/*`

## 8. yml 兜底与防雪崩策略

详见 [ADR-0008 第 3 章节](./0008-ai-config-loader-policy.md#第-3-章节降级-fallback-策略)。

要点：
- 3 个开关正交：`source`（db/yml）+ `fallback.enabled`（true/false）+ `encrypt.enabled`（true/false）
- DB 不可用时默认 ③（告警不回退 + WARN 日志）
- 运行期 reload 时保留旧缓存（不切换），不自动切回 DB

## 9. 审计

要点：
- `ai_config_audit_log` 表（3.3 节）
- AuditLogService 复用 P1 模式（saveQuietly 吞异常不影响主调用）
- MDC `trace_id` 全链路透传
- 14 个端点全部审计（Admin 操作记录 operator_id；系统级 reload 记录 operator_type=SYSTEM）

## 10. 迁移步骤与回滚预案

### 10.1 迁移步骤（DB→yml 一次性 import 工具 + yml→DB 一次性 export）

P2 提供 `AiConfigMigrationTool`（一次性 CLI 命令）：

```bash
# 启动时打印当前状态
java -jar novel-generator.jar --ai-config.import-from-yml      # yml → DB
java -jar novel-generator.jar --ai-config.export-to-yml       # DB → yml
java -jar novel-generator.jar --ai-config.encrypt-migrate --from=0 --to=1   # 明文 → 密文
```

### 10.2 回滚预案

| 阶段 | 回滚方式 |
|---|---|
| P2 未发版 | 直接回滚 commit |
| P2 已发版但 fallback=true | 改 yml `ai.provider.source=yml`，回退到 yml 路径 |
| P2 已发版但 DB 数据有误 | 用 `AiConfigMigrationTool.export-to-yml` 导出当前 DB 内容到 yml，再 `source=yml` |
| 加密开关异常 | 关 `ai.provider.encrypt.enabled=false`，DB 现有密文保留（下次开启可解密） |

## 11. DoD 自检表

参考 `.github/PULL_REQUEST_TEMPLATE.md` 的 DoD：

- [ ] 3 张表 DDL 创建成功，幂等可重跑
- [ ] 12 个权限码 INSERT 成功，SUPER_ADMIN 账号调用 14 个端点全部通过
- [ ] `ProviderConfigLoader.@PostConstruct` 启动期 DB OK → 装配成功
- [ ] DB 不可达（mock DataSource 异常） + `fallback.enabled=true` → 启动成功 + WARN 日志
- [ ] DB 不可达 + `fallback.enabled=false` → 启动失败 + 错误码 `AI_CONFIG_FALLBACK_DISABLED`
- [ ] `encrypt.enabled=false` + DB 明文 apiKey → 装配成功（明文读取）
- [ ] `encrypt.enabled=true` + DB 密文 apiKey → 装配成功（AES-GCM 解密）
- [ ] `encrypt.enabled=true` + env master key 缺失 → 启动失败 + 错误码 `AI_CONFIG_MASTER_KEY_MISSING`
- [ ] Admin CRUD 14 个端点全部 200 OK（SUPER_ADMIN）
- [ ] Admin CRUD 14 个端点无权限时 403（普通 ADMIN）
- [ ] `ai_config_audit_log` 表 14 个端点操作全部留痕（含 trace_id + operator_id + diff）
- [ ] 单测覆盖率 ≥80%（Loader 加载路径 + 加密两个实现 + Admin Controller）
- [ ] 0 个 `import org.springframework.*.*.*;` 通配
- [ ] 0 个未带责任人的 `// TODO`
- [ ] 5 个 ADR + Addendum 附录 F 已落档
- [ ] README "P2 已发布" 标识

## 12. 工时汇总

| 模块 | 估时 |
|---|---|
| DDL（3 张表 + 索引 + 约束 + 12 权限码） | 0.3 天 |
| 不可变 VO（`ProviderConfigVO` / `ModelConfigVO` / `EncryptedApiKey`） | 0.3 天 |
| Entity + Mapper + Service（`AiProviderConfig` 等 3 套） | 0.4 天 |
| 加密实现（`AesGcmApiKeyEncryptor` + `PlaintextApiKeyEncryptor` + 接口 + 开关判断） | 0.5 天 |
| Loader 真实装配（替换 yml 路径 + fallback 兜底 + 3 开关整合） | 0.6 天 |
| Admin CRUD Controller（14 个端点 + 14 DTO） | 0.5 天 |
| 错误码（6 个新增）+ 单测 | 0.2 天 |
| 单测 + 集成测试 | 0.4 天 |
| 文档（5 个 ADR + Addendum F + P2 主文档） | 0.3 天 |
| **合计** | **≈3.5 天** |

## 13. 与 P2.x（ToolDispatcher）的边界声明

| 维度 | P2（本次） | P2.x（ToolDispatcher） |
|---|---|---|
| DDL | `ai_provider_config` / `ai_model_config` / `ai_config_audit_log` | `ai_tool_definition` 表的**装配**（表已存在） |
| 代码 | Loader + 加密 + Admin CRUD | ToolDispatcher + 工具沙箱 + 授权模型 |
| 端点 | `/api/admin/ai/provider/*` 等 | `/api/admin/ai/tool/*` |
| 权限码 | 12 个（500 段） | 待定（约 6-8 个） |
| 工时 | ≈3.5 天 | 估计 3-5 天（独立 plan） |
| 设计评审 | 否（已落 5 ADR） | **是**（沙箱边界 / 并发隔离 / 熔断） |

## 14. 待办（grilling 收尾）

1. P2.1+P2.2 一次性发版（避免中间态运维混乱）
2. P2 发版后追加 Addendum 附录 F 到 `2026-07-22-ai-framework-design.md`（目前独立落档在 `appendix-f-evolution-log.md`）
3. P2 发版后更新 README "P2 已发布" 标识 + ai/ 子树新增模块目录
4. P3+ 演进：KMS/Vault 注入层 / RAG 模块 / ToolDispatcher 独立 plan

---

**End of P2 Plan**