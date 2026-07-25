# ADR-0006: 不可变值对象 VO 风格

- **状态**：已通过
- **决策日期**：2026-07-24
- **决议人**：用户 + 助手（grilling 第 3 轮）
- **影响范围**：P2 全部不可变 VO（`ProviderConfigVO` / `ModelConfigVO` / `EncryptedApiKey`）

---

## 1. 背景

P1 阶段遗留（决策存档 ID:37122814）：

> P1 阶段遗留的小问题：`ModelConfig` / `ProviderConfig` 用 `@Data` 而非 `@Value`（Lombok）以保留 yml setter 绑定，将在 P2 拆出不可变值对象 `ModelConfigVO` / `ProviderConfigVO` 时升级。

P2 必须把"可变 Entity（@Data，吃 DB/MyBatis）"与"不可变 VO（@Value，吃业务层）"分离。

需决定不可变 VO 的实现方式。

## 2. 候选方案

### 候选 ①：Lombok `@Value @Builder(toBuilder = true)`
- 与项目 AI 模块 8 处现有 VO 100% 一致（`SkillDefinition` / `Message` / `ToolCall` / `LlmChatRequest` / `LlmChatResult` / `SkillRequest` / `SkillResponse` / `ProviderEndpoint`）
- `@Singular` 支持 List/Map 防御性拷贝
- `@NonNull` 自动校验
- `toBuilder()` 是 P2 关键能力（DB Entity → VO 转换复用 Builder）

### 候选 ②：Java 17 `record`
- 零注解
- 语言级不可变
- equals/hashCode/toString 自动

### 候选 ③：手写 `final class` + 显式构造器 + builder
- 零依赖
- 完全可控

## 3. 决策

**选定候选 ①（Lombok `@Value @Builder(toBuilder = true)`）**。

理由：

1. **项目惯例已锁定**——AI 模块 8 处现有 VO 全用 `@Value`，新写一个不同风格会破窗。
2. **`@Singular` + `@Builder.Default` 已验证可用**——参考 `SkillDefinition.allowToolCodes` + `maxToolLoop`。
3. **`toBuilder()` 是 P2 关键能力**——P2 的 "DB Entity → VO" 转换时，Entity 是 `@Data`（可变），VO 是 `@Value`（不可变），VO 可以 `entity.toBuilder()` 复用 Entity 的 Builder，省一遍样板。
4. **MyBatis-Plus 兼容性已验证**——`AiSkillDefinition` Entity（@Data）+ `SkillDefinition` VO（@Value）共存无问题。
5. **不改 Lombok 注解处理器版本**——`pom.xml` 已有 Lombok，零引入成本。

## 4. 影响

### 4.1 不可变三铁律 Javadoc（沿用 `SkillDefinition`）

每个不可变 VO 类必须包含：

```java
/**
 * 不可变值对象（Effective Java 第 17 条 / Item 50）。
 *
 * <p>三铁律：
 * <ol>
 *   <li>所有字段 private final，不提供 setter</li>
 *   <li>所有可变组件防御性拷贝（{@code @Singular} / {@code @Builder.Default}）</li>
 *   <li>不允许继承（{@code final} 类 + 私有构造器）</li>
 * </ol>
 *
 * <p>与 {@code @Data} Entity 的转换通过 {@code toBuilder()} 实现。
 *
 * @author ...
 * @since P2
 */
@Value
@Builder(toBuilder = true)
public final class ProviderConfigVO { ... }
```

### 4.2 新增 VO 类清单

| 类 | 模块 | 字段 |
|---|---|---|
| `ProviderConfigVO` | `ai/llm/router/vo/` | code / displayName / baseUrl / apiKey（已解密）/ defaultHeaders（`@Singular`）/ timeoutMs / maxRetries / status / version / updatedAt |
| `ModelConfigVO` | `ai/llm/router/vo/` | code / providerCode / displayName / type / enabled / priority / maxTokens / params（`@Singular`）/ version / updatedAt |
| `EncryptedApiKey` | `ai/security/` | ciphertext（`byte[]`）/ iv（`byte[]`）/ version（`int`） |

### 4.3 关联 Entity

- `AiProviderConfigEntity`（@Data，吃 DB）
- `AiModelConfigEntity`（@Data，吃 DB）
- 转换方法：`Entity.toBuilder().build().toVO()`（或自定义 `toVO()` 方法）

### 4.4 不可变 vs 可变的边界

| 层 | 类型 | 说明 |
|---|---|---|
| Controller DTO | `@Data` | 接受客户端输入 / 输出响应 |
| Service DTO | `@Data` | 跨层传输中间对象 |
| Entity | `@Data` | MyBatis-Plus 持久化 |
| **VO（值对象）** | **`@Value`** | **业务层不可变快照，业务逻辑只读** |
| Model（领域模型） | `@Value` | AI 模块现有惯例（`SkillDefinition` / `Message` 等） |

### 4.5 负面影响

- **`toBuilder()` 的拷贝成本**：每次 `Entity → VO` 转换都创建新 VO，对象引用链增加。P2 监控加载路径性能，必要时引入对象池（暂不实施，P3+ 评估）。

## 5. 关联 ADR / 文档

- **决策存档**：`ID:37122814`（2026-07-23）
- **被引用方**：
  - ADR-0004（P2 范围边界）
  - ADR-0008（Loader 完整机制）
- **参考惯例**：`SkillDefinition.java:11-26`（不可变三铁律 Javadoc 模板）
- **下游文档**：`2026-07-24-p2-ai-config-dbization.md`（P2 主计划）

## 6. 备注

Lombok `@Value` 在团队代码评审中曾被质疑"不如 record 简洁"。但项目已有 8 处 `@Value` 用法 + `@Singular` / `@NonNull` / `toBuilder()` 等能力，强行切到 record 会破坏项目惯例。决策保留 `@Value`，但允许 P3+ 评估"是否将整个 AI 模块统一迁移到 record + 自定义防御性拷贝"。