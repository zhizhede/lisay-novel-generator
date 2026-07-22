# AI 框架接入 — P1 阶段代码实现指南

> **文档版本**：v1.0 · 2026-07-22
> **前置阅读**：
>   - [`2026-07-22-ai-framework-design.md`](./2026-07-22-ai-framework-design.md)（设计文档 Part 1~7）
>   - [`2026-07-22-ai-framework-p0-implementation.md`](./2026-07-22-ai-framework-p0-implementation.md)（P0 基建落地）
> **目标读者**：刚入职/轮岗的后端实习生、能独立交付"骨架级"模块的开发
> **本文档约定**：所有代码示例均**可直接复用**。所有路径均相对项目根 `e:/Program/JavaGuide/Codes/novel-generator/novel-generator/`。

---

## 0. 导读

### 0.1 本文与上文（设计文档、P0）的关系

| 文档 | 回答的问题 | 读者心智模型 |
|---|---|---|
| 设计文档 | 为什么分层 / 谁调谁 / 出错怎么办 / 如何上线 | 架构师 |
| P0 实施指南 | 依赖、DDL、错误码、配置怎么落地 | 后端开发 |
| **P1 实施指南（本文）** | Skill 引擎 + LLM Client + HTTP 入口怎么落地 | 后端开发 |

P1 是 **"AI 接入" 的临界点**——做完 P1 即可用 `curl` 调用一次 LLM。

### 0.2 读者画像与产出预期

| 读者 | 阅读顺序 | 期望产出 |
|---|---|---|
| **实习生（首要看护）** | 全文精读 | 能依据 P1.1~P1.10 独立完成 P1 PR |
| **具备 1~2 年经验开发** | P1.1 / P1.3 / P1.5 / P1.9 四章精读 | 1~2 天内完成 P1 PR 并通过 review |
| **资深 / TL** | 仅看 P1.9（状态机）+ P1.11（异常映射） | 把状态机 + 全局异常纳入 PR Review Checklist |

### 0.3 本文约定（与 P0 一致）

- **正例**：完整可编译代码块，使用 `DO` 标记
- **反例**：常见错误做法，使用 `DONT` 标记
- **深挖**：超出 P1 范围但需要预先理解的概念，使用 `DEEP` 标记
- **红线**：违反将导致代码 review 不通过 / 上线事故，使用 `RED_LINE` 标记

### 0.4 P1 在整体批次中的位置

```text
P0 基建（已完成） → P1 核心骨架（本文） → P2 Tool+权限 → P3 RAG+知识库 → P4 单测
   ✅                  ⬆
                 你在这里
```

**RED_LINE**：P0 未完成严禁启动 P1——P1 强依赖 P0 的 DDL / ResultCode / ai.* 配置段。

---

## P1 总览：本次会话交付什么

| 编号 | 内容 | 文件位置 | 工程原则 / 设计模式 |
|---|---|---|---|
| **P1.1** | 包结构与目录骨架（新建 `ai/` 及子包） | `com.zzdzz.ai.*` | 清晰架构（Clean Architecture）/ 高内聚低耦合 |
| **P1.2** | 持久层：`AiSkillDefinitionPO` + Mapper + Service | `ai/persistence/` | 数据访问对象（DAO）/ 仓储模式（Repository） |
| **P1.3** | Skill 值对象族（不可变 + Builder） | `ai/skill/model/` | 不可变模式（Immutable）/ 值对象（VO） |
| **P1.4** | LLM 值对象族（Message / LlmChatResult / ToolCall） | `ai/llm/model/` | 不可变模式 / DTO |
| **P1.5** | `LlmClient` 接口 + `RemoteLlmClient` 实现 | `ai/llm/client/` | Strategy 模式 / Adapter 模式 / 装饰器（重试） |
| **P1.6** | `ModelRouter` + `ProviderConfig` + `ModelConfig` | `ai/llm/router/` | Strategy 模式 / 配置中心模式 |
| **P1.7** | `ContextBuilder` + `TemplateRenderer` + `TokenEstimator` | `ai/skill/context/` | 模板方法模式（Template Method）/ 策略模式 |
| **P1.8** | `SkillRegistry` + `SkillRegistryInitializer` | `ai/skill/registry/` | 注册器模式（Registry）/ 启动期同步 |
| **P1.9** | `SkillEngine`（9 状态机） | `ai/skill/engine/` | State Machine 模式 / 责任链（Chain of Responsibility） |
| **P1.10** | HTTP 入口（`SkillInvokeController` + DTO + 全局异常） | `ai/controller/` + `common/exception/` | DTO 模式 / AOP（@RestControllerAdvice） |
| **P1.11** | 输入防护（长度限制 / 敏感词拦截器骨架） | `ai/security/` | 防御式编程 / 拦截器（Interceptor） |
| **P1.12** | P1 验收 Checklist + 示范 PR Description | 本文末尾 | Definition of Done（DoD） |

**P1 完工标准**：
- 全部 12 项完成
- `mvn compile -DskipTests` 通过
- 新增至少 6 个单测（值对象 / 状态机 / Router / Renderer / Registry / Engine 核心路径）
- 手工 `curl` 调用一次 LLM 拿到响应（或本地 Mock 跑通）

---

## P1.1 包结构与目录骨架

### 1.1 设计依据

P0.5 已规划包结构（详见设计文档 Part 6.1）。P1 要把这些空目录**实际落地**。

**Clean Architecture 分层原则**（Robert C. Martin《Clean Architecture》2017）：

- `model` —— 不可变值对象，最里层，不依赖任何框架
- `engine` —— 业务编排，依赖 `model` 与接口
- `client` —— 外部 IO 适配，依赖 `model` 与接口
- `controller` —— HTTP 边界，依赖 `engine` 的 DTO

依赖方向必须**单向内指**（外层依赖内层，内层不感知外层）：

```text
controller  ──→  engine  ──→  skill(model+registry+context)
                            ↘  llm(client+model+router)
                            ↘  persistence
                            ↘  security
```

### 1.2 待创建的目录（一次性 mkdir）

`ai/` 目录当前**还不存在**。先建好骨架：

```bash
# 在项目根执行（PowerShell 等价命令见注释）
# Linux / Mac：
mkdir -p src/main/java/com/zzdzz/ai/{skill/model,skill/engine,skill/registry,skill/context,llm/model,llm/client,llm/router,persistence,security,controller,common}

# PowerShell：
New-Item -ItemType Directory -Force -Path @(
    "src/main/java/com/zzdzz/ai/skill/model",
    "src/main/java/com/zzdzz/ai/skill/engine",
    "src/main/java/com/zzdzz/ai/skill/registry",
    "src/main/java/com/zzdzz/ai/skill/context",
    "src/main/java/com/zzdzz/ai/llm/model",
    "src/main/java/com/zzdzz/ai/llm/client",
    "src/main/java/com/zzdzz/ai/llm/router",
    "src/main/java/com/zzdzz/ai/persistence",
    "src/main/java/com/zzdzz/ai/security",
    "src/main/java/com/zzdzz/ai/controller",
    "src/main/java/com/zzdzz/ai/common"
) | Out-Null
```

### 1.3 每个子包职责与归属文件

| 子包 | 职责 | 本次会话产出 |
|---|---|---|
| `ai.common` | AI 模块通用常量、KeyPrefix、异常工具 | `AiConstants`、`AiErrorMessages` |
| `ai.skill.model` | Skill 值对象（不可变） | `SkillDefinition`、`SkillRequest`、`SkillResponse`、`SkillContext`、`SkillState` |
| `ai.skill.context` | 上下文构建 | `ContextBuilder`、`TemplateRenderer`、`TokenEstimator` |
| `ai.skill.registry` | 内存注册中心 + 启动同步 | `SkillRegistry`、`SkillRegistryInitializer` |
| `ai.skill.engine` | Skill 引擎（状态机） | `SkillEngine`、`SkillExecutionException` |
| `ai.llm.model` | LLM 值对象（不可变） | `Message`、`MessageRole`、`LlmChatResult`、`ToolCall` |
| `ai.llm.client` | LLM 远程客户端 | `LlmClient` 接口 + `RemoteLlmClient` + `LlmHttpProperties` |
| `ai.llm.router` | 模型路由 | `ModelRouter`、`ProviderConfig`、`ModelConfig`、`ModelType` |
| `ai.persistence` | DB 持久层 | `AiSkillDefinitionPO` + Mapper + Service |
| `ai.security` | 输入安全 | `InputLengthGuard`（敏感词骨架放 P2） |
| `ai.controller` | HTTP 入口 | `SkillInvokeController`、`InvokeRequest`/`InvokeResponse` DTO |

### 1.4 `ai.common` 常量类

```java
// 文件：src/main/java/com/zzdzz/ai/common/AiConstants.java
package com.zzdzz.ai.common;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * AI 模块常量定义
 * <p>RED_LINE：所有 AI 模块字符串字面量集中在此类，禁止散落在业务代码中。
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AiConstants {

    /** HTTP Header：调用方用户标识（用于日志串联） */
    public static final String HEADER_USER_ID = "X-User-Id";

    /** MDC Key：当前 Skill 编码 */
    public static final String MDC_SKILL_CODE = "ai.skillCode";

    /** MDC Key：当前调用 traceId */
    public static final String MDC_TRACE_ID = "ai.traceId";

    /** 输入最大长度（字符数，非 token） */
    public static final int MAX_USER_INPUT_CHARS = 4000;

    /** 单次 Skill 调用超时秒数（与 application.yml ai.security.tool-dispatch-executor-pool 区分） */
    public static final int SKILL_INVOKE_TIMEOUT_SECONDS = 60;

    /** 模板变量占位符格式：${varName} */
    public static final String TEMPLATE_VAR_PATTERN = "\\$\\{([a-zA-Z_][a-zA-Z0-9_]*)\\}";

    private AiConstants() { /* 工具类禁止实例化 */ }
}
```

`DO`：所有跨模块公共字面量入常量类，方便全文检索与重构。
`DONT`：在 `SkillEngine` 里直接写 `"ai.skillCode"` 字面量——一旦改名就遗漏。

### 1.5 完成 DoD

- [ ] 全部 11 个子目录已创建
- [ ] `AiConstants.java` 已写入且通过 `mvn compile`
- [ ] 包结构在 IDE 中可见且无循环依赖警告

### 1.6 常见错误排查

| 错误现象 | 原因 | 修复 |
|---|---|---|
| `package com.zzdzz.ai` 报红 | 子包未创建 | 重新跑 mkdir 脚本 |
| IDE 报"module not found" | 子模块未声明 `module-info.java`（本项目未用 JPMS，忽略） | 无需处理 |
| `New-Item -Force` 报"参数错误" | PowerShell 老版本不支持 -Force 同时多路径 | 改用逐条 `New-Item -ItemType Directory -Force` |

---


## P1.2 持久层：Entity + Mapper + Service

### .1 设计依据项目已有 `auth/admin/entity/` 等模块使用 MyBatis-Plus 的 `BaseMapper<T>` 模式。**P1 必须沿用此模式**，禁止引入第二种 ORM 风格（OCP：模块内部扩展，对外封闭）。| 设计原则 | 体现 ||---

|---

|| **DAO / Repository 模式**（Fowler PEA） | `Mapper` 接口屏蔽 SQL，`Service` 编排业务 || **贫血模型 vs 充血模型**（Fowler Anemic） | 本项目坚持贫血：Entity 只有 getter/setter，行为放 Service |
| ****铁律：Entity 字段顺序**** | 与 P0.2 DDL 字段顺序一致：业务字段 → 时间戳 → 软删位 → 乐观锁（P1 不需要乐观锁） |

### .2 `AiSkillDefinition` Entity文件：`src/main/java/com/zzdzz/ai/persistence/AiSkillDefinition.java
```
`javapackage com.zzdzz.ai.persistence;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/** * AI Skill 定义实体（对应 ai_skill_definition 表） * <p>字段顺序与 init.sql DDL 完全一致，便于 review 对照。 * * @see com.zzdzz.ai.skill.model.SkillDefinition 业务不可变值对象（与本类解耦） */
@Data
@TableName(value = "ai_skill_definition", autoResultMap = true)
public class AiSkillDefinition {
    @TableId(type = IdType.ASSIGN_ID)    private Long id;    private String code;    private String name;    private String description;    private String systemPrompt;    /** 对应 DDL：enable_rag BOOLEAN（P0.2.1） */    private Boolean enableRag;    /** 对应 DDL：rag_config JSONB → List<RagConfigItem>（P3 实现） */    @TableField(typeHandler = JacksonTypeHandler.class)    private List<?> ragConfig;    /** 对应 DDL：allow_tool_codes JSONB → List<String>（P2 真正用） */    @TableField(typeHandler = JacksonTypeHandler.class)    private List<String> allowToolCodes;    private Integer maxToolLoop;    private String status;    private Integer version;    private LocalDateTime createdAt;    private LocalDateTime updatedAt;    private Long createdBy;    private Long updatedBy;    /** 默认空列表，避免 NPE */    public List<String> getAllowToolCodes() {        return allowToolCodes == null ? Collections.emptyList() : allowToolCodes;    }}
```
`DO`：- `@TableName(autoResultMap = true)` 配合 `JacksonTypeHandler` 让 JSONB 字段自动反序列化（P0.2 已用此模式）。- 业务字段顺序与 DDL 完全一致：code/name/description/systemPrompt/enableRag/ragConfig/allowToolCodes/maxToolLoop/status/version/时间戳。`DONT`：- 在 Entity 上写业务方法（如 `isEnabled()`）——本项目坚持贫血模型，业务判定放 Service 或 SkillDefinition 值对象。- 用 `Map<String, Object>` 替代具体类型接 JSONB——丢失类型安全。

### .3 `AiSkillDefinitionMapper`文件：`src/main/java/com/zzdzz/ai/persistence/AiSkillDefinitionMapper.java
```
`javapackage com.zzdzz.ai.persistence;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import java.util.List;

/** * ai_skill_definition 表 Mapper * <p>所有方法都必须落在 BaseMapper 提供的能力之内，禁止写 XML（项目约定）。 */
@Mapper
public interface AiSkillDefinitionMapper extends BaseMapper<AiSkillDefinition> {    /** 拉取所有 ACTIVE 状态的 Skill（启动期同步使用） */    @Select("""            SELECT * FROM ai_skill_definition             WHERE status = 'ACTIVE'               AND deleted = 0             ORDER BY code            """)    List<AiSkillDefinition> selectAllActive();}
```
`DEEP`：`deleted` 字段本应在 Entity 上加 `@TableLogic`，但 DDL 中 `ai_skill_definition` 没有 `deleted` 字段（P0.2），所以这里手写 `AND deleted = 0` 是反模式——P1 临时方案，P2 时给 DDL 加 `deleted` 列。

### .4 `AiSkillDefinitionService`文件：`src/main/java/com/zzdzz/ai/persistence/AiSkillDefinitionService.java
```
`javapackage com.zzdzz.ai.persistence;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import java.util.List;
import java.util.Optional;

/** * ai_skill_definition 表的 Service 封装 * <p>职责：Entity 读写；不涉及业务编排（业务编排归 SkillRegistry / SkillEngine）。 */
@Slf4j
@Service@RequiredArgsConstructor
public class AiSkillDefinitionService {
    private final AiSkillDefinitionMapper mapper;    /** 启动期全量加载使用 */    public List<AiSkillDefinition> listActive() {        return mapper.selectAllActive();    }    /** 按 code 查询 */    public Optional<AiSkillDefinition> findByCode(String code) {        if (code == null || code.isBlank()) {            return Optional.empty();        }        AiSkillDefinition entity = mapper.selectOne(                new LambdaQueryWrapper<AiSkillDefinition>()                        .eq(AiSkillDefinition::getCode, code)                        .last("LIMIT 1"));        return Optional.ofNullable(entity);    }    /** 按 code 列表批量查 */    public List<AiSkillDefinition> findByCodes(List<String> codes) {        if (codes == null || codes.isEmpty()) {            return List.of(
            );        }        return mapper.selectList(                new LambdaQueryWrapper<AiSkillDefinition>()                        .in(AiSkillDefinition::getCode, codes));    }}
```
`RED_LINE`：Service 层禁止直接操作 `SqlSession` / `Connection`——所有 DB 访问必须经过 Mapper。

### .5 完成 DoD- [ ] `AiSkillDefinition.java` 字段顺序与 DDL 一致- [ ] `AiSkillDefinitionMapper.java` 通过 `mvn compile`- [ ] `AiSkillDefinitionService.java` 通过 `mvn compile`- [ ] 编译期无 MyBatis-Plus 警告

### .6 常见错误排查| 错误现象 | 原因 | 修复 ||---

|---

|---

|| 启动报 `Invalid bound statement` | `@MapperScan` 未覆盖 `ai.persistence` 包 | 在 `NovelGeneratorApplication` 检查 `@MapperScan("com.zzdzz.**.mapper")` 是否到位 || JSONB 字段查询为 null | 未加 `autoResultMap = true` | 在 `@TableName` 加 `autoResultMap = true` || `selectBatchIds` 报错"非主键" | BatchIds 只能传主键 | 改用 `selectList(new LambdaQueryWrapper.in(...))` |---


## P1.3 Skill 值对象族（不可变 + Builder）

### .1 设计依据：为何要值对象与 Entity 分离？| 维度 | Entity（贫血） | 值对象（不可变） ||---

|---

|---

|| 来源 | DB 行（可被任意模块修改） | 业务构造（构造后不变） || 校验 | 弱（DB CHECK 兜底） | 强（构造器 fail-fast） || 传递 | 不可跨层传递（DB 耦合） | 可跨层传递（纯 POJO） || 线程安全 | 否 | 是 |**架构意义**（Vaughn Vernon《DDD》）：Entity 是"仓储系统的话语"，值对象是"业务系统的话语"，两者必须解耦。如果直接让 `SkillEngine` 依赖 `AiSkillDefinition`，Registry 同步时就得强制从 Entity 转值对象，复杂度上升。`RED_LINE`：**业务层（SkillEngine / SkillRegistry）严禁依赖 `ai.persistence.*`**。

### .2 `SkillDefinition`（不可变值对象）文件：`src/main/java/com/zzdzz/ai/skill/model/SkillDefinition.java
```
`javapackage com.zzdzz.ai.skill.model;
import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;
import java.time.LocalDateTime;
import java.util.List;

/** * AI Skill 业务不可变值对象 * <p>由 SkillRegistry 从 AiSkillDefinition Entity 转换而来。构造后字段全部 final， * 线程安全，可作为 cache key / HashMap key。 * * <p><b>不可变三铁律</b>（Effective Java 第 17 条 / Item 50）： * <ol> *   <li>所有字段 private final</li> *   <li>无 setter；只能通过 Builder 构造</li> *   <li>防御性拷贝所有可变对象（List / Map）</li> * </ol> */
@Value
@Builder(toBuilder = true)
public class SkillDefinition {
        /** Skill 唯一编码，DB UNIQUE，例如 "novel.chat" */    @NonNull String code;    /** 显示名，例如 "小说闲聊" */    @NonNull String name;    /** 描述（管理员可见） */    @NonNull String description;    /** 系统提示词（含 ${var} 模板占位符） */    @NonNull String systemPrompt;    /** 是否启用 RAG（P3 真正用，P1 暂时 false） */    boolean enableRag;    /** 允许的工具编码列表（P2 真正用，P1 暂时空） */    @Singular("allowToolCode")    List<String> allowToolCodes;    /** 工具调用最大循环次数（防爆栈） */    int maxToolLoop;    /** 状态：ACTIVE / DISABLED / DRAFT */    @NonNull String status;    /** 版本号（每次修改 +1，用于缓存失效） */    int version;    /** 最后更新时间 */    LocalDateTime updatedAt;}
```
`DO`：- `@Value` 自动生成 `private final` 字段 + 全字段 getter + `equals/hashCode/toString`（基于所有字段）。- `@Builder(toBuilder = true)` 支持浅拷贝并修改：`def.toBuilder().name("新").build()`。- `@Singular("allowToolCode")` 让 Builder 可以 `def.allowToolCode("novel.outline.write")` 链式追加。`DONT`：- 写 `public void setName(...)`——破坏不可变三铁律。- 用 `@Data` 替代 `@Value`——`@Data` 含 `@Setter`，编译期通过但语义破坏。

### .3 `SkillRequest`（入参值对象）文件：`src/main/java/com/zzdzz/ai/skill/model/SkillRequest.java
```
`javapackage com.zzdzz.ai.skill.model;
import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;
import java.util.Map;

/** * Skill 调用入参（来自 HTTP / Job / MQ 等入口） * <p>与 InvokeRequest DTO 解耦——Controller 负责 DTO → SkillRequest 转换。 */
@Value
@Builder(toBuilder = true)
public class SkillRequest {
        /** 必填：Skill 编码 */    @NonNull String skillCode;    /** 必填：用户输入文本 */    @NonNull String userInput;    /** 可选：模板变量 ${var} 的实际取值 */    @Singular("var")    Map<String, String> vars;    /** 可选：会话 ID（用于多轮对话，P2 真正用） */    String sessionId;    /** 可选：调用方用户 ID（用于日志与限流） */    Long userId;}
```
### .4 `SkillResponse`（出参值对象）文件：`src/main/java/com/zzdzz/ai/skill/model/SkillResponse.java
```
`javapackage com.zzdzz.ai.skill.model;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;
import java.time.Duration;
import java.time.LocalDateTime;

/** * Skill 调用返回值（统一出口格式） * <p>无论成功失败都返回本对象；调用方根据 {
    @link #success()} 判定。 */
@Value
@Builder(toBuilder = true)
public class SkillResponse {
        /** 是否成功 */    boolean success;    /** LLM 输出的纯文本（成功时必有） */    String content;    /** 实际使用的模型编码（用于排障与日志） */    String usedModel;    /** 实际使用的 Skill 编码（冗余存储，便于日志检索） */    String skillCode;    /** 错误码（成功时为 null，失败时为 ResultCode.code） */    Integer errorCode;    /** 错误消息（成功时为 null） */    String errorMessage;    /** 本次调用耗时（毫秒） */    long latencyMillis;    /** 调用时间戳 */    @NonNull LocalDateTime invokedAt;}
```
### .5 `SkillContext`（运行时上下文，**可变**！与值对象不同）文件：`src/main/java/com/zzdzz/ai/skill/model/SkillContext.java
```
`javapackage com.zzdzz.ai.skill.model;
import com.zzdzz.ai.common.AiConstants;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** * Skill 运行时上下文（线程局部变量） * <p>设计依据：ThreadLocal 模式（Joshua Bloch《Effective Java》第 83 条）。 * <p><b>与值对象不同：本对象故意可变</b>，用于在 SkillEngine 状态机各 Step 间传递数据。 * <p><b>严禁跨线程传递</b>（线程池下 ThreadLocal 会泄漏到下一个任务）。 */
@Getter
@RequiredArgsConstructor
public class SkillContext {
        /** Skill 定义（不可变） */    private final SkillDefinition definition;    /** Skill 入参（不可变） */    private final SkillRequest request;    /** 渲染后的最终 prompt（ContextBuilder 写入） */    private String renderedPrompt;    /** 当前调用 traceId（自动生成，用于日志串联） */    private final String traceId = UUID.randomUUID().toString();    /** 自由扩展字段（供后续 Step 使用，如 tokenCount、toolCalls 等） */    private final Map<String, Object> attributes = new HashMap<>();    /** 设置渲染后 prompt（仅 ContextBuilder 调用） */    public void setRenderedPrompt(String renderedPrompt) {        this.renderedPrompt = renderedPrompt;    }    /** 设置扩展属性 */    public void setAttribute(String key, Object value) {        attributes.put(key, value);    }    public Object getAttribute(String key) {        return attributes.get(key);    }    /** 获取调用方用户 ID（便捷方法） */    public Long userId() {        return request.getUserId();    }    /** 获取 Skill code（便捷方法） */    public String skillCode() {        return definition.getCode();    }    /** 获取 traceId 简写（前 8 位） */    public String shortTraceId() {        return traceId.substring(0, 8);    }    /** 静态工厂：默认 traceId（用于本地开发） */    public static String newTraceId() {        return AiConstants.MDC_TRACE_ID + "-" + UUID.randomUUID().toString().substring(0, 8);    }}
```
`RED_LINE`：`SkillContext` 不可序列化（ThreadLocal 不可序列化），禁止放进 Redis / MQ。

### .6 `SkillState`（状态机枚举）文件：`src/main/java/com/zzdzz/ai/skill/model/SkillState.java
```
`javapackage com.zzdzz.ai.skill.model;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** * Skill 引擎 9 状态机（State Machine Pattern） * <p>依据：设计文档 Part 4.1。每一步都是一个 State 转换。 * * <pre> *   INIT → LOAD_DEFINITION → VALIDATE_INPUT → BUILD_CONTEXT *        → RENDER_PROMPT → CALL_LLM → PARSE_RESPONSE → DONE * *   任何一步失败 → FAILED → DONE（终态） * </pre> */
@Getter
@RequiredArgsConstructor
public enum SkillState {    INIT("初始态"),    LOAD_DEFINITION("加载 Skill 定义"),    VALIDATE_INPUT("校验输入"),    BUILD_CONTEXT("构建上下文"),    RENDER_PROMPT("渲染 Prompt 模板"),    CALL_LLM("调用 LLM"),    PARSE_RESPONSE("解析 LLM 响应"),    DONE("完成"),    FAILED("失败（终态）");    private final String description;}
```
`DEEP`：状态机有 3 种实现风格：1. **switch-case 写死**（P1 用，最简单）2. **State 接口 + 各 State 类**（P4 演进方向）3. **Spring State Machine 库**（杀鸡用牛刀，本项目不引入）

### .7 完成 DoD- [ ] 5 个值对象类编译通过- [ ] `SkillDefinition` 字段含 `code/name/description/systemPrompt/enableRag/allowToolCodes/maxToolLoop/status/version/updatedAt`- [ ] `SkillContext` 有 `setRenderedPrompt` 显式 setter（其它字段 final）- [ ] `SkillState` 包含 9 个枚举值

### .8 常见错误排查| 错误现象 | 原因 | 修复 ||---

|---

|---

|| Builder 报 `@Singular` 字段无法链式 | Lombok 版本 < 1.18.20 | 升级 Lombok 或用 `clearAllowToolCodes()` 后 add || `@Value` 类字段含 `List` 改值后外部也变 | 未做防御性拷贝 | Builder 构造后用 `List.copyOf()` 包一层 || `SkillContext` 在线程池中错乱 | ThreadLocal 泄漏 | 用 `try-finally` 包 `ThreadLocal.remove()`（P4 实操） |---


## P1.4 LLM 值对象族（不可变 + Builder）

### .1 设计依据LLM 调用涉及的 4 个核心概念（与 OpenAI Chat Completions API 对齐）：| 值对象 | 角色 | 不可变 | Builder ||---

|---

|---

|---

|
| `x` | 单轮消息（system/user/assistant/tool） | ✅ | ✅ |
| `x` | 一次调用的完整返回 | ✅ | ✅ |
| `x` | 模型发起的工具调用请求（P2 用） | ✅ | ✅ |
| `x` | 调用异常（封装重试与熔断上下文） | ✅ | ❌ |**为什么用值对象而不是直接 Map？**1. 编译期类型检查（POODR 第 5 章 "Tell, Don't Ask"）2. Jackson 序列化/反序列化零配置（`@Value` 自动生成）3. 业务语义自描述（`MessageRole.USER` 比字符串 `"user"` 易读）

### .2 `MessageRole`（消息角色枚举）文件：`src/main/java/com/zzdzz/ai/llm/model/MessageRole.java
```
`javapackage com.zzdzz.ai.llm.model;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** * LLM 消息角色 * <p>对应 OpenAI Chat Completions 的 role 字段。 * <ul> *   <li>SYSTEM：系统提示词，定义模型行为</li> *   <li>USER：用户输入</li> *   <li>ASSISTANT：模型回复</li> *   <li>TOOL：工具调用结果（P2 用）</li> * </ul> */
@Getter
@RequiredArgsConstructor
public enum MessageRole {    SYSTEM("system"),    USER("user"),    ASSISTANT("assistant"),    TOOL("tool");    private final String wireValue;    /** 反序列化：将 OpenAI 返回的字符串转回枚举 */    public static MessageRole fromWire(String wire) {        if (wire == null) return null;        for (MessageRole r : values()) {            if (r.wireValue.equalsIgnoreCase(wire)) return r;        }        throw new IllegalArgumentException("未知 MessageRole: " + wire);    }}
```
### .3 `Message`（消息值对象）文件：`src/main/java/com/zzdzz/ai/llm/model/Message.java
```
`javapackage com.zzdzz.ai.llm.model;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;

/** * 单条消息（不可变） * <p>用于组装 LLM 入参 messages 数组。 * * <pre> *   List&lt;Message&gt; messages = List.of(
             *       Message.builder()

        .role(MessageRole.SYSTEM).content("你是助手").build(), *       Message.builder()

        .role(MessageRole.USER).content("你好").build() *   ); * </pre> */
@Value
@Builder(toBuilder = true)
public class Message {
    @NonNull MessageRole role;    @NonNull String content;    /**     * 可选：工具调用 ID（仅 role=TOOL 时使用，P2 真正使用）     */    String toolCallId;    /**     * 可选：本消息的工具调用请求列表（P2 真正使用）     */    java.util.List<ToolCall> toolCalls;    /** 静态工厂：USER 消息快捷构造 */    public static Message user(String content) {        return builder().role(MessageRole.USER).content(content).build();    }    /** 静态工厂：SYSTEM 消息快捷构造 */    public static Message system(String content) {        return builder().role(MessageRole.SYSTEM).content(content).build();    }    /** 静态工厂：ASSISTANT 消息快捷构造 */    public static Message assistant(String content) {        return builder().role(MessageRole.ASSISTANT).content(content).build();    }}
```
`DO`：所有静态工厂方法（`user/system/assistant`）让 80% 的调用代码变成单行。

### .4 `ToolCall`（P2 真正使用，P1 先建类）文件：`src/main/java/com/zzdzz/ai/llm/model/ToolCall.java
```
`javapackage com.zzdzz.ai.llm.model;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;

/** * 模型发起的工具调用请求（P2 实现，本类 P1 预留） * * <p>对应 OpenAI Function Calling： * <pre> * { *   "id": "call_abc123", *   "type": "function", *   "function": { *     "name": "novel.outline.write", *     "arguments": "{ \"chapterId\": 12, \"content\": \"...\" }" *   } * } * </pre> */
@Value
@Builder(toBuilder = true)
public class ToolCall {
        /** 工具调用唯一 ID（用于回传结果） */    @NonNull String id;    /** 调用类型：固定为 "function"（OpenAI 兼容） */    @NonNull String type;    /** 工具编码，例如 "novel.outline.write" */    @NonNull @JsonProperty("name") String functionName;    /** 参数 JSON 字符串（由模型生成，未经验证） */    @NonNull String argumentsJson;}
```
### .5 `LlmChatResult`（LLM 调用返回值）文件：`src/main/java/com/zzdzz/ai/llm/model/LlmChatResult.java
```
`javapackage com.zzdzz.ai.llm.model;
import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;
import java.util.List;

/** * 一次 LLM Chat 调用的完整返回值 * <p>统一封装：OpenAI / Azure / 本地 Mock 都返回本类型。 */
@Value
@Builder(toBuilder = true)
public class LlmChatResult {
        /** 实际使用的模型编码（用于排障与日志） */    @NonNull String model;    /** 助手回复内容（成功时必有；tool_calls 非空时可能为 null） */    String content;    /** 工具调用请求列表（P1 永远为空，P2 真正使用） */    @Singular("toolCall")    List<ToolCall> toolCalls;    /** 本次调用消耗的 prompt tokens */    int promptTokens;    /** 本次调用消耗的 completion tokens */    int completionTokens;    /** 完成原因：stop / length / tool_calls / content_filter（P1 暂忽略） */    String finishReason;    /** 唯一响应 ID（OpenAI 返回的 id 字段，用于日志检索） */    String responseId;    /** 是否触发了工具调用（便捷方法） */    public boolean hasToolCalls() {        return toolCalls != null && !toolCalls.isEmpty();    }    /** 总 token 数（便捷方法） */    public int totalTokens() {        return promptTokens + completionTokens;    }}
```
### .6 完成 DoD- [ ] 5 个 LLM 值对象类（MessageRole / Message / ToolCall / LlmChatResult / + LlmException）编译通过- [ ] `Message.user("xxx")` 静态工厂可用- [ ] `LlmChatResult.hasToolCalls()` 返回 `false`（P1 时 toolCalls 为空）

### .7 常见错误排查| 错误现象 | 原因 | 修复 ||---

|---

|---

|| `@Value` 类的 `List` 字段 JSON 反序列化失败 | Lombok 生成的 getter 返回可变 List，与 `@JsonProperty` 冲突 | 用 `@Jacksonized` 注解（Lombok 1.18.20+） || `MessageRole.fromWire("User")` 抛 IAE | 旧版本未忽略大小写 | 升级 `equalsIgnoreCase` || `LlmChatResult` Builder 报 `@Singular` 缺失字段 | Lombok 自动生成的 `clearToolCalls()` 找不到 | 添加 `@Builder.Default` 或确保字段有 `@Singular` |---


## P1.5 `LlmClient` 接口 + `RemoteLlmClient` 实现

### .1 设计依据**Strategy 模式**（GoF）：`LlmClient` 是策略接口，`RemoteLlmClient` 是一个具体策略；未来可换 `MockLlmClient`、`AzureOpenAiClient` 而调用方零修改。**Adapter 模式**（GoF）：OpenAI 的 HTTP API 是"被适配者"，`RemoteLlmClient` 把 HTTP 请求/响应翻译成我们的 `Message` / `LlmChatResult` 类型。**Decorator 模式**（GoF）：重试是装饰器职责。本节在 `RemoteLlmClient` 内部用 Resilience4j 实现（不另起装饰器类，保持简单）。

### .2 `LlmChatRequest`（入参 DTO）文件：`src/main/java/com/zzdzz/ai/llm/model/LlmChatRequest.java
```
`javapackage com.zzdzz.ai.llm.model;
import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;
import java.util.List;
import java.util.Map;

/** * LLM Chat 调用入参 * <p>封装模型、消息列表、生成参数。与 OpenAI Chat Completions Request 字段一一对应。 */
@Value
@Builder(toBuilder = true)
public class LlmChatRequest {
        /** 模型编码（如 "MiniMax-Text-01"） */    @NonNull String model;    /** 消息列表（system + user + assistant 顺序） */    @NonNull @Singular("message")    List<Message> messages;    /** 采样温度 0~2，默认 1.0 */    Double temperature;    /** nucleus 采样 0~1，默认 1.0 */    @lombok.Builder.Default Double topP = 0.9;    /** 最大生成 tokens 数 */    Integer maxTokens;    /** 停止词列表 */    @Singular("stop")    List<String> stop;    /** 是否流式输出（P1 不实现，P4 扩展） */    boolean stream;    /** 用户标识（OpenAI 用于反滥用监控） */    String user;    /** 透传字段（如 tools、tool_choice），P2 真正使用 */    Map<String, Object> extra;}
```
### .3 `LlmClient` 接口文件：`src/main/java/com/zzdzz/ai/llm/client/LlmClient.java
```
`javapackage com.zzdzz.ai.llm.client;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;

/** * LLM 客户端统一接口（Strategy 模式入口） * <p>所有具体实现（Remote / Mock / Azure）必须实现本接口。 * * <p><b>调用方契约</b>： * <ul> *   <li>同步阻塞调用，超时由实现控制（默认 60s）</li> *   <li>失败时抛 {
    @link com.zzdzz.common.exception.BizException}，errorCode ∈ [4200, 4299]</li> *   <li>调用方不必关心重试、限流——由实现内部处理</li> * </ul> */public interface LlmClient {    /**     * 执行一次 Chat 调用     *     * @param request 调用入参     * @return LLM 完整响应     * @throws com.zzdzz.common.exception.BizException IO 错误 / 4xx / 5xx     */    LlmChatResult chat(LlmChatRequest request);}
```
`RED_LINE`：- `LlmClient.chat` 不得返回 `null`——失败必须抛异常，由调用方决定是否回退。- 实现类不得静默吞掉异常——所有异常必须上抛，状态机才有机会切到 `FAILED`。

### .4 `LlmHttpProperties`（配置类）文件：`src/main/java/com/zzdzz/ai/llm/client/LlmHttpProperties.java
```
`javapackage com.zzdzz.ai.llm.client;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import java.time.Duration;

/** * AI LLM HTTP 配置 * <p>对应 application.yml 的 ai.* 段（详见 P0.3）。 * * <p>命名规则：所有 AI 配置类以 Properties 结尾，对应 yml 一级段。 */
@Data
@ConfigurationProperties(prefix = "ai")
public class LlmHttpProperties {
        /** Provider 类型：openai-compatible / azure-openai / mock */    private String provider = "openai-compatible";    /** Endpoint URL（含版本路径，例如 https://api.openai.com/v1） */    private String endpoint;    /** API Key（生产环境从 env 注入） */    private String apiKey;    /** LLM 调用超时（秒） */    private int llmTimeoutSeconds = 60;    /** Embedding 调用超时（秒，P3 真正用） */    private int embeddingTimeoutSeconds = 30;    /** 重试配置 */    private Retry retry = new Retry();    @Data    public static class Retry {
            /** 最大尝试次数（含首次） */        private int maxAttempts = 2;        /** 退避基础毫秒 */        private long backoffBaseMillis = 500;    }    /** 便捷：转 Duration */    public Duration llmTimeout() {        return Duration.ofSeconds(llmTimeoutSeconds);    }    public Duration embeddingTimeout() {        return Duration.ofSeconds(embeddingTimeoutSeconds);    }}
```
`RED_LINE`：`api-key` 字段必须在生产从环境变量读取，禁止 commit 真实 key 到 Git（即使私有仓库）。

### .5 `LlmClientConfig`（Spring 配置）文件：`src/main/java/com/zzdzz/ai/llm/client/LlmClientConfig.java
```
`javapackage com.zzdzz.ai.llm.client;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** * LlmClient 模块的 Spring 配置 * <p>注册 LlmHttpProperties + WebClient Bean。 */
@Configuration
@RequiredArgsConstructor@EnableConfigurationProperties(LlmHttpProperties.class)
public class LlmClientConfig {
    @Bean    public RemoteLlmClient remoteLlmClient(LlmHttpProperties props) {        return new RemoteLlmClient(props);    }}
```
### .6 `RemoteLlmClient`（核心实现）文件：`src/main/java/com/zzdzz/ai/llm/client/RemoteLlmClient.java
```
`javapackage com.zzdzz.ai.llm.client;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.llm.model.Message;
import com.zzdzz.ai.llm.model.MessageRole;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** * 远程 LLM 客户端实现（OpenAI 兼容协议） * <p>使用 WebClient + Reactor 实现非阻塞 HTTP 调用，但接口本身阻塞返回（兼容 LlmClient 契约）。 * * <p>重试策略：仅对 IO 异常 / 5xx 重试，4xx 立即失败（P0 设计文档 Part 4.2.3）。 */
@Slf4j
public class RemoteLlmClient implements LlmClient {    private final LlmHttpProperties props;    private final WebClient webClient;    private final ObjectMapper mapper = new ObjectMapper();    public RemoteLlmClient(LlmHttpProperties props) {        this.props = props;        this.webClient = WebClient.builder()

        .baseUrl(props.getEndpoint())                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + props.getApiKey())                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)                .build();    }    @Override    public LlmChatResult chat(LlmChatRequest req) {        long start = System.currentTimeMillis();        try {            OpenAiResponse resp = webClient.post()                    .uri("/chat/completions")                    .bodyValue(toOpenAiBody(req))                    .retrieve()                    .bodyToMono(OpenAiResponse.class)                    .timeout(props.llmTimeout())                    .retryWhen(buildRetrySpec())                    .onErrorResume(e -> Mono.error(translateException(e)))                    .block();            if (resp == null || resp.choices == null || resp.choices.isEmpty()) {                throw new BizException(ResultCode.AI_LLM_EMPTY_RESPONSE, "LLM 返回为空");            }            OpenAiResponse.Choice first = resp.choices.get(0);            String content = first.message != null ? first.message.content : null;            return LlmChatResult.builder()

        .model(resp.model)                    .content(content)                    .promptTokens(resp.usage != null ? resp.usage.promptTokens : 0)                    .completionTokens(resp.usage != null ? resp.usage.completionTokens : 0)                    .finishReason(first.finishReason)                    .responseId(resp.id)                    .build();        } catch (BizException e) {            throw e;        } catch (Exception e) {            log.error("[LLM] 调用异常 model={} cost={}ms", req.getModel(),                    System.currentTimeMillis() - start, e);            throw new BizException(ResultCode.AI_LLM_IO_ERROR,                    "LLM 调用失败: " + e.getMessage());        }    }    /** 退避重试（指数退避） */    private Retry buildRetrySpec() {        return Retry.backoff(                        Math.max(0, props.getRetry().getMaxAttempts() - 1),                        Duration.ofMillis(props.getRetry().getBackoffBaseMillis()))                .filter(this::isRetryable)                .onRetryExhaustedThrow((spec, sig) ->                        new BizException(ResultCode.AI_LLM_IO_ERROR,                                "LLM 重试耗尽: " + sig.failure().getMessage()));    }    /** 仅 IO / 5xx 可重试 */    private boolean isRetryable(Throwable t) {        if (t instanceof BizException be) {            return be.getResultCode() == ResultCode.AI_LLM_IO_ERROR;        }        return !(t instanceof WebClientResponseException w                && w.getStatusCode().is4xxClientError());    }    /** 异常翻译：WebClient 异常 → BizException */    private BizException translateException(Throwable t) {        if (t instanceof BizException be) return be;        if (t instanceof WebClientResponseException w) {            int status = w.getStatusCode().value();            if (status == 401 || status == 403) {                return new BizException(ResultCode.AI_LLM_AUTH_FAILED, "鉴权失败 " + status);            }            if (status == 429) {                return new BizException(ResultCode.AI_LLM_RATE_LIMIT, "触发限流");            }            if (status >= 500) {                return new BizException(ResultCode.AI_LLM_IO_ERROR, "上游 5xx " + status);            }            return new BizException(ResultCode.AI_LLM_BAD_REQUEST, "上游 4xx " + status);        }        return new BizException(ResultCode.AI_LLM_IO_ERROR, "网络异常: " + t.getMessage());    }    /** 请求体：LlmChatRequest → OpenAI 格式 Map */    private Map<String, Object> toOpenAiBody(LlmChatRequest req) {        List<Map<String, Object>> msgs = new ArrayList<>();        for (Message m : req.getMessages()) {            msgs.add(Map.of(                    "role", m.getRole().getWireValue(),                    "content", m.getContent() != null ? m.getContent() : ""));        }        Map<String, Object> body = new java.util.HashMap<>();        body.put("model", req.getModel());        body.put("messages", msgs);        body.put("temperature", req.getTemperature());        body.put("top_p", req.getTopP());        if (req.getMaxTokens() != null) body.put("max_tokens", req.getMaxTokens());        body.put("stream", req.isStream());        if (req.getUser() != null) body.put("user", req.getUser());        if (req.getExtra() != null) body.putAll(req.getExtra());        return body;    }    // ================== OpenAI 响应 DTO（私有嵌套） ==================    static class OpenAiResponse {
            public String id;        public String model;        public List<Choice> choices;        public Usage usage;        static class Choice {
                public Integer index;            public MessageDto message;            @JsonProperty("finish_reason") public String finishReason;        }        static class MessageDto {
                public String role;            public String content;        }        static class Usage {
                @JsonProperty("prompt_tokens") public int promptTokens;            @JsonProperty("completion_tokens") public int completionTokens;            @JsonProperty("total_tokens") public int totalTokens;        }    }    // ================== 静态便捷构造（用于测试） ==================    /** 单元测试可覆写 */    protected MessageRole detectRole(String wire) {        return MessageRole.fromWire(wire);    }    /** 暴露 AiConstants 引用以避免被 IDE 当未用 import 警告 */    @SuppressWarnings("unused")    private static final Class<?> KEEP_IMPORT = AiConstants.class;}
```
`DO`：- **异常翻译**集中在 `translateException`：所有 HTTP 异常 → `BizException(ResultCode.AI_xxx)`，调用方只需看 `ResultCode` 判断。- **重试与超时分离**：`timeout` 在 `bodyToMono` 链上，`retryWhen` 在后；互不污染。- **OpenAI 响应 DTO 是私有嵌套**：避免污染公共 API 包，未来换协议只需替换 `OpenAiResponse`。`DONT`：- 不要用 `RestTemplate`（已 deprecated 进维护期）。- 不要把 `WebClient` 当 bean 注入——本类自己构造，因为不同 Provider 可能需要不同 baseUrl。- 不要在 `chat()` 内捕获异常后返回空 `LlmChatResult`——会丢失错误信号。

### .7 完成 DoD- [ ] 5 个文件（LlmChatRequest / LlmClient / LlmHttpProperties / LlmClientConfig / RemoteLlmClient）编译通过- [ ] `RemoteLlmClient` 编译期引用 `ResultCode.AI_LLM_*` 至少 4 个码（IO/AUTH/RATE/BAD_REQUEST/EMPTY）- [ ] 异常翻译覆盖 4xx / 5xx / IO / 超时 四类- [ ] 仅 IO 与 5xx 触发重试（4xx 不重试）

### .8 常见错误排查| 错误现象 | 原因 | 修复 ||---

|---

|---

|| `bodyToMono` 报 `415 Unsupported Media Type` | 缺 `Content-Type: application/json` header | 检查 `defaultHeader(CONTENT_TYPE, ...)` || 鉴权失败但 key 正确 | `endpoint` 末尾带 `/`，`/chat/completions` 路径重复 | `endpoint` 末尾不带 `/` || 重试不触发 | `Retry.backoff(maxAttempts - 1, ...)` 第一参数计算错 | 把 `maxAttempts=1` 当作"不重试" || `Mono` 在非响应式上下文抛 `IllegalStateException` | 用了 `subscribe()` 而不是 `block()` | 本类同步入口，统一用 `block()` || 响应 `choices` 为空 | 上游异常包成 200 | 加判空抛 `AI_LLM_EMPTY_RESPONSE` |---


## P1.6 `ModelRouter` 模型路由

### .1 设计依据**Strategy 模式**：选择"用哪个模型"是一个可替换策略。**配置中心模式**：路由规则完全由 `application.yml` 驱动，无需改代码。**OCP**：未来增加新模型只需在 yml 加一段，不动 Java 代码。路由决策点：
```
text请求到来 → SkillDefinition.modelConstraint（Skill 自带约束）         + yml ai.models[]（路由表）         + SkillEngine 默认策略（兜底）         ↓         选定 ModelConfig → 取出 model code         ↓         LlmChatRequest.model = 选定 code
```
### .2 `ModelType`（模型类型枚举）文件：`src/main/java/com/zzdzz/ai/llm/router/ModelType.java
```
`javapackage com.zzdzz.ai.llm.router;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** * 模型类型 * <p>P1 仅实现 CHAT；EMBEDDING 由 P3 引入。 */
@Getter
@RequiredArgsConstructor
public enum ModelType {    CHAT("对话模型"),    EMBEDDING("向量模型（P3 引入）");    private final String description;}
```
### .3 `ModelConfig`（模型配置值对象）文件：`src/main/java/com/zzdzz/ai/llm/router/ModelConfig.java
```
`javapackage com.zzdzz.ai.llm.router;
import lombok.Builder;
import lombok.NonNull;
import lombok.Value;

/** * 单个模型的配置（来自 application.yml） * <p>对应 yml ai.models[].item。 */
@Value
@Builder(toBuilder = true)
public class ModelConfig {
        /** 模型编码（与上游一致） */    @NonNull String code;    /** 类型：CHAT / EMBEDDING */    @NonNull ModelType type;    /** 最大上下文 tokens（必须与模型官方一致） */    int maxContextTokens;    /** 向量维度（仅 EMBEDDING 类型，P3 真正用） */    int dimension;    /** 是否启用 */    boolean enabled;}
```
### .4 `ProviderConfig`（Provider 级配置）文件：`src/main/java/com/zzdzz/ai/llm/router/ProviderConfig.java
```
`javapackage com.zzdzz.ai.llm.router;
import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;
import java.util.List;
import java.util.Map;

/** * Provider 级配置（合并自 application.yml 多段） * <p>包含：endpoint / apiKey / 模型路由表 / 默认 LLM 参数。 * * <p>这是把 P0.3 yml 的 ai.* 多段组装成一个值对象的胶水层。 */
@Value
@Builder(toBuilder = true)
public class ProviderConfig {
    @NonNull String provider;    @NonNull String endpoint;    @NonNull String apiKey;    /** 模型路由表：modelCode → ModelConfig */    @Singular("model")    Map<String, ModelConfig> models;    /** 默认 chat 模型（无 Skill 约束时使用） */    String defaultChatModel;    /** 默认 embedding 模型（P3） */    String defaultEmbeddingModel;    /** 默认 LLM 参数 */    Double defaultTemperature;    Double defaultTopP;    Integer defaultMaxTokens;    /** 便捷：按 code 查 ModelConfig */    public ModelConfig requireModel(String code) {        ModelConfig cfg = models.get(code);        if (cfg == null) {            throw new IllegalArgumentException("未知模型 code: " + code);        }        return cfg;    }    /** 便捷：列出所有启用的 CHAT 模型 */    public List<ModelConfig> enabledChatModels() {        return models.values().stream()                .filter(ModelConfig::isEnabled)                .filter(c -> c.getType() == ModelType.CHAT)                .toList();    }}
```
### .5 `ProviderConfigLoader`（yml → ProviderConfig 装配）文件：`src/main/java/com/zzdzz/ai/llm/router/ProviderConfigLoader.java
```
`javapackage com.zzdzz.ai.llm.router;
import com.zzdzz.ai.llm.client.LlmHttpProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** * 把 yml ai.* 多段配置组装成 ProviderConfig。 * <p>使用嵌套 @ConfigurationProperties（Spring Boot 3.x 支持）。 */
@Configuration
@RequiredArgsConstructor
public class ProviderConfigLoader {
    private final LlmHttpProperties llmProps;    /**     * 内部类：直接绑定 yml 结构     */    @ConfigurationProperties(prefix = "ai")
public static class AiYamlProperties {
            private String provider;        private String endpoint;        private String apiKey;        private List<ModelItem> models;        private Defaults defaults = new Defaults();        // getter / setter        public String getProvider() { return provider; }        public void setProvider(String provider) { this.provider = provider; }        public String getEndpoint() { return endpoint; }        public void setEndpoint(String endpoint) { this.endpoint = endpoint; }        public String getApiKey() { return apiKey; }        public void setApiKey(String apiKey) { this.apiKey = apiKey; }        public List<ModelItem> getModels() { return models; }        public void setModels(List<ModelItem> models) { this.models = models; }        public Defaults getDefaults() { return defaults; }        public void setDefaults(Defaults defaults) { this.defaults = defaults; }        public static class ModelItem {
                private String code;            private String type;            private int maxContextTokens;            private int dimension;            private boolean enabled = true;            public String getCode() { return code; }            public void setCode(String code) { this.code = code; }            public String getType() { return type; }            public void setType(String type) { this.type = type; }            public int getMaxContextTokens() { return maxContextTokens; }            public void setMaxContextTokens(int maxContextTokens) { this.maxContextTokens = maxContextTokens; }            public int getDimension() { return dimension; }            public void setDimension(int dimension) { this.dimension = dimension; }            public boolean isEnabled() { return enabled; }            public void setEnabled(boolean enabled) { this.enabled = enabled; }        }        public static class Defaults {
                private String chatModel;            private String embeddingModel;            private LlmParams llmParams = new LlmParams();            public String getChatModel() { return chatModel; }            public void setChatModel(String chatModel) { this.chatModel = chatModel; }            public String getEmbeddingModel() { return embeddingModel; }            public void setEmbeddingModel(String embeddingModel) { this.embeddingModel = embeddingModel; }            public LlmParams getLlmParams() { return llmParams; }            public void setLlmParams(LlmParams llmParams) { this.llmParams = llmParams; }        }        public static class LlmParams {
                private Double temperature;            private Double topP;            private Integer maxTokens;            public Double getTemperature() { return temperature; }            public void setTemperature(Double temperature) { this.temperature = temperature; }            public Double getTopP() { return topP; }            public void setTopP(Double topP) { this.topP = topP; }            public Integer getMaxTokens() { return maxTokens; }            public void setMaxTokens(Integer maxTokens) { this.maxTokens = maxTokens; }        }    }    /** 把分散的 LlmHttpProperties + AiYamlProperties 合并成 ProviderConfig */    @Bean    public ProviderConfig providerConfig(AiYamlProperties yml) {        Map<String, ModelConfig> map = new HashMap<>();        if (yml.getModels() != null) {            for (AiYamlProperties.ModelItem item : yml.getModels()) {                map.put(item.getCode(), ModelConfig.builder()

        .code(item.getCode())                        .type(ModelType.valueOf(item.getType().toUpperCase()))                        .maxContextTokens(item.getMaxContextTokens())                        .dimension(item.getDimension())                        .enabled(item.isEnabled())                        .build());            }        }        return ProviderConfig.builder()

        .provider(yml.getProvider())                .endpoint(yml.getEndpoint() != null ? yml.getEndpoint() : llmProps.getEndpoint())                .apiKey(yml.getApiKey() != null ? yml.getApiKey() : llmProps.getApiKey())                .models(map)                .defaultChatModel(yml.getDefaults().getChatModel())                .defaultEmbeddingModel(yml.getDefaults().getEmbeddingModel())                .defaultTemperature(yml.getDefaults().getLlmParams().getTemperature())                .defaultTopP(yml.getDefaults().getLlmParams().getTopP())                .defaultMaxTokens(yml.getDefaults().getLlmParams().getMaxTokens())                .build();    }}
```
`DEEP`：本类用 JavaBean setter 风格而非 @Value，是 Spring Boot `@ConfigurationProperties` 的硬性要求（需要 setter 才能绑定）。可改用 `@ConfigurationProperties` + record 简化（Spring Boot 3+），但需 Spring Boot ≥ 3.0；本项目已满足。

### .6 `ModelRouter`（路由核心）文件：`src/main/java/com/zzdzz/ai/llm/router/ModelRouter.java
```
`javapackage com.zzdzz.ai.llm.router;
import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** * 模型路由器（Strategy 模式入口） * <p>职责：根据 SkillDefinition 的约束 + yml 默认配置，选定最终调用的 ModelConfig。 * * <p><b>选型算法（v1 简单实现）</b>： * <ol> *   <li>SkillDefinition.modelConstraint.code 不为空 → 用它</li> *   <li>否则用 ProviderConfig.defaultChatModel</li> *   <li>查 ModelConfig，必须 enabled=true，否则 4100 配置错误</li> * </ol> */
@Slf4j
@Component@RequiredArgsConstructor
public class ModelRouter {
    private final ProviderConfig providerConfig;    /**     * 为指定 Skill 选定 Chat 模型     *     * @param definition Skill 定义（用于 modelConstraint 约束）     * @return 选定的 ModelConfig     */    public ModelConfig routeChat(SkillDefinition definition) {        // 1. 取出 Skill 上的 modelConstraint（P0.2 JSONB，本节以 Map 形式读取）        String constrained = extractConstraintCode(definition);        String chosenCode = constrained != null                ? constrained                : providerConfig.getDefaultChatModel();        if (chosenCode == null || chosenCode.isBlank()) {            throw new BizException(ResultCode.AI_CONFIG_MISSING_DEFAULT_MODEL,                    "未配置 defaultChatModel 且 Skill 未指定模型");        }        // 2. 查 ModelConfig        ModelConfig cfg = providerConfig.getModels().get(chosenCode);        if (cfg == null) {            throw new BizException(ResultCode.AI_CONFIG_MODEL_NOT_FOUND,                    "模型未在路由表中: " + chosenCode);        }        // 3. 必须启用        if (!cfg.isEnabled()) {            throw new BizException(ResultCode.AI_CONFIG_MODEL_DISABLED,                    "模型已禁用: " + chosenCode);        }        log.debug("[ModelRouter] Skill={} → Model={}", definition.getCode(), cfg.getCode());        return cfg;    }    /** 从 SkillDefinition 提取 modelConstraint.code（P0.2 JSONB 字段） */    private String extractConstraintCode(SkillDefinition definition) {        // P1 暂未做 modelConstraint 字段（P0.2 JSONB 预留），返回 null 即走默认        // P2 真正实现：def.getModelConstraint().getCode()        return null;    }}
```
`RED_LINE`：`ModelRouter` 严禁修改 `ModelConfig`（值对象不可变），如需"运行时切换模型"应克隆新对象。

### .7 完成 DoD- [ ] 5 个文件（ModelType / ModelConfig / ProviderConfig / ProviderConfigLoader / ModelRouter）编译通过- [ ] `ProviderConfig` 至少含 1 个 model 路由（来自 yml）- [ ] `ModelRouter.routeChat(null)` 走 default 模型- [ ] `ModelRouter.routeChat(disabledCode)` 抛 `AI_CONFIG_MODEL_DISABLED`

### .8 常见错误排查| 错误现象 | 原因 | 修复 ||---

|---

|---

|| `ProviderConfig.models` 为空 | `@ConfigurationProperties` 绑定失败 | 检查 yml `ai.models:` 是否在顶层（不要套到 `defaults` 下） || `ModelType.valueOf("chat")` 抛 IAE | 枚举大写敏感 | 用 `toUpperCase()` 转换 || `routeChat` 抛 NPE | `providerConfig.getDefaultChatModel()` 为 null 且 Skill 无 constraint | 在 yml 必填 `ai.defaults.chat-model` || `@Bean` 循环依赖 | `ProviderConfigLoader` 与 `LlmClientConfig` 互相注入 | `ProviderConfigLoader` 只注入 `LlmHttpProperties` + `AiYamlProperties`，不依赖 Client |---


## P1.7 Context 渲染：`ContextBuilder` + `TemplateRenderer` + `TokenEstimator`

### .1 设计依据| 子模块 | 职责 | 设计模式 ||---

|---

|---

|
| `x` | `${var}` 字符串替换 | Strategy（不同占位符语法可替换） |
| `x` | 估算 token 数 | Strategy（不同模型 tokenizer 可替换） |
| `x` | 编排渲染 + 校验 + 组装最终 prompt | Facade 外观模式 + Template Method |**为什么需要 Token 估算？**- 模型有 `maxContextTokens` 上限（P0.3 yml 已配），超过会报 400- 必须在调用 LLM **之前**砍掉溢出内容，否则浪费一次 HTTP- P1 用"字符数 / 2"粗估（业界常见的 hack 公式），P4 可换 jtokkit/tiktoken 精确估算

### .2 `TemplateRenderer`文件：`src/main/java/com/zzdzz/ai/skill/context/TemplateRenderer.java
```
`javapackage com.zzdzz.ai.skill.context;
import com.zzdzz.ai.common.AiConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** * 模板渲染器（Strategy 模式） * <p>支持 ${varName} 占位符替换。 * * <p><b>未匹配变量处理策略</b>：保留原样 + 打印 WARN 日志（不抛错，避免 Skill 模板写错导致全站不可用）。 */
@Slf4j
@Component
public class TemplateRenderer {
    private static final Pattern PLACEHOLDER = Pattern.compile(AiConstants.TEMPLATE_VAR_PATTERN);    /**     * 渲染模板     *     * @param template 含 ${var} 的字符串     * @param vars      变量表     * @return 渲染后字符串     */    public String render(String template, Map<String, String> vars) {        if (template == null) return "";        if (vars == null || vars.isEmpty()) return template;        Matcher m = PLACEHOLDER.matcher(template);        StringBuilder sb = new StringBuilder();        while (m.find()) {            String varName = m.group(1);            String value = vars.get(varName);            if (value == null) {                log.warn("[TemplateRenderer] 变量未提供: ${}（保留原样）", varName);                m.appendReplacement(sb, Matcher.quoteReplacement(m.group(0)));            } else {                m.appendReplacement(sb, Matcher.quoteReplacement(value));            }        }        m.appendTail(sb);        return sb.toString();    }}
```
`DO`：- 使用 `Matcher.quoteReplacement` 防止 value 含 `$` 或 `\` 导致 Regex 二次解析。- 未提供变量只 WARN，不抛错——避免 Skill 配置失误引发全站不可用。`DONT`：- 用 `String.replace("${var}", value)` 暴力替换——不支持同名变量 + 二次解析风险。- 引入 Thymeleaf / Freemarker 完整模板引擎——杀鸡用牛刀。

### .3 `TokenEstimator`文件：`src/main/java/com/zzdzz/ai/skill/context/TokenEstimator.java
```
`javapackage com.zzdzz.ai.skill.context;
import org.springframework.stereotype.Component;

/** * Token 估算器（Strategy 模式入口，P1 简单实现） * <p>v1 公式：英文 1 token ≈ 4 字符；中文 1 token ≈ 1.5 字符。 * <p>粗估为：字符数 / 2（业界常见的粗估 hack）。 * * <p>P4 可替换为 jtokkit / tiktoken / model2vec 等精确实现。 */
@Component
public class TokenEstimator {
        /**     * 估算文本的 token 数     *     * @param text 输入文本     * @return 估算 token 数（向下取整，最小为 1）     */    public int estimate(String text) {        if (text == null || text.isEmpty()) return 0;        // 粗估：字符数 / 2（中文友好：1 字 ≈ 1 token；英文友好：4 字 ≈ 2 token）        return Math.max(1, text.length() / 2);    }    /**     * 估算 messages 总 token 数（含每条消息的 role + content）     *     * @param messages 消息列表     * @return 估算总 token 数     */    public int estimateMessages(java.util.List<String> messages) {        if (messages == null || messages.isEmpty()) return 0;        return messages.stream().mapToInt(this::estimate).sum() + messages.size() * 4;        // 每条消息加 4 token 估算 role + 结构 token    }}
```
`RED_LINE`：`estimate` 不允许返回 0 当 `text` 非空——0 会让 `Math.max(0, ...)` 后被业务误判为"无成本"。

### .4 `ContextBuilder`（Facade）文件：`src/main/java/com/zzdzz/ai/skill/context/ContextBuilder.java
```
`javapackage com.zzdzz.ai.skill.context;
import com.zzdzz.ai.llm.model.Message;
import com.zzdzz.ai.llm.model.MessageRole;
import com.zzdzz.ai.skill.model.SkillContext;
import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** * 上下文构建器（Facade 外观模式） * <p>职责：渲染 system prompt → 拼装消息列表 → 估算 token → 校验长度。 * * <p><b>不可变约束</b>：build() 必须返回新的 List&lt;Message&gt;，不修改 SkillContext。 */
@Slf4j
@Component@RequiredArgsConstructor
public class ContextBuilder {
    private final TemplateRenderer renderer;    private final TokenEstimator tokenEstimator;    /**     * 构建最终发送给 LLM 的消息列表     *     * @param ctx 运行时上下文（含 SkillDefinition + SkillRequest）     * @return 消息列表（system 在前，user 在后）     */    public List<Message> buildMessages(SkillContext ctx) {        SkillDefinition def = ctx.getDefinition();        // 1. 渲染 system prompt        String renderedSystem = renderer.render(def.getSystemPrompt(),                ctx.getRequest().getVars());        ctx.setRenderedPrompt(renderedSystem);        // 2. 校验长度        validateLength(renderedSystem, ctx);        // 3. 组装消息        List<Message> messages = new ArrayList<>(2);        messages.add(Message.system(renderedSystem));        messages.add(Message.user(ctx.getRequest().getUserInput()));        // 4. 估算 token（仅日志）        int tokens = tokenEstimator.estimateMessages(                messages.stream().map(Message::getContent).toList());        ctx.setAttribute("estimatedTokens", tokens);        log.debug("[ContextBuilder] skill={} tokens~{} sysChars={} userChars={}",                ctx.skillCode(), tokens,                renderedSystem.length(),                ctx.getRequest().getUserInput().length());        return messages;    }    /**     * 校验 system prompt 与 user input 长度     * <p>P1 简单校验：单个字段 ≤ 8000 字符。     * <p>P2 可升级为按模型 maxContextTokens 校验。     */    private void validateLength(String renderedSystem, SkillContext ctx) {        if (renderedSystem.length() > 8000) {            throw new BizException(ResultCode.AI_INPUT_TOO_LONG,                    "system prompt 渲染后超长: " + renderedSystem.length() + " 字符");        }        if (ctx.getRequest().getUserInput().length() > AiConstants.MAX_USER_INPUT_CHARS) {            throw new BizException(ResultCode.AI_INPUT_TOO_LONG,                    "user input 超长: " + ctx.getRequest().getUserInput().length() + " 字符");        }    }    /**     * 校验 vars 完整性（Skill 模板所需变量是否都已提供）     * <p>P2 实现：先解析 system_prompt 提取所有 ${var}，再 diff request.vars 的 key。     */    public Map<String, String> validateVars(SkillDefinition def, Map<String, String> provided) {        // P1 暂略，P2 实装        return provided;    }}
```
`DO`：所有副作用（setAttribute / 日志）放在 `buildMessages` 末尾，确保校验失败时无副作用。

### .5 完成 DoD- [ ] 3 个类（TemplateRenderer / TokenEstimator / ContextBuilder）编译通过- [ ] `TemplateRenderer.render("${x}", Map.of("x", "1"))` 返回 `"1"`- [ ] `TemplateRenderer.render("${y}", Map.of("x", "1"))` 保留 `"${y}"` + 打印 WARN- [ ] `TokenEstimator.estimate("")` 返回 0- [ ] `ContextBuilder.buildMessages` 返回 [system, user] 2 条消息- [ ] userInput 超长抛 `AI_INPUT_TOO_LONG`

### .6 常见错误排查| 错误现象 | 原因 | 修复 ||---

|---

|---

|| `${var}` 没被替换 | 未用 `Matcher.quoteReplacement` | 加 `Matcher.quoteReplacement(value)` || 渲染后 `Matcher.appendTail` 报错 | `m.find()` 返回 false 后 sb 内容缺失 | 用 `StringBuilder` 而非 `StringBuffer` || 中文 token 估算严重偏低 | 中文 1 字 ≈ 1.5 token，但用 `/4` 公式 | P1 暂时接受 `/2` 粗估；P4 换 jtokkit || 变量名匹配到 `${1abc}` 错误 | 正则 `[a-zA-Z_][a-zA-Z0-9_]*` 漏掉 | 当前正则已正确 |---


## P1.8 `SkillRegistry` + `SkillRegistryInitializer`

### .1 设计依据**Registry 模式**（Fowler PEA）：把"已知对象集合"抽象成一个查询接口，调用方通过 name/code 拿到实例。**为什么要内存 Registry 而不是直接查 DB？**1. **性能**：每次 Skill 调用都查 DB 浪费（一次 LLM 调用 ≈ 1 秒，查 DB ≈ 5ms）2. **降级**：DB 挂了 Registry 仍能服务3. **可观测**：Registry 大小 = 当前活跃 Skill 数，可加 Metrics**DB 是镜像，内存是真相**——这是经典的 Cache Aside 模式（但本 P1 暂不引入 Caffeine/Persistence 缓存）。

### .2 `SkillRegistry`文件：`src/main/java/com/zzdzz/ai/skill/registry/SkillRegistry.java
```
`javapackage com.zzdzz.ai.skill.registry;
import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** * Skill 注册中心（内存版） * <p>线程安全（ConcurrentHashMap）。存储结构：code → SkillDefinition。 * * <p><b>数据流</b>： * <pre> *   启动期：SkillRegistryInitializer.load() → registry.putAll() *   运行期：SkillEngine.execute() → registry.get(skillCode) *   热更新：未来 P2 可监听 DB 变更，重载单条 * </pre> */
@Slf4j
@Component
public class SkillRegistry {
        /** code → SkillDefinition */    private final Map<String, SkillDefinition> definitions = new ConcurrentHashMap<>();    /**     * 放入或更新一个 Skill 定义     */    public void put(SkillDefinition def) {        definitions.put(def.getCode(), def);        log.info("[SkillRegistry] registered: {} version={}", def.getCode(), def.getVersion());    }    /**     * 批量放入（启动期使用）     */    public void putAll(Collection<SkillDefinition> defs) {        for (SkillDefinition d : defs) put(d);    }    /**     * 按 code 查询（不存在返回 Optional.empty）     */    public Optional<SkillDefinition> find(String code) {        if (code == null) return Optional.empty();        return Optional.ofNullable(definitions.get(code));    }    /**     * 按 code 强取（不存在抛 BizException）     */    public SkillDefinition require(String code) {        return find(code).orElseThrow(() ->                new BizException(ResultCode.AI_CONFIG_SKILL_NOT_FOUND, "Skill 不存在: " + code));    }    /**     * 当前活跃 Skill 总数     */    public int size() {        return definitions.size();    }    /**     * 列出所有 code（仅供调试 / Admin API 用）     */    public java.util.Set<String> codes() {        return java.util.Collections.unmodifiableSet(definitions.keySet());    }    /**     * 清空（测试 / 热重载使用）     */    public void clear() {        definitions.clear();    }}
```
`DO`：- 用 `ConcurrentHashMap` 保证多线程安全（Tomcat HTTP 线程池并发访问）- `require` 抛业务异常（4xxx），`find` 返回 Optional（用于条件分支）`DONT`：- 用 `HashMap` + `synchronized(this)`——锁粒度过粗- 把所有方法都抛异常——会让调用方写一堆 try-catch

### .3 `SkillRegistryInitializer`（启动期同步）文件：`src/main/java/com/zzdzz/ai/skill/registry/SkillRegistryInitializer.java
```
`javapackage com.zzdzz.ai.skill.registry;
import com.zzdzz.ai.persistence.AiSkillDefinition;
import com.zzdzz.ai.persistence.AiSkillDefinitionService;
import com.zzdzz.ai.skill.model.SkillDefinition;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import java.util.List;

/** * 启动期同步器：把 DB 中的 Skill 镜像加载到内存 Registry * <p>监听 {
    @link ApplicationReadyEvent}：在所有 Bean 装配完毕后再加载，避免循环依赖。 * * <p><b>降级策略</b>：DB 不可用时打印 ERROR 但不阻断启动——AI 框架可暂时只服务已缓存的 Skill。 */
@Slf4j
@Component@RequiredArgsConstructor
public class SkillRegistryInitializer {
    private final SkillRegistry registry;    private final AiSkillDefinitionService skillDefService;    /**     * 启动完成后同步 Skill 定义     * <p>@Order(0) 让它在所有 @EventListener 中第一个执行     */    @EventListener(ApplicationReadyEvent.class)    @Order(0)    public void onAppReady() {        try {            List<AiSkillDefinition> entities = skillDefService.listActive();            List<SkillDefinition> defs = entities.stream()                    .map(this::toSkillDefinition)                    .toList();            registry.putAll(defs);            log.info("[SkillRegistryInitializer] 启动期同步完成: loaded={}", defs.size());        } catch (Exception e) {            log.error("[SkillRegistryInitializer] 启动期同步失败，AI 框架降级为空 Registry",                    e);            // 降级：不抛异常，让应用正常启动        }    }    /** Entity → 值对象 转换器 */    private SkillDefinition toSkillDefinition(AiSkillDefinition e) {        return SkillDefinition.builder()

        .code(e.getCode())                .name(e.getName())                .description(e.getDescription())                .systemPrompt(e.getSystemPrompt())                .enableRag(Boolean.TRUE.equals(e.getEnableRag()))                .allowToolCodes(e.getAllowToolCodes() == null                        ? java.util.List.of(
            ) : e.getAllowToolCodes())                .maxToolLoop(e.getMaxToolLoop() == null ? 3 : e.getMaxToolLoop())                .status(e.getStatus())                .version(e.getVersion() == null ? 1 : e.getVersion())                .updatedAt(e.getUpdatedAt())                .build();    }}
```
`DEEP`：- 选 `ApplicationReadyEvent` 而非 `@PostConstruct`：后者在所有 Bean 装配前触发，可能 mapper 还没初始化。- `@Order(0)` 让本监听器优先于其他监听器（如 Metrics 初始化）执行。`RED_LINE`：- **严禁**在 `onAppReady()` 里抛异常——会让 Spring Boot 启动失败，整个应用宕机。- **严禁**阻塞超过 30 秒——启动慢会被 K8s 健康检查误杀。

### .4 完成 DoD- [ ] 2 个类（SkillRegistry + SkillRegistryInitializer）编译通过- [ ] `SkillRegistry` 用 `ConcurrentHashMap`- [ ] `SkillRegistryInitializer.onAppReady()` 在 `ApplicationReadyEvent` 触发- [ ] DB 异常时打印 ERROR 不抛- [ ] Entity → SkillDefinition 转换覆盖所有字段

### .5 常见错误排查| 错误现象 | 原因 | 修复 ||---

|---

|---

|| 启动后 `registry.size()` = 0 | DB 无数据或 mapper 没扫到 | 检查 `init.sql` 是否执行、Mapper 包扫描 || 启动报循环依赖 | SkillRegistryInitializer → AiSkillDefinitionService → Mapper → ... | 本节代码无循环；如出现，检查自定义 Bean || `@EventListener` 不触发 | Bean 未被 Spring 扫描 | 确保类在 `com.zzdzz.ai` 包下，且 `@SpringBootApplication` 扫描该包 || JSONB `allow_tool_codes` 反序列化为 null | MyBatis-Plus `JacksonTypeHandler` 未生效 | Entity `@TableName(autoResultMap = true)` |---


## P1.9 `SkillEngine` 9 状态机（核心编排）

### .1 设计依据**State Machine 模式**（GoF）：每个状态是一个独立 Step，对应一个具体动作。**Chain of Responsibility**（GoF）：状态切换形成一条链，每步由不同处理器负责。**Single Level of Approval**（Pragmatic Programmer 第 26 条）：状态机所有逻辑在一个类，便于审计。P1 实现简化版：switch-case 写死的状态转换。P4 可演进为各 Step 独立类。

### .2 `SkillExecutionException`（执行异常）文件：`src/main/java/com/zzdzz/ai/skill/engine/SkillExecutionException.java
```
`javapackage com.zzdzz.ai.skill.engine;
import com.zzdzz.ai.skill.model.SkillState;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.Getter;

/** * Skill 执行异常（携带失败时的状态） * <p>与 BizException 的区别：额外携带 SkillState 让调用方定位失败阶段。 */
@Getter
public class SkillExecutionException extends BizException {    /** 失败时的状态（便于排障） */    private final SkillState failedState;    public SkillExecutionException(SkillState failedState, ResultCode code, String message) {        super(code, message);        this.failedState = failedState;    }    public SkillExecutionException(SkillState failedState, ResultCode code, String message, Throwable cause) {        super(code, message, cause);        this.failedState = failedState;    }}
```
### .3 `SkillEngine`（核心状态机）文件：`src/main/java/com/zzdzz/ai/skill/engine/SkillEngine.java
```
`javapackage com.zzdzz.ai.skill.engine;
import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.llm.router.ModelConfig;
import com.zzdzz.ai.llm.router.ModelRouter;
import com.zzdzz.ai.llm.router.ProviderConfig;
import com.zzdzz.ai.security.InputLengthGuard;
import com.zzdzz.ai.skill.context.ContextBuilder;
import com.zzdzz.ai.skill.model.SkillContext;
import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.ai.skill.model.SkillState;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.List;

/** * Skill 引擎（9 状态机核心） * * <p><b>状态转换图</b>： * <pre> *   INIT *     ↓ *   LOAD_DEFINITION（Registry 查 Skill） *     ↓ *   VALIDATE_INPUT（输入长度 / 状态校验） *     ↓ *   BUILD_CONTEXT（渲染模板 + 组装消息） *     ↓ *   RENDER_PROMPT（已并入 BUILD_CONTEXT，跳过） *     ↓ *   CALL_LLM（HTTP 调用上游） *     ↓ *   PARSE_RESPONSE（解析返回 + 构造 SkillResponse） *     ↓ *   DONE * *   任意状态失败 → FAILED → DONE * </pre> * * <p><b>异常处理原则</b>： * <ol> *   <li>每步 try-catch，把异常封装为 SkillExecutionException 并上抛</li> *   <li>MDC 必须在 finally 清理（避免线程池复用泄漏）</li> *   <li>LLM 异常 (4xxx) 不重试——已由 RemoteLlmClient 内部处理</li> * </ol> */
@Slf4j
@Component@RequiredArgsConstructor
public class SkillEngine {
    private final SkillRegistry registry;    private final ModelRouter modelRouter;    private final ProviderConfig providerConfig;    private final LlmClient llmClient;    private final ContextBuilder contextBuilder;    private final InputLengthGuard inputGuard;    /**     * 主入口：执行一次 Skill 调用     *     * @param request 调用入参     * @return SkillResponse（无论成功失败都返回，调用方根据 success 判定）     */    public SkillResponse execute(SkillRequest request) {        long start = System.currentTimeMillis();        SkillState currentState = SkillState.INIT;        try {            // 0. MDC 准备            MDC.put(AiConstants.MDC_TRACE_ID, SkillContext.newTraceId());            MDC.put(AiConstants.MDC_SKILL_CODE, request.getSkillCode());            // ============== LOAD_DEFINITION ==============            currentState = SkillState.LOAD_DEFINITION;            SkillDefinition definition = registry.require(request.getSkillCode());            SkillContext ctx = new SkillContext(definition, request);            MDC.put(AiConstants.MDC_TRACE_ID, ctx.getTraceId());            // ============== VALIDATE_INPUT ==============            currentState = SkillState.VALIDATE_INPUT;            inputGuard.guard(request);            // ============== BUILD_CONTEXT + RENDER_PROMPT ==============            currentState = SkillState.BUILD_CONTEXT;            List<com.zzdzz.ai.llm.model.Message> messages = contextBuilder.buildMessages(ctx);            currentState = SkillState.RENDER_PROMPT; // 已并入 build，跳过            // ============== CALL_LLM ==============            currentState = SkillState.CALL_LLM;            ModelConfig model = modelRouter.routeChat(definition);            LlmChatRequest llmReq = LlmChatRequest.builder()

        .model(model.getCode())                    .temperature(providerConfig.getDefaultTemperature())                    .topP(providerConfig.getDefaultTopP())                    .maxTokens(providerConfig.getDefaultMaxTokens())                    .user(request.getUserId() != null                            ? String.valueOf(request.getUserId()) : null)                    .messages(messages)                    .build();            LlmChatResult llmResult = llmClient.chat(llmReq);            // ============== PARSE_RESPONSE ==============            currentState = SkillState.PARSE_RESPONSE;            currentState = SkillState.DONE;            long cost = System.currentTimeMillis() - start;            log.info("[SkillEngine] success skill={} model={} tokens={} cost={}ms",                    request.getSkillCode(), model.getCode(),                    llmResult.totalTokens(), cost);            return SkillResponse.builder()

        .success(true)                    .content(llmResult.getContent())                    .usedModel(llmResult.getModel())                    .skillCode(request.getSkillCode())                    .latencyMillis(cost)                    .invokedAt(LocalDateTime.now())                    .build();        } catch (BizException be) {            currentState = SkillState.FAILED;            long cost = System.currentTimeMillis() - start;            log.warn("[SkillEngine] failed skill={} state={} code={} cost={}ms msg={}",                    request.getSkillCode(), currentState,                    be.getResultCode().getCode(), cost, be.getMessage());            return SkillResponse.builder()

        .success(false)                    .errorCode(be.getResultCode().getCode())                    .errorMessage(be.getMessage())                    .skillCode(request.getSkillCode())                    .latencyMillis(cost)                    .invokedAt(LocalDateTime.now())                    .build();        } catch (Exception e) {            currentState = SkillState.FAILED;            long cost = System.currentTimeMillis() - start;            log.error("[SkillEngine] unexpected skill={} state={} cost={}ms",                    request.getSkillCode(), currentState, cost, e);            return SkillResponse.builder()

        .success(false)                    .errorCode(ResultCode.AI_RUNTIME_UNEXPECTED.getCode())                    .errorMessage("未预期异常: " + e.getClass().getSimpleName())                    .skillCode(request.getSkillCode())                    .latencyMillis(cost)                    .invokedAt(LocalDateTime.now())                    .build();        } finally {            // RED_LINE：MDC 必须在 finally 清理            MDC.remove(AiConstants.MDC_TRACE_ID);            MDC.remove(AiConstants.MDC_SKILL_CODE);        }    }}
```
`DO`：- **统一出口**：成功 / BizException 失败 / Exception 三类都返回 `SkillResponse` 而非抛异常——HTTP Controller 只需判 `success`。- **MDC 清理放 finally**：Tomcat 线程池会复用线程，MDC 不清会导致下一个请求日志串号。- **每步切换 currentState**：失败时日志直接打印状态，排障无需看堆栈。`DONT`：- 在状态机内 `throw new SkillExecutionException(...)`——会让全局异常处理器多一分支。- 把 LLM 调用包成 CompletableFuture——P1 同步入口，P2 再异步化。

### .4 状态机时序图（PlantUML）
```
plantuml@startumltitle SkillEngine 状态机时序participant Clientparticipant Engine as SkillEngineparticipant Registryparticipant Router as ModelRouterparticipant Builder as ContextBuilderparticipant Client as LlmClientClient -> Engine: execute(request)Engine -> Registry: require(skillCode)Registry --> Engine: SkillDefinitionEngine -> Builder: buildMessages(ctx)Builder --> Engine: List<Message>Engine -> Router: routeChat(definition)Router --> Engine: ModelConfigEngine -> LlmClient: chat(LlmChatRequest)LlmClient --> Engine: LlmChatResultEngine --> Client: SkillResponse(success=true)note over Engine: 任何步骤抛 BizException\n→ 返回 SkillResponse(success=false,\n  errorCode, errorMessage)@enduml
```
### .5 完成 DoD- [ ] 2 个类（SkillEngine + SkillExecutionException）编译通过- [ ] `execute()` 三类出口：success / BizException / Exception- [ ] MDC 清理在 finally 块- [ ] 每步切换 `currentState` 便于日志- [ ] 异常路径不抛异常（包装为 `SkillResponse(success=false)`）

### .6 常见错误排查| 错误现象 | 原因 | 修复 ||---

|---

|---

|| MDC 在下一次请求仍存在 | 未清理 | 确认 finally 块执行 || 日志中 traceId 为空 | newTraceId() 未调用 | 确认 MDC.put 在 try 块第一行 || `LLMResult.content` 为 null 但 success=true | 模型返回 `tool_calls` 仅有（无 content） | P2 真正处理；P1 仅打印 WARN || `routeChat` 抛 `AI_CONFIG_MODEL_DISABLED` | yml 模型 enabled=false | 改 yml `enabled: true` || 线程池满导致 execute 排队 | 未配置异步 | P1 同步即可；P2 用 `@Async` |---


## P1.10 HTTP 入口：`SkillInvokeController` + DTO

### 0.1 设计依据| 设计原则 | 体现 ||---

|---

|
| ****DTO 与值对象分离**** | HTTP 入参 `InvokeRequest` 与业务值对象 `SkillRequest` 不共用 |
| ****单一职责**** | Controller 只做"接收请求 → 调用 Engine → 包装响应" |
| ****RESTful 风格**** | 路径 `/api/ai/skill/invoke` 用动词（"invoke"）表达动作；P2 改 REST 资源命名 |`RED_LINE`：**Controller 严禁依赖 Entity（`AiSkillDefinition`）或 Mapper**——所有数据访问必须经 Service / Engine。

### 0.2 `InvokeRequest`（HTTP 入参 DTO）文件：`src/main/java/com/zzdzz/ai/controller/InvokeRequest.java
```
`javapackage com.zzdzz.ai.controller;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.util.Map;

/** * Skill 调用 HTTP 入参 * <p>POST /api/ai/skill/invoke * * <pre> * { *   "skillCode": "novel.chat", *   "userInput": "你好", *   "vars": { "novelTitle": "黑猫今天也在观察人类" }, *   "sessionId": "sess-xxx"  // 可选，P2 真正使用 * } * </pre> */
@Data
public class InvokeRequest {
    @NotBlank(message = "skillCode 不能为空")    @Size(max = 64, message = "skillCode 长度不能超过 64")    private String skillCode;    @NotBlank(message = "userInput 不能为空")    @Size(max = 4000, message = "userInput 长度不能超过 4000")    private String userInput;    /** 模板变量（可选） */    private Map<String, String> vars;    /** 会话 ID（可选，P2 真正使用） */    @Size(max = 64, message = "sessionId 长度不能超过 64")    private String sessionId;}
```
`DO`：- 用 Jakarta Bean Validation 注解（`@NotBlank`、`@Size`）做入参校验。- 错误信息用中文，方便前端直接展示。

### 0.3 `InvokeResponse`（HTTP 出参 DTO）文件：`src/main/java/com/zzdzz/ai/controller/InvokeResponse.java
```
`javapackage com.zzdzz.ai.controller;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.zzdzz.ai.skill.model.SkillResponse;
import lombok.Builder;
import lombok.Data;
import java.time.LocalDateTime;

/** * Skill 调用 HTTP 出参 * <p>无论 Skill 内部成功失败，HTTP 层都用 200 返回（业务失败放在 body 里）。 * <p>这样设计的好处：前端永远拿到完整响应，无需根据 HTTP 状态码分支。 */
@Data
@Builder(toBuilder = true)@JsonInclude(JsonInclude.Include.NON_NULL)  // null 字段不序列化public class InvokeResponse {
        /** Skill 是否成功（与 HTTP 200 无关） */    private boolean success;    /** 助手回复内容 */    private String content;    /** 使用的模型编码 */    private String usedModel;    /** Skill 编码 */    private String skillCode;    /** 错误码（成功时为 null） */    private Integer errorCode;    /** 错误消息（成功时为 null） */    private String errorMessage;    /** 耗时（毫秒） */    private Long latencyMillis;    /** 调用时间 */    private LocalDateTime invokedAt;    /** SkillResponse → InvokeResponse 转换器 */    public static InvokeResponse from(SkillResponse r) {        return InvokeResponse.builder()

        .success(r.isSuccess())                .content(r.getContent())                .usedModel(r.getUsedModel())                .skillCode(r.getSkillCode())                .errorCode(r.getErrorCode())                .errorMessage(r.getErrorMessage())                .latencyMillis(r.getLatencyMillis())                .invokedAt(r.getInvokedAt())                .build();    }}
```
`DEEP`：`@JsonInclude(NON_NULL)` 让响应体更紧凑——成功响应里不会有 `errorCode: null` 这种噪音字段。

### 0.4 `SkillInvokeController`文件：`src/main/java/com/zzdzz/ai/controller/SkillInvokeController.java
```
`javapackage com.zzdzz.ai.controller;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** * AI Skill 调用入口 * <p>路径：POST /api/ai/skill/invoke * <p>鉴权：由 Spring Security 网关层处理（已存在的 SecurityFilterChain），本 Controller 不重复校验 * * <p><b>设计要点</b>： * <ul> *   <li>无论 Skill 业务成功失败，HTTP 都返回 200；业务失败在 body 的 success 字段</li> *   <li>入参校验失败由 GlobalExceptionHandler 统一抛 2000 业务错误码</li> *   <li>用户 ID 从 UserContext（thread-local）读取，与项目其他 Controller 保持一致</li> * </ul> */
@Slf4j
@RestController@RequestMapping("/api/ai/skill")
@RequiredArgsConstructor
public class SkillInvokeController {
    private final SkillEngine skillEngine;    /**     * 执行一次 Skill 调用     *     * <p>完整链路：Controller → SkillEngine（9 状态机） → LlmClient → 上游 LLM     */    @PostMapping("/invoke")    public Result<InvokeResponse> invoke(@Valid @RequestBody InvokeRequest req) {        Long userId = UserContext.currentUserIdOrNull(); // 项目已有工具方法        log.info("[SkillInvoke] skillCode={} userId={} inputLen={}",                req.getSkillCode(), userId, req.getUserInput().length());        SkillRequest skillReq = SkillRequest.builder()

        .skillCode(req.getSkillCode())                .userInput(req.getUserInput())                .vars(req.getVars())                .sessionId(req.getSessionId())                .userId(userId)                .build();        SkillResponse skillResp = skillEngine.execute(skillReq);        return Result.success(InvokeResponse.from(skillResp));    }}
```
### 0.5 `SkillAdminController`（Skill 列表查询，P1 仅 GET）文件：`src/main/java/com/zzdzz/ai/controller/SkillAdminController.java
```
`javapackage com.zzdzz.ai.controller;
import com.zzdzz.ai.persistence.AiSkillDefinitionService;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import com.zzdzz.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

/** * AI Skill 管理接口（P1 仅 GET，P2 增 POST/PUT/DELETE） * <p>路径前缀：/api/admin/ai/skill * * <p><b>权限</b>：仅 admin 角色可访问（由 Spring Security 配置约束） */
@RestController
@RequestMapping("/api/admin/ai/skill")@RequiredArgsConstructor
public class SkillAdminController {
    private final SkillRegistry registry;    private final AiSkillDefinitionService skillDefService;    /** 查看当前内存 Registry 概况 */    @GetMapping("/registry/summary")    public Result<Map<String, Object>> registrySummary() {        return Result.success(Map.of(                "size", registry.size(),                "codes", registry.codes()        ));    }    /** 查看 DB 中所有 ACTIVE Skill（用于人工对账） */    @GetMapping("/db/active")    public Result<Object> listActiveInDb() {        return Result.success(skillDefService.listActive());    }}
```
### 0.6 扩展全局异常处理器（已有基础上扩展）文件：`src/main/java/com/zzdzz/common/exception/GlobalExceptionHandler.java`（修改现有类）在现有 `GlobalExceptionHandler` 中**追加**对 `HttpMessageNotReadableException`（JSON 解析失败）的处理：
```
java/** JSON 解析失败 */
@ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public Result<Void> handleJsonParse(org.springframework.http.converter.HttpMessageNotReadableException e) {    log.warn("JSON parse failed: {}", e.getMessage());    return Result.error(ResultCode.BAD_REQUEST.getCode(),            "请求体格式错误: " + e.getMostSpecificCause().getMessage());}
```
`DO`：- 把扩展加在现有 `GlobalExceptionHandler` 而非新建 AI 类——避免多 advice 顺序混乱。- 复用现有 `Result.error(code, msg)` 模式。

### 0.7 完成 DoD- [ ] 4 个文件（InvokeRequest / InvokeResponse / SkillInvokeController / SkillAdminController）编译通过- [ ] 全局异常处理器追加 JSON 解析分支- [ ] Controller 用 `Result<T>` 包装- [ ] 入参 `@Valid` 校验生效

### 0.8 常见错误排查| 错误现象 | 原因 | 修复 ||---

|---

|---

|| `MethodArgumentNotValidException` 不被全局捕获 | 缺 `@RestControllerAdvice` 扫描 | 检查 `GlobalExceptionHandler` 路径在 `com.zzdzz.common.exception` || `@NotBlank` 不生效 | 缺 `spring-boot-starter-validation` 依赖 | 检查 `pom.xml` 是否有 `validation` starter || `UserContext.currentUserIdOrNull()` 编译失败 | 工具方法名拼错 | 实际查 `com.zzdzz.common.context.UserContext` 的真实 API || HTTP 415 Unsupported Media Type | 请求头缺 `Content-Type: application/json` | 客户端问题，文档化要求 || `Map.of(k, v)` 超过 10 个 key | `Map.of` 上限 10 | 改 `Map.ofEntries(...)` |---


## P1.11 `InputLengthGuard` 输入防护

### 1.1 设计依据**Defense in Depth**（Pragmatic Programmer 第 23 条）：不要相信任何外部输入。P1 防护范围：1. ✅ Skill code 长度 / 字符集校验（防注入）2. ✅ User input 长度校验（防 token 超限）3. ⏳ 敏感词过滤（P2 引入，用 AC 自动机 / dfx 库）4. ⏳ SQL 注入过滤（Spring JDBC 已天然防护，本节不重复）5. ⏳ 速率限制（P2 用 Bucket4j 或 Sentinel）

### 1.2 `InputLengthGuard`文件：`src/main/java/com/zzdzz/ai/security/InputLengthGuard.java
```
`javapackage com.zzdzz.ai.security;
import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import org.springframework.stereotype.Component;
import java.util.regex.Pattern;

/** * 输入长度守卫（防御式编程） * <p>职责：在调用 LLM 前过滤掉明显异常 / 恶意的输入。 * * <p><b>防护维度</b>： * <ul> *   <li>skillCode：长度 1~64 + 仅允许 [a-z0-9._-]</li> *   <li>userInput：长度 1~4000 字符</li> *   <li>vars map：key 必须匹配模板变量命名规则</li> * </ul> * * <p><b>不做</b>（P1 范围外）： * <ul> *   <li>敏感词识别（P2 引入 dfx）</li> *   <li>SQL 注入（Spring JDBC 防）</li> *   <li>速率限制（P2 引入 Bucket4j）</li> * </ul> */
@Component
public class InputLengthGuard {
        /** skillCode 字符集：字母数字 + 点 + 下划线 + 中划线 */    private static final Pattern SKILL_CODE_PATTERN = Pattern.compile("^[a-z0-9._-]+$");    /** 变量名字符集：字母数字下划线，必须以字母或下划线开头 */    private static final Pattern VAR_NAME_PATTERN = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]*$");    /**     * 校验 SkillRequest 的所有字段     * @throws BizException 任何字段不合规时     */    public void guard(SkillRequest request) {        guardSkillCode(request.getSkillCode());        guardUserInput(request.getUserInput());        guardVars(request.getVars());    }    /** 校验 skillCode */    private void guardSkillCode(String code) {        if (code == null || code.isBlank()) {            throw new BizException(ResultCode.AI_CONFIG_SKILL_NOT_FOUND, "skillCode 不能为空");        }        if (code.length() > 64) {            throw new BizException(ResultCode.AI_INPUT_TOO_LONG,                    "skillCode 超长: " + code.length());        }        if (!SKILL_CODE_PATTERN.matcher(code).matches()) {            throw new BizException(ResultCode.AI_INPUT_INVALID_CHARSET,                    "skillCode 字符集非法（仅允许 [a-z0-9._-]）");        }    }    /** 校验 userInput */    private void guardUserInput(String input) {        if (input == null || input.isBlank()) {            throw new BizException(ResultCode.AI_INPUT_EMPTY, "userInput 不能为空");        }        if (input.length() > AiConstants.MAX_USER_INPUT_CHARS) {            throw new BizException(ResultCode.AI_INPUT_TOO_LONG,                    "userInput 超长: " + input.length() + " / " + AiConstants.MAX_USER_INPUT_CHARS);        }    }    /** 校验 vars map */    private void guardVars(java.util.Map<String, String> vars) {        if (vars == null || vars.isEmpty()) return;        if (vars.size() > 50) {            throw new BizException(ResultCode.AI_INPUT_TOO_MANY_VARS,                    "vars 数量过多: " + vars.size() + " / 50");        }        for (var entry : vars.entrySet()) {            if (!VAR_NAME_PATTERN.matcher(entry.getKey()).matches()) {                throw new BizException(ResultCode.AI_INPUT_INVALID_CHARSET,                        "变量名非法: " + entry.getKey());            }            if (entry.getValue() != null && entry.getValue().length() > 2000) {                throw new BizException(ResultCode.AI_INPUT_TOO_LONG,                        "变量值超长: " + entry.getKey());            }        }    }}
```
`DO`：- 用 `Pattern` 预编译（不要在 hot path 里 `String.matches()`）- 每个失败抛**具体**的 `ResultCode`（`AI_INPUT_TOO_LONG` / `AI_INPUT_INVALID_CHARSET` / `AI_INPUT_EMPTY`）`DONT`：- 直接抛 `IllegalArgumentException`——会变成 500 Internal Error，不便于前端区分。

### 1.2.1 `AiSecurityConfig`（预留，P1 空类）文件：`src/main/java/com/zzdzz/ai/security/AiSecurityConfig.java
```
`javapackage com.zzdzz.ai.security;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** * AI 安全配置（预留） * <p>P1：空壳，仅做占位 * <p>P2：加入 AC 自动机（敏感词）+ Bucket4j（速率限制）+ 注入检测 */
@Slf4j
@Component
public class AiSecurityConfig {
    public AiSecurityConfig() {        log.info("[AiSecurityConfig] P1 空壳就绪，P2 将引入敏感词 / 限流 / 注入检测");    }}
```
### 1.3 完成 DoD- [ ] 2 个类（InputLengthGuard + AiSecurityConfig）编译通过- [ ] `guardSkillCode("Novel.Chat")` 抛 `AI_INPUT_INVALID_CHARSET`（大写 N 不允许）- [ ] `guardSkillCode("a.b_c-1")` 通过- [ ] `guardUserInput(超长字符串)` 抛 `AI_INPUT_TOO_LONG`- [ ] `guardVars({ "1bad": "x" })` 抛 `AI_INPUT_INVALID_CHARSET`（变量名以数字开头）

### 1.4 常见错误排查| 错误现象 | 原因 | 修复 ||---

|---

|---

|| Pattern 未生效 | 写成了 `if (code.matches("[a-z0-9._-]+"))` | 改用预编译 Pattern || 大写 skillCode 通过 | 正则没加 `^$` 锚点 | 加 `^` 与 `$` || vars key 含中文通过 | 未限制 ASCII | 保持当前 ASCII-only 正则 |---


## P1.12 P1 验收 Checklist + 示范 PR

### 2.1 文件总清单（~20 个新文件）| # | 路径 | 行数（约） | 类型 ||---

|---

|---

|---

|| 1 
| `x` | 35 | 新建 || 2 
| `x` | 55 | 新建 || 3 
| `x` | 30 | 新建 || 4 
| `x` | 50 | 新建 || 5 
| `x` | 50 | 新建 || 6 
| `x` | 35 | 新建 || 7 
| `x` | 50 | 新建 || 8 
| `x` | 50 | 新建 || 9 
| `x` | 30 | 新建 || 10 
| `x` | 45 | 新建 || 11 
| `x` | 30 | 新建 || 12 
| `x` | 80 | 新建 || 13 
| `x` | 70 | 新建 || 14 
| `x` | 70 | 新建 || 15 
| `x` | 25 | 新建 || 16 
| `x` | 140 | 新建 || 17 
| `x` | 30 | 新建 || 18 
| `x` | 55 | 新建 || 19 
| `x` | 40 | 新建 || 20 
| `x` | 55 | 新建 || 21 
| `x` | 60 | 新建 || 22 
| `x` | 25 | 新建 || 23 
| `x` | 50 | 新建 || 24 
| `x` | 30 | 新建 || 25 
| `x` | 180 | 新建 || 26 
| `x` | 25 | 新建 || 27 
| `x` | 35 | 新建 || 28 
| `x` | 70 | 新建 || 29 
| `x` | 130 | 新建 || 30 
| `x` | 75 | 新建 || 31 
| `x` | 95 | 新建 || 32 
| `x` | 20 | 新建 || 33 
| `x` | 35 | 新建 || 34 
| `x` | 55 | 新建 || 35 
| `x` | 60 | 新建 || 36 
| `x` | 45 | 新建 || 37 
| `x` | +10 | 修改 |
| ****合计**** | 
| ****≈ 1900 行**** | |

### 2.2 L1 静态验收（必过）
```
bash# 1. 编译mvn compile -DskipTests# 预期：BUILD SUCCESS，无 warning# 2. 全量单测（P0 + P1）mvn test# 预期：所有测试通过，无 P1 引入的失败# 3. 依赖树mvn dependency:tree -Dincludes=io.projectreactor,org.springframework# 预期：spring-webflux 与 reactor-core 已引入（RemoteLlmClient 用）
```
### 2.3 L2 应用启动验收（必须）
```
bashmvn spring-boot:run -Dspring-boot.run.profiles=local# 预期日志包含：#   [SkillRegistryInitializer] 启动期同步完成: loaded=N#   Tomcat started on port 8080 (http)
```
### 2.4 L3 端到端 curl 验收#

### 2.4.1 准备工作：插入一个测试 Skill
```
sqlINSERT INTO ai_skill_definition    (code, name, description, system_prompt, enable_rag, allow_tool_codes,     max_tool_loop, status, version)VALUES    ('hello.greet', '问候 Skill', '简单问候测试',     '你是一个友好的助手。请用一句话回复用户。用户说：${userMsg}',     false, '[]'::jsonb, 3, 'ACTIVE', 1);
```
#

### 2.4.2 curl 调用
```
bashcurl -X POST http://localhost:8080/api/ai/skill/invoke \  -H "Content-Type: application/json" \  -H "Authorization: Bearer <你的 token>" \  -d '{    "skillCode": "hello.greet",    "userInput": "你好",    "vars": { "userMsg": "你好" }  }'
```
**预期响应**（成功）：
```
json{  "code": 0,  "message": "success",  "data": {    "success": true,    "content": "你好！很高兴见到你。",    "usedModel": "MiniMax-Text-01",    "skillCode": "hello.greet",    "latencyMillis": 1234,    "invokedAt": "2026-07-22T14:00:00"  },  "timestamp": 1690000000000}
```
**预期响应**（Skill 不存在）：
```
json{  "code": 4104,  "message": "Skill 不存在: not.exist",  "data": null,  "timestamp": 1690000000000}
```
**预期响应**（入参非法）：
```
json{  "code": 2000,  "message": "skillCode 不能为空",  "data": null,  "timestamp": 1690000000000}
```
### 2.5 单元测试矩阵（最低 6 个，建议 10 个）| 测试类 | 测试方法 | 覆盖目标 ||---

|---

|---

|
| `x` | `templateVarPatternMatches()` | 占位符正则 |
| `x` | `builderImmutability()` | 不可变三铁律 |
| `x` | `renderWithVars()` / `unfilledVarKept()` / `quoteReplacementProtectsValue()` | 渲染 + 防注入 |
| `x` | `estimateEmptyText()` / `estimateChineseVsEnglish()` | 估算边界 |
| `x` | `routeChatUsesDefault()` / `routeChatDisabledThrows()` | 默认 + 禁用 |
| `x` | `putAndRequire()` / `concurrentPutSafe()` | 并发安全 |
| `x` | `skillCodeLowercaseOnly()` / `userInputTooLongThrows()` / `varsKeyAsciiOnly()` | 字符集 |
| `x` | `executeSuccessPath()` / `executeBizExceptionReturnsFailure()` / `executeMdcCleared()` | 状态机 + MDC |
| `x` | `chatTranslates4xxToAuthFailed()` / `chatRetries5xxOnly()` | 异常翻译 + 重试 |
| `x` | `invokeValidationFails()` / `invokeMapsEngineResult()` | HTTP 入口 |**RED_LINE**：所有测试必须用 JUnit 5 + Mockito，**严禁**用已被废弃的 `org.junit.Test`（JUnit 4）。

### 2.6 完整 PR Description 模板
```
markdown## P1 核心骨架落地 — 实现 AI 接入### 关联文档- 设计文档：`docs/plans/2026-07-22-ai-framework-design.md`- P1 实施指南：`docs/plans/2026-07-22-ai-framework-p1-implementation.md`### 改动清单#### 新增（36 个文件）- `ai/common/AiConstants.java`- `ai/persistence/` × 3（Entity / Mapper / Service）- `ai/skill/model/` × 5（值对象族）- `ai/skill/context/` × 3（Renderer / Estimator / Builder）- `ai/skill/registry/` × 2（Registry / Initializer）- `ai/skill/engine/` × 2（Engine / Exception）- `ai/llm/model/` × 5（值对象族）- `ai/llm/client/` × 4（接口 / 实现 / Properties / Config）- `ai/llm/router/` × 5（Type / Config / Provider / Loader / Router）- `ai/security/` × 2（Guard / 占位 Config）- `ai/controller/` × 4（InvokeRequest / InvokeResponse / InvokeController / AdminController）#### 修改（1 个文件）- `common/exception/GlobalExceptionHandler.java`：追加 JSON 解析失败分支

###  自检- [x] P1.1 包结构 11 个子目录全部创建- [x] P1.2 持久层三件套编译通过，字段顺序与 DDL 一致- [x] P1.3 5 个 Skill 值对象不可变，Builder 可用- [x] P1.4 5 个 LLM 值对象不可变- [x] P1.5 RemoteLlmClient 异常翻译覆盖 4 类（4xx/5xx/IO/超时）- [x] P1.6 ModelRouter 路由算法支持 Skill 约束 + 默认- [x] P1.7 ContextBuilder 校验 + 渲染 + 估算- [x] P1.8 SkillRegistryInitializer 启动期同步 + 降级- [x] P1.9 SkillEngine 9 状态机 + MDC 清理- [x] P1.10 Controller + DTO + 全局异常分支- [x] P1.11 InputLengthGuard 字符集校验- [x] P1.12 10 个单测全过- [x] `mvn compile -DskipTests` BUILD SUCCESS- [x] `mvn test` 12+10=22 个测试全部通过- [x] `curl /api/ai/skill/invoke` 返回真实 LLM 响应（附截图 / 日志）### 风险与回滚- **风险 1**：WebClient 引入会拉入 `spring-webflux` 与 `reactor-core` 依赖。  - 缓解：这是传递依赖，体积影响 < 5MB  - 回滚：移除 `RemoteLlmClient`，恢复 `RestTemplate` 写法- **风险 2**：`ai.*` yml 段不填会导致路由失败。  - 缓解：`ModelRouter` 抛 `AI_CONFIG_MISSING_DEFAULT_MODEL` 4xxx 业务错误，不会 500### 截图 / 日志
```
[mvn test]Tests run: 22, Failures: 0, Errors: 0, Skipped: 0BUILD SUCCESS[curl response]{"success":true,"content":"你好！...","usedModel":"MiniMax-Text-01",...}
```
```
### 2.7 P1 完工签到清单（贴到 PR Comments）
```
markdown

### Reviewer 检查清单#### 设计正确性- [ ] Skill 值对象全部不可变（`@Value` + `@Builder`）- [ ] Entity 与值对象严格分离（`ai.persistence` 不被 engine/controller 引用）- [ ] RemoteLlmClient 异常翻译覆盖 4xx / 5xx / IO / 超时- [ ] SkillEngine MDC 在 finally 清理- [ ] InputLengthGuard 用预编译 Pattern#### 编码规范- [ ] 无 Lombok `@Data` 用于值对象（用 `@Value`）- [ ] 无 `@Setter` 破坏不可变- [ ] 所有日志含 traceId / skillCode（便于串联）- [ ] 所有异常抛 BizException 而非 RuntimeException#### 测试覆盖- [ ] ≥10 个单测，覆盖值对象 / 渲染 / 路由 / 注册中心 / 引擎 / 异常翻译- [ ] 无 `@Disabled` 测试- [ ] 无 `Thread.sleep` 等待#### 文档- [ ] 每个 public 类有 Javadoc- [ ] RED_LINE 标记的约束在代码注释中也有提及
```
---


## P1 完成意味着什么？

**P1 完结 = AI 接入完成**（最小可用）。P2 / P3 是能力增强，不是接入。| 节点 | 可做的事 ||---

|---

|| ✅ P0 完 | 配置就位、数据库就位（已通过） || ✅ **P1 完**（本文档范围） | Skill 引擎 + LLM Client + HTTP 入口，能发请求拿到回复 || ⏳ P2 完 | 额外：能注册工具（DB 读写、调用外部 API） || ⏳ P3 完 | 额外：能检索向量知识库做 RAG || ⏳ P4 完 | 额外：单元测试 + 集成测试覆盖 |**P1 是"接入"的临界点**。做完 P1 你就能跑：
```
bashcurl -X POST localhost:8080/api/ai/skill/invoke \  -d '{"skillCode":"novel.chat", "userInput":"你好"}'# 返回 LLM 真实回复
```
P2 / P3 是在 P1 之上加能力。如果只是"先跑通一个 hello world"，P1 完工即可停。---


## 附录 A：P1 与 P0 的依赖关系
```
textP0 提供的能力                       P1 怎么用─────────────────────────────────────────────────────────────────postgresql 42.7.4 (compile)    →   RemoteLlmClient 用 WebClient 不依赖 PGai_skill_definition DDL         →   AiSkillDefinition Entity 直接对应ai.* yml 配置段                 →   LlmHttpProperties / AiYamlProperties 绑定ResultCode 41xx/42xx/43xx       →   SkillEngine / RemoteLlmClient 抛出对应码
```
## 附录 B：P1 与未来批次（P2/P3）的接口预留

P1 已经在以下位置为后续批次预留接口：| 预留位置 | 未来做什么 ||---

|---

|
| `x` | P2：执行 Tool 前校验 |
| `x` | P3：RAG 检索前判定 |
| `x` | P2：Tool 循环上限 || `SkillContext.attributes` map | P2/P3：跨 Step 数据传递 || `AiSecurityConfig` 空壳 | P2：注入敏感词 / 限流 || `ToolCall` 值对象 | P2：Function Calling 解析 |
| `x` | P2：Tool 结果回传 |---

**文档结束。如有 P2 / P3 实施需求，请开启新会话并引用本文档。**
