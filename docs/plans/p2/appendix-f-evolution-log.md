# 附录 F 演进留痕（待追加到设计文档末尾）

> **使用说明**：本文件是 `docs/plans/2026-07-22-ai-framework-design.md` 附录 F 的待追加内容。
>
> **追加方式**：在 `2026-07-22-ai-framework-design.md` 末尾追加一个 H2 标题 `## 附录 F 演进留痕（自 P1 实施起追加）`，然后将本文 F.1、F.2、F.3 三个 H3 章节复制到该 H2 下。
>
> **追加时序**：P2 发版前完成追加（避免"文档先于实现"或"实现先于文档"）。

---

## F.1 偏差与延期项

### F.1.1 `LlmChatResult` token 字段

- **设计文档原意**（Part 2.3.3）：合并 `promptTokens` + `completionTokens` → 单 `totalTokens` 字段
- **实际实现**（`LlmChatResult.java:14-40`）：保留 `promptTokens` + `completionTokens` 两个字段 + `totalTokens()` 便捷方法
- **决策**：保留现状（已通过，2026-07-24）
- **理由**：功能等价；与 OpenAI wire 协议 usage 段 1:1 映射；便于未来按 prompt/completion 拆分计费单价
- **演进路径**：P3+ 若需 UsageMetrics 拆分再调整。触发条件：出现 ≥2 个调用方需要"区分 prompt/completion 单独使用"
- **详情**：[ADR-0007](./0007-llm-chat-result-token-fields.md)

### F.1.2 `ModelConfig` / `ProviderConfig` @Data 现状

- **现状**：P1 时为 yml setter 绑定使用 Lombok `@Data`
- **决策**：P2 拆出不可变值对象 `ProviderConfigVO` / `ModelConfigVO` 用 `@Value @Builder(toBuilder = true)`
- **理由**：解耦 yml 绑定与业务层；与 AI 模块 8 处现有 VO 风格一致；不可变三铁律
- **详情**：[ADR-0006](./0006-immutable-vo-style.md)

### F.1.3 P0/P1 校验发现的已修复项（仅留痕）

| 缺口 | 来源 | 修复时间 | 详情 |
|---|---|---|---|
| README ai/ 子树目录结构缺失 | `2026-07-23-p0-audit-report.md` P0.5 | 2026-07-23 | README.md L72-84 |
| `import org.springframework.web.bind.annotation.*` 通配 | `2026-07-23-p0-audit-report.md` P0.6 | 2026-07-23 | 全仓 0 命中 |
| `// TODO` 未带责任人 | `2026-07-23-p0-audit-report.md` P0.6 | 2026-07-23 | 全仓仅 1 处带责任人 |
| `.gitmessage` + `.github/PULL_REQUEST_TEMPLATE.md` 缺失 | `2026-07-23-p0-audit-report.md` P0.7 | 2026-07-23 | 13 条铁律自检齐全 |
| `ProviderConfigLoader.java` 缺失 | `2026-07-23-p1-audit-report.md` P1.6 缺口 1 | 2026-07-23 | P1 哨兵模式 |
| `AiSecurityConfig.java` 缺失 | `2026-07-23-p1-audit-report.md` P1.11 缺口 2 | 2026-07-23 | P1 空壳 + 哨兵日志 |

---

## F.2 P2 决策摘要（2026-07-24 定稿）

P2 计划范围 = **A**（模型配置 DB 化）+ **C**（设计文档 Addendum）。ToolDispatcher 推迟到 P2.x（独立 plan）。

### F.2.1 核心决策一览

| 决策 | 选定方案 | ADR |
|---|---|---|
| P2 范围 | A + C | [ADR-0004](./0004-p2-scope-boundary.md) |
| 加密方案 | ①.5（应用层 AES-GCM + 开关模式 + 默认 false） | [ADR-0008 第 2 章节](./0008-ai-config-loader-policy.md#第-2-章节配置加密方案) |
| 不可变 VO 风格 | Lombok `@Value @Builder(toBuilder = true)` | [ADR-0006](./0006-immutable-vo-style.md) |
| Loader 数据源策略 | DB 唯一源 + yml 兜底 | [ADR-0008 第 1 章节](./0008-ai-config-loader-policy.md#第-1-章节loader-数据源策略) |
| 兜底 fallback 策略 | ④ 开关 + 默认 ③（告警不回退 + WARN 日志） | [ADR-0008 第 3 章节](./0008-ai-config-loader-policy.md#第-3-章节降级-fallback-策略) |
| Admin 鉴权 | 12 个细粒度权限码（ID 500 段） | [ADR-0009](./0009-admin-rbac-permission-codes.md) |

### F.2.2 配置文件最终结构（3 开关正交）

```yaml
ai:
  provider:
    source: db                                          # db | yml（章节 1）
    fallback:
      enabled: true                                     # true | false（章节 3）
    encrypt:
      enabled: false                                    # true | false（章节 2）
      master-key: ${AI_ENCRYPTION_MASTER_KEY:}
      key-version: 1
  models:
    default-model: MiniMax-Text-01
    list: [ ... ]
  providers:
    list: [ ... ]                                       # yml 兜底镜像
```

3 个开关正交，覆盖 8 种组合（实际只用到 2-3 种合理组合）。

### F.2.3 新增错误码（6 个）

```java
// 数据源 / 加载相关
AI_CONFIG_DB_UNAVAILABLE(4116, "AI 配置 DB 不可用"),
AI_CONFIG_DB_FALLBACK_YML(4117, "DB 不可用，降级到 yml"),          // WARN 日志
AI_CONFIG_FALLBACK_DISABLED(4118, "DB 不可用且 fallback 未开启"),
AI_CONFIG_SOURCE_INVALID(4119, "ai.provider.source 值非法"),
// 加密相关
AI_CONFIG_KEY_DECRYPT_FAILED(4120, "apiKey 解密失败"),
AI_CONFIG_MASTER_KEY_MISSING(4121, "master key 缺失且 encrypt.enabled=true"),
```

### F.2.4 新增数据库表（3 张）

- `ai_provider_config`（P2 主表）
- `ai_model_config`（P2 主表）
- `ai_config_audit_log`（P2 审计表）

DDL 详见 P2 主计划 [2026-07-24-p2-ai-config-dbization.md](./2026-07-24-p2-ai-config-dbization.md) 第 3 节。

### F.2.5 新增权限码（12 个）

ID 段 501-512，详见 [ADR-0009](./0009-admin-rbac-permission-codes.md) 第 4 节。

---

## F.3 P3+ 演进路径

### F.3.1 KMS/Vault 适配层（P3 触发条件：合规需求出现）

- **触发条件**：项目从"学习/演示"升级到"生产系统"，需要 FIPS 合规或多云友好
- **方案**：master key 注入路径从 env 升级到 KMS SDK 调用 / Vault Agent，业务代码 0 改动
- **前置依赖**：决策存档 ID:37122814 的"完整版含加密约 2 天工时（含安全设计评审）"工作量
- **关联决策**：ADR-0008 第 2 章节的"master key 注入"预留

### F.3.2 ToolDispatcher 工具栏骨架（P2.x 独立 plan）

- **触发条件**：任何 Skill 需要调用外部工具（如文件读取、HTTP 调用、数据库查询）
- **范围**：ToolDispatcher + 工具沙箱 + 授权模型
- **预估工时**：3-5 天
- **必备设计评审**：沙箱边界（哪些工具允许调用）+ 并发隔离（工具执行不阻塞 SkillEngine）+ 熔断（工具故障时降级）
- **DDL 已就绪**：`ai_tool_definition` 表（P1 已建，P2.x 直接装配）
- **关联决策**：ADR-0004（P2 范围边界声明推迟到 P2.x）

### F.3.3 RAG 模块（P3+ 独立 plan）

- **触发条件**：业务方需要"长文档问答 / 知识库检索"能力
- **范围**：EmbeddingClient + VectorStore（pgvector）+ ParagraphChunker + RagService 四件套
- **预估工时**：5-7 天
- **DDL 已就绪**：`ai_knowledge_chunk` 表（`vector(384)` 列，P1 已建）
- **依赖**：
  - pgvector 扩展安装（需 `CREATE EXTENSION vector;`）
  - Embedding 模型选型（OpenAI text-embedding-3-small / 开源 bge-large-zh）
  - pgvector 索引（IVFFlat / HNSW 选型）

### F.3.4 `LlmChatResult` UsageMetrics 拆分（P3+ 可选）

- **触发条件**：出现 ≥2 个调用方需要"区分 prompt/completion 单独使用"
- **范围**：升级到 `UsageMetrics` 子对象（`promptTokens` / `completionTokens` / `totalTokens`）
- **依赖**：ADR-0007 的演进路径
- **关联决策**：ADR-0007

### F.3.5 DB fallback 自动恢复（P3+ 风险评估）

- **现状**：P2 是单向降级（DB 恢复后不会自动切回 DB，必须 Admin 手动触发 reload）
- **挑战**：自动切回 DB 会引入"配置漂移"问题（yml 镜像未更新、DB 与 yml 不一致）
- **演进路径**：
  1. 引入健康检查探针（DB 可达性 + 数据一致性校验）
  2. 引入"DB 是单一真值"的强制约束（yml 仅做 DB 不可达时的镜像）
  3. 引入"reload 自动触发器"（健康检查通过后自动 reload，无需 Admin 介入）
- **预估工时**：2-3 天（含设计评审）

### F.3.6 设计文档同步规范（长期）

- **触发条件**：任何 P 阶段落地后
- **规则**：
  1. P 阶段发版前，把变更追加到本附录 F
  2. P 阶段发版后，把本附录 F 复制到 `2026-07-22-ai-framework-design.md` 末尾
  3. ADR 编号保持单调递增，避免复用旧编号
  4. 每季度复盘一次附录 F，更新 P3+ 演进路径状态

---

**附录 F 落档说明**：

- 本附录 F 是 P2 计划的一部分，由 P2 主计划 [2026-07-24-p2-ai-config-dbization.md](./2026-07-24-p2-ai-config-dbization.md) 第 12 节关联引用
- P2 发版前，需把本文件 F.1 / F.2 / F.3 内容追加到 `docs/plans/2026-07-22-ai-framework-design.md` 末尾的 H2 标题 `## 附录 F 演进留痕（自 P1 实施起追加）` 下
- 追加后，本独立文件可保留作为"原始草稿"留痕，不删除