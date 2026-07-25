# ADR-0007: LlmChatResult token 字段保留现状

- **状态**：已通过（用户明确"不用改了"）
- **决策日期**：2026-07-23（首次确认） / 2026-07-24（落档）
- **决议人**：用户 + 助手
- **影响范围**：所有使用 `LlmChatResult.totalTokens()` / `LlmChatResult.getPromptTokens()` / `LlmChatResult.getCompletionTokens()` 的代码

---

## 1. 背景

P0/P1 校验（`2026-07-23-p0-audit-report.md` + `2026-07-23-p1-audit-report.md`）发现一处设计/实现偏差：

设计文档（`2026-07-22-ai-framework-design.md` Part 2.3.3）原文：

> 合并 `promptTokens` + `completionTokens` → 单 `totalTokens` 字段。

但当前实现（`LlmChatResult.java:14-40`）：

```java
@Value @Builder(toBuilder = true)
public class LlmChatResult {
    String content;
    List<ToolCall> toolCalls;
    int promptTokens;          // 字段 1：提示 token
    int completionTokens;      // 字段 2：生成 token
    String finishReason;
    String responseId;

    public int totalTokens() { // 便捷方法（不是字段）
        return promptTokens + completionTokens;
    }
}
```

**功能等价**——`result.totalTokens()` 和设计文档期望的 `result.getTotalTokens()` 数值上 100% 一致，不影响任何功能。

但与设计文档 Part 2.3.3 口径不一致。

## 2. 候选方案

### 候选 ①：合并为单一 `totalTokens` 字段（设计文档原意）
- 删 `promptTokens` + `completionTokens`
- 仅保留 `totalTokens`（字段 + getter）
- 调用方只关心总额，干净

### 候选 ②：保留现状（`promptTokens` + `completionTokens` + 便捷方法 `totalTokens()`）
- 两个字段独立
- 便捷方法即时算总额
- 与 OpenAI usage 段 1:1 映射，少一次计算

### 候选 ③：拆分为 `UsageMetrics` 子对象
- 创建 `UsageMetrics` 类（`promptTokens` / `completionTokens` / `totalTokens` 三个字段）
- `LlmChatResult.usage = UsageMetrics`
- 调用方 `result.getUsage().getTotal()`

## 3. 决策

**选定候选 ②（保留现状）**。

理由：

1. **用户明确决议**："那就不用改了"（2026-07-23）——这是最高优先级理由。
2. **功能等价**——`result.totalTokens()` 与 `result.getTotalTokens()` 数值完全相同。
3. **未来灵活性更高**——若计费需要按 prompt/completion 拆分单价（如某些模型输入/输出 token 单价差 10 倍），现状可直接用，无需重构。
4. **OpenAI wire 协议 1:1 映射**——`RemoteLlmClient.parseResponse()` 直接读 usage 段的 `prompt_tokens` + `completion_tokens`，无计算步骤，减少一处出错可能。
5. **`@Value @Builder(toBuilder = true)` 的字段独立性**——`toBuilder()` 可以独立改 prompt/completion，不需要重新算 total。

## 4. 影响

### 4.1 现状（不再变更）

```java
@Value @Builder(toBuilder = true)
public class LlmChatResult {
    String content;
    List<ToolCall> toolCalls;
    int promptTokens;
    int completionTokens;
    String finishReason;
    String responseId;

    public int totalTokens() {
        return promptTokens + completionTokens;
    }
}
```

### 4.2 设计与实现的"偏差"留痕

设计文档 Part 2.3.3 应补充如下文字（已纳入 Addendum 附录 F）：

> 实现层以"两份原始数据 + 一个计算方法"替代"单一汇总字段"。功能等价；便于与 OpenAI wire 协议 usage 段 1:1 映射，便于未来按 prompt/completion 拆分计费单价。

### 4.3 P3+ 演进路径（可选）

若未来计费系统要求"按 prompt/completion 拆分单价"且**需要类型化表达**（如 `UsageMetrics` 类），可升级到候选 ③。触发条件：

- 出现 ≥2 个调用方需要"区分 prompt/completion 单独使用"（非仅仅是看总额）
- 计费模块需要"按 token 类型做不同扣费逻辑"
- 风控模块需要"按 token 类型做异常检测"

任一条件触发，升级到候选 ③；否则保留现状。

## 5. 关联 ADR / 文档

- **被引用方**：
  - ADR-0004（P2 范围边界）
- **上游文档**：
  - `2026-07-23-p0-audit-report.md`（首次发现偏差）
  - `2026-07-23-p1-audit-report.md`（复查确认偏差）
  - `2026-07-22-ai-framework-design.md` Part 2.3.3（设计原意）
- **下游文档**：
  - Addendum 附录 F（偏差留痕）

## 6. 备注

这是 P0/P1 校验发现的 1 处设计/实现偏差。已确认不修。

但需在 Addendum 附录 F 留痕，避免未来读者看到代码疑惑"为什么不是设计文档说的"。

本 ADR 与 ADR-0004 共同构成 P0/P1 阶段"偏差留痕"的标准范式：发现 → 记录 → 决议（改/不改）→ 落档。