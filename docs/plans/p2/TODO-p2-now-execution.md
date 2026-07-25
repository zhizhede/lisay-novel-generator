# P2-now 执行待办（开发视角，2026-07-25 起）

> **状态**：活跃（living doc）
> **适用范围**：开发分支 `07/0724-ai配置DB化、开发规约落地`
> **关联文档**：`docs/DEVELOPMENT-STANDARDS.md` §1 / §3 / §4 + 5 个 ADR（0004/0006/0007/0008/0009/0010）

---

## 0. 已完成 Phase-0（不动，作为里程碑锚点）

| 里程碑 | 状态 | 文件 |
|---|---|---|
| `BaseAuditEntity` 5 字段 + `@TableLogic` | ✅ | `common/persistence/entity/BaseAuditEntity.java` |
| `AuditMetaObjectHandler`（5 字段 + UserContext） | ✅ | `common/persistence/handler/AuditMetaObjectHandler.java` |
| P2-now 3 个 DO（Provider/Model/Skill）继承基类 | ✅ | `ai/persistence/entity/{AiProviderConfigDO,AiModelConfigDO,AiSkillDefinitionDO}.java` |
| ai 子包结构 `{entity,mapper}` | ✅ | `ai/persistence/{entity,mapper}/` |
| 12 SQL 拆分 + run-all.ps1 + db-index-check.ps1 | ✅ | `db/{init,seed,migrate}/` + `db/run-all.ps1` |
| PasswordUtil RSA + BCrypt 双模（`password.encrypt.enabled`） | ✅ | `common/util/PasswordUtil.java` + `application.yml` |
| Soft-delete 4 字段 ADR | ✅ 设计已通过 | `docs/plans/p2/0010-soft-delete-standard.md` |
| 5 个设计 ADR（0004/0006/0007/0008/0009） | ✅ 设计已通过 | `docs/plans/p2/` |

---

## 1. P2-DDL（数据库 / 字段规约对齐）

### 🔴 P2-DDL-1 `password` → `password_hash`

| 项 | 内容 |
|---|---|
| 工作量 | **30 min** |
| 依赖 | 无 |
| 阻塞 | 无（dev 库无安全风险）|
| DDL | `init-20-sys-tables.sql` 改 2 列（`sys_admin_user` / `sys_client_user`）|
| Entity | `AdminUserDO.password` → `passwordHash` / `ClientUserDO.password` → `passwordHash` |
| 调用方 | **11 处** `getPassword()` → `getPasswordHash()`（4 文件：`AdminAuthController` / `AdminAuthService` / `AdminUserManageService` ×4 / `ClientAuthController` / `ClientAuthService`）|
| 不在此 PR | seed-40 仍 seed 明文（明文=dev 模式）；BCrypt 切换归 P2-SEC-1 |

**验收**：`run-all.ps1` 12/12 OK + login 仍 `123456` 通 + lint 过

---

### 🟠 P2-DDL-2 `sort` → `sort_order`

| 项 | 内容 |
|---|---|
| 工作量 | **20 min**（与 P2-DDL-1 同一 PR 合并）|
| 依赖 | 无（建议与 P2-DDL-1 捆绑 PR）|
| 阻塞 | 无 |
| DDL | 2 处（`init-20` `sys_admin_role.sort` / `sys_client_role.sort`）|
| Entity | `AdminRoleDO.sort` → `sortOrder` / `ClientRoleDO.sort` → `sortOrder` |
| 调用方 | grep `getSort()` 全替 |

**验收**：grep `\bsort\b` SQL 文件剩 0 处非注释 + lint 过

---

### 🟡 P2-DDL-3 `id BIGINT` → `id BIGSERIAL`

| 项 | 内容 |
|---|---|
| 工作量 | **1 h** |
| 依赖 | P2-DDL-1 / P2-DDL-2（先改完名字再改 PK）|
| 阻塞 | 表已有数据 → 必须有 migrate-20 升级脚本 |
| 现状 | init-20 共 11 张 sys_* 表，**8 张用 BIGINT / 3 张已 BIGSERIAL**（ai_* 全部已 BIGSERIAL）|
| DDL | 8 张 sys_* 表改 `BIGSERIAL PRIMARY KEY` |
| 新文件 | `migrate/migrate-20-bigserial.sql`：`CREATE SEQUENCE` + `ALTER COLUMN ... SET DEFAULT nextval(seq)` + `setval(seq, MAX(id))` + `ALTER COLUMN ... NOT NULL` |
| Entity | `@TableId(type = IdType.AUTO)` 已就位，不动 |

**验收**：`run-all.ps1` 12/12 OK + `psql -c "SELECT MAX(id) FROM sys_admin_user"` 连续两次 INSERT id 单调递增

---

### 🟠 P2-DDL-4 ai_* 表 `createdBy/updatedBy` 类型对齐

| 项 | 内容 |
|---|---|
| 工作量 | **30 min** |
| 依赖 | 无 |
| 现状 | `BaseAuditEntity` 用 `Long`（sys_* 对齐），但 4 张 ai_* 表 DDL 是 `VARCHAR(64)` username —— **类型不匹配** |
| DDL | `init-60-ai-meta-tables.sql` + `init-70-ai-config-tables.sql` 改 4 张表（`ai_skill_definition` / `ai_tool_definition` / `ai_knowledge_chunk` / `ai_audit_log` / `ai_provider_config` / `ai_model_config` / `ai_config_audit_log` 实际 7 张）|
| 新文件 | `migrate/migrate-30-ai-created-by-bigint.sql`：`ALTER COLUMN ... TYPE BIGINT USING NULL`（旧 username 数据丢，归 NULL）|
| Entity | BaseAuditEntity 已用 Long，无需动 |

**验收**：insert 任意 ai_* 表，DB 端 `created_by` 为 BIGINT

---

## 2. P2-SEC（生产安全加固）

> **⏸️ 状态：DEFERRED（dev 阶段不做）**
> **理由（2026-07-25 用户决策）**：还在开发中，加密会增加：
> 1. dev 库 seed/迁移每次重置都要重新 hash，调试慢
> 2. 明文 `123456` 直查列即可，加密后调试日志/Admin UI 看不到值反而误判
> 3. BCrypt 不可逆，dev seed 反复改 `123456` 测试不同场景时无法快速回退
> 4. api_key 加密选型（pgcrypto vs KMS）属生产架构决策，dev 阶段无收益
>
> **触发时机**：上线前（P3 阶段）一次性做，含：
> - 安全评审
> - 主密钥管理方案（KMS / Vault / pgcrypto 主密钥从哪来）
> - dev / staging / prod 三环境密钥隔离策略
> - seed 数据回填 + 登录回归全套
>
> **dev 阶段替代方案**：
> - `password.encrypt.enabled=false`（当前默认，明文模式）
> - `seed-10-provider.sql` 用 `sk-test-...` placeholder + 守卫（避免误以为真实 key）
> - DB 列存明文，但 `application.yml` 注释明示"生产前必须加密"

---

### 🔴 P2-SEC-1 admin/client password 切 BCrypt（**DEFERRED → 见 §5 V2-E**）

### 🔴 P2-SEC-2 `ai_provider_config.apiKey` 加密（**DEFERRED → 见 §5 V2-F**）

---

## 3. P2-AI（AI 框架业务闭环）

### 🟢 P2-AI-1 ProviderConfigLoader 真实装配

| 项 | 内容 |
|---|---|
| 工作量 | **1 天** |
| 依赖 | 无（独立装配器）|
| 文件 | `ai/llm/router/ProviderConfigLoader.java` 从空壳升级：<br>1. `loadAll()` → 从 DB 读 `ai_provider_config` 装配 `ProviderConfigVO` 列表<br>2. `ModelConfigLoader.loadAll()` → 从 DB 读 `ai_model_config` 装配 `ModelConfigVO` 列表<br>3. 缓存：`Caffeine` 5 min TTL + `ai:config:reload` 权限触发清缓存<br>4. **DB 不可用时回退 yml**（`@ConditionalOnProperty(name="ai.config.fallback-yml", defaultValue="true")`）防雪崩 |
| ADR 引用 | `0008-ai-config-loader-policy.md` |

**验收**：删 DB 一行 → 重启仍能加载（走 yml 兜底）；删 yml 一行 → 启动失败（强一致校验）

---

### 🟢 P2-AI-2 Admin Provider/Model CRUD

| 项 | 内容 |
|---|---|
| 工作量 | **2 天** |
| 依赖 | P2-AI-1 |
| 端点 | `AdminProviderController` 5 个：`list / get / create / update / delete`<br>`AdminModelController` 同上 |
| 权限码 | 501-508 已在 `init-80-ai-permissions.sql` 配好（SUPER_ADMIN 全绑，ADMIN 505/509/512 子集）|
| 审计 | 每次 CUD 写 `ai_config_audit_log`：`actor_id` / `actor_name` / `diff`（JSONB 前后对比）/ `trace_id`（MDC）|
| ADR 引用 | `0009-admin-rbac-permission-codes.md` |

**验收**：Admin UI 列表 → 改 provider timeout → 写一条 audit log → DB 端能看到完整 diff

---

## 4. P2-VALIDATE（验证 / 文档）

### 🟡 P2-VALIDATE-1 审计双写一致性

| 项 | 内容 |
|---|---|
| 工作量 | **1 h** |
| 内容 | 1. 实测 MetaObjectHandler vs DB 触发器写入 `update_time` 的延迟差（毫秒级可忽略）<br>2. 实测 `createdBy` 在 Long 类型 + 无登录态 → NULL 行为（DL 兜底）<br>3. 文档：`DEVELOPMENT-STANDARDS.md §3.5.7` 新增"双写策略"段落 |

**验收**：连续 update 一行，DB 端 `update_time` 严格单调递增 + NULL 兜底无报错

---

### 🟡 P2-VALIDATE-2 SoftDelete 行为全表验证

| 项 | 内容 |
|---|---|
| 工作量 | **1 h** |
| 内容 | 1. 18 张业务表全量验证 `@TableLogic` 自动 `WHERE deleted=0`<br>2. 验证 partial unique `WHERE deleted=0` 行为（删后允许重建同名）<br>3. `migrate-10-soft-delete.sql` idempotent 验证（重跑无副作用）|

**验收**：test 套件新增 18 张表 soft-delete 全表回归 + 唯一约束重名 OK

---

## 5. V2 远期（不在 P2-now 范围）

| ID | 标题 | 触发时机 | 工作量 | 来源 |
|---|---|---|---|---|
| V2-A | 中文文件名还原 `init-1-初始化后台管理.sql` + 跨平台 `.sh` | 多平台部署 | 1 天 | — |
| V2-B | SCRIPTS.md + INDEX.md 自动生成器 | SQL ≥ 15 文件时 | 4 h | — |
| V2-C | seed-1 fake key → 真实 OpenAI key | 接生产时 | 5 min | — |
| V2-D | 前端 JSEncrypt 接入 | P2-SEC-1 上线时 | 4 h | — |
| **V2-E** | **生产安全加固合集**：admin/client BCrypt + api_key 加密 + CSRF / CORS / 限流 / Spring Security 强化 | **上线前一次性** | **3 天** | §2 P2-SEC-1 + V2-D + V2-E 原项合并 |
| V2-F | `ai:encrypt:status` 端点（密钥版本查看）+ 主密钥轮转 | V2-E 上线时 | 1 天 | §2 P2-SEC-2 |

---

## 6. PR 验收口径（每 PR 必跑）

1. ✅ `run-all.ps1` **12/12 OK**
2. ✅ `db-index-check.ps1` **3/3 OK**
3. ✅ `mvn -pl <module> test` 全绿
4. ✅ DEVELOPMENT-STANDARDS §3.2.6 **PR 自检 10 项** 过
5. ✅ **DO 命名 / 包路径 / 注解** 三项硬约束过

---

## 7. 推荐落地顺序（第一批 PR）

| PR | 内容 | 工作量 | 风险 |
|---|---|---|---|
| **PR1** | P2-DDL-1（password_hash） | 30 min | 🟢 低 |
| **PR2** | P2-DDL-2 + P2-DDL-3（字段命名 + PK 序列）| 1.5 h | 🟢 低 |
| **PR3** | P2-DDL-4（ai_* createdBy 对齐）| 30 min | 🟡 中（旧 username 丢）|
| **PR4** | P2-AI-1 + P2-AI-2（DB 化业务闭环）| 3 天 | 🟠 中高 |
| **PR5** | P2-VALIDATE-1 + 2（验证文档）| 2 h | 🟢 低 |

> ~~PR4 (BCrypt)~~ / ~~PR6 (api_key 加密)~~ **已 DEFERRED 至 §5 V2-E**，dev 阶段不做

**总工作量**：约 **4.5 工作日**（去掉 P2-SEC 后）

---

## 8. 更新日志

| 日期 | 变更 | 触发 |
|---|---|---|
| 2026-07-25 | 初版（DEV-1+2+3 完成 + Phase-0 清单）| 本次对话产出 |
| 2026-07-25 | §2 P2-SEC 标 DEFERRED + §5 V2-E 合并加密 + PR 顺序去 4/6 | 用户决策"dev 阶段不加密" |