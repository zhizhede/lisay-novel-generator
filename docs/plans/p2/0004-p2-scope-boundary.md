# ADR-0004: P2 范围边界

- **状态**：已通过
- **决策日期**：2026-07-24
- **决议人**：用户 + 助手（grilling 7 轮）
- **影响范围**：P2 主计划文档（`2026-07-24-p2-ai-config-dbization.md`）

---

## 1. 背景

P0/P1 完成后，AI 框架已具备 Skill 体系 + Provider/Model 的 yml 配置能力。但决策存档 `ID:37122814` 明确：

> P1 阶段遗留的小问题：`ModelConfig` / `ProviderConfig` 用 `@Data` 而非 `@Value`，将在 P2 拆出不可变值对象 `ModelConfigVO` / `ProviderConfigVO` 时升级。

P2 计划需要锚定"做什么 / 不做什么"，避免 P2 文档膨胀成"什么都想做"。

设计文档（`2026-07-22-ai-framework-design.md`）第 3 部分预留了 ToolDispatcher / ToolDefinition / 工具调用沙箱等 P2 工作量级功能，需明确是否纳入。

## 2. 候选方案

### 候选 A：仅"模型配置 yml→DB 化"
- 包含 DDL + 加密 + Loader 真实装配 + Admin CRUD + yml 兜底
- 不包含 ToolDispatcher、Tool 沙箱
- 工时 ≈2 天（决策存档估算）

### 候选 B：A + ToolDispatcher + 工具沙箱
- 在候选 A 基础上加设计文档 Part 3 预留功能
- 工时 ≈5-7 天（需独立设计评审）

### 候选 C：A + Addendum（设计文档偏差留痕）
- 在候选 A 基础上加设计文档附录 F（Addendum）
- 工时 ≈2.5 天

## 3. 决策

**选定候选 C**。

理由：

1. **决策存档 ID:37122814 已锁定 A 为 P2 铁心**——"P1 维持 yml 不变，P2 推到 DB" 是用户 2026-07-23 明确确认。
2. **ToolDispatcher 需独立设计评审**（安全边界 / 沙箱隔离 / 授权模型 / 熔断），塞进 P2 会吹爆 2 天工时到一周，且评审不通过时整盘回滚。
3. **Addendum 是 0.5 天卫生**——避免 P0/P1 校验发现的偏差（`LlmChatResult.token` 字段未合并）再次让后人困惑。
4. **Admin CRUD 自然为 ToolDispatcher 铺路**——同一套 AdminController 风格（`@RequiresPermission` + 12 个细粒度权限码），但 P2 不依赖 P2.x 实现。

## 4. 影响

### 4.1 正面影响

- P2 工时可控（≈3.5 天一次性 vs ≈7 天含 ToolDispatcher）
- ToolDispatcher 独立 plan 后可独立评审，失败回滚面小
- Addendum 让设计文档与实现偏差留痕，避免 P3+ 再次发现"设计与代码失同步"

### 4.2 负面影响

- **ToolDispatcher 推迟到 P2.x**——任何依赖"工具调用"的 Skill 暂时无法上线。这是 P2.x 的演进项，需在 P3 之前完成独立 plan。
- **Addendum 是文档维护成本**——P3+ 演进时必须更新附录 F，否则偏差会再次积累。

### 4.3 边界声明

| 在 P2 范围内 | 不在 P2 范围内（推迟） |
|---|---|
| `ai_provider_config` / `ai_model_config` DDL | `ToolDispatcher` 类骨架 |
| `ai_config_audit_log` DDL | `ai_tool_definition` 表的装配 |
| 不可变 VO（`ProviderConfigVO` / `ModelConfigVO`） | 工具调用沙箱 + 授权模型 |
| AES-GCM 加密实现 + 开关模式 | 熔断 + 重试策略升级 |
| Loader 真实装配 + yml 兜底 | KMS / Vault 注入层（P3+） |
| Admin CRUD（12 个端点） | RAG 模块（P3+） |
| 设计文档附录 F（Addendum） | `LlmChatResult` token 字段合并（已确认不改） |

## 5. 关联 ADR / 文档

- **决策存档**：`ID:37122814`（2026-07-23）
- **被引用方**：
  - ADR-0006（不可变 VO 风格）
  - ADR-0007（LlmChatResult token 字段偏差留痕）
  - ADR-0008（Loader 完整机制）
  - ADR-0009（Admin 鉴权 12 个细粒度权限码）
- **下游文档**：`2026-07-24-p2-ai-config-dbization.md`（P2 主计划）
- **Addendum**：`appendix-f-evolution-log.md`（待追加到设计文档末尾）

## 6. 备注

本 ADR 是 grilling 流程第一个问题（"P2 范围边界"）的产物。原候选方案 A → C 的演变，体现了"延后决策 + 留痕"的设计哲学——不做"什么都想做"的 P2，把每个工作量级留给最适合它的阶段。