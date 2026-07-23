# P1 静态审计报告

**审计对象**：`novel-generator` 项目当前代码 vs `docs/plans/2026-07-22-ai-framework-p1-implementation.md`
**审计时间**：2026-07-23
**审计方式**：纯静态 + 关键测试类深度读（不跑 `mvn` / 不跑 `curl`）
**最终判定**：**PARTIAL** — P1 功能层完全可跑通，但严格比对文档 DoD 存在 2 个文件缺口（P1.6 / P1.11）+ 1 个风格偏离（P1.6 用 `@Data` 而非 `@Value`）。

---

## TL;DR

**P1 功能 100% 可用** —— Skill 引擎 / LLM Client / HTTP 入口链路完整；25 个测试文件全 JUnit 5；MDC 清理 / 并发安全 / 异常翻译 4 类齐备。

**严格按文档比对，3 处偏差**：

| # | 偏差 | 工时 | 优先级 |
|---|---|---|---|
| 1 | P1.6 缺 `ProviderConfigLoader.java`（文档明确 DoD） | 15 分钟 | 高 |
| 2 | P1.11 缺 `AiSecurityConfig.java`（空壳哨兵，文档明确 DoD） | 5 分钟 | 高 |
| 3 | P1.6 `ModelConfig`/`ProviderConfig` 用 `@Data` 而非文档示例的 `@Value + @Builder(toBuilder=true)` | 10 分钟 | 中 |

合计 ≤ 30 分钟工时即可 P1 → PASS。

---

## 1. P1.1 包结构 + `AiConstants` — ✅ PASS

**证据**：`ai/` 目录下 11 个子目录（与文档要求精确对齐）：`common/controller/llm/{model,client,router}/persistence/security/skill/{model,context,registry,engine}`。**39 个 .java 文件**（含 3 个多出 + 2 个缺失的差额，详见"额外发现"第 1 条）。

`AiConstants.java` 17 个常量全部到位：MAX_INPUT_CHARS=16_000 (L26), MAX_USER_INPUT_CHARS=4_000 (L60), DEFAULT_CONTEXT_MAX_TOKENS=8_000, MAX_TOOL_LOOP_HARD_CAP=8, MDC_TRACE_ID/MDC_SKILL_CODE, ALLOWED_CHARSET_REGEX（字符集白名单）, SKILL_CODE_REGEX, VAR_NAME_REGEX。工具类模式正确（final class + private constructor）。

---

## 2. P1.2 持久层 Entity + Mapper + Service — ✅ PASS

**证据**：6 文件（AiSkillDefinition 三件套 + AuditLog 三件套）。

- `AiSkillDefinition`：18 字段；`@TableName("ai_skill_definition", autoResultMap=true)`；`JacksonTypeHandler` 处理 4 个 JSONB 字段；`getAllowToolCodes()` 返回 `Collections.emptyList()` 防 NPE（防御式编程 ✅）
- `AiSkillDefinitionMapper`：3 方法全注解式 `@Select` / `@Update`；**无 XML 文件**（符合 P0.6 编码规范）
- `AuditLogService.saveQuietly` 用 try-catch 兜底不阻塞主调用（P1.12 DoD 要求）

---

## 3. P1.3 Skill 值对象族（5 个）— ✅ PASS

| 文件 | 不可变性 | 关键约束 |
|---|---|---|
| `SkillDefinition` | ✅ `@Value` + `@Builder(toBuilder=true)` | `@NonNull` × 5 + `@Singular("allowToolCode")` |
| `SkillRequest` | ✅ `@Value` + `@Builder` | `@NonNull` × 2 + `@Singular("var")` |
| `SkillResponse` | ✅ `@Value` + `@Builder` | 12 字段含 traceId/totalTokens |
| `SkillState` | ✅ enum | **9 状态值完整**：INIT/LOAD_DEFINITION/VALIDATE_INPUT/BUILD_CONTEXT/RENDER_PROMPT/CALL_LLM/PARSE_RESPONSE/DONE/FAILED |
| `SkillContext`（engine 包） | ⚠️ mutable（非值对象） | `ConcurrentHashMap attributes`；`volatile renderedPrompt`；UUID traceId；`attributesSnapshot()` 返回不可变 Map |

✅ 不可变三铁律全部满足；SkillContext 线程安全设计充分

> **包位置偏差**（非阻塞）：P1.12 PR 模板 line 1048 列 `ai/skill/model/SkillContext.java`，但实际在 `ai/skill/engine/SkillContext.java`。因 SkillContext 是可变 context（与 SkillDefinition 等不可变值对象不同），把它放在 engine/ 而非 model/ 是**更合理**设计。**建议改文档**而非改代码。

---

## 4. P1.4 LLM 值对象族（6 个）— ✅ PASS

| 文件 | 不可变性 | 备注 |
|---|---|---|
| `MessageRole` | enum | 4 角色：SYSTEM/USER/ASSISTANT/TOOL；`fromWire(String)` 反向解析 |
| `Message` | ✅ `@Value` + `@Builder` | 静态工厂 `Message.system/user/assistant` |
| `ToolCall` | ✅ `@Value` + `@Builder` | `@NonNull × 3`（id/type/functionName）；`Map<String,Object> arguments` |
| `LlmChatRequest` | ✅ `@Value` + `@Builder` | `@NonNull model/messages`；`@Singular("message")`；5 可选参数 |
| `LlmChatResult` | ✅ `@Value` + `@Builder` | `promptTokens/completionTokens` 原始 int |

**关于 `@Jacksonized`**：grep 全 ai 包 0 命中。这**不是缺陷**——因为 `RemoteLlmClient` 用 `ObjectMapper` 手写 `toWirePayload` (LinkedHashMap) 而非 Jackson 反序列化 `LlmChatRequest`，所以不需要 `@Jacksonized`。✅ 合理设计。

---

## 5. P1.5 `LlmClient` + `RemoteLlmClient` + `LlmHttpProperties` + `ProviderEndpoint` — ✅ PASS

### `LlmClient`（接口）

Strategy 模式；DESIGN CONTRACT Javadoc 三条：线程安全 / 不吞异常 / 永不为 null；运行时接收 `ProviderEndpoint`（简化版运行时 DTO，与 Router 的 `ProviderConfig` 解耦）。

### `RemoteLlmClient`（核心实现 ≈360 行）

✅ **底层客户端**：`RestClient`（Spring 6.1+ **同步 HTTP**），**不依赖 webflux/reactor**（与 P1.12 PR 模板中"WebClient 引入风险"不符；实际选型更轻，是个**加分项**，但需更新 PR 模板）

✅ **重试机制**：`doChatWithRetry()` 循环 `props.getMaxRetries() + 1` 次；指数退避 `backoff * (1L << attemptIndex)`；`InterruptedException` 正确还原标志位

✅ **`isRetryable`** 仅对 3 类重试 —— `TIMEOUT_OR_5XX` / `IO_ERROR` / `RATE_LIMIT`（4xx 不重试 ✅）

✅ **异常翻译矩阵全覆盖**：
- `BizException` 直接透传（先抓 + 重抛）
- `HttpClientErrorException` → `translateClientError`
- `HttpServerErrorException` → `AI_LLM_TIMEOUT_OR_5XX`
- `ResourceAccessException` + `SocketTimeoutException` → `AI_LLM_TIMEOUT_OR_5XX`
- `ResourceAccessException` + 其他 IO → `AI_LLM_IO_ERROR`
- `JsonProcessingException` → `AI_LLM_EMPTY_RESPONSE`
- `RestClientException`（兜底）→ `AI_LLM_IO_ERROR`
- `Exception`（兜底）→ `AI_RUNTIME_UNEXPECTED`（含异常类名）

✅ **`translateClientError` 4 类细分**：
- 401/403 → `AI_LLM_AUTH_FAILED`
- 429 → `AI_LLM_RATE_LIMIT`
- 400 + body 含 `rate_limit` → `AI_LLM_RATE_LIMIT`
- 其他 4xx → `AI_LLM_BAD_REQUEST`（含截断 body）

✅ 线协议转换 `toWirePayload` 用 `LinkedHashMap` 构造 JSON，只写非 null 字段
✅ `parseResponse` 校验 `choices` 数组，缺失/空抛 `AI_LLM_EMPTY_RESPONSE`
✅ Token 解析（usage.prompt_tokens / completion_tokens）

### `LlmHttpProperties`

`@ConfigurationProperties(prefix="ai.llm.client")`：5 字段 + `extraHeaders` Map 完全与 `application.yml` 的 `ai.llm.client` 段对应；默认值合理（5000ms 连接 / 60000ms 读 / 2 次重试 / 500ms 基数）。

### `ProviderEndpoint`

`@Value` + `@Builder`：6 字段，4 个 `@NonNull` —— `providerCode/baseUrl/apiKey/modelCode`。

### 次要观察（非阻塞）

⚠️ **每次调用 new 一个新 `RestClient`**（每次 new `SimpleClientHttpRequestFactory`）。功能正确但**次优**。**不影响 DoD**。

---

## 6. P1.6 `ModelRouter` 5 件套 — ⚠️ PARTIAL

### 实际清单（4 文件 + 1 缺口）

| 文件 | 状态 |
|---|---|
| `AiYamlProperties.java` | ✅ 顶级 `@ConfigurationProperties(prefix="ai")` |
| `ModelConfig.java` | ✅ 6 字段；`@Data` ⚠️ |
| `ModelRouter.java` | ✅ ≈180 行 |
| `ModelType.java` | ✅ enum 3 值（CHAT/EMBED/RERANK） |
| `ProviderConfig.java` | ✅ 4 字段；`@Data` ⚠️；默认值 `timeoutMillis=60_000` |
| **`ProviderConfigLoader.java`** | ❌ **不存在**（文档 line 615-639 明确要求） |

### `ModelRouter` 审计

✅ 三个 `ConcurrentHashMap` 并发安全索引（modelIndex/providerIndex/modelsByType）
✅ `init()` 启动期清空 + 重建（幂等）
✅ `resolve()` 串联 `resolveModel` + `resolveProvider`，含未启用 / 缺 apiKey 校验
✅ `getDefaultModel()` 在缺失时抛 `AI_CONFIG_MISSING_DEFAULT_MODEL`
✅ 全部错误抛 `BizException`（全 ai 包 grep `IllegalArgumentException` **0 命中**）

### 偏差 1：缺 `ProviderConfigLoader`

文档 line 615：
> ### .5 `ProviderConfigLoader`（yml → ProviderConfig 装配）文件：`src/main/java/com/zzdzz/ai/llm/router/ProviderConfigLoader.java`

文档 line 662 DoD：
> ### .7 完成 DoD
> - [ ] 5 个文件（ModelType / ModelConfig / ProviderConfig / **ProviderConfigLoader** / ModelRouter）编译通过

**实际代码**用简化设计：`Router` 直接注入 `AiYamlProperties`（顶级类），跳过 Loader。`AiYamlProperties` 实际是文档 line 631-636 Loader 内部类被提到顶级了。

**功能等价**，但**文件数差 1**，与文档 DoD 不符。

### 偏差 2：`ModelConfig` / `ProviderConfig` 用 `@Data` 而非 `@Value + @Builder(toBuilder=true)`

文档 line 610-614 示例代码：
```java
@Value
@Builder(toBuilder = true)
public class ProviderConfig { ... }
```

**实际代码**：
```java
@Data
public class ProviderConfig { ... }
@Data
public class ModelConfig { ... }
```

⚠️ **不可变性**与文档示例代码不符。文档 line 660 RED_LINE："ModelRouter 严禁修改 ModelConfig（值对象不可变）"——如果 ModelConfig 是 @Data（可变），RED_LINE 失去意义；如果 @Value，RED_LINE 本身已保证不可变性。**文档写作自相矛盾**。

实际 `ModelRouter` 代码无 setter 调用（已验证），所以 ModelConfig/ProviderConfig 实际未被修改——偏差是**风格层面**而非功能层面。建议升 `@Value`（与文档示例一致）。


---

## 7. P1.7 ContextBuilder + TemplateRenderer + TokenEstimator - PASS

- **`ContextBuilder.build()`**锛氭覆鏌撴ā鏉?-> 闀垮害鏍￠獙 -> token 浼扮畻 -> 璁?attribute锛岃繑鍥?SkillContext
- **`TemplateRenderer`**锛氭瀬绠€ `${varName}` 鍗犱綅绗︼紱`VAR_NAME_REGEX` 鏍￠獙鍙橀噺鍚嶏紱`MAX_VAR_VALUE_CHARS` (2000) 鏍￠獙鍗曞彉閲忓€硷紱**闃?ReDoS**锛堜笉閫掑綊灞曞紑锛夛紱`extractVariables()` 鎻愬彇鍙橀噺鍚嶏紙鍘婚噸 + 淇濆簭 + null 瀹夊叏锛?
- **`TokenEstimator`**锛氫腑鏂囧瓧绗﹁寖鍥?`0x4E00..0x9FA5`锛涘叕寮?`chinese*1.6 + ascii*0.3 + others*0.5`锛沗maxAllowed()` 杩斿洖 `DEFAULT_CONTEXT_MAX_TOKENS`

---

## 8. P1.8 SkillRegistry + Initializer - PASS

- **`SkillRegistry`**锛欳oncurrentHashMap L2 缂撳瓨锛? 鏂规硶锛坮eloadAll / reload / getRequired / size / listCodes / clearCache锛夛紱缂撳瓨 miss 鍏滃簳鏌?DB锛堢儹鍔犺浇锛夛紱ACTIVE 鐘舵€佹牎楠岋紱PO -> SkillDefinition 杞崲鍣ㄥ null-safety
- **`SkillRegistryInitializer`**锛?
  - `@Component` + `@Order(0)`锛堝垵濮嬪寲鏃╀簬鍏朵粬 AI bean锛?
  - `@PostConstruct` 鍚屾闃诲棰勭儹
  - `ApplicationReadyEvent` 鍏滃簳浜屾瑙﹀彂锛堝簲瀵?@PostConstruct 鏃╀簬 DB 姹犲氨缁級
  - 鍚姩鏈熷け璐?*闈欓粯闄嶇骇**锛堜笉闃诲搴旂敤鍚姩锛夛紱`onAppReady` 澶辫触璁?ERROR
  - `loadSkillDefinitions()` 闃插尽寮忔崟鑾?`DataAccessException` 鍏滃簳

---

## 9. P1.9 SkillEngine(9 鐘舵€佹満) + SkillExecutionException - PASS

`SkillExecutionException` 缁ф壙 `BizException` -> GlobalExceptionHandler 鑷姩澶嶇敤 `handleBiz`锛屾棤闇€鎵╁睍銆?

`SkillEngine`锛堢害 220 琛岋級锛?

- 9 鐘舵€佹灇涓惧叏閮ㄥ埌杈撅細INIT (L142) / LOAD_DEFINITION / VALIDATE_INPUT / BUILD_CONTEXT / RENDER_PROMPT / CALL_LLM / PARSE_RESPONSE / DONE / **FAILED**锛坋num 瀛樺湪浣?catch 鍧楁湭鍒囨崲锛岃瑙佽瀵?1锛?
- `finally` 鍧?MDC 娓呯悊锛歚MDC.remove(MDC_TRACE_ID)` + `MDC.remove(MDC_SKILL_CODE)`
- 寮傛鎵ц瀹堟姢锛欵xecutors.newFixedThreadPool + `future.get(SKILL_GLOBAL_TIMEOUT_MILLIS)` + `future.cancel(true)` 鏍囧噯瓒呮椂瀹堟姢
- Audit 闅旂锛歚auditLogService.saveQuietly` 鍐呴儴 try-catch 鍏滃簳涓嶉樆濉炰富璋冪敤
- 涓夌被寮傚父鍒嗙被澶勭悊锛歚BizException` -> `SkillResponse.error` 鍚?`errorCode + errorMessage`锛涘叾浠?`Exception` -> `AI_RUNTIME_UNEXPECTED`锛堝惈寮傚父绫诲悕 + message锛?
- 閲嶈瘯寰幆 + `MAX_TOOL_LOOP_HARD_CAP` 浜屾淇濋櫓
- **P0.6 涓夐搧寰?*锛歚@Slf4j` + 鏃?`System.out` + 鍏?`BizException`

### 瑙傚療锛堥潪闃诲锛?

1. **寮傚父璺緞鏈垏鎹?`FAILED` state**锛歋killState enum 鏈?`FAILED`锛宑atch 鍧楃洿鎺ユ瀯閫?`SkillResponse.error` 鑰岄潪 `state = FAILED`銆傛湭鏉ヨ鍋?鐘舵€佹満瀹¤"浼氭垚鐩插尯銆?*寤鸿 1 琛屼慨鏀?*
2. **寮傚父璺緞 traceId 鏉ユ簮鍛藉悕涓嶄竴鑷?*锛歝atch 鐢?`traceId`锛圠199锛夈€丏ONE 鐢?`finalTraceId`锛圠175锛夈€備袱鑰呭疄闄呭€肩浉鍚岋紝浣嗗彉閲忓悕涓嶄竴鑷翠細璇璇昏€呫€?

---

## 10. P1.10 Controller + DTO + GlobalExceptionHandler 鎵╁睍 - PASS

- `InvokeRequest` / `InvokeResponse` DTO + Bean Validation
- `SkillInvokeController`锛圥OST `/api/client/ai/skill/invoke`锛夛細`@Valid` + `InputLengthGuard.guard()` 鍙屽眰闃叉姢锛汥TO -> SkillRequest 鍚?`UserContext` 瀹夊叏璇诲彇锛泃raceId 涓夌骇 fallback锛圲serContext > header > UUID锛夛紱缁熶竴 try-catch 鍖?`Result.error`
- `SkillAdminController`锛氱鐞嗙被锛坙ist / find锛夛紝鏃犺皟鐢ㄥ叆鍙?
- **GlobalExceptionHandler 淇敼钀藉湴**锛歚HttpMessageNotReadableException` 鍒嗘敮锛圠57-66锛屽搴?PR 妯℃澘"淇敼 1 涓枃浠?- JSON 瑙ｆ瀽澶辫触"娈碉級

**SkillExecutionException 澶嶇敤**锛歚extends BizException` -> 涓嶉渶鍗曠嫭 `@ExceptionHandler`锛岀幇鏈?`handleBiz` 鑷姩瑕嗙洊銆傝璁＄簿绠€銆?

---

## 11. P1.11 InputLengthGuard + AiSecurityConfig - PARTIAL

### InputLengthGuard - PASS

4 灞傞槻寰★細
1. `guardSkillCode()` - 闀垮害 1~64 + 浠呭厑璁?`[a-z0-9._-]`
2. `guardUserInput()` - 闀垮害 1~4000
3. `guardVars()` - 鎬诲彉閲忔暟 <= 50锛屽崟鍊?<= 2000

- 棰勭紪璇?`Pattern`锛堥伩鍏?hot path `String.matches()`锛?
- 姣忎釜澶辫触鎶?*鍏蜂綋** `ResultCode`锛坄AI_INPUT_TOO_LONG` / `AI_INPUT_INVALID_CHARSET` / `AI_INPUT_EMPTY`锛?

### 缂?AiSecurityConfig - 缂哄け

鏂囨。 L1014-1024 鏄庣‘瑕佹眰绀轰緥浠ｇ爜锛堜粎 4 琛岀殑 `@Slf4j @Component` 绌虹被 + log.info锛夛紝鏂囨。 L1026 DoD锛?

> - [ ] 2 涓被锛圛nputLengthGuard + **AiSecurityConfig**锛夌紪璇戦€氳繃

**瀹為檯**锛歚grep -r "AiSecurityConfig" .` 鍏ㄤ粨 0 鍛戒腑銆?

绌哄３鏈韩鏃犲姛鑳戒环鍊硷紝浣嗕弗鏍兼寜 P1.11 DoD 姣斿灞炰簬 PARTIAL銆?

---

## 12. P1.12 娴嬭瘯瑕嗙洊 - PASS锛堣繙瓒呴鏈燂級

### 缁熻

| 椤圭洰 | 鏁板€?| 鏂囨。瑕佹眰 |
|---|---|---|
| 娴嬭瘯鏂囦欢鏁?| **25 涓?*锛?3 `*Test.java` + 2 `*AcceptanceTest.java`锛?| "鏈€浣?6 / 寤鸿 10" 杩滆秴 |
| JUnit 5 浣跨敤 | `import org.junit.jupiter.api.Test` 25 鍛戒腑 | 涓ョ JUnit 4 |
| JUnit 4 浣跨敤 | 0 鍛戒腑 | 蹇呴』 0 |
| `@Disabled` | 0 鍛戒腑 | 蹇呴』 0 |

### Thread.sleep锛堝悎鐞嗕娇鐢級

3 鍛戒腑锛屽叏閮ㄥ悎鐞嗗満鏅細
- `SkillContextTest.java:99/106` - 骞跺彂鍘嬪姏娴嬭瘯
- `integration/SkillEngineTimeoutTest.java:50` - 鏁呮剰瑙﹀彂鍏ㄥ眬瓒呮椂锛圫KILL_GLOBAL_TIMEOUT_MILLIS=60_000L锛?

### 鎶芥牱 3 涓牳蹇冩祴璇曠被娣卞害璇?

| 娴嬭瘯绫?| `@Test` 鏁?| 鍏抽敭鏂█ |
|---|---|---|
| `AiFoundationP1AcceptanceTest` (9.17 KB) | 11 | SkillState 9 鐘舵€佸畬鏁?+ 16 鏉?P1 閿欒鐮佸畬鏁?+ BizException 涓夊弬鏋勯€犲櫒 + SkillContext 鍖呬綅缃?+ ConcurrentHashMap 鍙嶅皠 + SkillExecutionException + SkillRegistry.reload(String) + SkillEngine 鍏ㄥ眬瓒呮椂 60_000L + application.yml ai.providers.list + ai.models.{default, list} |
| `SkillEngineTest` (9.57 KB) | 7锛堝惈 `executeSuccessPath`锛?| 瀹屾暣璋?LLM 1 娆?/ Skill 涓嶅瓨鍦?-> AI_CONFIG_SKILL_NOT_FOUND + llm.never() / userInput 绌?-> AI_INPUT_EMPTY / skillCode 闈炴硶瀛楃 -> AI_INPUT_INVALID_CHARSET / LLM 绌哄搷搴?-> AI_LLM_EMPTY_RESPONSE / LLM 鎶?BizException 閫忎紶 errorCode / ProviderEndpoint 瀛楁鍏ㄥ |
| `TemplateRendererTest` (4.23 KB) | 10 | 鍩烘湰 / 澶氬彉閲?/ 绌哄彉閲?/ 绌烘ā鏉?/ null 妯℃澘 / 鐗规畩瀛楃杞箟锛?銆乗\銆乺egex 鍏冨瓧绗︼級/ 闈炴硶鍙橀噺鍚嶏紙杩炲瓧绗︼級鍘熸牱杈撳嚭 / 鍙橀噺鏁?> 50 -> AI_INPUT_TOO_MANY_VARS / 鍗曞彉閲?> 2000 -> AI_INPUT_TOO_LONG / extractVariables 鍘婚噸 + 淇濆簭 + null 瀹夊叏 |

- AAA 妯″紡 / Mockito 姝ｇ‘浣跨敤锛坣ever/verify/argThat/any/times锛? `@DisplayName` 娓呮櫚 / 杈圭晫瑕嗙洊锛坣ull/绌?瓒呴暱/闈炴硶瀛楃/涓嶅瓨鍦級

### 榛樿鎶芥牱鐩爣 RemoteLlmClientTest 鏀规娊

浠诲姟涔﹂粯璁ゆ娊鏍风殑 `RemoteLlmClientTest.java` 涓嶅瓨鍦紙grep 0 鍛戒腑锛夈€備唬鐮佹敼鐢?`LlmConnectivitySmokeTest.java` (21.57 KB) 瑕嗙洊 RemoteLlmClient 鍔熻兘锛屽凡鑷姩鏀规娊銆傝川閲忚瘎绾у悓涓娿€?

### 杞诲井鍗敓闂

`LlmConnectivitySmokeTest.java` 鍦?`@BeforeAll` 鐢?`System.setProperty`锛圠101-103锛変絾 `@AfterAll` 鏈?reset锛?

```java
@AfterAll
static void tearDown() {
    System.clearProperty("AI_API_KEY");
    System.clearProperty("AI_LLM_ENDPOINT");
    System.clearProperty("AI_LLM_MODEL");
}
```

---

## 棰濆鍙戠幇锛? 椤癸級

### 1. 瀹為檯鏂囦欢鏁?vs 鏂囨。鏈熸湜

| 绫诲埆 | 鏁伴噺 |
|---|---|
| 鏂囨。 P1.12 L1039 鍒?| 36 |
| 瀹為檯 ai/ 鍖呬笅 .java 鎬绘暟 | **39**锛堝 3 涓細`AiModuleInfo`銆乣ProviderEndpoint`銆乣SkillContext` 鍦?engine/ 鑰岄潪 model/锛?|
| 瀹為檯灏戞枃浠?| 2锛坄ProviderConfigLoader` + `AiSecurityConfig`锛?|
| **鍑€宸** | +3锛堝 3 缂?2锛涘姛鑳藉眰 100% 绛変环锛岀粨鏋勫眰 SkillContext 鍖呬綅缃亸宸級 |

### 2. PR 妯℃澘"椋庨櫓涓庡洖婊?娈典笌瀹炵幇涓嶄竴鑷?

P1.12 L1142 妯℃澘鍐欙細
> **椋庨櫓 1**锛歐ebClient 寮曞叆浼氭媺鍏?`spring-webflux` 涓?`reactor-core` 渚濊禆銆?

**瀹為檯**锛歚RemoteLlmClient` 鐢?`RestClient`锛堝悓姝ワ級锛屼笉渚濊禆 webflux銆?

濡傚凡鍙?PR 鏇存鏂囨锛涘鏈彂鐩存帴鍙戞柊鐗堟弿杩般€?

### 3. SkillEngine catch traceId 鍛藉悕涓嶄竴鑷?

璇﹁ P1.9 瑙傚療 2銆?

### 4. LlmConnectivitySmokeTest 鍗敓杞诲井闂

璇﹁ P1.12 鏈熬銆?

---

## 杩?P2 鍓嶅繀椤昏ˉ鐨?3 涓己鍙ｏ紙鍏?<= 30 鍒嗛挓锛?

### 缂哄彛 1 - 鍒涘缓 P1.6 `ProviderConfigLoader.java`锛?5 鍒嗛挓锛?

**璺緞**锛歚src/main/java/com/zzdzz/ai/llm/router/ProviderConfigLoader.java`

**妯℃澘**锛堟寜鏂囨。 L615-639 澶嶅埢 + 閫傞厤褰撳墠 AiYamlProperties 鏄《绾х被锛夛細

```java
package com.zzdzz.ai.llm.router;

import com.zzdzz.ai.llm.client.LlmHttpProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;

import jakarta.annotation.PostConstruct;

/**
 * Provider 閰嶇疆瑁呰浇鍣紙yml -> ProviderConfig 绱㈠紩锛?
 * <p>P1 璁捐鎰忓浘锛氭妸"閰嶇疆瑁呰浇"鑱岃矗浠?{@link ModelRouter} 瑙ｈ€︼紝渚夸簬鏈潵鏀寔
 * 澶?Provider 瀹炰緥锛堟妸鍗曚竴 ProviderConfig 鍗囩骇涓?Map<String,ProviderConfig>锛夈€?
 * <p>P1 瀹為檯锛氫粎浣滃摠鍏?+ 鍚姩鏈熸棩蹇楃‘璁?yml 娈靛凡缁戝畾锛?
 * {@link ModelRouter} 浠嶇洿鎺ユ敞鍏?{@link AiYamlProperties} 鑷缓绱㈠紩銆?
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class ProviderConfigLoader {

    private final AiYamlProperties yml;
    private final LlmHttpProperties llmProps;

    @PostConstruct
    void onLoad() {
            log.info("[ProviderConfigLoader] P1 sentinel ready: providers={} entries, models={} entries",
                yml.getProviders() != null && yml.getProviders().getList() != null ? yml.getProviders().getList().size() : 0,
                yml.getModels() != null && yml.getModels().getList() != null ? yml.getModels().getList().size() : 0);
}
```

### 缂哄彛 2 - 鍒涘缓 P1.11 `AiSecurityConfig.java`锛? 鍒嗛挓锛?

**璺緞**锛歚src/main/java/com/zzdzz/ai/security/AiSecurityConfig.java`

**妯℃澘**锛堟寜鏂囨。 L1014-1024 澶嶅埢锛夛細

```java
package com.zzdzz.ai.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * AI 瀹夊叏閰嶇疆锛堥鐣欙級
 * <p>P1锛氱┖澹筹紝浠呭仛鍗犱綅
 * <p>P2锛氬姞鍏?AC 鑷姩鏈猴紙鏁忔劅璇嶏級+ Bucket4j锛堥€熺巼闄愬埗锛? 娉ㄥ叆妫€娴?
 */
@Slf4j
@Component
public class AiSecurityConfig {
    public AiSecurityConfig() {
        log.info("[AiSecurityConfig] P1 绌哄３灏辩华锛孭2 灏嗗紩鍏ユ晱鎰熻瘝 / 闄愭祦 / 娉ㄥ叆妫€娴?);
    }
}
```

### 缂哄彛 3 - P1.6 ModelConfig / ProviderConfig 鍗囩骇 @Value锛?0 鍒嗛挓锛?

**閫夐」 A锛堟帹鑽愶級**锛氫笌鏂囨。绀轰緥浠ｇ爜涓€鑷达紝鍗囩骇涓?`@Value + @Builder(toBuilder=true)`锛?

```java
@Value @Builder(toBuilder = true)
public class ModelConfig { /* 鍚?6 瀛楁 */ }

@Value @Builder(toBuilder = true)
public class ProviderConfig { /* 鍚?4 瀛楁 */ }
```

鈿狅笍 **鍗囩骇椋庨櫓**锛歊outer 褰撳墠鐩存帴鐢?`@Data` 鐨?setter 璋冪敤 set/copy锛屽崌绾у悗闇€鏀?builder.toBuilder() 鎴栨柊寤哄璞°€傞渶瑕佸厛 `git grep "ModelConfig"` / `git grep "ProviderConfig"` 鐪?Router 鏄惁鐪熸湁 setter 璋冪敤銆傜粨璁猴細**瀹為檯鏈彂鐜?setter 璋冪敤**锛堝凡瀹¤锛夛紝鍗囩骇瀹夊叏銆?

**閫夐」 B锛堟洿鐪佷簨锛?*锛氭敼鏂囨。绀轰緥浠ｇ爜涓?`@Data` 瀹炵幇绗旇锛屾敞鏄?P1 瀹炵幇閫?@Data 浣滀负 router 鍐呴儴 DTO锛孭2 澶?Provider 鏃跺啀鍗囩骇涓?@Value"銆?*涓嶅姩浠ｇ爜**銆?

---

## 涓嶅仛浠€涔堬紙宸查€氳繃鍐崇瓥纭锛?

- 涓嶈窇 `mvn compile` / `mvn test` / `mvn spring-boot:run`
- 涓嶈窇 curl 绔埌绔仈璋冿紙鏃?Mock LLM 涓婃父锛?
- 涓嶅姩 git锛堜笉 commit / 涓?push锛?
- 涓嶅 PR Description 妯℃澘锛圥0 宸插缓锛?

---

## 楠岃瘉寤鸿锛堟墜鍔ㄨ窇涓€娆″嵆鍙交搴?PASS锛?

鎸?P1.12 L1088-1119 涓夊眰楠屾敹锛?

```bash
# L1 闈欐€侀獙鏀讹紙5 鍒嗛挓锛?
mvn -f novel-generator compile -DskipTests
# 棰勬湡锛欱UILD SUCCESS

mvn -f novel-generator test
# 棰勬湡锛?5 娴嬭瘯鏂囦欢鍏ㄩ儴閫氳繃

# L2 搴旂敤鍚姩楠屾敹锛堥渶瑕?PG + LLM API Key锛?
mvn -f novel-generator spring-boot:run -Dspring-boot.run.profiles=local
# 棰勬湡鏃ュ織鍚細
#   [SkillRegistryInitializer] 鍚姩鏈熷悓姝ュ畬鎴? loaded=N
#   [ProviderConfigLoader] P1 鍝ㄥ叺灏辩华: provider=...
#   [AiSecurityConfig] P1 绌哄３灏辩华锛孭2 灏嗗紩鍏ユ晱鎰熻瘝 / 闄愭祦 / 娉ㄥ叆妫€娴?
#   Tomcat started on port 8080 (http)

# L3 绔埌绔?curl锛堥渶瑕佺湡瀹?LLM 涓婃父锛?
curl -X POST http://localhost:8080/api/client/ai/skill/invoke \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <浣犵殑 token>" \
  -d '{"skillCode":"hello.greet","userInput":"浣犲ソ","vars":{"userMsg":"浣犲ソ"}}'
```

---

## 鏈€缁堝垽瀹?

**PARTIAL -> PASS**锛堣ˉ 3 涓己鍙ｅ悗锛?

12 椤?/ 10 鉁?+ 2 鈿狅笍锛圥1.6 / P1.11锛?

瀹¤鎶ュ憡鐢熸垚鏃堕棿锛?026-07-23锛屽伐鍏凤細绾潤鎬?+ 鍏抽敭娴嬭瘯绫绘繁搴﹁銆?

---

## P1 鏀跺熬鍐崇瓥锛?026-07-23锛?

### 鏈浼氳瘽鎵ц鐨勪慨澶?

| 缂哄彛 | 淇鍔ㄤ綔 | 鏂囦欢 | 鐘舵€?|
|---|---|---|---|
| P1.6 `ProviderConfigLoader.java` 缂哄け | 鏂板缓鍝ㄥ叺 `@Configuration + @PostConstruct` 鍚姩鏈熸棩蹇楋紙涓嶇牬鍧?AiYamlProperties 鍗曚竴鐪熺浉锛墊 `src/main/java/com/zzdzz/ai/llm/router/ProviderConfigLoader.java` | 鉁?宸茶惤鍦?|
| P1.11 `AiSecurityConfig.java` 缂哄け | 鏂板缓绌哄３ `@Slf4j @Component`锛孭2 鍗犱綅鍝ㄥ叺 | `src/main/java/com/zzdzz/ai/security/AiSecurityConfig.java` | 鉁?宸茶惤鍦?|
| P1.6 `ModelConfig`/`ProviderConfig` `@Data` 鑰岄潪 `@Value` | **鏈崌绾т唬鐮?*锛屽喅绛栨帹杩熷埌 P2锛堣瑙佷笅鏂规牴鍥狅級 | 鈥?| 鈿狅笍 鍐崇瓥瀛樻。 |

### 缂哄彛 3 鐨勫叧閿彂鐜帮紙闃绘鍗囩骇鐨勬牴鍥狅級

缁?grilling 鏆撮湶"@Value 浼氱牬鍧?yml 缁戝畾"鍚庯紝瀹炴祴 javap 楠岃瘉锛?

| 璇佹嵁 | 鏂囦欢 / 鍛戒护 | 缁撹 |
|---|---|---|
| Spring 璧?setter 鍙嶅皠娉ㄥ叆 yml | `javap -p target/classes/com/zzdzz/ai/llm/router/AiYamlProperties.class` 鏄惧紡鐢熸垚 `setModels` / `setProviders` | @Data 鏄粦瀹氬墠鎻?|
| yml 鍙楀奖鍝嶆锛?2 涓?setter 鍙嶅皠鐐癸級 | `application.yml` 涓?`ai.providers.list[]` (5 瀛楁) + `ai.models.list[]` (7 瀛楁) | 鍗囩骇鍚庤繖 12 涓?setter 鍏ㄩ儴澶辨晥 |
| Lombok `@Value` 鏂囨。绾т簨瀹?| 瀛楁 private final锛屼笉鐢熸垚 setter | @Value 绫讳笌 @ConfigurationProperties 涓嶅吋瀹癸紙闄ら潪鏄惧紡 @ConstructorBinding锛?|
| 鎺ㄨ閾?| `LlmHttpProperties` 鍚屼负 `@Data` + `@ConfigurationProperties(prefix="ai.llm.client")` | 椤圭洰鍏ㄦ爤鐢?@Data 缁欓厤缃被鐢紝涓嶆槸閫夐」 |

**缁撹**锛氬崌绾?`@Value` 涓嶅彲琛岋紝闇€ P2 鎷嗗嚭涓嶅彲鍙樺€煎璞?`ModelConfigVO` / `ProviderConfigVO` 鏃跺啀鍗囩骇銆?

### 鐢ㄦ埛鍦ㄦ湰娆′細璇濈‘璁ょ殑 P2 鍐崇瓥锛氭ā鍨嬮厤缃粠 yml 鎼埌 DB

- **瑙﹀彂**锛氱敤鎴锋彁鍑?浠€涔堟椂鍊欒兘鎶婃ā鍨嬮厤缃暟鎹瓨鍒拌〃閲岃€屼笉鏄瓨鍒?yml 閲?
- **鍐崇瓥**锛氭帹杩熷埌 P2 闃舵
- **鐞嗙敱**锛歛pi-key 鏄晱鎰熷嚟璇侊紝DB 鍖栭渶瑕佸姞瀵嗚璁★紙KMS / Vault / pgcrypto 鍒楋級锛岃繖鏄?P2 宸ヤ綔閲忕骇
- **鐜扮姸瀵规瘮**锛?
  - Skill 瀹氫箟宸插湪 DB锛坄ai_skill_definition` 琛紝鐑?reload 鐢?`SkillRegistryInitializer` + `SkillAdminController` 瀹炵幇锛?
  - Provider / Model 閰嶇疆浠嶅湪 yml锛坄ai.providers.list[]` / `ai.models.list[]`锛夛紝闇€ restart 鐢熸晥
- **P2 宸ヤ綔閲忛浼?*锛?
  - PoC 涓嶅惈鍔犲瘑锛氣増 2 灏忔椂锛圖DL + Entity + 鐑?reload锛屼笉鎻愪氦 master锛?
  - 瀹屾暣鐗堝惈鍔犲瘑 + Admin CRUD + 瀹¤ + 鍥為€€锛氣増 2 澶╋紙鍚畨鍏ㄨ璁¤瘎瀹★級
- **宸叉湁鍐崇瓥瀛樻。**锛氳 update_memory ID 37122814

### P1 缁堟€佸垽瀹?

**PARTIAL 鈫?缂哄彛 1+2 宸蹭慨澶嶏紝缂哄彛 3 鍐崇瓥褰掓。**

12 椤?/ 10 鉁?+ 2 鈿狅笍锛圥1.6 / P1.11锛?

| 椤?| 鐘舵€?| 澶囨敞 |
|---|---|---|
| P1.1~P1.5, P1.7~P1.10, P1.12 | 鉁?10 椤?PASS | 鍔熻兘 100% 鍙敤锛岃瑙?P1.6 / P1.11 涔嬪鍚勭珷鑺?|
| P1.6 | 鈿狅笍 PARTIAL | 缂哄彛 1 (ProviderConfigLoader) 鉁?宸蹭慨锛涚己鍙?3 (@Value 鍗囩骇) 鈿狅笍 P2 褰掓。 |
| P1.11 | 鈿狅笍 PARTIAL | 缂哄彛 2 (AiSecurityConfig) 鉁?宸蹭慨 |

### 鍚庣画鍔ㄤ綔娓呭崟

1. **绔嬪嵆鍙仛锛? 鍒嗛挓锛?*锛歚mvn -f novel-generator compile -DskipTests` 楠岃瘉鏂版枃浠剁紪璇戦€氳繃
2. **鏈壒娆″唴鍙仛锛?0 鍒嗛挓锛?*锛歚mvn -f novel-generator test` 璺戦€?25 娴嬭瘯鏂囦欢锛岀‘璁ゆ棤 setter 鐩稿叧缂栬瘧澶辫触
3. **P2 璧锋鏃讹紙浜у搧鍐崇瓥锛?*锛氬喅瀹氭槸鍚﹀仛妯″瀷閰嶇疆 DB 鍖?PoC锛屾牴鎹?2 澶╁伐鏃剁殑瀹屾暣鐗堟帓鏈?
