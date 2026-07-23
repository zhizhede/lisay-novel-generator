---
title: AI 模型接入框架设计
date: 2026-07-22
owner: novel-generator 架构组
status: design-finalized
project: novel-generator
template: implementation-blueprint
related:
  - /e:/Projects/NovelWriterTest/outline-birth新小说-大纲细纲/我是猫-衍生/生成提示词规范.md
  - /e:/Program/JavaGuide/Codes/novel-generator/novel-generator/README.md
---

# AI 模型接入框架设计

> 版本：v1.0-final | 适用：novel-generator v3.4.1 (JDK 17 + Spring Boot 3.4.1)
>
> 本文是 AI 模型接入框架的**实施总纲 + 设计决策留痕**，目标读者为未来 1~3 个月内接手该模块开发的工程师（含作者本人）。所有评审已定稿结论（6 轮评审）已全部落地，包含 13 条不可违反的契约铁律、4xxx 完整错误码体系、PostgreSQL/pgvector DDL、骨架代码与执行时序。

---

## 📑 目录

- [第 0 章 概述与术语](#第-0-章-概述与术语)
  - 0.1 文档目的
  - 0.2 范围与不在范围内
  - 0.3 术语表
  - 0.4 与既有基础设施的关系
- [Part 1 整体架构](#part-1-整体架构)
  - 1.1 设计目标
  - 1.2 四层分层
  - 1.3 单向依赖铁律
  - 1.4 执行时序（单次 Skill 调用）
  - 1.5 第 1 章 小结
- [Part 2 Skill 运行框架](#part-2-skill-运行框架)
  - 2.1 SkillDefinition 数据契约
  - 2.2 SkillEngine 状态机
  - 2.3 SkillContext / SkillRequest / SkillResponse
  - 2.4 错误码体系（41xx/42xx/43xx）
  - 2.5 第 2 章 小结
- [Part 3 Tool 体系](#part-3-tool-体系)
  - 3.1 `@AiTool` 注解与 `AiTool<P, R>` 接口
  - 3.2 ToolResult 标准与错误模型
  - 3.3 DB 覆盖反射同步策略
  - 3.4 JSON Schema 自动生成
  - 3.5 ToolDispatcher 三层拦截
  - 3.6 第 3 章 小结
- [Part 4 Tool 白名单与权限规则](#part-4-tool-白名单与权限规则)
  - 4.1 两层权限模型
  - 4.2 拦截顺序铁律
  - 4.3 Scopes 落地策略（v1 硬编码 + 未来扩展）
  - 4.4 `*` 通配规则
  - 4.5 与既有 RBAC 的边界
  - 4.6 第 4 章 小结
- [Part 5 SkillContext 上下文协议](#part-5-skillcontext-上下文协议)
  - 5.1 SkillRequest 契约
  - 5.2 Message 模型（对齐 OpenAI）
  - 5.3 模板渲染规范与红线
  - 5.4 内置变量与 RAG 注入
  - 5.5 ContextBuilder 边界与截断策略
  - 5.6 Dry-run 预校验
  - 5.7 第 5 章 小结
- [Part 6 RAG 完整模块](#part-6-rag-完整模块)
  - 6.1 双模式隔离（前置 RAG vs 工具型 RAG）
  - 6.2 RagService 与 RAG 配置结构
  - 6.3 Chunker 段落优先策略
  - 6.4 EmbeddingClient + Redis 向量缓存
  - 6.5 pgvector + HNSW VectorStore
  - 6.6 知识库管理 API
  - 6.7 告警策略
  - 6.8 第 6 章 小结
- [Part 7 契约铁律汇总](#part-7-契约铁律汇总)
- [附录 A 数据库表清单](#附录-a-数据库表清单)
- [附录 B 包结构与命名约定](#附录-b-包结构与命名约定)
- [附录 C 第一阶段可落地清单](#附录-c-第一阶段可落地清单)
- [附录 D 依赖与版本要求](#附录-d-依赖与版本要求)
- [附录 E 历史评审留痕](#附录-e-历史评审留痕)

---

## 第 0 章 概述与术语

### 0.1 文档目的

novel-generator 当前已具备 RBAC 双端管理、剧本/大纲/细纲 CRUD、工具基座等能力，但**完全没有 AI 模型接入**。本文档定义将 OpenAI 兼容协议 LLM、AI 原子能力（Tool）、向量检索（RAG）整合进 novel-generator 的完整设计方案，为后续工程实施提供单一事实来源（Single Source of Truth）。

文档回答四个核心问题：

1. **为什么这么分层**（设计动机与权衡）
2. **究竟由谁调用谁**（依赖方向与执行时序）
3. **出错如何归类**（错误码契约）
4. **如何增量上线**（第一阶段切片）

### 0.2 范围与不在范围内

**范围内**：

- Skill / Tool / RAG / Context / Provider 五条主线的**全部设计决策**
- 6 张核心数据库表（含 pgvector）的 DDL 定义
- Java 类骨架与关键方法签名
- API 端点契约（不含 Controller 实现代码）
- 13 条契约铁律（不可违反）

**不在本文档范围**：

- 工具型 Skill（如"剧本校阅"、"续写编辑器"）的**业务实现细节**——这些由独立 PRD 描述
- 任何 LLM 厂商锁定的 SDK（**禁 LangChain4j、禁 Spring AI**），本文档仅描述 HTTP 接入层
- 前端 UI 与 SSE 客户端实现
- 模型微调 / LoRA / 私有化部署
- 任意 v2+ 演进能力（如 Semantic Chunker、混合检索、ReRank）——仅在本文档标"`v2 reserved`"占位

### 0.3 术语表

| 术语 | 定义 |
|---|---|
| **Provider** | 上游 LLM 服务方，本项目默认 OpenAI 兼容协议（实际请求 `https://api.minimaxi.com/v1`） |
| **Model** | Provider 下的具体模型（如 `MiniMax-Text-01`、`text-embedding-3-small`） |
| **Skill** | 面向业务的执行单元，由 SkillDefinition JSONB 描述，含 system_prompt、Tool 白名单、RAG 配置、max_tool_loop 等 |
| **Tool** | AI 可调用的原子能力（`@AiTool` 注解的 Bean），纯计算，不发起 LLM 调用 |
| **Scope** | 调用者（用户）拥有的能力标签，用于 Tool 第二层权限校验 |
| **RAG** | Retrieval-Augmented Generation，本项目双模式：前置注入 vs Function Call |
| **VectorStore** | 向量存储抽象，本项目 v1 实现为 `PgVectorStore`（pgvector） |
| **Chunker** | 文档切分策略，v1 默认 `ParagraphChunker` |
| **EmbeddingClient** | 向量化客户端，支持批量 `embed(List<String>)` 与 `getDimension()` |
| **Tool Dispatcher** | Tool 调度器：白名单 → scopes → 超时 → 执行 → 回流 |
| **SkillContext** | 单次 Skill 执行的完整上下文，显式方法参数流转（**禁 ThreadLocal**） |
| **SkillRequest / SkillResponse** | 入口 / 出口的强类型契约 |

### 0.4 与既有基础设施的关系

| 既有组件 | 复用方式 |
|---|---|
| `Result<T>` | AI HTTP 接口层沿用：`Result<SkillResponse>` / `Result<KnowledgeDocumentVO>` |
| `BizException` + `ResultCode` | AI 链路在 4xxx 段位另起 errorCode 命名空间（见 Part 2.4） |
| `UserContext` | AI HTTP Controller 仅取 `userId / userType / roles`，不直接传给 Skill，由 Controller 装配 SkillRequest |
| `@RequiresPermission` AOP | 仅保护 HTTP 接口，Tool 调用走 scopes（**互不冲突**） |
| `Hutool HttpUtil` | LlmClient 与 EmbeddingClient 默认采用 |
| `init.sql` | 增量新增 3 张 AI 表（`ai_skill_definition`、`ai_tool_definition`、`ai_knowledge_chunk`），不修改既有业务表 |
| Spring Boot 3.4.1 / JDK 17 | 维持原状，无版本升级 |

> **演进注意**：未来若 Hutool HTTP 不满足性能要求，可替换 OkHttp / WebClient，对 Skill / Tool 调用方零影响（接口已隔离在 `LlmClient` / `EmbeddingClient`）。

---

> 以下章节由本文件逐步补齐。

---

## Part 1 整体架构

### 1.1 设计目标

AI 接入框架要同时满足 6 条硬约束：

1. **可演进**：不绑定任何 LLM SDK（禁 LangChain4j、禁 Spring AI），仅以"OpenAI 兼容协议 HTTP + JSON"接入，使更换 Provider 只改配置。
2. **可观测**：每次 Skill 执行的状态、LLM 往返、Tool 调用、tokens 消耗、错误码必须**结构化日志全留痕**。
3. **可治理**：Skill 定义、Tool 定义、RAG 配置可由数据库运营（INSERT/UPDATE 即生效），不强制发版。
4. **可测试**：可注入 Mock LlmClient / Mock EmbeddingClient / Mock RagService 单测；Dry-run 模板预校验无需真实业务数据。
5. **可安全**：Tool 调用两层校验（白名单 + scopes），运行时拒绝任何反向依赖。
6. **可渐进**：第一阶段无需 RAG、无需 Tool、无需完整嵌入式也可上线一个"裸 LLM Chat Skill"。

### 1.2 四层分层

整体架构划分为四层，**严格单向依赖**：

```
┌──────────────────────────────────────────────────────┐
│ Skill 层（业务调度）                                   │
│   SkillDefinition / SkillEngine / SkillRegistry /     │
│   ContextBuilder / RagService(Skill侧入口) / SkillCtx │
├──────────────────────────────────────────────────────┤
│ 能力层（原子能力，对外暴露）                            │
│   ToolRegistry / ToolDispatcher / RagService /        │
│   VectorStore / Chunker                               │
├──────────────────────────────────────────────────────┤
│ Client 层（纯 I/O，不含业务）                          │
│   LlmClient / EmbeddingClient / HttpClient(Hutool)    │
├──────────────────────────────────────────────────────┤
│ 配置层（元数据，只读）                                  │
│   ProviderConfig / ModelConfig / ModelRouter          │
└──────────────────────────────────────────────────────┘
```

#### 1.2.1 Skill 层

| 组件 | 职责 |
|---|---|
| `SkillDefinition` | JSONB 镜像（DB 视角） + Java POJO（运行视角），见 Part 2.1 |
| `SkillEngine` | 状态机入口，对外唯一 API：`SkillResponse execute(SkillRequest, SkillContext)` |
| `SkillRegistry` | Spring 容器内的 `Map<code, SkillDefinition>`，启动 + DB 同步双源 |
| `ContextBuilder` | **本层独有**，完成模板渲染 + Message 组装，不持有任何业务状态 |
| `RagService` | Skill 侧**入口封装**：判 `enable_rag` → 调能力层 `RagService.retrieve()` → 结果塞 `ctx.vars` |

#### 1.2.2 能力层

| 组件 | 职责 |
|---|---|
| `ToolRegistry` | `Map<code, ToolMeta>`，启动时扫描 `@AiTool` Bean + DB 覆盖反射 |
| `ToolDispatcher` | 三层拦截：白名单 → scopes → 超时 → 执行 → 回流（含结果封装） |
| `RagService` | 抽公共方法 `retrieve(RagQuery)`，由 Skill / Tool 各自入口调用（共享实现） |
| `VectorStore` | `PgVectorStore` 实现 `upsert / search / deleteByDocId`，仅含 SQL + 结果映射 |
| `Chunker` | `ParagraphChunker` / `FixedSizeChunker` 两实现，工厂按配置返回 |

#### 1.2.3 Client 层

| 组件 | 职责 |
|---|---|
| `LlmClient` | `chat(messages, tools, llmParams, modelCode) → LlmChatResult`，纯 HTTP，无状态 |
| `EmbeddingClient` | `embed(List<String>) → List<float[]>` 批量 + `getDimension()` |
| `HttpClient` | Hutool `HttpUtil` 封装：连接池、超时、Header 注入、重试钩子 |

#### 1.2.4 配置层

| 组件 | 职责 |
|---|---|
| `ProviderConfig` | 加载 `sys_ai_provider`（内存模型，非 DB）——第一版内存即可，未来可入库 |
| `ModelConfig` | 模型元数据：`code / provider / type(chat/embedding) / dimension / maxContextTokens` |
| `ModelRouter` | `select(req, skillConstraint) → ModelConfig`，含 fallback（skill 绑定 → 类目默认 → 全局默认） |

### 1.3 单向依赖铁律

**禁止反向依赖**：

| 调用方 | 可调用 | **不可调用** |
|---|---|---|
| Skill 层 | 能力层、配置层 | **任何直接 LlmClient / EmbeddingClient / HttpClient 引用** |
| 能力层 | Client 层、配置层 | **任何 SkillDefinition / SkillRegistry / SkillEngine 引用** |
| Client 层 | 配置层 | **任何 Skill / Tool / RagService 引用** |
| 配置层 | — | **任何上层引用** |

> ⚠️ **铁律 1**：技能层无权直接调 Client，必须经能力层封装；目的是**统一拦截、统一日志、统一监控**。

**唯一例外**：`SkillEngine` 启动初始化阶段可读 `ProviderConfig / ModelConfig`，用于 ModelRouter 预热；运行时严格单向。

### 1.4 执行时序（单次 Skill 调用）

```
Controller (HTTP)
   │ SkillRequest req
   ▼
SkillEngine.execute(req, ctx)
   │
   ├─[1]─► ModelRouter.select(req, ctx.skill.modelConstraint)
   │       └─► 返回 ModelConfig（不可降级为 null → 抛 4100）
   │
   ├─[2]─► SkillRegistry.load(ctx.skill.code)
   │       └─► 返回 SkillDefinition（含 enable_rag / allow_tool_codes 等）
   │
   ├─[3]─► if (skill.enableRag) ──► RagService.retrieve(skill.ragConfig, req)
   │       │   └─ 失败仅 warn 不中断，ctx.setRagResult(null)
   │       │   └─ 成功 → ctx.vars["rag_chunks"] = 格式化结果
   │       │
   │       ▼
   ├─[4]─► ContextBuilder.build(req, skill, ctx)
   │       │   ├─ 模板渲染（${var} / ${var:maxLen} / ${var:default}）
   │       │   ├─ 注入 system_prompt + history + rag_chunks
   │       │   ├─ tokens 估算 → 若 > maxContextTokens * 0.8 触发截断
   │       │   └─ 返回 messages: List<Message>
   │       │
   │       ▼
   ├─[5]─► LlmClient.chat(messages, skill.allowToolCodes → ToolSpec[], llmParams, model)
   │       └─► LlmChatResult { content, toolCalls[], finishReason }
   │
   ├─[6]─► LOOP (turn ∈ [1, skill.maxToolLoop])
   │       │
   │       ├─[6.1]─► if (toolCalls.isEmpty()) break;
   │       │
   │       ├─[6.2]─► for each toolCall ──► ToolDispatcher.dispatch(toolCall, ctx)
   │       │       │
   │       │       ├─ [A] 白名单校验（toolCall.code ∈ skill.allowToolCodes）
   │       │       │     └─ 不通过 → 4102，回流结果 {success:false, code:4102, msg}
   │       │       │
   │       │       ├─ [B] scopes 校验（user.scopes ⊇ tool.scopes，AND 语义）
   │       │       │     └─ 不通过 → 4104，回流结果 {success:false, code:4104, msg}
   │       │       │
   │       │       ├─ [C] 超时控制（CompletableFuture.get(tool.timeoutSeconds)）
   │       │       │     └─ 超时 → 终止，ToolFatalException → 4301（不回流）
   │       │       │
   │       │       ├─ [D] 执行 tool.execute(params)
   │       │       │     ├─ ToolBizException → 封装 {success:false, code:exception.code, msg} 回流
   │       │       │     └─ 其他系统异常 → 4301 终止（不回流）
   │       │       │
   │       │       └─► ToolResult 累积到 ctx.toolResults
   │       │
   │       └─[6.3]─► if (turn == maxToolLoop)
   │                  ├─ ctx.reachMaxToolLoop = true
   │                  ├─ 追加系统消息 "本次已达到 max_tool_loop 限制，请基于已有信息直接作答"
   │                  └─ break（**不抛 4302**）
   │
   ├─[7]─► while 退出后 ──► 聚合 SkillResponse
   │       │   ├─ content: 最后一轮 LLM 响应
   │       │   ├─ toolCalls: 全程明细（每次的 code / result / latency / errorCode）
   │       │   ├─ tokens: {prompt, completion, total}
   │       │   ├─ durationMs
   │       │   ├─ audit: {sessionId, userId, skillCode, modelCode, traceId}
   │       │   └─ errorCode: 若 fatalError 或 reachMaxToolLoop 时填对应码
   │
   └─[8]─► return SkillResponse
```

**关键执行规则**：

- 步骤 3 失败仅 `log.warn`，**不中断** Skill（前置 RAG 是 best-effort）；若要"硬失败"后续可加 SkillDefinition 字段 `ragRequired: bool`
- 步骤 6 循环上限是 `skill.maxToolLoop`，**严禁默认 > 20**（避免 token 雪崩与延迟失控）
- 步骤 6.3 触达 max_tool_loop **不抛错**（4302 保留为未来强制报错模式开关）；视作"自然收尾"

### 1.5 第 1 章 小结

| 决策 | 结论 |
|---|---|
| 分层数 | **四层**（Skill / 能力 / Client / 配置） |
| 依赖方向 | **严格单向**，Skill 禁直接调 Client |
| 状态机位置 | Skill 层（SkillEngine） |
| RAG 入口 | Skill 层封装 → 能力层 `RagService` 实现 |
| Tool 入口 | 能力层 `ToolDispatcher`，白名单 + scopes 双层校验 |
| 会话存储 | **Skill 不持有**，由外层 Controller / Redis 负责 |
| 上下文传递 | **显式 SkillContext 方法参数**，**禁 ThreadLocal** |

> 完整契约铁律见 [Part 7 契约铁律汇总](#part-7-契约铁律汇总)。

---

## Part 2 Skill 运行框架

### 2.1 SkillDefinition 数据契约

#### 2.1.1 数据库 DDL（JSONB 驱动）

```sql
-- DDL（仅作文档内嵌示例，**不在本阶段执行**）
CREATE TABLE ai_skill_definition (
    id            BIGSERIAL PRIMARY KEY,
    code          VARCHAR(64)  NOT NULL UNIQUE,                       -- 业务唯一编码（如 novel.outliner.v1）
    name          VARCHAR(128) NOT NULL,
    description   TEXT         NOT NULL,
    system_prompt TEXT         NOT NULL,                             -- 支持 ${varName:maxLen=500} 模板
    enable_rag    BOOLEAN      NOT NULL DEFAULT FALSE,
    rag_config    JSONB        NULL,                                 -- 见 2.1.3 结构
    allow_tool_codes JSONB     NOT NULL DEFAULT '[]'::jsonb,          -- varchar[] 范式
    max_tool_loop INT          NOT NULL DEFAULT 3,                    -- 1~20 强校验
    model_constraint JSONB     NULL,                                  -- {preferredCode, fallbackCode, llmParamsOverride}
    llm_params    JSONB        NULL,                                  -- {temperature:0.7, top_p:0.9, ...}
    status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',             -- ACTIVE / DISABLED / DRAFT
    version       INT          NOT NULL DEFAULT 1,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    created_by    BIGINT       NULL,
    updated_by    BIGINT       NULL,

    CONSTRAINT ai_skill_status_chk CHECK (status IN ('ACTIVE','DISABLED','DRAFT')),
    CONSTRAINT ai_skill_loop_chk   CHECK (max_tool_loop BETWEEN 1 AND 20)
);

CREATE INDEX idx_ai_skill_status_code ON ai_skill_definition(status, code);
COMMENT ON TABLE ai_skill_definition IS 'AI Skill JSONB 驱动定义表 - 见 docs/plans/2026-07-22-ai-framework-design.md Part 2';
```

#### 2.1.2 Java 侧关键字段定义（POJO 骨架）

```java
@Data
public class SkillDefinition {
    private String code;
    private String name;
    private String description;
    private String systemPrompt;
    private Boolean enableRag;                 // false 时 rag_config 必须为 null
    private RagConfig ragConfig;               // enableRag=true 时必填
    private List<String> allowToolCodes;       // 白名单，可为空数组（不允许 null）
    private Integer maxToolLoop;               // 1~20
    private ModelConstraint modelConstraint;   // 可选
    private LlmParams llmParams;               // 可选
    private SkillStatus status;                // ACTIVE/DISABLED/DRAFT
    private Integer version;

    /** 启动期 / 保存前校验 */
    public void validate() {
        if (maxToolLoop == null || maxToolLoop < 1 || maxToolLoop > 20)
            throw new BizException(ResultCode.AI_SKILL_DEF_INVALID, "maxToolLoop 必须 1~20");
        if (Boolean.TRUE.equals(enableRag) && ragConfig == null)
            throw new BizException(ResultCode.AI_SKILL_DEF_INVALID, "enableRag=true 时 rag_config 必填");
        if (Boolean.FALSE.equals(enableRag) && ragConfig != null)
            throw new BizException(ResultCode.AI_SKILL_DEF_INVALID, "enableRag=false 时 rag_config 必须为空");
        if (allowToolCodes == null) allowToolCodes = List.of();
        if (status == null) status = SkillStatus.ACTIVE;
    }
}
```

> ⚠️ **铁律 2（三大必填校验）**：以下三项**必须同时满足**，否则启动 fail-fast：
>
> 1. `enable_rag` 与 `rag_config` 一致性（开/必有，关/必空）
> 2. `allow_tool_codes` 非 null（可为空数组）
> 3. `max_tool_loop` ∈ [1, 20]

#### 2.1.3 `rag_config` JSONB 结构（嵌入表）

```jsonc
{
  "collection": "novel_outline_v1",          // string，必填，目标 collection 名
  "topK": 5,                                 // int，1~50
  "threshold": 0.65,                         // float，0~1，低于此 score 的 chunk 丢弃
  "filter": {                                // object，可选：metadata 过滤
    "docType": "outline",
    "lang": "zh"
  },
  "auto_format_chunk": true,                  // bool，为 true 时 ContextBuilder 自动格式化为 "[序号](score=xx) ..."
  "max_chunk_chars": 1500                     // int，单 chunk 注入 prompt 的最大字符数
}
```

### 2.2 SkillEngine 状态机

`SkillEngine.execute(SkillRequest, SkillContext)` 内部状态机：

```
INIT ──► ROUTING ──► RAG_RETRIEVING ──► CONTEXT_BUILDING ──► LLM_CALLING
                                                                │
                                                                ▼
                              FAILED ◄─── FATAL_ERROR ◄─── TOOL_DISPATCHING
                                                                │   ▲
                                                                ▼   │
                                                          LOOP_CHECK ──┘
                                                                │
                                                                ▼
                                                           FINALIZING ──► DONE
```

**9 个状态转移表**：

| From | To | 动作 | 失败码 |
|---|---|---|---|
| INIT | ROUTING | 入参检查（SkillRequest 必填） | 4101 (skill not found) |
| ROUTING | RAG_RETRIEVING | `ModelRouter.select(req, constraint)` | 4100 (model not support) |
| RAG_RETRIEVING | CONTEXT_BUILDING | 若 `enable_rag`：检索；否则跳过 | 4204 (rag warn only) |
| CONTEXT_BUILDING | LLM_CALLING | `ContextBuilder.build(...)` | 4300 (渲染失败) / 4205 (overflow) |
| LLM_CALLING | TOOL_DISPATCHING | 首轮 `LlmClient.chat(...)` | 4200/4201/4202 |
| TOOL_DISPATCHING | LOOP_CHECK | 处理 `tool_calls` 数组 | — |
| LOOP_CHECK | LLM_CALLING | turn+1，携带 tool 结果再调 LLM | — |
| LOOP_CHECK | FINALIZING | `tool_calls` 为空 OR 触达 max_tool_loop | — |
| * | FATAL_ERROR | 任一 fatal 异常 | 4100/4200/4205/4301 |
| * | FAILED | FATAL_ERROR 之后收尾构造 SkillResponse | — |

> **触达 `max_tool_loop`** 走 `LOOP_CHECK → FINALIZING`，**不进 FATAL**。 `SkillResponse.reachMaxToolLoop=true` 且 `errorCode=null`（保留为成功响应，仅日志 warn）。

#### 2.2.1 SkillEngine 骨架

```java
@Service
public class SkillEngine {
    private final ModelRouter modelRouter;
    private final SkillRegistry registry;
    private final RagService ragService;
    private final ContextBuilder contextBuilder;
    private final LlmClient llmClient;
    private final ToolDispatcher toolDispatcher;

    public SkillResponse execute(SkillRequest req, SkillContext ctx) {
        ctx.setState(SkillState.INIT);
        try {
            // [1] ModelRouter
            SkillDefinition skill = registry.load(req.getSkillCode());     // 4101
            ctx.setSkill(skill);
            ModelConfig model = modelRouter.select(req, skill.getModelConstraint()); // 4100
            ctx.setModel(model);

            // [2] RAG
            ctx.setState(SkillState.RAG_RETRIEVING);
            if (Boolean.TRUE.equals(skill.getEnableRag())) {
                try {
                    RagResult rag = ragService.retrieve(RagQuery.from(skill.getRagConfig(), req));
                    ctx.getVars().put("rag_chunks", rag.formatForPrompt());
                } catch (Exception e) {
                    log.warn("[skill={}] rag retrieve failed: {}", skill.getCode(), e.getMessage());
                    ctx.getVars().put("rag_chunks", "");
                }
            }

            // [3] Context
            ctx.setState(SkillState.CONTEXT_BUILDING);
            List<Message> messages = contextBuilder.build(req, skill, ctx); // 4300/4205

            // [4] LLM + Tool Loop
            ctx.setState(SkillState.LLM_CALLING);
            LlmChatResult last = llmClient.chat(messages, skill.getAllowToolCodes(),
                                                  skill.getLlmParams(), model.getCode());
            ctx.setState(SkillState.TOOL_DISPATCHING);

            for (int turn = 1; turn <= skill.getMaxToolLoop(); turn++) {
                if (last.getToolCalls() == null || last.getToolCalls().isEmpty()) break;

                List<ToolResult> results = toolDispatcher.dispatchAll(
                        last.getToolCalls(), skill.getAllowToolCodes(), ctx);
                ctx.getToolResults().addAll(results);

                if (turn == skill.getMaxToolLoop()) {
                    ctx.setReachMaxToolLoop(true);
                    messages.add(Message.system("已达 max_tool_loop 限制，请基于已有信息直接作答。"));
                    last = llmClient.chat(messages, List.of(), skill.getLlmParams(), model.getCode());
                    break;
                }
                last = llmClient.chatWithToolResults(messages, results,
                                                      skill.getAllowToolCodes(),
                                                      skill.getLlmParams(), model.getCode());
            }

            // [5] Finalize
            ctx.setState(SkillState.FINALIZING);
            SkillResponse resp = SkillResponse.from(ctx, last);
            ctx.setState(SkillState.DONE);
            return resp;
        } catch (BizException e) {
            ctx.setState(SkillState.FAILED);
            return SkillResponse.error(ctx, e.getCode(), e.getMessage());
        } catch (Exception e) {
            log.error("[skill-fatal]", e);
            ctx.setFatalError(true);
            return SkillResponse.error(ctx, ResultCode.AI_TOOL_FATAL.getCode(),
                                       "AI 执行异常，请稍后重试");
        }
    }
}
```

### 2.3 SkillContext / SkillRequest / SkillResponse

#### 2.3.1 `SkillContext`（**显式流转，禁 ThreadLocal**）

```java
public class SkillContext {
    private SkillDefinition skill;            // 装载后只读
    private ModelConfig model;
    private SkillState state;                // 状态机当前状态
    private Map<String, Object> vars = new HashMap<>();   // 模板变量池
    private List<ToolResult> toolResults = new ArrayList<>();
    private List<Message> toolTrace = new ArrayList<>(); // 含 tool_calls 与 tool 结果的明迹
    private boolean reachMaxToolLoop;        // 触达上限标识（**不视为错误**）
    private boolean fatalError;              // fatal 标识（决定是否暴露错误）
    private String traceId;                  // 关联 MDC
    private long startedAt;                  // System.currentTimeMillis()
}
```

**红线**：

- ⚠️ **铁律 5**：`SkillContext` 全程以方法参数流转，**严禁** ThreadLocal、**严禁** 静态变量存储会话或 AI 运行状态。
- `vars` 仅放模板渲染所需的扁平化 / 嵌套对象，与外层 controller 的 `UserContext` 解耦。

#### 2.3.2 `SkillRequest`（入口强类型契约）

```java
@Data
public class SkillRequest {
    private String skillCode;               // 必填
    private String userInput;               // 必填，会注入 ${user_input}
    private Map<String, Object> inputs;     // 必填可空，业务自定义键值，注入 ${inputs.key}
    private String sessionId;               // 必填，关联 Redis 会话历史
    private List<Message> history;          // 调用方注入，**Skill 不主动拉取**
    private Long userId;                    // Controller 装配
    private String userType;                // ADMIN / CLIENT
    private List<String> roles;             // ADMIN / CLIENT
}
```

#### 2.3.3 `SkillResponse`（统一承载成功 / 失败）

```java
@Data
public class SkillResponse {
    // 业务字段
    private String content;                 // LLM 最终 content
    private List<ToolCallRecord> toolCalls; // 全程明细（code / args / result / latencyMs / errorCode）
    private boolean reachMaxToolLoop;
    private boolean fatalError;

    // 审计字段
    private String traceId;
    private String sessionId;
    private Long userId;
    private String skillCode;
    private String modelCode;

    // token 消耗
    private TokenUsage tokens;              // {prompt, completion, total}

    // 错误字段（统一承载成功/失败）
    private Integer errorCode;              // null 表示成功
    private String errorMessage;

    // 执行元数据
    private long durationMs;
    private long startedAt;
    private long finishedAt;
}

@Data
public class TokenUsage {
    private Integer prompt;
    private Integer completion;
    private Integer total;
}
```

> ⚠️ **P1.5 决策修订（2026-07-23）**：上例 `TokenUsage` 独立值对象**未被 P1 实际实现采用**。
> 实际落地版本（P1.1+）将 token 三字段合并到 `LlmChatResult`，见下方：

```java
// 实际落地的值对象（src/main/java/com/zzdzz/ai/llm/model/LlmChatResult.java）
@Data
@Builder
public class LlmChatResult {
    private String content;
    private String finishReason;
    private List<ToolCall> toolCalls;

    // ---- token 计费字段（合并自 TokenUsage） ----
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;        // 由 promptTokens + completionTokens 派生
}
```

**为什么不拆 `TokenUsage`**：
1. **API 友好**：调用方收到 `LlmChatResult` 时一站式拿到 token，拆开反而繁琐（每次 `result.getTokens().getTotal()` 多一跳）。
2. **审计无缝**：`AuditLog.totalTokens` 计费字段直接对应 `LlmChatResult.totalTokens`，无需中间转换。
3. **改动面小**：5+ 文件（`LlmChatResult` / `RemoteLlmClient` / `AuditLog` / `SkillEngine` / 测试）的扩散重构，无业务收益。
4. **演进路径**：未来如需独立 `UsageMetrics`（如多模型对比计费），P3+ 再拆。当前 P1 阶段合并更轻。

**后续审计/代码审查口径**：以 `LlmChatResult` 三字段为准，原 `TokenUsage` 仅作历史示例保留。

**判定成功规则**：

- `errorCode == null` ⇒ 成功
- `errorCode != null && fatalError == true` ⇒ 系统级失败（前端统一 toast）
- `errorCode != null && reachMaxToolLoop == true` ⇒ 业务成功（仅日志 warn，前端正常渲染 content）

### 2.4 错误码体系（41xx / 42xx / 43xx）

#### 2.4.1 命名空间划分

| 段位 | 范围 | 用途 |
|---|---|---|
| 1xxx | 已存在 | 认证（保留） |
| 2xxx | 已存在 | 业务（**剧本业务校验仍走这里**） |
| 3xxx | 已存在 | 系统（保留） |
| **41xx** | **新增** | AI 配置类异常（启动 / 校验 / 权限拦截） |
| **42xx** | **新增** | AI 外部 IO 异常（LLM / Embedding / RAG IO） |
| **43xx** | **新增** | AI 运行时异常（渲染 / Tool fatal / 触上限） |

> ⚠️ **铁律 13**：4xxx **仅服务于 AI Skill 执行链路**；剧本业务校验仍用 2xxx 业务码，绝不可混用。

#### 2.4.2 41xx 配置异常

| 错误码 | 含义 | 触发场景 | 是否中断 |
|---|---|---|---|
| `4100` | `AI_MODEL_NOT_SUPPORT` | ModelRouter 找不到匹配模型 / 模型不支持必需能力 | **致命中断** |
| `4101` | `AI_SKILL_NOT_FOUND` | `SkillRegistry.load` 未找到 / status≠ACTIVE | **致命中断** |
| `4102` | `AI_TOOL_NOT_IN_WHITELIST` | Tool 白名单拦截（见 Part 4.2） | **回流 LLM** |
| `4103` | `AI_SKILL_DEF_INVALID` | SkillDefinition 校验失败（启 动 / 保存） | **致命中断** |
| `4104` | `AI_TOOL_PERMISSION_DENIED` | Scopes 拦截（见 Part 4.2） | **回流 LLM** |
| `4105` | `AI_TOOL_NOT_FOUND` | 白名单通过但 Tool 未注册（DB 与注解不一致） | **回流 LLM** |

#### 2.4.3 42xx 外部 IO 异常

| 错误码 | 含义 | 触发场景 | 是否中断 / 重试 |
|---|---|---|---|
| `4200` | `AI_LLM_CALL_FAILED` | LLM 调用失败（非 HTTP 4xx/5xx 的本地异常） | **致命中断，可重试** |
| `4201` | `AI_LLM_BAD_REQUEST` | LLM 4xx（参数错误 / 配额 / 鉴权） | **致命中断，**禁止自动重试**** |
| `4202` | `AI_LLM_TIMEOUT_OR_5XX` | LLM 超时或 5xx，重试耗尽后失败 | **致命中断，已重试** |
| `4203` | `AI_EMBEDDING_FAILED` | Embedding 服务失败 | **致命中断** |
| `4204` | `AI_RAG_RETRIEVE_FAILED` | RAG 检索失败 | **仅 warn，不中断** |
| `4205` | `AI_LLM_CONTEXT_OVERFLOW` | Context 渲染后 tokens 仍超 maxContextTokens×0.8 的截断上限 | **致命中断** |

#### 2.4.4 43xx 运行时异常

| 错误码 | 含义 | 触发场景 | 是否中断 |
|---|---|---|---|
| `4300` | `AI_PROMPT_RENDER_FAILED` | ContextBuilder 模板渲染异常（变量缺失 / 语法错） | **致命中断** |
| `4301` | `AI_TOOL_FATAL` | Tool 抛非业务异常（系统异常 / 超时 / NPE） | **致命中断（不回流）** |
| `4302` | `AI_REACH_MAX_TOOL_LOOP` | 触达 `max_tool_loop` | **保留为未来强制报错模式开关**，当前版本不抛 |

#### 2.4.5 错误码注册示例（伪代码）

```java
public enum ResultCode {
    // ... 既有 1xxx / 2xxx / 3xxx ...

    // 41xx - AI 配置
    AI_MODEL_NOT_SUPPORT(4100, "模型不支持必需能力"),
    AI_SKILL_NOT_FOUND(4101, "Skill 不存在或未启用"),
    AI_TOOL_NOT_IN_WHITELIST(4102, "Tool 不在白名单"),
    AI_SKILL_DEF_INVALID(4103, "SkillDefinition 必填配置缺失"),
    AI_TOOL_PERMISSION_DENIED(4104, "Tool 权限不足"),
    AI_TOOL_NOT_FOUND(4105, "Tool 未注册"),

    // 42xx - AI IO
    AI_LLM_CALL_FAILED(4200, "LLM 调用失败"),
    AI_LLM_BAD_REQUEST(4201, "LLM 请求参数错误"),
    AI_LLM_TIMEOUT_OR_5XX(4202, "LLM 超时或服务异常"),
    AI_EMBEDDING_FAILED(4203, "Embedding 服务失败"),
    AI_RAG_RETRIEVE_FAILED(4204, "RAG 检索失败"),
    AI_LLM_CONTEXT_OVERFLOW(4205, "Context 超出模型窗口"),

    // 43xx - AI 运行时
    AI_PROMPT_RENDER_FAILED(4300, "Prompt 渲染失败"),
    AI_TOOL_FATAL(4301, "Tool 致命异常"),
    AI_REACH_MAX_TOOL_LOOP(4302, "触达 max_tool_loop");

    private final int code;
    private final String defaultMessage;
    // getters...
}
```

### 2.5 第 2 章 小结

| 决策 | 结论 |
|---|---|
| Skill 元数据存储 | PG `ai_skill_definition`（JSONB 驱动） |
| Skill 定义校验 | 三大必填：`enable_rag`/`rag_config`、`allow_tool_codes` 非 null、`max_tool_loop` ∈ [1, 20] |
| 状态机 | 9 状态 + FAILED 旁路；触达 max_tool_loop 不进 FAILED |
| 上下文传递 | 显式 `SkillContext` 参数流转，**禁 ThreadLocal** |
| 错误码 | 新增 **41xx 配置 / 42xx IO / 43xx 运行时**，与既有 2xxx 严格隔离 |
| 触达 max_tool_loop | 当前不抛错（warn 日志 + reachMaxToolLoop 标识），4302 预留为未来强制模式开关 |

---

## Part 3 Tool 体系

### 3.1 `@AiTool` 注解与 `AiTool<P, R>` 接口

#### 3.1.1 注解定义

```java
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Component                          // 直接 @Component 也可，但 @AiTool 隐式包含
public @interface AiTool {
    /** 业务唯一编码，匹配 LLM 返回的 function name */
    String code();
    /** 默认展示名（可被 DB 覆盖） */
    String name() default "";
    /** 默认描述（可被 DB 覆盖），用于生成 LLM tool spec */
    String description() default "";
    /** 默认开启 */
    boolean enabled() default true;
    /** 默认 15s 上限 */
    int timeoutSeconds() default 15;
    /** 调用者需拥有的 scope 集合（AND 语义） */
    String[] scopes() default {};
}
```

#### 3.1.2 顶层接口 `AiTool<P, R>`

```java
public interface AiTool<P, R> {
    /** 执行主体；P 由 JSON 反序列化得到（自动忽略 schema 未定义字段） */
    R execute(P params) throws ToolBizException, Exception;

    /** 类对象，供反射生成 parameters_schema */
    default Class<P> paramsType() {
        // 反射推断：取实现类的第一个泛型
        return (Class<P>) ((ParameterizedType) getClass().getGenericInterfaces()[0])
                .getActualTypeArguments()[0];
    }
}
```

#### 3.1.3 示例 Tool：`NovelOutlineWriterTool`

```java
@AiTool(
    code = "novel.outline.write",
    name = "生成小说大纲片段",
    description = "基于大纲主题与已有片段，生成下一段落。",
    timeoutSeconds = 30,
    scopes = { "novel:write" }
)
public class NovelOutlineWriterTool implements AiTool<OutlineWriteParams, OutlineWriteResult> {

    @Override
    public OutlineWriteResult execute(OutlineWriteParams p) throws ToolBizException {
        if (StrUtil.isBlank(p.getTopic())) {
            throw new ToolBizException(2401, "topic 必填");  // 业务异常，回流 LLM
        }
        // ... 不发起 LLM 调用（**铁律 3**）
        return new OutlineWriteResult(...);
    }
}
```

#### 3.1.4 Tool 异常模型

```java
/** 业务异常：ToolDispatcher 捕获后回流 LLM 作为 tool result */
public class ToolBizException extends Exception {
    private final int code;       // 推荐 2xxx 业务码（注意与 4xxx AI 码隔离）
    public ToolBizException(int code, String msg) { super(msg); this.code = code; }
    public int getCode() { return code; }
}

/** 致命异常：ToolDispatcher 不回流，触发 4301 */
public class ToolFatalException extends RuntimeException { /* 不带 code */ }
```

> ⚠️ **铁律 3**：Tool 绝对禁止发起 LLM 调用。Tool 是**纯计算原子单元**，违反此约定将破坏 Skill 状态机与拦截语义。

### 3.2 ToolResult 标准与错误模型

```java
@Data
public class ToolResult {
    private String toolCallId;        // 与 request tool_call.id 对应
    private String code;              // tool code
    private boolean success;
    private Integer errorCode;        // 失败时填，回流 LLM 后 LLM 可决策重试
    private String errorMessage;
    private Object data;              // 成功时填，反射为 LLM content
    private long latencyMs;

    public static ToolResult ok(String toolCallId, String code, Object data, long latencyMs) { ... }
    public static ToolResult fail(String toolCallId, String code, int errCode, String msg, long latencyMs) { ... }

    /** 回流 LLM 的 content 文本（OpenAI 兼容） */
    public String toLlmContent() {
        if (success) return JSON.toJSONString(Map.of("success", true, "data", data));
        return JSON.toJSONString(Map.of("success", false, "code", errorCode, "message", errorMessage));
    }
}
```

### 3.3 DB 覆盖反射同步策略

#### 3.3.1 `ai_tool_definition` 表 DDL

```sql
CREATE TABLE ai_tool_definition (
    id                BIGSERIAL PRIMARY KEY,
    code              VARCHAR(128) NOT NULL UNIQUE,
    name              VARCHAR(128) NOT NULL,
    description       TEXT         NOT NULL,
    parameters_schema JSONB        NOT NULL,         -- 由反射生成的 JSON Schema，DB 镜像
    enabled           BOOLEAN      NOT NULL DEFAULT TRUE,
    scopes            JSONB        NOT NULL DEFAULT '[]'::jsonb,   -- varchar[]
    timeout_seconds   INT          NOT NULL DEFAULT 15,
    version           INT          NOT NULL DEFAULT 1,            -- 对应反射侧版本（接口签名 hash）
    status            VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),

    CONSTRAINT ai_tool_status_chk CHECK (status IN ('ACTIVE','DISABLED'))
);

CREATE INDEX idx_ai_tool_status_code ON ai_tool_definition(status, code);
COMMENT ON TABLE ai_tool_definition IS 'AI Tool 元数据表 - 见 docs/plans/2026-07-22-ai-framework-design.md Part 3';
```

#### 3.3.2 启动同步策略

**核心约定**：

- `parameters_schema` **以 Java 反射为准**（类型安全，自动生成 JSON Schema 含 `$schema / type / properties / required / additionalProperties=false`）
- `name / description / scopes / enabled` **DB 优先级高于注解**（运营可热调）
- DB 仅做存储镜像，启动期一次性同步

**同步伪代码**：

```java
@Component
public class ToolRegistryInitializer implements ApplicationRunner {
    private final ToolAnnotationScanner scanner;       // 扫 @AiTool
    private final ToolDefinitionDao dao;

    @Override
    public void run(ApplicationArguments args) {
        for (ToolMetaAnnotation meta : scanner.scanAll()) {
            ToolDefinitionPO dbRow = dao.findByCode(meta.code);
            if (dbRow == null) {
                dao.insert(ToolDefinitionPO.fromAnnotation(meta, generateSchema(meta)));
            } else {
                int reflectedVersion = computeVersionHash(meta);   // 接口签名 SHA-256 前 8 字节
                if (dbRow.getVersion() < reflectedVersion) {
                    dao.updateSchema(dbRow.getCode(), generateSchema(meta), reflectedVersion);
                    // **不覆盖** name / description / scopes / enabled
                }
                if (dbRow.getStatus() == DISABLED) continue;       // 禁用者不挂载
            }
        }
        // 校验：DB 中存在但注解中不存在的 code → 标记待清理（不阻塞启动，仅 warn）
        warnDeprecatedToolCodes(dao.findAllCodes(), scanner.findAllCodes());
    }
}
```

#### 3.3.3 同步规则表

| 场景 | 注解状态 | DB 状态 | 同步后结果 |
|---|---|---|---|
| 全新 Tool | 新增 | 不存在 | INSERT 全字段 |
| 仅 DB 元数据改了 | — | version=注解 version | **不动 DB**（启动时已拉 DB 覆盖注解） |
| 注解反射版更新 | version=N+1 | version=N | 仅更新 `parameters_schema` + `version`，**保留 DB 的 name/description/scopes/enabled** |
| DB 禁用 | — | status=DISABLED | 不挂载，ToolDispatcher 收到此 code 视为 4105 |
| 注解改名 | code=X | DB.code=X | 视为全新 Tool（INSERT） |

### 3.4 JSON Schema 自动生成

由 `JsonSchemaGenerator` 工具完成（基于反射 + Jackson）：

```jsonc
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "type": "object",
  "properties": {
    "topic": { "type": "string", "description": "大纲主题" },
    "previousChunk": { "type": "string", "minLength": 0 },
    "maxLength": { "type": "integer", "minimum": 100, "maximum": 2000, "default": 500 }
  },
  "required": ["topic"],
  "additionalProperties": false
}
```

**规范**：

- 默认开启 `additionalProperties: false`
- 对 LLM 返回的 tool_call.arguments 反序列化时，**静默丢弃 schema 未定义字段**（不抛错）
- 复杂类型（嵌套对象 / 数组 / enum）走 Jackson 注解 + 自定义规则

### 3.5 ToolDispatcher 三层拦截

```java
@Component
public class ToolDispatcher {
    private final ToolRegistry registry;
    private final UserScopeResolver scopeResolver;

    public List<ToolResult> dispatchAll(List<ToolCall> calls, List<String> allowToolCodes, SkillContext ctx) {
        List<ToolResult> out = new ArrayList<>();
        for (ToolCall call : calls) {
            out.add(dispatchOne(call, allowToolCodes, ctx));
        }
        return out;
    }

    private ToolResult dispatchOne(ToolCall call, List<String> allowToolCodes, SkillContext ctx) {
        long t0 = System.currentTimeMillis();

        // [A] 白名单校验（拦截顺序铁律 - 见 Part 4.2）
        if (!allowToolCodes.contains(call.code())) {
            structuredLog.warn("tool.whitelist.miss", Map.of(
                "traceId", ctx.getTraceId(),
                "skillCode", ctx.getSkill().getCode(),
                "toolCode", call.code()));
            return ToolResult.fail(call.id(), call.code(), 4102,
                "Tool 不在白名单", System.currentTimeMillis() - t0);
        }

        ToolMeta meta = registry.lookup(call.code());
        if (meta == null) {
            return ToolResult.fail(call.id(), call.code(), 4105,
                "Tool 未注册或已禁用", System.currentTimeMillis() - t0);
        }

        // [B] Scopes 校验（AND 语义，Part 4.3）
        Set<String> userScopes = scopeResolver.resolve(ctx);
        if (!userScopes.containsAll(meta.getScopes())) {
            structuredLog.warn("tool.scope.deny", Map.of(...));
            return ToolResult.fail(call.id(), call.code(), 4104,
                "Tool 权限不足", System.currentTimeMillis() - t0);
        }

        // [C] 超时控制 + 执行
        ExecutorService pool = Executors.newSingleThreadExecutor();
        Future<Object> future = pool.submit(() -> {
            Object params = JsonUtil.toBean(call.arguments(), meta.getParamsType());
            return meta.getBean().execute(params);
        });
        try {
            Object data = future.get(meta.getTimeoutSeconds(), TimeUnit.SECONDS);
            return ToolResult.ok(call.id(), call.code(), data, System.currentTimeMillis() - t0);
        } catch (TimeoutException e) {
            future.cancel(true);
            log.error("[tool-fatal] timeout code={} timeoutSec={}", call.code(), meta.getTimeoutSeconds());
            throw new ToolFatalException("Tool 执行超时");      // → 4301
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof ToolBizException biz) {
                // 业务异常回流
                return ToolResult.fail(call.id(), call.code(), biz.getCode(), biz.getMessage(),
                                       System.currentTimeMillis() - t0);
            }
            log.error("[tool-fatal] code={}", call.code(), cause);
            throw new ToolFatalException("Tool 系统异常");        // → 4301
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ToolFatalException("Tool 执行被中断");
        } finally {
            pool.shutdownNow();
        }
    }
}
```

**拦截顺序铁律**（见 Part 4.2）：**白名单 → scopes → 超时 → 执行**。颠倒会出现"信息泄露"——比如某 Tool 因 scope 被拒，原本不该让 LLM 知道它存在；若先校验 scope 再校验白名单，错误消息可能暴露白名单内容。

### 3.6 第 3 章 小结

| 决策 | 结论 |
|---|---|
| Tool 元数据 | 注解 + DB 双源，启动期同步 |
| 参数 schema | **以反射为准**（类型安全），DB 镜像 |
| 元数据优先级 | **DB 优于注解**（`name/description/scopes/enabled` 热调） |
| 业务异常 | `ToolBizException` → 回流 LLM（不中断） |
| 致命异常 | 系统异常 / 超时 → `4301` 中断 |
| JSON Schema | `additionalProperties: false`，反序列化静默丢弃多余字段 |
| 默认超时 | 15s（可被 DB 或 `@AiTool(timeoutSeconds=...)` 覆盖） |
| 熔断 | 第一版默认关闭，预留开关 |

---

## Part 4 Tool 白名单与权限规则

### 4.1 两层权限模型

| 层 | 配置位置 | 检查时机 | 失败码 |
|---|---|---|---|
| **L1 Skill 白名单** | `SkillDefinition.allowToolCodes` | Skill 启动 + Tool Dispatcher | 4102 |
| **L2 Tool Scopes** | `@AiTool(scopes=...)` / DB 覆盖 | Tool Dispatcher（白名单通过后） | 4104 |

**目的区分**：

- **L1 治理**：Skill 定义者声明"本 Skill 可调用哪些 Tool"，运营可热改
- **L2 授权**：调用者（用户）必须拥有 Tool 声明的 scope，按 RBAC 角色派生

### 4.2 拦截顺序铁律

**`白名单 → scopes`，颠倒会出现信息泄露。**

```java
// ✓ 正确顺序
[A] toolCall.code ∈ skill.allowToolCodes   ── 不通过 → 4102（仅展示"不在白名单"）
[B] user.scopes ⊇ tool.scopes              ── 不通过 → 4104（仅展示"权限不足"）

// ✗ 颠倒会造成：scope 不足时若 tool 存在但未在白名单，仍可能让 LLM 推断存在性
```

> ⚠️ **铁律 7**：拦截顺序 = 白名单在前 → scopes 在后。`4102` 与 `4104` 的错误消息**严禁互相泄露对方配置**。

### 4.3 Scopes 落地策略（v1 硬编码 + 未来扩展）

#### 4.3.1 v1 实现：`HardCodeUserScopeResolver`

```java
public interface UserScopeResolver {
    Set<String> resolve(SkillContext ctx);
}

@Component
@Primary   // 未来 DbUserScopeResolver 上线时切换条件
public class HardCodeUserScopeResolver implements UserScopeResolver {
    @Override
    public Set<String> resolve(SkillContext ctx) {
        List<String> roles = ctx.getRoles();          // 来自 SkillRequest
        Set<String> scopes = new HashSet<>();
        if (roles.contains("ADMIN")) {
            scopes.add("novel:read"); scopes.add("novel:write");
            scopes.add("ai:run"); scopes.add("ai:admin");
        } else {
            scopes.add("novel:read"); scopes.add("ai:run");
        }
        return scopes;
    }
}
```

#### 4.3.2 常量集中管理

```java
public final class AiScopeConstant {
    public static final String NOVEL_READ   = "novel:read";
    public static final String NOVEL_WRITE  = "novel:write";
    public static final String AI_RUN       = "ai:run";
    public static final String AI_ADMIN     = "ai:admin";
    public static final String WILDCARD     = "*";

    private AiScopeConstant() {}
}
```

#### 4.3.3 v2 扩展预留：`sys_tool_role_scope`（**不实现，仅接口预留**）

```sql
-- 仅文档占位，**不在 v1 创建**
CREATE TABLE IF NOT EXISTS sys_tool_role_scope (
    role_code   VARCHAR(64)  NOT NULL,
    scope_code  VARCHAR(64)  NOT NULL,
    PRIMARY KEY (role_code, scope_code)
);
```

#### 4.3.4 scope 校验语义

| 策略 | 取值 | 适用范围 |
|---|---|---|
| **AND（v1 固定）** | 用户必须拥有 Tool 声明的**全部** scope | 全部 Skill |
| OR | 用户拥有任一即放行 | **v2 reserved** |

> ⚠️ **铁律 8**：v1 scope 校验固定 **AND**（全部拥有），未来可加 OR 开关但**默认必须 AND**。

### 4.4 `*` 通配规则

| 位置 | 是否允许 `*` | 行为 |
|---|---|---|
| **用户 scope 集合** | ✅ 允许 | `*` 视作"拥有所有 scope" |
| **Tool 配置（`@AiTool(scopes=...)` / DB `scopes` 字段）** | ❌ **禁止** | 工具侧显式声明，禁止通配 |

> ⚠️ **铁律 9**：`*` 通配**仅用户侧**有效。Tool 配置声明 `*` 视为配置错误（启动 fail-fast）。

### 4.5 与既有 RBAC 的边界

| 维度 | HTTP 接口 | Tool 调用 |
|---|---|---|
| 鉴权机制 | `@RequiresPermission` AOP | scopes（AND） |
| 配置位置 | `sys_permission` 表（已存在） | `@AiTool(scopes=...)` / DB |
| 拦截器 | `AdminAuthInterceptor` 等 | `ToolDispatcher` |
| 错误码 | 1xxx / 2xxx | 4xxx |
| 错误消息粒度 | URL + 权限点 | tool code + scope 列表（脱敏） |

**互不冲突**：HTTP 鉴权拦截"能不能访问 AI 接口"，Tool 鉴权拦截"AI 模型能不能为我执行这个原子操作"。两者串联，前一道拦截未通过，Tool 根本不进入调度。

### 4.6 第 4 章 小结

| 决策 | 结论 |
|---|---|
| 权限模型 | 两层：Skill 白名单（L1） + Tool Scopes（L2） |
| 拦截顺序 | 白名单 → scopes（铁律） |
| scope 校验 | v1 固定 AND |
| `*` 通配 | 仅用户侧 |
| Scopes 来源 | v1 硬编码（按角色派生）；v2 预留 DB 扩展 |
| 错误消息 | 严格脱敏，禁止泄露对方配置 |

---

## Part 5 SkillContext 上下文协议

### 5.1 SkillRequest 契约（最终重列）

```java
@Data
public class SkillRequest {
    private String skillCode;               // 必填，匹配 ai_skill_definition.code
    private String userInput;               // 必填，注入 ${user_input}
    private Map<String, Object> inputs;     // 必填可空，注入 ${inputs.key}（**不扁平化**）
    private String sessionId;               // 必填，关联 Redis 会话
    private List<Message> history;          // 调用方注入；**Skill 不主动拉取**
    private Long userId;
    private String userType;                // ADMIN / CLIENT
    private List<String> roles;             // ADMIN / CLIENT
}
```

> **设计要点**：Skill **不管理 session 持久化**。历史消息由调用方（HTTP Controller / 网关）从 Redis 拉取后注入，避免 Skill 与基础设施耦合。

### 5.2 Message 模型（对齐 OpenAI 兼容协议）

```java
@Data
public class Message {
    public enum Role { SYSTEM, USER, ASSISTANT, TOOL }

    private Role role;
    private String content;                // tool 角色时为 JSON 字符串（ToolResult.toLlmContent()）
    private String name;                   // 可选，对齐 OpenAI
    private String toolCallId;             // role=TOOL 时必填
    private List<ToolCall> toolCalls;      // role=ASSISTANT 时携带
    private Long timestamp;

    public static Message system(String content) { return new Message(Role.SYSTEM, content); }
    public static Message user(String content)   { return new Message(Role.USER, content); }
    public static Message tool(String toolCallId, String content) {
        Message m = new Message(Role.TOOL, content);
        m.setToolCallId(toolCallId);
        return m;
    }
}

@Data
public class ToolCall {
    private String id;                     // 必填，全局唯一
    private String code;                   // 业务 code（function name）
    private String arguments;              // JSON 字符串
}
```

**强制性约束**：

- `role=TOOL` 必须成对带 `toolCallId`（与 ASSISTANT 消息中的 `toolCalls[].id` 对应）
- ASSISTANT 携带 `toolCalls` 时，可能 `content` 为空（仅含工具调用，无文字）
- `content` 字段始终是字符串（避免 Jackson 多态问题）

### 5.3 模板渲染规范与红线

#### 5.3.1 支持的模板指令

| 语法 | 含义 | 示例 |
|---|---|---|
| `${varName}` | 简单变量替换 | `${user_input}` |
| `${varName:default=xxx}` | 当变量为 null / 空字符串时使用默认值 | `${outline:default=无}` |
| `${varName:maxLen=500}` | 当变量超长时截断到 500 字符（按 Unicode 码点） | `${user_input:maxLen=2000}` |
| `${varName:maxLen=500:default=无}` | 同时使用（顺序固定） | `${topic:default=未指定:maxLen=500}` |

#### 5.3.2 红线

> ⚠️ **铁律 10**：模板仅允许 `maxLen` 与 `default` 两个指令。**禁止** `if/for/foreach/assign/with`，任何循环 / 条件 / 业务筛选必须在 Java 侧 ContextBuilder 中完成。

#### 5.3.3 内置变量（自动注入）

| 变量名 | 来源 | 备注 |
|---|---|---|
| `${user_input}` | `SkillRequest.userInput` | 顶部自动注入 |
| `${inputs.key}` | `SkillRequest.inputs`（Map） | **不扁平化**，必须 `inputs.topic` 形式访问 |
| `${rag_chunks}` | `RagService.retrieve` 结果 | 受 `rag_config.auto_format_chunk` 控制 |
| `${history}` | `SkillRequest.history`（自动格式化为对话轮） | 若为空则为空字符串 |
| `${now}` | `LocalDateTime.now()` 格式化为 `yyyy-MM-dd HH:mm:ss` | 注入时间感知 |
| `${user_nickname}` | `UserContext.getNickname()` 或默认 "用户" | 可注入用户称呼 |

#### 5.3.4 `RagChunk` 模型与自动格式化

```java
@Data
public class RagChunk {
    private String id;
    private String content;
    private double score;               // 0~1
    private Map<String, Object> metadata;
}
```

`auto_format_chunk=true` 时注入效果：

```
[1] (score=0.892) {"docType":"outline","lang":"zh"}
咕噜坐在窗台，尾巴一卷一卷，看着李四在厨房里手忙脚乱地煮面……
李四皱眉看着锅里的面条，发出一声叹息：「明天开会要用，恐怕来不及了。」

[2] (score=0.751) {"docType":"outline","lang":"zh"}
我看着李四，心情暗自思考：要不把面条的命运改写成剧本……
```

### 5.4 ContextBuilder 边界与截断策略

#### 5.4.1 边界

> ⚠️ **铁律 11**：`ContextBuilder` 仅做两件事——**模板渲染 + Message 组装**。**不实现任何业务筛选**（如"过滤敏感词"、"内容审查"由专门 Tool 处理）。

#### 5.4.2 截断触发

```java
public List<Message> build(SkillRequest req, SkillDefinition skill, SkillContext ctx) {
    Map<String, Object> vars = new HashMap<>();
    vars.put("user_input", req.getUserInput());
    vars.putAll(ctx.getVars());                    // 包含 rag_chunks / history / now ...

    // 1) system_prompt 渲染
    String sysContent = templateRender(skill.getSystemPrompt(), vars, skill.getCode());
    List<Message> messages = new ArrayList<>();
    messages.add(Message.system(sysContent));

    // 2) history 注入（已格式化为轮次）
    if (req.getHistory() != null && !req.getHistory().isEmpty()) {
        messages.addAll(req.getHistory());
    }

    // 3) user 消息（最后一次 user_input）
    messages.add(Message.user(req.getUserInput()));

    // 4) tokens 估算 + 截断
    int estimated = tokenEstimator.estimate(messages, skill.getModelConstraint());
    int threshold = (int) (model.getMaxContextTokens() * 0.8);
    if (estimated > threshold) {
        messages = truncate(messages, threshold);   // 见 5.4.3
    }

    // 5) 再校验：仍超 limit → 抛 4205
    int finalEstimated = tokenEstimator.estimate(messages, skill.getModelConstraint());
    if (finalEstimated > model.getMaxContextTokens()) {
        throw new BizException(ResultCode.AI_LLM_CONTEXT_OVERFLOW,
            "Context 超出模型最大窗口，已尽力截断");
    }
    return messages;
}
```

#### 5.4.3 截断算法（保留策略）

```
步骤:
1. 必保留 ① system 消息 + ② 最近 5 轮 user/assistant 对话 + ③ 当前 user 输入
2. 中间历史 → 摘要压缩为单条 system 消息：
   "Earlier context summary: <占位文本>"
3. 摘要后再次估算 → 若仍 > maxContextTokens × 0.8 → 抛 4205
```

**红线**：

- **永不**丢弃 system 消息（system_prompt 含核心约束）
- **永不**丢弃当前 user 输入
- **永不**丢弃最近 5 轮对话

> ⚠️ **铁律 12（Dry-run 预校验）**：`SkillDefinition` 保存前执行 Dry-run，用 Mock 数据（占位符）渲染模板，**禁止使用真实业务数据**进入预渲染。

### 5.5 ContextBuilder 关键骨架

```java
@Component
public class ContextBuilder {
    private final TemplateRenderer renderer;     // 见 5.5.1
    private final TokenEstimator estimator;       // 字符数 / 4 粗估（v1）

    public List<Message> build(SkillRequest req, SkillDefinition skill, SkillContext ctx) { /* ... */ }

    /** Dry-run：仅检测模板是否能渲染成功，不发起 LLM 调用 */
    public void dryRun(SkillDefinition skill) {
        Map<String, Object> mockVars = Map.of(
            "user_input", "MOCK_USER_INPUT",
            "rag_chunks", "MOCK_RAG_CHUNK",
            "history", "MOCK_HISTORY",
            "now", "MOCK_NOW",
            "user_nickname", "MOCK_USER",
            "inputs", Map.of("topic", "MOCK_TOPIC")
        );
        renderer.render(skill.getSystemPrompt(), mockVars);   // 异常 → 抛 4300
    }
}
```

#### 5.5.1 模板渲染实现摘要

```java
public class TemplateRenderer {
    private static final Pattern P = Pattern.compile("\\$\\{([^}]+)\\}");

    public String render(String tmpl, Map<String, Object> vars) {
        Matcher m = P.matcher(tmpl);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String expr = m.group(1);
            String[] parts = expr.split(":");
            String varName = parts[0];
            String defaultVal = null;
            int maxLen = -1;
            for (int i = 1; i < parts.length; i++) {
                if (parts[i].startsWith("default=")) defaultVal = parts[i].substring(8);
                else if (parts[i].startsWith("maxLen=")) maxLen = Integer.parseInt(parts[i].substring(7));
                // **不支持其他指令**
            }
            Object val = resolveVar(varName, vars);
            String text = val == null ? (defaultVal != null ? defaultVal : "") : val.toString();
            if (maxLen > 0 && text.codePointCount(0, text.length()) > maxLen) {
                text = text.substring(0, text.offsetByCodePoints(0, maxLen)) + "...";
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(text));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}
```

### 5.6 Dry-run 预校验

**触发时机**：

- `ai_skill_definition` 记录的 INSERT / UPDATE
- 调用 `SkillAdminController.upsert` 验证成功后再次 `ContextBuilder.dryRun(skill)` —— 失败回滚事务

**预校验范围**：

- 模板语法合法（变量存在 / 不含禁指令）
- `enable_rag` + `rag_config` 一致性（已在 `SkillDefinition.validate()`）
- `allow_tool_codes` 全部存在于 `ai_tool_definition`（**v1 软校验：warn；v2 可改硬校验**）

### 5.7 第 5 章 小结

| 决策 | 结论 |
|---|---|
| Session 持久化 | Skill **不持有**，由调用方负责 |
| Message 模型 | 对齐 OpenAI 协议，role=tool 必须带 toolCallId |
| 模板指令 | **仅 `maxLen` + `default`**；禁止循环/条件 |
| 内置变量 | `user_input` / `inputs.*` / `rag_chunks` / `history` / `now` / `user_nickname` |
| RAG 格式化 | 受 `rag_config.auto_format_chunk` 控制 |
| ContextBuilder 边界 | **仅渲染 + 组装**，不实现业务筛选 |
| 截断触发 | `tokens > maxContextTokens × 0.8`；保留 system + 最近 5 轮 + 当前 user |
| 截断后仍溢出 | 抛 `4205` |
| Dry-run | 用 Mock 占位变量，**禁止真实业务数据** |

---

## Part 6 RAG 完整模块

### 6.1 双模式严格隔离

RAG 在本框架中存在**两种调用入口**，共享同一份实现：

| 模式 | 触发位置 | 数据流向 | 用例 |
|---|---|---|---|
| **前置 RAG** | Skill 启动时自动执行 | `RagService.retrieve()` → `ctx.vars["rag_chunks"]` → 模板渲染 | 大纲 / 续写等需要长程背景 |
| **工具型 RAG** | LLM Function Call 触发 | `KnowledgeRetrieveTool.execute()` → 单条 tool result 回流 | 模型决策"需要再查"的细粒度场景 |

**关键约束**：

- 两种模式共享 `RagService` 主体实现 + `VectorStore` 实现（单一存储）
- **入口分离**：前置 RAG 在 SkillEngine 调度时触发；工具型 RAG 通过 `@AiTool` 走 ToolDispatcher
- 共享 `pgvector` 表 `ai_knowledge_chunk`
- **禁止在前置 RAG 中调用工具型 RAG**（防止循环调用）

```java
// 前置 RAG 入口（Skill 侧封装）
@Service
public class RagService {
    @Autowired
    private VectorStore vectorStore;
    @Autowired
    private EmbeddingClient embeddingClient;

    public RagResult retrieve(RagQuery q) {
        float[] qVec = embeddingClient.embed(List.of(q.getQuery())).get(0);
        List<RagChunk> chunks = vectorStore.search(q.getCollection(), qVec,
            q.getTopK(), q.getThreshold(), q.getFilter());
        return new RagResult(chunks, q.getAutoFormatChunk(), q.getMaxChunkChars());
    }
}

// 工具型 RAG 入口（Tool 侧封装）
@AiTool(code="knowledge.retrieve", name="知识库检索",
        description="按查询字符串检索知识库片段。", scopes={"ai:run"})
public class KnowledgeRetrieveTool implements AiTool<KnowledgeRetrieveParams, KnowledgeRetrieveResult> {
    @Autowired private RagService ragService;
    @Autowired private EmbeddingClient embeddingClient;

    @Override
    public KnowledgeRetrieveResult execute(KnowledgeRetrieveParams p) {
        // ⚠️ **铁律 3 提示**：此处 Tool "再次发起 embedding 调用" 是允许的（不含 LLM 调用），
        // 但须计入 Tool 超时；此模式不可与 前置 RAG 嵌套循环
        RagResult r = ragService.retrieve(RagQuery.of(p.getCollection(), p.getQuery(),
            p.getTopK(), p.getThreshold(), p.getFilter(), false, 1500));
        return new KnowledgeRetrieveResult(r.getChunks());
    }
}
```

### 6.2 RagService 与 RAG 配置结构

#### 6.2.1 `RagQuery` / `RagResult` 骨架

```java
@Data
@Builder
public class RagQuery {
    private String collection;          // 必填
    private String query;               // 必填，向量化输入
    private int topK;                   // 1~50
    private double threshold;           // 0~1
    private Map<String, Object> filter; // 可选 metadata 过滤
    private boolean autoFormatChunk;
    private int maxChunkChars;

    public static RagQuery from(RagConfig cfg, SkillRequest req) {
        return RagQuery.builder()
            .collection(cfg.getCollection())
            .query(req.getUserInput())            // v1 默认 userInput；v2 可改 cfg.queryTemplate
            .topK(cfg.getTopK())
            .threshold(cfg.getThreshold())
            .filter(cfg.getFilter())
            .autoFormatChunk(Boolean.TRUE.equals(cfg.getAutoFormatChunk()))
            .maxChunkChars(cfg.getMaxChunkChars() != null ? cfg.getMaxChunkChars() : 1500)
            .build();
    }
}

@Data
public class RagResult {
    private List<RagChunk> chunks;
    /** 已格式化为模板可直接插入的字符串（或留空由模板自行处理） */
    public String formatForPrompt() {
        if (chunks == null || chunks.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            RagChunk c = chunks.get(i);
            sb.append('[').append(i + 1).append("] (score=")
              .append(String.format("%.3f", c.getScore())).append(") ")
              .append(JSON.toJSONString(c.getMetadata()))
              .append('\n').append(c.getContent()).append("\n\n");
        }
        return sb.toString();
    }
}
```

#### 6.2.2 RAG 配置结构（嵌入 SkillDefinition JSONB）

见 Part 2.1.3，此处回顾：

```jsonc
{
  "collection": "novel_outline_v1",
  "topK": 5,
  "threshold": 0.65,
  "filter": { "docType": "outline", "lang": "zh" },
  "auto_format_chunk": true,
  "max_chunk_chars": 1500
}
```

### 6.3 Chunker 段落优先策略

#### 6.3.1 接口与实现

```java
public interface Chunker {
    List<String> chunk(String docId, String content, ChunkerConfig cfg);
}
```

#### 6.3.2 三种实现（v1 选 Paragraph，v2 预留 Semantic）

| 实现 | 切分单位 | 适用 | 复杂度 |
|---|---|---|---|
| **ParagraphChunker (v1 默认)** | 按 `\n\n` 切分段落，每段 200~800 字符，最优 500 | 大纲 / 章节正文 | O(n) |
| FixedSizeChunker (fallback) | 固定 N 字符 + N 字符 overlap | 纯散文 | O(n) |
| SemanticChunker (**v2 reserved**) | 句子级 + 嵌入相似度聚类 | 高度语境相关 | O(n²) |

#### 6.3.3 ParagraphChunker 关键策略

```
1. 按双换行 (\n\n) 切分为原始段落
2. 段落 < 200 字符 → 与下一段合并
3. 段落 > 800 字符 → 按句号 / 问号 / 感叹号切分
4. 切分后超过 800 → 强制等分（最后一段可短）
5. 输出 chunks 列表，每条 chunk 含 doc_id / chunk_index / content
```

#### 6.3.4 ChunkerConfig

```java
@Data
public class ChunkerConfig {
    private String strategy;        // "PARAGRAPH" / "FIXED_SIZE" / "SEMANTIC"
    private Integer minChunkSize;   // 默认 200
    private Integer maxChunkSize;   // 默认 800
    private Integer optimalSize;    // 默认 500
    private Integer overlap;        // 仅 FIXED_SIZE，默认 80
}
```

### 6.4 EmbeddingClient + Redis 向量缓存

#### 6.4.1 接口设计

```java
public interface EmbeddingClient {
    /** 批量向量化；空集合返回空列表 */
    List<float[]> embed(List<String> texts);

    /** 模型维度（768 / 1024 / 1536 / 3072 等），用于建表时维度校验 */
    int getDimension();

    /** 模型代码，便于缓存 key 区分 */
    String getModelCode();
}
```

#### 6.4.2 Redis 向量缓存

**目的**：避免重复 embedding 完全相同文本，节省 token 成本与延迟。

```java
@Component
public class RedisCachedEmbeddingClient implements EmbeddingClient {
    @Autowired private RemoteEmbeddingClient remote;
    @Autowired private StringRedisTemplate redis;

    public List<float[]> embed(List<String> texts) {
        List<float[]> out = new ArrayList<>(texts.size());
        List<String> missList = new ArrayList<>();
        List<Integer> missIdx = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            String key = "emb:" + getModelCode() + ":" + sha256(texts.get(i));
            byte[] cached = redis.get((key).getBytes());
            if (cached != null) {
                out.add(deserialize(cached));
            } else {
                missList.add(texts.get(i));
                missIdx.add(i);
                out.add(null);  // 占位
            }
        }
        if (!missList.isEmpty()) {
            List<float[]> fresh = remote.embed(missList);
            for (int j = 0; j < missIdx.size(); j++) {
                int idx = missIdx.get(j);
                float[] vec = fresh.get(j);
                out.set(idx, vec);
                String key = "emb:" + getModelCode() + ":" + sha256(texts.get(idx));
                redis.opsForValue().set(key, serialize(vec), Duration.ofDays(30));
            }
        }
        return out;
    }
}
```

**缓存键格式**：`emb:{modelCode}:{sha256(text)}`
**TTL**：30 天
**失效策略**：文档级 `delete` 时主动失效关联键（v1 仅按 collection 删，不逐文本失效）

### 6.5 pgvector + HNSW VectorStore

#### 6.5.1 扩展依赖

> **pom.xml 需新增**：
>
> ```xml
> <dependency>
>     <groupId>org.postgresql</groupId>
>     <artifactId>postgresql</artifactId>
>     <version>42.7.4</version>  <!-- pgvector 兼容 ≥ 42.5.0 -->
> </dependency>
> ```
>
> `pgvector` 扩展在 PostgreSQL 服务端**启用**：
>
> ```sql
> CREATE EXTENSION IF NOT EXISTS vector;
> ```
>
> 启用命令由 DBA 在目标库执行，**应用代码不负责**。

#### 6.5.2 `ai_knowledge_chunk` 表 DDL

```sql
CREATE TABLE ai_knowledge_chunk (
    id          BIGSERIAL PRIMARY KEY,
    collection  VARCHAR(64)  NOT NULL,                  -- 业务集合名，对应 RagConfig.collection
    doc_id      VARCHAR(64)  NOT NULL,                  -- 文档 ID（一个文档切多块）
    chunk_index INT          NOT NULL,                  -- 文档内块序号（0 起）
    content     TEXT         NOT NULL,
    embedding   vector(N)    NOT NULL,                  -- N = EmbeddingClient.getDimension()，如 1536
    metadata    JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    deleted     BOOLEAN      NOT NULL DEFAULT FALSE,     -- 软删（v1）

    CONSTRAINT ai_kc_unique UNIQUE (collection, doc_id, chunk_index)
);

-- HNSW 索引（cosine 相似度）
CREATE INDEX idx_ai_kc_embedding_hnsw
    ON ai_knowledge_chunk
    USING hnsw (embedding vector_cosine_ops)
    WITH (m = 16, ef_construction = 64);

-- 业务查询索引
CREATE INDEX idx_ai_kc_collection_deleted ON ai_knowledge_chunk(collection, deleted);

COMMENT ON TABLE ai_knowledge_chunk IS 'AI 知识库向量表 - 见 docs/plans/2026-07-22-ai-framework-design.md Part 6';
```

> ⚠️ **关键**：N 由 `EmbeddingClient.getDimension()` 决定，首块数据写入前必须**确定维度并建表**。模型切换导致维度不一致时，应用层报错（避免重建索引）。

#### 6.5.3 `VectorStore` 接口与 PgVectorStore 实现

```java
public interface VectorStore {
    void upsert(String collection, String docId, List<ChunkWithVec> chunks);
    List<RagChunk> search(String collection, float[] queryVec,
                          int topK, double threshold, Map<String, Object> filter);
    void deleteByDocId(String docId);
}

@Data
public class ChunkWithVec {
    private int chunkIndex;
    private String content;
    private float[] embedding;
    private Map<String, Object> metadata;
}
```

**PgVectorStore 关键 SQL**（MyBatis-Plus mapper.xml 形式）：

```xml
<!-- upsert -->
<insert id="upsertBatch">
    INSERT INTO ai_knowledge_chunk (collection, doc_id, chunk_index, content, embedding, metadata)
    VALUES
    <foreach collection="list" item="c" separator=",">
        (#{c.collection}, #{c.docId}, #{c.chunkIndex}, #{c.content},
         #{c.embedding, jdbcType=OTHER, typeHandler=AiVectorTypeHandler},
         #{c.metadata, jdbcType=OTHER}::jsonb)
    </foreach>
    ON CONFLICT (collection, doc_id, chunk_index) DO UPDATE
    SET content = EXCLUDED.content,
        embedding = EXCLUDED.embedding,
        metadata = EXCLUDED.metadata,
        updated_at = NOW()
</insert>

<!-- search cosine -->
<select id="search" resultType="...">
    SELECT id, content, metadata,
           1 - (embedding &lt;=&gt; #{queryVec, typeHandler=AiVectorTypeHandler}::vector) AS score
    FROM ai_knowledge_chunk
    WHERE collection = #{collection}
      AND deleted = FALSE
    ORDER BY embedding &lt;=&gt; #{queryVec, typeHandler=AiVectorTypeHandler}::vector
    LIMIT #{topK}
</select>

<!-- filter：使用 metadata jsonb 操作符 -->
<select id="searchWithFilter">
    SELECT ...
    WHERE collection = #{collection}
      AND deleted = FALSE
      AND metadata @> #{filterJson, jdbcType=OTHER}::jsonb
    ORDER BY embedding &lt;=&gt; #{queryVec}::vector
    LIMIT #{topK}
</select>
```

> **MyBatis-Plus 类型处理器**：`AiVectorTypeHandler` 负责 `float[] <-> pgvector` 转换（写入：`[0.1,0.2,...]` 字符串；读取：按 "[" 切分转 double）。

### 6.6 知识库管理 API

| Method | Path | 功能 | 鉴权 |
|---|---|---|---|
| `POST` | `/api/admin/knowledge/documents` | 创建文档元数据（含 collection / metadata），触发分块 | `@RequiresPermission("ai:knowledge:write")` |
| `POST` | `/api/admin/knowledge/chunks/batch-embed` | 接收分块内容 → 异步向量化 → upsert | 同上 |
| `DELETE` | `/api/admin/knowledge/documents/{id}` | 软删或硬删（级联 chunk） | `@RequiresPermission("ai:knowledge:delete")` |
| `GET` | `/api/admin/knowledge/chunks?collection=xxx` | 查询 collection 内 chunk（分页） | `@RequiresPermission("ai:knowledge:read")` |

**异步向量化**：

- `@Async` + `TaskExecutor`，进度写 Redis（key: `embed:progress:{docId}`）
- 通过 SSE 推送给前端（`GET /api/admin/knowledge/chunks/progress?docId=xxx`）
- 进度事件：`start / progress:30% / done / failed`

### 6.7 告警策略

| 指标 | 触发条件 | 级别 | 行为 |
|---|---|---|---|
| 召回数 < topK × 0.5 | `result.size() < topK * 0.5` | warn | 结构化日志 |
| 平均 score < threshold | `avg(score) < cfg.threshold` | warn | 结构化日志 |
| 向量化失败率 > 10% | `fail / total > 0.1` | error | 结构化日志 + 触发 re-alert（如集成告警平台） |
| HNSW 索引未建 | 启动时 `SELECT 1 FROM pg_indexes WHERE indexname='idx_ai_kc_embedding_hnsw'` | **fatal** | **启动 fail-fast** |
| pgvector 扩展缺失 | 启动时 `SELECT 1 FROM pg_extension WHERE extname='vector'` | **fatal** | **启动 fail-fast** |

**fatal 检查** 在 `PgVectorStoreHealthIndicator` 中实现（实现 `HealthIndicator` 接口，集成 Actuator）。

### 6.8 与 SkillEngine 状态机对接

```
SkillEngine.execute(req, ctx)
   ...
   ├─[3]─► if (skill.enableRag)
   │       ├─ ragService.retrieve(skill.ragConfig, req)        // ← Part 6.1 RagService
   │       │   ├─ EmbeddingClient.embed([req.userInput])        // ← Part 6.4
   │       │   ├─ VectorStore.search(...)                       // ← Part 6.5
   │       │   └─ (失败 → log.warn, set vars["rag_chunks"]="")
   │       └─ ctx.vars["rag_chunks"] = formatted
   ...
```

详见 Part 2.2.1 `SkillEngine` 骨架的步骤 [2]。

### 6.9 第 6 章 小结

| 决策 | 结论 |
|---|---|
| RAG 双模式 | 前置 RAG（Skill 入口）+ 工具型 RAG（Tool 入口）；共享 RagService / VectorStore |
| Chunker | v1 `ParagraphChunker` 段落优先 200~800；v2 `SemanticChunker` 预留 |
| Embedding 缓存 | Redis Key `emb:{modelCode}:{sha256(text)}`，TTL 30 天 |
| 维度管理 | 表 DDL 由 `EmbeddingClient.getDimension()` 决定，模型切换需重建 |
| 索引策略 | pgvector + HNSW（cosine，m=16, ef_construction=64） |
| 启动校验 | HNSW 索引存在 + pgvector 扩展存在 → 任一缺失则 fail-fast |
| 告警 | 召回不足 / 平均分过低 / 失败率高 warn；启动校验缺失 fatal |
| 知识库 API | 4 个 REST 端点，文档-分块异步向量化 |

---

## Part 7 契约铁律汇总

> 13 条契约铁律，按章节顺序汇总，便于评审 / 培训 / 工程师上手。

| 编号 | 条款 | 章节 | 关键约束 |
|---|---|---|---|
| **1** | Skill 层无权直接调 Client | Part 1.3 | 必须经能力层封装，统一拦截 / 日志 / 监控 |
| **2** | SkillDefinition 三大必填校验 | Part 2.1.2 | `enable_rag`/`rag_config`、`allow_tool_codes` 非 null、`max_tool_loop ∈ [1,20]` |
| **3** | Tool 绝对禁止发起 LLM 调用 | Part 3.1 | Tool 是纯计算原子单元；可发起 embedding 调用但受超时控制 |
| **4** | （上 2 的延伸）`rag_config` 与 `enable_rag` 一致性 | Part 2.1.2 | 开/必有关，关/必空 |
| **5** | Context 显式流转 | Part 2.3.1 + Part 5.7 | `SkillContext` 全程方法参数，**禁 ThreadLocal / 静态变量** |
| **6** | `fatalError` 严禁暴露堆栈 | Part 2.2.1 | 内部日志完整 stack；对外仅简短文案 |
| **7** | Tool 拦截顺序 = 白名单 → scopes | Part 4.2 | 颠倒导致信息泄露 |
| **8** | scope 校验 v1 固定 AND | Part 4.3.4 | 用户必须拥有 Tool 声明的全部 scope |
| **9** | `*` 通配仅用户侧 | Part 4.4 | Tool 配置声明 `*` 视为配置错误，启动 fail-fast |
| **10** | 模板渲染红线 | Part 5.3.2 | 仅 `maxLen` / `default`；禁循环 / 条件 |
| **11** | ContextBuilder 仅做渲染 + 组装 | Part 5.4.1 | 不实现业务筛选（敏感词 / 审查由专门 Tool） |
| **12** | Dry-run 用 Mock 数据 | Part 5.6 | 禁止真实业务数据进入预渲染 |
| **13** | 4xxx 仅 AI Skill 执行链路 | Part 2.4.1 | 剧本业务校验仍用 2xxx 业务码，绝不可混用 |

**契约违反的检测机制**：

- 启动期：`ApplicationContextInitializer` + `ApplicationRunner` 跑一致性与白名单检查
- 运行期：拦截器 / AOP / 单元测试覆盖每一条
- 评审期：PR 模板含"已对照 13 条铁律"勾选项

---

## 附录 A 数据库表清单

| # | 表名 | 用途 | 创建阶段 | 关联模块 |
|---|---|---|---|---|
| 1 | `ai_skill_definition` | Skill JSONB 定义 | 第一阶段 | Skill |
| 2 | `ai_tool_definition` | Tool 元数据（含反射镜像） | 第一阶段 | Tool |
| 3 | `ai_knowledge_chunk` | 向量存储（pgvector + HNSW） | 第一阶段 | RAG |

> 其他表（`sys_ai_provider`、`sys_tool_role_scope`）在 v2 预留，**不在本阶段创建**。

---

## 附录 B 包结构与命名约定

```
src/main/java/com/novel/generator/
├── ai/
│   ├── skill/
│   │   ├── SkillDefinition.java
│   │   ├── SkillRequest.java
│   │   ├── SkillResponse.java
│   │   ├── SkillContext.java
│   │   ├── SkillState.java
│   │   ├── SkillEngine.java
│   │   ├── SkillRegistry.java
│   │   ├── SkillRegistryInitializer.java
│   │   ├── context/
│   │   │   ├── ContextBuilder.java
│   │   │   ├── TemplateRenderer.java
│   │   │   └── TokenEstimator.java
│   │   └── config/
│   │       └── RagConfig.java
│   ├── tool/
│   │   ├── AiTool.java                    // 注解
│   │   ├── AiTool.java                    // 接口（同名不同实，分包规避）
│   │   ├── ToolMeta.java
│   │   ├── ToolResult.java
│   │   ├── ToolBizException.java
│   │   ├── ToolFatalException.java
│   │   ├── ToolRegistry.java
│   │   ├── ToolDispatcher.java
│   │   ├── ToolAnnotationScanner.java
│   │   ├── JsonSchemaGenerator.java
│   │   ├── AiVectorTypeHandler.java
│   │   └── impl/
│   │       ├── NovelOutlineWriterTool.java
│   │       └── KnowledgeRetrieveTool.java
│   ├── rag/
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
│   │       ├── PgVectorStoreHealthIndicator.java
│   │       └── ChunkWithVec.java
│   ├── embedding/
│   │   ├── EmbeddingClient.java
│   │   ├── RemoteEmbeddingClient.java
│   │   ├── RedisCachedEmbeddingClient.java
│   │   └── impl/
│   │       ├── OpenAiCompatibleEmbeddingClient.java   // 占位实现
│   │       └── MockEmbeddingClient.java               // 单测
│   ├── llm/
│   │   ├── LlmClient.java
│   │   ├── RemoteLlmClient.java
│   │   ├── MockLlmClient.java
│   │   ├── LlmChatResult.java
│   │   └── Message.java
│   ├── router/
│   │   ├── ModelRouter.java
│   │   ├── ModelConfig.java
│   │   ├── ProviderConfig.java
│   │   └── ModelConstraint.java
│   ├── scope/
│   │   ├── UserScopeResolver.java
│   │   ├── HardCodeUserScopeResolver.java
│   │   └── AiScopeConstant.java
│   ├── controller/                          // HTTP REST
│   │   ├── SkillAdminController.java
│   │   ├── ToolAdminController.java
│   │   └── KnowledgeAdminController.java
│   ├── service/                             // 业务编排
│   │   ├── SkillAdminService.java
│   │   ├── ToolAdminService.java
│   │   └── KnowledgeAdminService.java
│   ├── mapper/                              // MyBatis-Plus
│   │   ├── AiSkillDefinitionMapper.java
│   │   ├── AiToolDefinitionMapper.java
│   │   └── AiKnowledgeChunkMapper.java
│   └── model/                               // 持久层 PO
│       ├── AiSkillDefinitionPO.java
│       ├── AiToolDefinitionPO.java
│       └── AiKnowledgeChunkPO.java
└── common/
    └── exception/
        └── ResultCode.java                  // 既有，扩展 41xx/42xx/43xx
```

**命名约定**：

- 接口：`XxxClient` / `XxxResolver` / `XxxBuilder`
- 实现：`RemoteXxx` / `CachedXxx` / `MockXxx`
- 注解：`@AiTool`
- 持久层：`XxxPO`；VO：`XxxVO`；DTO：`XxxDTO`
- 配置：`XxxConfig`

---

## 附录 C 第一阶段可落地清单

> 本清单不含任何代码实施细节，仅作为「下一步工作计划」的输入。

### C.1 必须落地的依赖与基础设施

| # | 内容 | 出处 |
|---|---|---|
| 1 | `pom.xml` 新增 `org.postgresql:postgresql:42.7.4`（pgvector 兼容版本） | Part 6.5.1 |
| 2 | DBA 在生产 PG 实例执行：`CREATE EXTENSION IF NOT EXISTS vector;` | Part 6.5.1 |
| 3 | `init.sql` 增量创建 `ai_skill_definition` / `ai_tool_definition` / `ai_knowledge_chunk` 三张表（含 HNSW 索引） | 附录 A |
| 4 | `application.yml` 新增 `ai.*` 配置段：`provider / model / embedding / rag / timeout` 元数据 | Part 1.2.4 |

### C.2 必须落地的 Java 类（自上而下）

**第一批次（核心骨架）**：

| # | 类 / 接口 | 状态 |
|---|---|---|
| 1 | `SkillDefinition` / `SkillRequest` / `SkillResponse` / `SkillContext` / `SkillState` | interface / class |
| 2 | `SkillEngine` + 状态机 | class |
| 3 | `SkillRegistry` + `SkillRegistryInitializer` | class |
| 4 | `ContextBuilder` + `TemplateRenderer` + `TokenEstimator` | class |
| 5 | `LlmClient` / `RemoteLlmClient` / `MockLlmClient` / `LlmChatResult` / `Message` | class |
| 6 | `EmbeddingClient` / `RemoteEmbeddingClient` / `RedisCachedEmbeddingClient` | class |
| 7 | `ModelRouter` / `ModelConfig` / `ProviderConfig` / `ModelConstraint` | class |
| 8 | `BizException` + `ResultCode` 扩展 41xx / 42xx / 43xx | enum |
| 9 | MyBatis-Plus mapper × 3 + PO × 3 | dao |

**第二批次（Tool + 权限）**：

| # | 类 / 接口 | 状态 |
|---|---|---|
| 10 | `@AiTool` 注解 + `AiTool<P,R>` 接口 + `ToolBizException` + `ToolFatalException` | anno / interface |
| 11 | `ToolRegistry` + `ToolRegistryInitializer` + `ToolAnnotationScanner` | class |
| 12 | `ToolResult` + `JsonSchemaGenerator` | class |
| 13 | `ToolDispatcher`（含白名单 / scopes / 超时三层拦截） | class |
| 14 | `UserScopeResolver` + `HardCodeUserScopeResolver` + `AiScopeConstant` | interface / class |
| 15 | 示例 Tool：`NovelOutlineWriterTool` + `KnowledgeRetrieveTool` | class |

**第三批次（RAG + 知识库）**：

| # | 类 / 接口 | 状态 |
|---|---|---|
| 16 | `RagService` + `RagQuery` + `RagResult` + `RagChunk` | class |
| 17 | `Chunker` + `ParagraphChunker` + `FixedSizeChunker` + `ChunkerConfig` | class |
| 18 | `VectorStore` + `PgVectorStore` + `AiVectorTypeHandler` + `PgVectorStoreHealthIndicator` | class |
| 19 | `KnowledgeAdminController` + `SkillAdminController` + `ToolAdminController` | class |
| 20 | `KnowledgeAdminService` 等 | class |

### C.3 必须落地的测试

| # | 测试范围 |
|---|---|
| 1 | ContextBuilder 模板渲染边界（maxLen / default / 缺变量） |
| 2 | 截断策略（保留 system + 最近 5 轮 + 当前 user） |
| 3 | SkillEngine 状态机 9 种转移 |
| 4 | ToolDispatcher 三层拦截（白名单失败 / scopes 失败 / 超时） |
| 5 | DB 覆盖反射同步（version 推进 / DB 元数据优先级） |
| 6 | JSON Schema 自动生成 + 静默丢弃多余字段 |
| 7 | RagService 双模式共享 + 模板格式化 |
| 8 | PgVectorStore HNSW cosine 距离排序正确性 |
| 9 | EmbeddingClient Redis 缓存命中与失效 |
| 10 | Dry-run 用 Mock 数据（**禁止泄漏真实业务数据**，代码层断言） |

### C.4 不在第一阶段范围

- Tool 熔断（保留开关，默认关闭）
- 模型微调 / LoRA
- Semantic Chunker / 混合检索 / ReRank
- 多租户 Provider 路由
- SSE 流式输出（v1 走整段响应）
- 全量回放 / 对账

---

## 附录 D 依赖与版本要求

| 依赖 | 版本 | 是否新增 | 用途 |
|---|---|---|---|
| `org.springframework.boot:spring-boot-starter` | 3.4.1 | 既有 | 主框架 |
| `org.postgresql:postgresql` | **42.7.4**（新增） | **是** | pgvector 兼容 ≥ 42.5.0 |
| `org.postgresql:postgresql` 在 PG 服务端启用 `vector` 扩展 | — | **DBA 操作** | pgvector 必需 |
| `cn.hutool:hutool-http` | 5.8.x | 既有 | LlmClient / EmbeddingClient 默认 HTTP |
| `com.baomidou:mybatis-plus-spring-boot3-starter` | 3.5.x | 既有 | 持久化 |
| `io.jsonwebtoken:jjwt-*` | 0.12.x | 既有 | 不涉及 |
| `com.fasterxml.jackson.core:jackson-databind` | Spring Boot 管理 | 既有 | JSON Schema 生成 + Tool 参数反序列化 |
| `org.springframework.boot:spring-boot-starter-actuator` | 3.4.1 | **新增**（建议） | 健康检查（pgvector / HNSW） |
| `io.projectreactor:reactor-core` | — | **不需要** | v1 无响应式流式输出 |

---

## 附录 E 历史评审留痕

> 文档追溯：v1.0-final = 经过 6 轮评审定稿（2026-06 至 2026-07），关键决策时间线如下。

| 评审轮次 | 主题 | 关键决策 |
|---|---|---|
| #1 | 整体架构 | 四层分层 + 单向依赖铁律 |
| #2 | Skill 运行框架 | JSONB 驱动 `ai_skill_definition` + 状态机 9 态 |
| #3 | Tool 体系 | DB 覆盖反射 + `parameters_schema` 以反射为准 |
| #4 | Tool 权限 | 白名单 → scopes 拦截顺序铁律 + `*` 用户侧规则 |
| #5 | SkillContext | `${var:maxLen:default}` 模板 + ContextBuilder 仅渲染 / 组装 |
| #6 | RAG 模块 | 双模式隔离（前置 vs 工具型）+ pgvector + HNSW + Dry-run 用 Mock |

| 关联版本 | 关联文件 | 关系 |
|---|---|---|
| v1.0-final | `/e:/Projects/NovelWriterTest/outline-birth新小说-大纲细纲/我是猫-衍生/生成提示词规范.md` | 业务侧参考，本设计为其提供 AI 基建 |
| v3.4.1 | novel-generator `pom.xml` / `README.md` | 项目基线；本文档为该版本的 AI 扩展设计 |

---

> **文档定稿声明**：本设计文档涵盖了 6 轮评审全部定稿结论、13 条契约铁律、3 张数据库表 DDL（含 pgvector + HNSW）、4xxx 完整错误码体系、Java 类骨架与执行时序、第一阶段可落地清单。后续实施过程中如发现必须变更新条款，需启动评审 #7 流程（不可现场修改铁律）。

