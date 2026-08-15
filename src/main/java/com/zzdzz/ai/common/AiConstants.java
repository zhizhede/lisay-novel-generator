package com.zzdzz.ai.common;

/**
 * AI 模块全局常量（P1 阶段静态绑定，P3 起部分会迁移到 yml 配置）
 *
 * <p>本类与 {@code application.yml} 的 {@code ai.*} 段是一一对应的硬编码默认值，
 * 用于 {@code @PostConstruct} 启动期校验失败时给出兜底错误信息。
 *
 * <p>DO：常量集中维护，避免散落 magic number。
 * <p>DONT：禁止在这里写可被 yml 覆盖的配置（这类应通过 {@code @ConfigurationProperties} 绑定）。
 */
public final class AiConstants {

    private AiConstants() {}

    /** AI 默认上下文最大 token 数（默认 8000）。P3 会改为 yml 绑定 */
    public static final int DEFAULT_CONTEXT_MAX_TOKENS = 8000;

    /** 默认 LLM 调用超时（秒）。RestClient 同步调用 */
    public static final int DEFAULT_LLM_TIMEOUT_SECONDS = 60;

    /** Skill 工具循环最大次数（与 ai_skill_definition.max_tool_loop 上限对齐） */
    public static final int MAX_TOOL_LOOP_HARD_CAP = 20;

    /** 单次输入最大字符数（InputLengthGuard 防御层使用） */
    public static final int MAX_INPUT_CHARS = 16_000;

    /** 单次输入允许的最大模板变量数（防 ReDoS） */
    public static final int MAX_INPUT_VARIABLES = 64;

    /** 字符集白名单正则：中文 / 英文 / 数字 / 常用标点 */
    public static final String ALLOWED_CHARSET_REGEX =
            "^[\\u4e00-\\u9fa5\\u3040-\\u30ffa-zA-Z0-9\\s,.!?;:，。！？；：、'" +
                    "\"\\-_()\\[\\]【】《》/\\\\@#%&*+=|~`<>$\\^\\r\\n]+$";

    /** Provider 标识：openai 兼容 */
    public static final String PROVIDER_OPENAI_COMPATIBLE = "openai-compatible";

    /** Skill 默认 code（无 skill code 时的兜底） */
    public static final String DEFAULT_SKILL_CODE = "general_chat";

    /** Skill 状态（业务值对象 SkillDefinition 的 String 表示，与 DB SMALLINT 1/0 对应） */
    public static final String SKILL_STATUS_ACTIVE = "ACTIVE";
    public static final String SKILL_STATUS_DISABLED = "DISABLED";

    /** Skill DB 状态数值（与 ai_skill_definition.status SMALLINT 0/1 对齐，Entity 用 Short） */
    public static final short SKILL_STATUS_ACTIVE_NUMERIC = 1;
    public static final short SKILL_STATUS_DISABLED_NUMERIC = 0;

    /** Model 状态（业务值对象 ModelConfig 的 String 表示） */
    public static final String MODEL_STATUS_ENABLED = "ENABLED";
    public static final String MODEL_STATUS_DISABLED = "DISABLED";

    /** Model DB 状态数值（与 ai_model_config.status SMALLINT 0/1 对齐） */
    public static final short MODEL_STATUS_ENABLED_NUMERIC = 1;
    public static final short MODEL_STATUS_DISABLED_NUMERIC = 0;

    /**
     * MDC traceId key（与项目 logging.pattern.console / logging.pattern.file 里的 {@code %X{traceId}} 对齐）。
     *
     * <p>[P3-now 2026-08-15 重命名] 原 {@code MDC_TRACE_ID} 改名为 {@code MDC_KEY_TRACE_ID}，
     * 消除 Java 常量名误导（常量名暗示全大写下划线，但实际值是 camelCase 字符串，与 SLF4J/logback 习惯相反）。
     * <p>改名影响：所有引用点已同步重命名（SkillEngine / SkillInvokeController / TraceContext / 测试）。
     */
    public static final String MDC_KEY_TRACE_ID = "traceId";

    /** MDC skillCode key（SkillEngine 写入，便于日志串联） */
    public static final String MDC_SKILL_CODE = "skillCode";

    /** 模板变量占位符正则：${varName} */
    public static final String TEMPLATE_VAR_PATTERN = "\\$\\{([a-zA-Z_][a-zA-Z0-9_]*)\\}";

    /** 单次 userInput 最大字符数（InputLengthGuard 使用）。
     *
     * <p>2026-08-09 上调：从 4_000 → 100_000。原因：解析流水线章节正文单章 5 万字，
     * 旧限制触发 4330 "userInput 超长" 拒绝，导致整个 Pipeline 失败。
     * 100_000 足够覆盖单章 5 万字 + buffer；普通 chat 入口不会主动传 100K 文本，影响极小。
     * 真正限制应交给 LLM 模型的 max_tokens（见 llm_params）。</p>
     */
    public static final int MAX_USER_INPUT_CHARS = 300_000;  // 2026-08-09: BOOK_OUTLINE 输入 5 章正文 108127 > 100000，从 10万提到 30万

    /** 系统 prompt 渲染后最大字符数（ContextBuilder 校验） */
    public static final int MAX_SYSTEM_PROMPT_CHARS = 8_000;

    /** 模板变量个数上限（InputLengthGuard 防御层） */
    public static final int MAX_VARS_COUNT = 50;

    /** 单变量值最大字符数 */
    public static final int MAX_VAR_VALUE_CHARS = 2_000;

    /** skillCode 字符集正则 */
    public static final String SKILL_CODE_REGEX = "^[a-z0-9._-]+$";

    /** 模板变量名正则 */
    public static final String VAR_NAME_REGEX = "^[a-zA-Z_][a-zA-Z0-9_]*$";

    /**
     * SkillEngine 全局超时（毫秒，默认 60s）。
     *
     * <p>校验报告优化建议 #4：防止超长剧本生成请求卡死 Tomcat 线程。
     * 超时后抛出 {@code SkillExecutionException(AI_RUNTIME_UNEXPECTED)}。
     */
    public static final long SKILL_GLOBAL_TIMEOUT_MILLIS = 600_000L;
}
