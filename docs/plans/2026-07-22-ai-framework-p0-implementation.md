# AI 框架接入 — P0 阶段代码实现指南

> **文档版本**：v1.0 · 2026-07-22
> **前置阅读**：[`2026-07-22-ai-framework-design.md`](./2026-07-22-ai-framework-design.md)
> **目标读者**：刚入职/轮岗的后端实习生、能独立交付"骨架级"模块的开发
> **本文档约定**：所有代码示例均**可直接复用**。所有路径均相对项目根 `e:/Program/JavaGuide/Codes/novel-generator/novel-generator/`。

---

## 0. 导读

### 0.1 本文与上文（设计文档）的关系

设计文档回答四个问题："为什么分层 / 谁调谁 / 出错怎么办 / 如何上线"。本文档把这四个问题的答案**翻译成具体的代码动作**，每一步都附：

1. **设计模式 / 工程原则**：为什么这么做（理论依据）
2. **代码骨架**：可直接 Copy-Paste 的标准实现（不可越界改动）
3. **完成判定（DoD）**：怎么证明这一步做完了

> 阅读时如发现"不知道为什么要这么写"，回退对应章节的设计文档；如发现"不知道代码该怎么写"，参考本文档对应章节。

### 0.2 读者画像与产出预期

| 读者 | 阅读顺序 | 期望产出 |
|---|---|---|
| **实习生（首要看护）** | 全文精读 | 能依据 P0.1~P0.4 三个章节独立完成基建 PR |
| **具备 1~2 年经验开发** | P0.1 / P0.2 / P0.6 三章精读 | 1 天内完成 P0 PR 并通过 review |
| **资深 / TL** | 仅看 P0.6 / P0.7 | 把 P0.6 编码规范并入 PR Review Checklist |

### 0.3 本文约定

- 正例：完整可编译代码块，使用 `DO` 标记
- 反例：常见错误做法，使用 `DONT` 标记
- 深挖：超出 P0 范围但需要预先理解的概念，使用 `DEEP` 标记
- 红线：违反将导致代码 review 不通过 / 上线事故，使用 `RED_LINE` 标记

### 0.4 P0 在整体批次中的位置

```text
P0 基建 → P1 核心骨架 → P2 Tool+权限 → P3 RAG+知识库 → P4 单测
↑                                                  ↑
本文范围                                    （后续独立会话）
```

P0 是后续所有批次的前置，**不完成 P0 严禁启动 P1**。

---

## P0 总览：本次会话交付什么

| 编号 | 内容 | 文件位置 | 工程原则 / 设计模式 |
|---|---|---|---|
| **P0.1** | `pom.xml` 升级 `postgresql` 驱动 `42.7.4` | `pom.xml` | 依赖倒置原则（DIP）/ SAP（稳定抽象原则） |
| **P0.2** | 增量 DDL：3 张 AI 表 + HNSW 索引 + DBA 操作清单 | `init.sql` 末尾追加 | 单一事实来源（SSOT）/ HNSW 参数理论 |
| **P0.3** | `application.yml` 新增 `ai.*` 配置段 | `application.yml` | Strategy 模式 / 配置中心模式 |
| **P0.4** | `ResultCode` 扩展 41xx / 42xx / 43xx 错误码 | `common/exception/ResultCode.java` | 单一职责（SRP）/ 开闭原则（OCP） |
| **P0.5** | 包结构与命名约定 | 项目根 + `ai/` 子包 | 清晰架构（Clean Architecture）/ 高内聚低耦合 |
| **P0.6** | Java 编码规范（不可变 / 异常 / 日志 / 注释 / 单测） | 全文 | 防御式编程 / Tell, Don't Ask / AAA 测试 |
| **P0.7** | Git 提交约定 + PR 模板（含铁律勾选） | `.gitmessage` + `.github/PULL_REQUEST_TEMPLATE.md` | Conventional Commits / 约定式提交 |
| **P0.8** | P0 验收 Checklist + 示范 PR Description | 本文末尾 | Definition of Done（DoD） |

**P0 完工标准**：全部 8 项完成，且 `mvn compile -DskipTests` 通过、`mvn test` 中没有 P0 引入的测试失败。

---

## P0.1 `pom.xml` 依赖升级

### 1.1 现状分析

读取当前 `pom.xml`，定位 PostgreSQL 驱动依赖（约行 62~67）：

```xml
<!-- 当前状态：版本由 Spring Boot Parent 隐式管理 + scope=runtime -->
<dependency>
    <groupId>org.postgresql</groupId>
    <artifactId>postgresql</artifactId>
    <scope>runtime</scope>
</dependency>
```

**RED_LINE 严禁保留 `scope=runtime`**。P6 阶段我们会写 `AiVectorTypeHandler`，该类在编译期需要引用 `org.postgresql.util.PGobject` / `org.postgresql.jdbc.PgConnection` 做类型适配。`scope=runtime` 会导致编译期找不到类。

### 1.2 设计依据（为什么这么改）

| 工程原则 | 在本步骤的体现 |
|---|---|
| **依赖倒置原则（DIP）** | 高层模块（`com.zzdzz.ai.*`）不应依赖具体 LLM / DB 驱动，应依赖抽象（`LlmClient` / `EmbeddingClient` / `VectorStore`）。升级驱动版本属于"实现细节变更"，不应触发任何上层 module 的修改。 |
| **稳定抽象原则（SAP, Stable Abstractions Principle）** | 数据库驱动是基础设施。**变化的稳定性反向**：越底层的依赖（如 jdbc 驱动）越应被锁定版本，避免漂移；越上层的业务（Skill）反而应最易变化。 |
| **Postel 法则（Robustness Principle）** | "接收宽容，发送严格"。升级至 42.7.4 是**发送端严格**（驱动内类型转换容错）；业务代码接收宽容（用 `Object` 类型接 `embedding` 字段，由类型处理器转换）。 |

### 1.3 升级 diff（实习生直接照抄）

找到原 `pom.xml` 第 63~67 行的 5 行 **整段替换**为：

```xml
<!-- PostgreSQL -->
<!-- 依据：Part 6.5.1 - pgvector JDBC 驱动需 ≥ 42.5.0，本项目锁 42.7.4 稳定线 -->
<!-- 严禁 scope=runtime，因 AiVectorTypeHandler 需要编译期引用 PGobject -->
<dependency>
    <groupId>org.postgresql</groupId>
    <artifactId>postgresql</artifactId>
    <version>42.7.4</version>
</dependency>
```

### 1.4 完整修改后的 `pom.xml` 校验清单

打开 `pom.xml` 全文确认：

- [ ] `<properties>` 区无 `postgres.version` 字面量（避免与 Spring Boot Parent 冲突），版本写在本依赖的 `<version>` 标签上
- [ ] 唯一一处 `postgresql` 依赖（不重复声明）
- [ ] `scope` 字段**不存在**（默认即 `compile`）
- [ ] 与 `<dependency>hutool-all</dependency>` **不相邻**，避免误改

### 1.5 完成 DoD

```bash
# 1) 在项目根目录执行
mvn dependency:tree -Dincludes=org.postgresql | grep postgresql
# 预期输出（关键看版本号与冒号）：
# [INFO] +- org.postgresql:postgresql:jar:42.7.4:compile

# 2) 验证编译可过（即使没有任何 AI 代码也应通过）
mvn compile -DskipTests
# 预期输出末尾：BUILD SUCCESS
```

DoD 通过则 P0.1 完成；否则排查：
- 仍是 `runtime`？ → 检查 `pom.xml` 是否真的改了
- `BUILD FAILURE`？ → 可能是网络问题，重试；如持续失败，检查 settings.xml mirror 配置

### 1.6 常见错误与排查

| 错误 | 排查 |
|---|---|
| `Could not find artifact org.postgresql:postgresql:42.7.4` | 检查 `~/.m2/settings.xml` 中 mirror / repository 是否覆盖了 Maven Central |
| `java: package org.postgresql.util does not exist` | `scope=runtime` 残留，重新删除该字段 |
| `version 42.7.4 not found` | 修正为本步骤指定的 42.7.4（不带任何后缀）|

---

## P0.2 增量 DDL（3 张表 + HNSW 索引 + DBA 操作清单）

### 2.1 现状分析

定位现有 DDL 文件：

```bash
ls -la src/main/resources/db/   # 推测路径
# 或
find . -name "init*.sql" -not -path "*/node_modules/*"
```

> 本项目当前 **无任何 DDL 文件**（README 第 11 行明确"当前版本不含小说业务模块"），需要在 `src/main/resources/db/init.sql` **从头创建**。

### 2.2 设计依据

| 工程原则 | 在本步骤的体现 |
|---|---|
| **单一事实来源（SSOT, Single Source of Truth）** | DDL 唯一权威：所有表结构定义仅存于 `init.sql`，业务代码与文档均不二次描述表结构 |
| **约定优于配置（CoC, Convention over Configuration）** | 所有 AI 表统一前缀 `ai_`；所有元数据表统一字段顺序：`id → 业务字段 → 时间戳 → 软删位`；所有 JSONB 字段统一 `{}::jsonb` 默认值 |
| **演进式设计** | 所有 AI 表**从一开始就预留** `created_at / updated_at / version` 字段，未来升级迁移零成本 |
| **纵深防御** | 同时建立**应用层校验**（Java 侧 `SkillDefinition.validate()`）+ **数据库层 CHECK 约束**，见设计文档 Part 2.1.1 / Part 3.3.1 |

### 2.3 HNSW 索引参数理论（为什么是 `m=16, ef_construction=64`）

P6.5.2 中我们选了 `m=16, ef_construction=64`，这并非凭空：

| 参数 | 取值 | 理论依据 |
|---|---|---|
| `m`（每节点邻居数上限） | 16 | pgvector 官方推荐 ∈ [2, 100]，**16 是"召回率 vs 写入速度"权衡甜点**。`m=8` 写入快但召回降；`m=32` 召回略升但索引体积/写速代价 2x |
| `ef_construction`（构建期候选列表大小） | 64 | 越大构建越慢、召回越高。**64 是"召回 99% vs 索引体积可控"经验值**。生产环境若召回不足可调到 100，但**先按 64 上线** |
| `vector_cosine_ops` | 算子类 | Embedding 模型（OpenAI / MiniMax）输出的向量**未归一化**，必须用 cosine 距离；不能用 L2 或 inner product |

**DEEP**：本项目使用 cosine 距离是因为：

1. 我们在用归一化的 L2 向量（OpenAI embedding 默认已 L2 归一化）
2. cosine = inner product on normalized vectors（数学等价）
3. 余弦只比内积多一次除法，pgvector 内部的 `<=>` 操作符会处理

### 2.4 待写入文件 `src/main/resources/db/init.sql`

> **路径约定**：`db/` 目录平铺放 DDL / 迁移 / 种子数据，**与 `mapper/` 对应**便于阅读。

完整内容（可直接 copy）：

```sql
-- =====================================================================
-- novel-generator init.sql
-- 说明：基础表（含 RBAC）+ AI 框架表（见 docs/plans/2026-07-22-ai-framework-design.md Part 2/3/6）
-- 适用：PostgreSQL 14+
-- 性能提示：HNSW 索引构建期会锁表，生产建议在低峰期执行
-- =====================================================================

-- =====================================================================
-- 0. 必备扩展
-- =====================================================================
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS vector;        -- ⚠️ pgvector，DBA 在目标库执行，应用代码不负责
CREATE EXTENSION IF NOT EXISTS pg_trgm;       -- ⚠️ 预留：未来 Hybrid Retrieval（关键字 + 向量）

-- =====================================================================
-- 1. RBAC 既有表（占位 - 既有 DDL 由历史 PR 提供）
-- =====================================================================
-- sys_user / sys_role / sys_permission / sys_user_role / sys_role_permission ...

-- =====================================================================
-- 2. AI Skill 定义表（JSONB 驱动）
-- 关联文档：Part 2.1.1
-- =====================================================================
CREATE TABLE ai_skill_definition (
    id                BIGSERIAL PRIMARY KEY,
    code              VARCHAR(64)  NOT NULL UNIQUE,
    name              VARCHAR(128) NOT NULL,
    description       TEXT         NOT NULL,
    system_prompt     TEXT         NOT NULL,
    enable_rag        BOOLEAN      NOT NULL DEFAULT FALSE,
    rag_config        JSONB        NULL,
    allow_tool_codes  JSONB        NOT NULL DEFAULT '[]'::jsonb,
    max_tool_loop     INT          NOT NULL DEFAULT 3,
    model_constraint  JSONB        NULL,
    llm_params        JSONB        NULL,
    status            VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    version           INT          NOT NULL DEFAULT 1,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by        BIGINT       NULL,
    updated_by        BIGINT       NULL,

    CONSTRAINT ai_skill_status_chk CHECK (status IN ('ACTIVE','DISABLED','DRAFT')),
    CONSTRAINT ai_skill_loop_chk   CHECK (max_tool_loop BETWEEN 1 AND 20)
);

CREATE INDEX idx_ai_skill_status_code ON ai_skill_definition(status, code);

COMMENT ON TABLE  ai_skill_definition IS 'AI Skill JSONB 驱动定义表 - 见 docs/plans/2026-07-22-ai-framework-design.md Part 2';
COMMENT ON COLUMN ai_skill_definition.rag_config IS '嵌入结构见 Part 2.1.3：collection / topK / threshold / filter / auto_format_chunk / max_chunk_chars';
COMMENT ON COLUMN ai_skill_definition.allow_tool_codes IS 'varchar[] 范式，例如：["novel.outline.write","knowledge.retrieve"]';

-- =====================================================================
-- 3. AI Tool 元数据表
-- 关联文档：Part 3.3.1
-- =====================================================================
CREATE TABLE ai_tool_definition (
    id                BIGSERIAL PRIMARY KEY,
    code              VARCHAR(128) NOT NULL UNIQUE,
    name              VARCHAR(128) NOT NULL,
    description       TEXT         NOT NULL,
    parameters_schema JSONB        NOT NULL,
    enabled           BOOLEAN      NOT NULL DEFAULT TRUE,
    scopes            JSONB        NOT NULL DEFAULT '[]'::jsonb,
    timeout_seconds   INT          NOT NULL DEFAULT 15,
    version           INT          NOT NULL DEFAULT 1,
    status            VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT ai_tool_status_chk  CHECK (status IN ('ACTIVE','DISABLED')),
    CONSTRAINT ai_tool_timeout_chk CHECK (timeout_seconds BETWEEN 1 AND 120)
);

CREATE INDEX idx_ai_tool_status_code ON ai_tool_definition(status, code);

COMMENT ON TABLE  ai_tool_definition IS 'AI Tool 元数据表 - 见 docs/plans/2026-07-22-ai-framework-design.md Part 3';
COMMENT ON COLUMN ai_tool_definition.parameters_schema IS '以 Java 反射为准（启动期同步），DB 是镜像';
COMMENT ON COLUMN ai_tool_definition.version IS '接口签名 hash 截断，每次反射签名变更推进';

-- =====================================================================
-- 4. AI 知识库向量表（pgvector + HNSW）
-- 关联文档：Part 6.5.2
-- =====================================================================
-- 维度 N 由 EmbeddingClient.getDimension() 决定（v1 默认 1536 / 1024）
-- 切换模型导致维度不一致时，需 ALTER TABLE + DROP/CREATE INDEX
CREATE TABLE ai_knowledge_chunk (
    id           BIGSERIAL PRIMARY KEY,
    collection   VARCHAR(64)  NOT NULL,
    doc_id       VARCHAR(64)  NOT NULL,
    chunk_index  INT          NOT NULL,
    content      TEXT         NOT NULL,
    embedding    vector(1536) NOT NULL,                  -- ⚠️ 1536 占位，依模型调整
    metadata     JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    deleted      BOOLEAN      NOT NULL DEFAULT FALSE,

    CONSTRAINT ai_kc_unique UNIQUE (collection, doc_id, chunk_index)
);

-- HNSW 索引（cosine 距离，见 Part 6.5.2 与 P0.2.3）
CREATE INDEX idx_ai_kc_embedding_hnsw
    ON ai_knowledge_chunk
    USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 64);

CREATE INDEX idx_ai_kc_collection_deleted ON ai_knowledge_chunk(collection, deleted);

COMMENT ON TABLE  ai_knowledge_chunk IS 'AI 知识库向量表 - 见 docs/plans/2026-07-22-ai-framework-design.md Part 6';
COMMENT ON COLUMN ai_knowledge_chunk.embedding IS '维度 N 由 EmbeddingClient.getDimension() 决定，建表后修改需同步 HNSW 索引';
COMMENT ON COLUMN ai_knowledge_chunk.deleted IS 'v1 软删开关；物理删除由定时任务清理（v2 reserved）';

-- =====================================================================
-- 5. 预置数据（v1 不写示例 DML，P1 期间由 SkillRegistryInitializer 同步）
-- =====================================================================

-- =====================================================================
-- 6. AI 框架 - 启动健康检查视图（Actuator 引用）
-- =====================================================================
CREATE OR REPLACE VIEW v_ai_health AS
SELECT
    (SELECT COUNT(*) FROM pg_indexes
     WHERE indexname = 'idx_ai_kc_embedding_hnsw') AS hnsw_index_count,
    (SELECT COUNT(*) FROM pg_extension WHERE extname = 'vector') AS pgvector_count;

COMMENT ON VIEW v_ai_health IS 'AI 启动健康检查：HNSW 索引存在 + pgvector 扩展存在 - 见 Part 6.7';
```

### 2.5 DBA 操作清单（不可由开发代为执行）

**RED_LINE 以下 3 条必须由 DBA 在生产 PG 实例执行，开发不能擅自执行（权限合规要求）。**

#### DONT
开发同事在自己机器上 `psql -d production -f init.sql`，绕过 DBA。

#### DO
开发提交 PR，含完整 DDL 文件，合并后由 DBA 在低峰期执行：

```sql
-- Step 1：权限核查
\c novel_generator;
SELECT current_user, current_database();

-- Step 2：开启扩展（见 §0，需 superuser 或 pg_read_server_files）
CREATE EXTENSION IF NOT EXISTS vector;

-- Step 3：应用 DDL
\i /opt/sql/init.sql

-- Step 4：验证（HNSW 索引存在 + pgvector 已加载）
SELECT * FROM v_ai_health;
-- 预期：hnsw_index_count = 1，pgvector_count = 1

-- Step 5：行级权限收紧（生产敏感，按 DBA 配置略）
REVOKE ALL ON ai_skill_definition FROM PUBLIC;
GRANT SELECT, INSERT, UPDATE ON ai_skill_definition TO novel_app_role;
```

### 2.6 完成 DoD

```bash
# 在开发库验证
psql -U novel_app -d novel_dev -f src/main/resources/db/init.sql

# 验证表存在
psql -d novel_dev -c "\dt ai_*"
# 预期：3 张表全部列出

# 验证 HNSW 索引存在
psql -d novel_dev -c "\di+ idx_ai_kc_embedding_hnsw"
# 预期：能看到 USING hnsw + m=16, ef_construction=64

# 验证 CHECK 约束生效（应失败）
psql -d novel_dev -c "INSERT INTO ai_skill_definition (code,name,description,system_prompt,max_tool_loop) VALUES ('tmp','t','t','t',100);"
# 预期：ERROR: violates check constraint "ai_skill_loop_chk"
```

全部通过则 P0.2 完成。

### 2.7 常见错误与排查

| 错误 | 原因 | 修复 |
|---|---|---|
| `extension "vector" is not allow-listed` | 共享托管 PG 不允许 CREATE EXTENSION | 联系 DBA 加白名单 |
| `type "vector" does not exist` | pgvector 扩展未加载 | 先 `CREATE EXTENSION vector;` |
| HNSW 索引创建超时 | `m`/`ef_construction` 过大 | 临时降到 `m=8, ef_construction=32`，线上再回 16/64 |
| CHECK 约束报错 | 字段值越界 | 这是**正确行为**，确认值合法后调整 SQL |

---

## P0.3 `application.yml` AI 配置段

### 3.1 设计依据（为什么用 Strategy + Config-Center）

| 工程原则 | 在本步骤的体现 |
|---|---|
| **Strategy 模式（策略模式）** | LLM Provider 可替换：今天用 OpenAI 兼容协议，明天换其他厂商只需切换 `ai.llm.provider`，**业务代码零改动**。配置是"切换按钮"，yml 是"按钮面板"。 |
| **配置中心模式（Externalized Configuration）** | 不同环境（dev/staging/prod）差异通过 yml profile 隔离，**业务代码不写死任何 URL / 模型名**。 |
| **约定优于配置** | 同一 yml 段下字段顺序固定：`provider → endpoint → timeout → model → embedding`，便于横排对比多环境差异 |

### 3.2 现有 yml 现状

定位 `src/main/resources/application.yml`，并查看 `application-dev.yml` / `application-prod.yml` 是否存在（应在同目录）。如果不存在，把本节内容写入单一 `application.yml`，**不强行拆分多 profile**。

### 3.3 待追加 yml 内容（直接 copy 至文件末尾）

```yaml
# ============================================================
# AI 框架配置段（详见 docs/plans/2026-07-22-ai-framework-design.md Part 1.2.4 / 6.4 / 6.5）
# ============================================================

ai:
  # ---- Provider 总开关（Strategy 模式入口） ----
  provider: openai-compatible        # 枚举值：openai-compatible / azure-openai / mock
  endpoint: ${AI_LLM_ENDPOINT:https://api.minimaxi.com/v1}
  api-key:  ${AI_API_KEY:dev-fake-key-not-for-prod}

  # ---- HTTP 超时（秒） ----
  llm-timeout-seconds:      60
  embedding-timeout-seconds: 30

  # ---- 重试策略（仅 IO 错误重试，4xx 不重试） ----
  retry:
    max-attempts: 2                   # 总共重试 2 次（含首次），见 Part 2.4.3 中 4201 严禁重试
    backoff-base-millis: 500          # 指数退避基数

  # ---- 模型路由表（以 code 维度精准路由） ----
  models:
    - code: MiniMax-Text-01           # 多模态对话模型
      type: chat
      max-context-tokens: 24576       # 必须与模型官方文档一致
      enabled: true
    - code: MiniMax-Text-02           # 备用对话模型
      type: chat
      max-context-tokens: 32768
      enabled: true
    - code: text-embedding-3-small
      type: embedding
      dimension: 1536                 # ⚠️ 与 ai_knowledge_chunk.embedding 维度一致
      enabled: true

  # ---- 默认选择（无 Skill 约束时使用） ----
  defaults:
    chat-model:       MiniMax-Text-01
    embedding-model:  text-embedding-3-small
    llm-params:                       # 全局默认 LLM 参数
      temperature: 0.7
      top_p: 0.9
      max_tokens: 2048

  # ---- RAG / 向量存储配置 ----
  rag:
    enable-cache: true                # Redis 向量缓存开关
    cache-ttl-days: 30                # 缓存 TTL
    default-top-k: 5
    default-threshold: 0.65
    vector-store-type: pgvector

  vector-store:
    pgvector:
      dimension: 1536                 # ⚠️ 上线后**严禁修改**，需 ALTER + REINDEX
      hnsw-ef-search: 100             # 检索期候选列表，影响召回与时延

  # ---- 安全与权限 ----
  security:
    max-tool-loop-default: 5          # Skill 未指定时回退到 5
    tool-dispatch-executor-pool: 8    # 单 skill 内并行 tool 调用上限
```

### 3.4 关键约束清单

阅读上面 yaml 时，对每行做以下确认：

- [ ] `${AI_LLM_ENDPOINT:default}` 形式是 Spring 占位符；**生产环境必须用环境变量覆盖，dev 可走默认**
- [ ] `models[].max-context-tokens` 与模型官方完全一致；**不一致将导致 Runtime 截断策略误算（Part 5.4.2）**
- [ ] `models[embedding].dimension` = `vector-store.pgvector.dimension` = `ai_knowledge_chunk.embedding` 维度（**三处必一致**，否则启动 fail-fast）
- [ ] `defaults.llm-params` 仅做全局回退；Skill 自身 `llm_params` 字段优先（Part 1.4 步骤 [4]）

### 3.5 完成 DoD

```bash
# 1) yaml 语法 lint（项目须先添加 SnakeYAML / spring-boot-starter-test）
mvn test -Dtest=YamlStructureTest
# （如暂无测试类，跳过此步，改用 mvn spring-boot:run 启动看是否抛 yml parse error）

# 2) Spring boot 启动验证（应在 P1 期间首次跑通；P0 阶段不强制）
mvn spring-boot:run -Dspring-boot.run.profiles=dev
# 预期：日志输出 AI Provider Bean 初始化成功
```

### 3.6 常见错误与排查

| 错误 | 排查 |
|---|---|
| `unknown property: ai.provider` | yml 缩进错误（多/少两个空格），用空格缩进，禁用 Tab |
| `${AI_API_KEY:dev-fake-key}` 报 null | 环境变量中确实设置了，yml 占位符写法对 |
| 启动报 `dimension mismatch` | 严格对照三处一致：ymxl / DB / 模型 |

---

## P0.4 `ResultCode` 错误码扩展

### 4.1 设计依据

| 工程原则 | 在本步骤的体现 |
|---|---|
| **单一职责（SRP）** | `ResultCode` 枚举只负责**枚举所有错误码与默认文案**。业务逻辑在 `BizException`，错误码与业务消息完全解耦。 |
| **开闭原则（OCP）** | 后续追加错误码**不改任何既有枚举项**——直接在末尾追加。Review 友好。 |
| **Tell, Don't Ask** | 调用方 `throw new BizException(ResultCode.AI_SKILL_NOT_FOUND, "SkillCode=xxx not exist")`，**不要**在外面先判 `if (resultCode == ...) throw ...`。 |
| **命名空间隔离** | AI 错误码占 **4xxx 段位**，与既有 1xxx（认证）/ 2xxx（业务）/ 3xxx（系统）严格隔离（铁律 13）。 |

### 4.2 现状定位

```bash
find . -name "ResultCode.java" -path "*/common/*"
# 期望路径示例：src/main/java/com/zzdzz/common/exception/ResultCode.java
```

读到文件末尾追加。如果文件不存在，重新创建（**罕见**，项目已含 RBAC 应有此文件）。

### 4.3 代码变更：枚举扩展实现

#### 步骤 A — 找到 `ResultCode` 最后一个枚举常量

通常形如：

```java
SUCCESS(200, "成功"),
SERVER_ERROR(500, "服务器内部错误");
```

#### 步骤 B — 在**倒数第一项常量前**追加新枚举项，并在末尾的 `;` 之前追加新项。

**DO 示例代码块**（追加后效果）：

```java
public enum ResultCode {

    // ============================================================
    // 1xxx 鉴权（既有 - 不可改）
    // ============================================================
    UNAUTHORIZED(401, "未认证"),
    FORBIDDEN(403, "无权限"),

    // ============================================================
    // 2xxx 业务（既有 - 不可改）
    // ============================================================
    PARAM_INVALID(2001, "参数校验失败"),
    BIZ_ERROR(2999, "业务异常"),

    // ============================================================
    // 3xxx 系统（既有 - 不可改）
    // ============================================================
    SERVER_ERROR(500, "服务器内部错误"),

    // ============================================================
    // ★★★ 41xx AI 配置异常（新增 - 见 Part 2.4.2 / 铁律 13）
    // ============================================================
    AI_MODEL_NOT_SUPPORT(4100, "模型不支持必需能力"),
    AI_SKILL_NOT_FOUND(4101, "Skill 不存在或未启用"),
    AI_TOOL_NOT_IN_WHITELIST(4102, "Tool 不在 Skill 白名单中"),
    AI_SKILL_DEF_INVALID(4103, "SkillDefinition 必填配置缺失"),
    AI_TOOL_PERMISSION_DENIED(4104, "Tool 权限不足"),
    AI_TOOL_NOT_FOUND(4105, "Tool 未注册或已禁用"),

    // ============================================================
    // ★★★ 42xx AI 外部 IO 异常（新增 - 见 Part 2.4.3）
    // ============================================================
    AI_LLM_CALL_FAILED(4200, "LLM 调用失败"),
    AI_LLM_BAD_REQUEST(4201, "LLM 请求参数错误（不可自动重试）"),
    AI_LLM_TIMEOUT_OR_5XX(4202, "LLM 超时或服务异常（已重试）"),
    AI_EMBEDDING_FAILED(4203, "Embedding 服务失败"),
    AI_RAG_RETRIEVE_FAILED(4204, "RAG 检索失败"),
    AI_LLM_CONTEXT_OVERFLOW(4205, "Context 超出模型最大窗口"),

    // ============================================================
    // ★★★ 43xx AI 运行时异常（新增 - 见 Part 2.4.4）
    // ============================================================
    AI_PROMPT_RENDER_FAILED(4300, "Prompt 渲染失败"),
    AI_TOOL_FATAL(4301, "Tool 致命异常"),
    AI_REACH_MAX_TOOL_LOOP(4302, "触达 max_tool_loop 上限");

    // ============================================================
    // 以下为字段与方法（既有 - 不修改）
    // ============================================================
    private final int code;
    private final String defaultMessage;

    ResultCode(int code, String defaultMessage) {
        this.code = code;
        this.defaultMessage = defaultMessage;
    }

    public int getCode()                    { return code; }
    public String getDefaultMessage()       { return defaultMessage; }

    /** 区间判断工具，详见下方 P0.6.4 */
    public boolean isAiError() { return code >= 4100 && code <= 4399; }
}
```

#### DONT 反例（一定要避开）

```java
// ✗ 把 4xxx 错误码塞进既有 2xxx 末尾
PARAM_INVALID(2001, "参数校验失败"),
AI_MODEL_NOT_SUPPORT(2050, "模型不支持"),        // ❌ 错误！违反铁律 13

// ✗ 用魔数不枚举
throw new BizException(4101, "...");             // ❌ 不维护到 ResultCode

// ✗ 末尾忘记分号，导致编译失败
AI_REACH_MAX_TOOL_LOOP(4302, "...")             // ❌ 缺 ;
```

### 4.4 配套 `BizException` 改造（不改签，仅加一个构造器）

找到 `BizException.java`（与 `ResultCode` 同目录），**追加一个**便捷构造器，**不修改既有构造器**：

```java
/** 便捷构造器 - 仅 41xx AI 错误码使用（不影响其它业务） */
public BizException(ResultCode code, Object... args) {
    super(code.getDefaultMessage());  // 占位，未来可接 MessageFormatter 占位符
    this.code = code.getCode();
    // 后续可接 String.format(code.getDefaultMessage(), args)
}
```

### 4.5 完成 DoD

```bash
# 1) 编译
mvn compile -DskipTests
# 预期：BUILD SUCCESS

# 2) 简单烟雾测试（创建临时 Java main 方法）
cat > /tmp/SmokeResultCode.java <<'EOF'
public class SmokeResultCode {
    public static void main(String[] args) {
        for (ResultCode rc : ResultCode.values()) {
            if (rc.isAiError()) {
                System.out.println(rc.getCode() + " → " + rc.getDefaultMessage());
            }
        }
    }
}
EOF

# 预期输出 15 行（4100~4105 + 4200~4205 + 4300~4302）：
# 4100 → 模型不支持必需能力
# 4101 → Skill 不存在或未启用
# 4102 → Tool 不在 Skill 白名单中
# 4103 → SkillDefinition 必填配置缺失
# 4104 → Tool 权限不足
# 4105 → Tool 未注册或已禁用
# 4200 → LLM 调用失败
# 4201 → LLM 请求参数错误（不可自动重试）
# 4202 → LLM 超时或服务异常（已重试）
# 4203 → Embedding 服务失败
# 4204 → RAG 检索失败
# 4205 → Context 超出模型最大窗口
# 4300 → Prompt 渲染失败
# 4301 → Tool 致命异常
# 4302 → 触达 max_tool_loop 上限
```

### 4.6 常见错误与排查

| 错误 | 排查 |
|---|---|
| 编译报 `duplicate value` | 检查是否重复添加了某个枚举常量 |
| `isAiError()` 返回 false 但 IDE 显示枚举值 | 确认 `code` 字段未被覆写；int 范围判定方式问题 |
| 运行时找不到枚举常量 | 检查 `ResultCode.AI_SKILL_NOT_FOUND` 大小写（**强语言）|

---

## P0.5 包结构与命名约定

### 5.1 设计依据（Clean Architecture + 模块化）

| 工程原则 | 在本步骤的体现 |
|---|---|
| **清晰架构（Clean Architecture）** | 分层（domain / application / adapter / infrastructure），本项目对齐为 Skill / 能力 / Client / 配置四层（见设计文档 Part 1.2） |
| **包内聚（Package Cohesion）** | **REP（Release Reuse Equivalence Principle）**：可被外部引用的类应放在同一包内；包对外暴露能力，对内隐藏细节。 |
| **包隔离（Package Isolation）** | **CRP（Common Reuse Principle）**：不强制外部引用方引入未用类。`SkillEngine` 不应该 `import ai.tool.*`。 |
| **共同封装原则（CCP）** | **CCP（Common Closure Principle）**：包内类应同时变化。如 `SkillDefinition` 与 `SkillRegistry` 必然同时改，放在同一包。 |

### 5.2 包结构（按设计文档附录 B 对齐）

**包根**：本项目使用 `com.zzdzz`（与项目现状一致）。

```
src/main/java/com/zzdzz/
├── ai/
│   ├── skill/                        # 【Skill 层】业务调度
│   │   ├── SkillDefinition.java
│   │   ├── SkillRequest.java
│   │   ├── SkillResponse.java
│   │   ├── SkillContext.java
│   │   ├── SkillState.java
│   │   ├── SkillEngine.java         # 状态机入口
│   │   ├── SkillRegistry.java
│   │   ├── SkillRegistryInitializer.java
│   │   ├── context/
│   │   │   ├── ContextBuilder.java
│   │   │   ├── TemplateRenderer.java
│   │   │   └── TokenEstimator.java
│   │   └── config/
│   │       └── RagConfig.java
│   │
│   ├── tool/                         # 【能力层 Tool】
│   │   ├── AiTool.java              # 注解（@interface AiTool）
│   │   ├── ToolExecutable.java      # 接口（interface，避免与注解同名）
│   │   ├── ToolMeta.java
│   │   ├── ToolResult.java
│   │   ├── ToolBizException.java
│   │   ├── ToolFatalException.java
│   │   ├── ToolRegistry.java
│   │   ├── ToolDispatcher.java
│   │   ├── ToolAnnotationScanner.java
│   │   ├── JsonSchemaGenerator.java
│   │   └── impl/                    # 默认实现 + 教程示例
│   │
│   ├── rag/                         # 【能力层 RAG】
│   │   ├── RagService.java
│   │   ├── RagQuery.java
│   │   ├── RagResult.java
│   │   ├── RagChunk.java
│   │   ├── chunk/
│   │   │   ├── Chunker.java
│   │   │   ├── ParagraphChunker.java
│   │   │   ├── FixedSizeChunker.java
│   │   │   └── ChunkerConfig.java
│   │   └── store/
│   │       ├── VectorStore.java
│   │       ├── PgVectorStore.java
│   │       └── ChunkWithVec.java
│   │
│   ├── embedding/                   # 【Client 层 Embedding】
│   │   ├── EmbeddingClient.java
│   │   ├── RemoteEmbeddingClient.java
│   │   ├── RedisCachedEmbeddingClient.java
│   │   └── impl/
│   │
│   ├── llm/                         # 【Client 层 LLM】
│   │   ├── LlmClient.java
│   │   ├── RemoteLlmClient.java
│   │   ├── MockLlmClient.java
│   │   ├── LlmChatResult.java
│   │   ├── Message.java
│   │   └── ToolCall.java
│   │
│   ├── router/                      # 【配置层 ModelRouter】
│   │   ├── ModelRouter.java
│   │   ├── ModelConfig.java
│   │   ├── ProviderConfig.java
│   │   └── ModelConstraint.java
│   │
│   ├── scope/                       # 【权限模块 - 接入 Tool 的 scopes】
│   │   ├── UserScopeResolver.java
│   │   ├── HardCodeUserScopeResolver.java
│   │   └── AiScopeConstant.java
│   │
│   ├── controller/                  # 【HTTP REST 入站】在 skill/rag/tool 上方做包装
│   ├── service/                     # 【业务编排】事务/审计日志写到这层
│   ├── mapper/                      # 【MyBatis-Plus】纯 SQL 绑定，不含业务
│   └── model/                       # 【持久层 PO】
│
└── common/
    └── exception/
        ├── BizException.java        # 既有
        └── ResultCode.java          # 已扩展（见 P0.4）
```

### 5.3 命名约定

| 类型 | 命名规则 | 示例 |
|---|---|---|
| **接口** | `XxxClient` / `XxxResolver` / `XxxBuilder` / `XxxService` / `XxxRegistry` | `LlmClient` / `UserScopeResolver` / `ContextBuilder` |
| **实现类（远程）** | `RemoteXxx` | `RemoteLlmClient` |
| **实现类（Mock）** | `MockXxx` | `MockLlmClient` |
| **实现类（缓存）** | `CachedXxx` / `RedisCachedXxx` | `RedisCachedEmbeddingClient` |
| **注解** | `@Xxx`（首字母大写，但作为注解保留语义化） | `@AiTool` `@RequiresPermission` |
| **持久层 PO** | `XxxPO` | `AiSkillDefinitionPO` |
| **视图对象 VO** | `XxxVO` | `AiSkillDefinitionVO` |
| **DTO** | `XxxDTO` | `SkillRequestDTO` |
| **配置类** | `XxxConfig` 或 `XxxProperties` | `AiProviderProperties`（绑定 yml） |
| **枚举** | `XxxStatus` / `XxxType` / `XxxEnum` | `SkillStatus` / `MessageRole` |

### 5.4 为什么 `AiTool.java` 注解与 `ToolExecutable` 接口同名规避

Java 不允许同名 `interface AiTool` 与 `@interface AiTool` 在同包，但**教学推荐非同名的可读性更佳**：

| 选择 | 优劣 |
|---|---|
| 同包两个文件 `@AiTool`（注解）与 `AiTool<R>`（接口，复合名 Tool） | ❌ IDE 体验混乱（同名跳转） |
| **DO**: `@AiTool` 注解 + 接口命名为 `ToolExecutable<P,R>` | ✅ 清晰但需注解 import 与实现 import 区分 |
| 拆分子包 `ai.tool.annotation.AiTool` + `ai.tool.spi.AiTool` | ⛔ 过度设计，团队成员会懵 |

**最终采用**：第 2 个方案（注解 `@AiTool` + 接口 `ToolExecutable`）。后续 P2 章节中我们就这么写。

### 5.5 依赖方向铁律（包级别）

| 包 | 可依赖 | **绝对不可依赖** |
|---|---|---|
| `ai.skill` | `ai.tool` / `ai.rag` / `ai.embedding` / `ai.llm` / `ai.router` / `common.*` | **任何 `*.mapper` / `*.model` 中的 PO**（PO 仅出现在 mapper 内 / service 边界）|
| `ai.tool` | `ai.scope` / `common.*` | `ai.skill.*` |
| `ai.rag` | `ai.embedding` / `common.*` | `ai.skill.*` / `ai.tool.impl.*` |
| `ai.embedding` | `ai.router` / `common.*` | `ai.skill.*` / `ai.tool.*` |
| `ai.llm` | `ai.router` / `common.*` | `ai.skill.*` / `ai.tool.*` / `ai.rag.*` |
| `ai.router` | `common.*` | **任何 `ai.*` 上层包** |

### 5.6 完成 DoD

本节为"约定"，无具体代码动作。校验方式：

```bash
# 在 P1 章节完成后跑（届时所有包都已创建）：
find src/main/java/com/zzdzz/ai -type d | sort
# 预期看到上面 §5.2 列出的全部子包
```

---

## P0.6 Java 编码规范（含设计模式应用）

### 6.1 设计原则总览

后续所有 P1~P3 章节的代码必须遵循以下原则。本节按"原则 → 落地方法 → 反例"三段式列出。

---

### 6.2 不可变性（Immutability + Builder）

#### 原则

Effective Java Item 17：除非有充分理由不实，否则类应当不可变。

#### 落地 DO

所有 `Definition` / `Config` / `PO` 全部使用 Lombok `@Data` + `@Builder` + 显式构造器约束：

```java
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class RagConfig {
    private String collection;
    private Integer topK;
    private Double threshold;
    private Map<String, Object> filter;
    private Boolean autoFormatChunk;
    private Integer maxChunkChars;

    /** 紧凑构造器校验 - 见 Effective Java Item 49 */
    public RagConfig {
        if (collection == null || collection.isBlank()) {
            throw new IllegalArgumentException("collection 必填");
        }
        if (topK == null || topK < 1 || topK > 50) {
            throw new IllegalArgumentException("topK 必须在 1~50");
        }
        if (threshold == null || threshold < 0 || threshold > 1) {
            throw new IllegalArgumentException("threshold 必须在 0~1");
        }
    }
}
```

#### DONT 反例

```java
public class RagConfig {
    public String collection;
    public Integer topK;
}
config.setTopK(1000);   // 绕过校验
```

#### 模式应用：建造者模式（Builder Pattern） + GoF

`@Builder(toBuilder = true)` 让"基于已有配置做局部修改"成为一行代码：

```java
RagConfig relaxed = ragConfig.toBuilder().topK(20).build();
```

---

### 6.3 异常分层（Exception Hierarchy）

#### 设计依据

战术式异常与战略性异常分层（C4 Model）：业务校验用 `BizException(code, msg)`；其它系统级异常保持原生。

Liskov 替换原则（LSP）：上层 catch `BizException` 必须能处理所有子类。子类不重写父类语义。

#### DO 套路

```java
// 所有业务校验抛 BizException
if (StrUtil.isBlank(topic)) {
    throw new BizException(ResultCode.PARAM_INVALID, "topic 不能为空");
}

// Tool 调用方异常分层（不属于 BizException 体系）
public class ToolBizException extends Exception {
    private final int code;       // 业务侧 error code（2xxx），与 4xxx AI 隔离
    public ToolBizException(int code, String msg) { super(msg); this.code = code; }
    public int getCode() { return code; }
}
```

#### 异常分层全景图

```
Throwable
├── Error
└── Exception
    ├── RuntimeException
    │   ├── ToolFatalException
    │   └── IllegalArgumentException
    └── Checked Exception
        ├── IOException
        ├── TimeoutException
        ├── ToolBizException
        └── BizException
```

---

### 6.4 Tell, Don't Ask（反面向对象）

POODR（Sandi Metz）：方法应基于对象做出决定，而非索取判别信息。

```java
// 在 HistoryHelper 类中：
public List<Message> userTurns() {
    return messages.stream()
        .filter(m -> m.getRole() == Message.Role.USER)
        .toList();
}
// 调用方：
List<Message> prior = history.userTurns();
```

落地到 SkillEngine：`SkillDefinition` 暴露 `resolvedMaxToolLoop()` 方法（自带缺省值），而不是外部 if 判空。

---

### 6.5 防御式编程（Defensive Programming）

每个公开方法都是 API，必须在边界校验输入。

```java
public SkillResponse execute(SkillRequest req, SkillContext ctx) {
    if (req == null) throw new IllegalArgumentException("req 必填");
    if (ctx == null) throw new IllegalArgumentException("ctx 必填");
    if (StrUtil.isBlank(req.getSkillCode())) {
        throw new BizException(ResultCode.PARAM_INVALID, "skillCode 必填");
    }
    String code = req.getSkillCode().trim();
    if (code.isEmpty()) {
        throw new BizException(ResultCode.PARAM_INVALID, "skillCode 不能全是空白");
    }
}
```

---

### 6.6 日志规范（Structured Logging + MDC）

#### DO 模式：MDC 贯穿全链路

```java
public SkillResponse execute(SkillRequest req, SkillContext ctx) {
    MDC.put("traceId", ctx.getTraceId());
    MDC.put("skillCode", req.getSkillCode());
    MDC.put("userId", String.valueOf(req.getUserId()));
    try {
        log.info("[skill.start] code={} userInput.len={}", req.getSkillCode(), req.getUserInput().length());
        log.info("[skill.done] tokens={} durationMs={}", resp.getTokens(), resp.getDurationMs());
        return resp;
    } catch (Exception e) {
        log.error("[skill.fatal] code={} errCode={}", req.getSkillCode(), e.getClass().getSimpleName(), e);
        throw e;
    } finally {
        MDC.clear();
    }
}
```

#### 命名约定

| 场景 | 标签 | 级别 |
|---|---|---|
| 入口 | `[skill.start]` / `[tool.start]` | info |
| 命中节点 | `[skill.rag.hit]` | info |
| 警告 | `[skill.rag.warn]` | warn |
| 业务异常 | `[skill.error]` | error |
| 致命异常 | `[skill.fatal]` | error（必须含 stack） |
| 命中铁律 | `[ironLaw.violated]` | error |

#### DONT 反例

```java
log.info("执行了");
log.info("user input: " + userInput);    // 字符串拼接 + 无 MDC
log.error("异常", e.toString());          // 丢失 stack
```

---

### 6.7 注释规范

关键决策必须有 Javadoc：

| 元素 | 何时注释 |
|---|---|
| 公开 API | 必须有 Javadoc |
| 关键算法 | Javadoc + 标记指向设计文档章节 |
| 反常识代码 | 必须有"为什么这么写"注释 |
| 修复过的 bug | `// fix: #123 ...` |
| TODO | `TODO(责任人, 工单号): 描述` |

#### DO 示例

```java
/**
 * 工具调度：三层拦截（白名单 → scopes → 超时 → 执行）
 *
 * <p>拦截顺序铁律来自设计文档 Part 4.2：颠倒会出现信息泄露
 * （scope 不足时若 tool 存在但未在白名单，错误消息可能暴露白名单）。
 *
 * <p>DEEP：白名单优先于 scopes 的另一个原因是 scopes
 * 信息更敏感（含用户角色），不应让攻击者通过观察错误信息推测白名单。
 */
public ToolResult dispatch(ToolCall call, List<String> allowList, SkillContext ctx) {
    // ...
}
```

---

### 6.8 单元测试规范（AAA + Given-When-Then）

```java
package com.zzdzz.ai.tool;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Nested;
import static org.assertj.core.api.Assertions.*;

@DisplayName("ToolDispatcher 白名单拦截测试")
class ToolDispatcherWhitelistTest {

    @Nested
    @DisplayName("当 Tool 不在 Skill 白名单时")
    class WhenToolNotInWhitelist {

        @Test
        @DisplayName("应返回 4102 错误码，不抛出异常")
        void shouldReturnWhitelistError() {
            // Arrange
            SkillContext ctx = new SkillContext();
            ToolCall call = new ToolCall("call-1", "evil.tool", "{}");
            List<String> allowList = List.of("novel.outline.write");

            // Act
            ToolResult result = dispatcher.dispatch(call, allowList, ctx);

            // Assert
            assertThat(result.isSuccess()).isFalse();
            assertThat(result.getErrorCode()).isEqualTo(4102);
            assertThat(result.getErrorMessage()).contains("白名单");
        }
    }
}
```

#### 测试覆盖要求

| 类 | 覆盖率 |
|---|---|
| `SkillEngine` 状态机 | 9 个状态全部 + 关键异常分支 |
| `ToolDispatcher` | 白名单失败 / scopes 失败 / 超时 / 业务失败 / 系统失败 五大场景 |
| `TemplateRenderer` | 缺变量 / maxLen 截断 / default 兜底 / 多级指令 |
| `ResultCode.isAiError()` | 4100~4399 全 true，超出段位 false |
| `PgVectorStore` | 距离排序正确性（mock） |

---

### 6.9 代码 review 自查表

- [ ] 公开方法 100% Javadoc + @param / @return / @throws
- [ ] 不可变对象 + Lombok @Data @Builder
- [ ] 没有 System.out.println
- [ ] 没有 e.printStackTrace()
- [ ] 没有 // TODO 无主语
- [ ] 没有 import sun.* 或 com.alibaba.*
- [ ] 没有 * 通配 import
- [ ] 没有 catch (Exception) 但什么都不做
- [ ] 业务日志含 traceId / userId / skillCode MDC
- [ ] 异常抛 BizException(code) 不裸抛 RuntimeException
- [ ] 13 条铁律（设计文档 Part 7）逐条对照

---

## P0.7 Git 提交约定 + PR 模板

### 7.1 Commit 命名规范（Conventional Commits）

格式：`<type>(<scope>): <subject>`

| type | 用途 | 示例 |
|---|---|---|
| `feat` | 新功能 | `feat(ai-skill): add SkillDefinition PO with JSONB columns` |
| `fix`  | bug fix | `fix(tool): whitelist miss returns 4102 not 500` |
| `docs` | 文档 | `docs(ai): add P0 implementation guide` |
| `refactor` | 重构 | `refactor(ai-llm): split LlmClient into interface + impl` |
| `test` | 测试 | `test(tool): add whitelist dispatch unit test` |
| `chore` | 杂项 | `chore(pom): bump postgresql to 42.7.4` |

DO 示例：

```
feat(ai-skill): add SkillDefinition JSONB-driven PO and DDL

- chore(pom): bump postgresql to 42.7.4 for pgvector compat
- feat(db): add ai_skill_definition/ai_tool_definition/ai_knowledge_chunk tables
- feat(common): extend ResultCode with 4xxx AI errors

iron-law-check: ✅ #1 #2 #4 #5 #13
```

---

### 7.2 PR 模板（待写入 `.github/PULL_REQUEST_TEMPLATE.md`）

```markdown
## 概要
<!-- 3 行内说清楚：做了什么、为什么、影响范围 -->

## 关联文档
- 设计文档：[2026-07-22-ai-framework-design.md](../../docs/plans/2026-07-22-ai-framework-design.md) 第 x 章
- 实现指南：[2026-07-22-ai-framework-p0-implementation.md](../../docs/plans/2026-07-22-ai-framework-p0-implementation.md) P0.x

## 涉及范围
- [ ] P0 基建
- [ ] P1 核心骨架
- [ ] P2 Tool+权限
- [ ] P3 RAG+知识库
- [ ] P4 单测

## 13 条铁律勾选（设计文档 Part 7）
- [ ] 铁律 #1：Skill 不直接调 Client
- [ ] 铁律 #2：SkillDefinition 三大必填校验
- [ ] 铁律 #3：Tool 不发起 LLM 调用
- [ ] 铁律 #4：rag_config 与 enable_rag 一致性
- [ ] 铁律 #5：SkillContext 显式流转
- [ ] 铁律 #6：fatal 不暴露堆栈
- [ ] 铁律 #7：Tool 拦截顺序 = 白名单 → scopes
- [ ] 铁律 #8：scope 校验 v1 AND
- [ ] 铁律 #9：`*` 通配仅用户侧
- [ ] 铁律 #10：模板仅 maxLen/default
- [ ] 铁律 #11：ContextBuilder 仅渲染+组装
- [ ] 铁律 #12：Dry-run 用 Mock
- [ ] 铁律 #13：4xxx 仅 AI 链路

## DoD 自查
- [ ] mvn compile -DskipTests BUILD SUCCESS
- [ ] mvn test 全绿，新引入覆盖率 ≥ 80%
- [ ] 至少含 1 个单测覆盖新增关键路径
- [ ] 没有遗留 TODO

## 验证命令
\`\`\`bash
mvn compile -DskipTests
mvn test -Dtest=NewClassTest
\`\`\`

## 风险与回滚
<!-- 描述回滚方式（如有 DDL 变更，需提供 rollback SQL）-->
```

---

### 7.3 完成 DoD

```bash
ls -la .github/PULL_REQUEST_TEMPLATE.md
git checkout -b feat/p0-ai-foundation
git commit --allow-empty -m "chore(ai): p0 基建验证"
git push origin feat/p0-ai-foundation
```

---

## P0.8 验收 Checklist + 示范 PR Description

### 8.1 P0 完工自查表

```markdown
### P0 验收 (P0.8 自查)
- [ ] P0.1 pom.xml 升级 postgresql 42.7.4
- [ ] P0.2 init.sql 含 3 张 AI 表 + HNSW 索引
- [ ] P0.3 application.yml 含 ai.* 段
- [ ] P0.4 ResultCode 含 41xx/42xx/43xx 15 条错误码
- [ ] P0.5 包结构约定已写入 README/ADR
- [ ] P0.6 编码规范文档已发出（含 13 条铁律）
- [ ] P0.7 PR 模板 + 提交规范已设

### 验证命令
- mvn compile -DskipTests → BUILD SUCCESS
- 启动后 psql 查 v_ai_health 返回 1,1
```

### 8.2 示范 PR Description

```markdown
## 概要
为 novel-generator 引入 AI 模型接入框架的 P0 基建。三件事：
1. 升级 PostgreSQL JDBC 到 42.7.4（pgvector 兼容）
2. 新增 3 张 AI 元数据表 + pgvector 扩展 + HNSW 索引
3. 扩 ResultCode 引入 41xx/42xx/43xx 错误码 + ai.* yml 配置

## 关联文档
- 设计文档 [2026-07-22-ai-framework-design.md § Part 1-2](../2026-07-22-ai-framework-design.md)
- 实现指南 [2026-07-22-ai-framework-p0-implementation.md](../2026-07-22-ai-framework-p0-implementation.md)
- 6 轮评审结论：见设计文档附录 E

## 涉及范围
- [x] P0 基建（pom / DDL / yml / ResultCode / 包结构）

## 13 条铁律勾选
- [x] 铁律 #4 rag_config 与 enable_rag 一致性 (P0.2 DDL CHECK 约束)
- [x] 铁律 #13 4xxx 仅 AI 链路 (P0.4 命名空间隔离)

## DoD 自查
- [x] mvn compile -DskipTests BUILD SUCCESS
- [x] DDL 在开发库应用成功，CHECK 约束生效
- [x] yml 启动验证（dev profile）

## 验证命令
\`\`\`bash
mvn compile -DskipTests
psql -U novel_app -d novel_dev -c "\\dt ai_*"
psql -U novel_app -d novel_dev -c "SELECT * FROM v_ai_health;"
\`\`\`

## 风险与回滚
\`\`\`sql
DROP TABLE IF EXISTS ai_knowledge_chunk CASCADE;
DROP TABLE IF EXISTS ai_tool_definition CASCADE;
DROP TABLE IF EXISTS ai_skill_definition CASCADE;
DROP VIEW IF EXISTS v_ai_health;
\`\`\`
```

---

## ✅ P0 完工

完成本指南全部 P0.1~P0.8 后，对照 P0.8.1 清单发起合并请求。

DBA 在生产 PG 实例执行：

```bash
psql -U dba_user -d novel_generator_prod -c "CREATE EXTENSION IF NOT EXISTS vector;"
psql -U dba_user -d novel_generator_prod -f /opt/sql/init.sql
```

---

> **下一步预告**：P1 阶段"核心骨架"实现指南将在下一个独立会话中撰写。届时本文档扩展为 P1.1 / P1.2 / ... 章节。



