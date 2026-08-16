package com.zzdzz.common.result;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 业务状态码
 * <pre>
 *   0      成功
 *   1xxx   认证 / 权限
 *   2xxx   业务校验
 *   3xxx   系统异常
 *   4xxx   AI 框架（详见 docs/plans/2026-07-22-ai-framework-design.md）
 *     41xx    AI 配置异常（4.2.2 - 铁律 13）
 *     42xx    AI 外部 IO 异常（4.2.3）
 *     43xx    AI 运行时异常（4.2.4）
 *   6xxx   小说业务（P3-now 2026-07-26 新增）
 *     60xx    实体查询类
 *     61xx    生成失败类
 *     62xx    业务状态 / 版本管理
 *     63xx    权限 / 校验
 * </pre>
 */
@Getter
@AllArgsConstructor
public enum ResultCode {

    SUCCESS(0, "success"),

    // 1xxx 认证 / 权限
    UNAUTHORIZED(1001, "未登录或登录已过期"),
    TOKEN_INVALID(1002, "Token 无效"),
    TOKEN_EXPIRED(1003, "Token 已过期"),
    REFRESH_TOKEN_INVALID(1004, "Refresh Token 无效或已过期"),
    FORBIDDEN(1005, "无权限访问"),
    USER_DISABLED(1006, "账号已被禁用"),
    USER_NOT_FOUND(1007, "用户不存在"),
    PASSWORD_ERROR(1008, "用户名或密码错误"),
    CLIENT_USER_ALREADY_EXISTS(1009, "用户名已被占用"),

    // 2xxx 业务
    BAD_REQUEST(2000, "请求参数错误"),
    DATA_NOT_FOUND(2001, "数据不存在"),
    DATA_ALREADY_EXISTS(2002, "数据已存在"),
    PASSWORD_NOT_MATCH(2003, "两次密码输入不一致"),

    // 21xx 请求体格式错误细分（P3-now 2026-08-15 新增，对应 HTTP 400/415）
    //   GlobalExceptionAdvice 会按 Jackson 子异常类型分发：
    //   JsonParseException        → 2110
    //   InvalidFormatException    → 2111（字段类型错）
    //   MismatchedInputException  → 2112（字段格式错）
    //   HttpMediaTypeNotSupported → 2113
    JSON_SYNTAX_ERROR(2110, "JSON 语法错误"),
    FIELD_TYPE_MISMATCH(2111, "字段类型错误"),
    FIELD_FORMAT_INVALID(2112, "字段格式错误"),
    UNSUPPORTED_MEDIA_TYPE(2113, "不支持的 Content-Type"),

    // 3xxx 系统
    INTERNAL_ERROR(3000, "服务器内部错误"),
    OPTIMISTIC_LOCK(3001, "数据已被其他用户修改，请重新加载后再试"),
    DATA_DUPLICATE_GENERIC(3006, "数据重复"),
    METHOD_NOT_ALLOWED(3007, "请求方法不允许"),

    // ============================================================
    // ★★★ 41xx AI 配置异常（新增 - 见设计文档 Part 2.4.2 / 铁律 13）
    // ============================================================
    AI_MODEL_NOT_SUPPORT(4100, "模型不支持必需能力"),
    AI_SKILL_NOT_FOUND(4101, "Skill 不存在或未启用"),
    AI_TOOL_NOT_IN_WHITELIST(4102, "Tool 不在 Skill 白名单中"),
    AI_SKILL_DEF_INVALID(4103, "SkillDefinition 必填配置缺失"),
    AI_TOOL_PERMISSION_DENIED(4104, "Tool 权限不足"),
    AI_TOOL_NOT_FOUND(4105, "Tool 未注册或已禁用"),

    // ============================================================
    // ★★★ 42xx AI 外部 IO 异常（新增 - 见设计文档 Part 2.4.3）
    // ============================================================
    AI_LLM_CALL_FAILED(4200, "LLM 调用失败"),
    AI_LLM_BAD_REQUEST(4201, "LLM 请求参数错误（不可自动重试）"),
    AI_LLM_TIMEOUT_OR_5XX(4202, "LLM 超时或服务异常（已重试）"),
    AI_EMBEDDING_FAILED(4203, "Embedding 服务失败"),
    AI_RAG_RETRIEVE_FAILED(4204, "RAG 检索失败"),
    AI_LLM_CONTEXT_OVERFLOW(4205, "Context 超出模型最大窗口"),

    // ============================================================
    // ★★★ 43xx AI 运行时异常（新增 - 见设计文档 Part 2.4.4）
    // ============================================================
    AI_PROMPT_RENDER_FAILED(4300, "Prompt 渲染失败"),
    AI_TOOL_FATAL(4301, "Tool 致命异常"),
    AI_REACH_MAX_TOOL_LOOP(4302, "触达 max_tool_loop 上限"),

    // ★★★ P1 增量：41xx 补 6 条配置类（P1.6 ModelRouter / P1.8 SkillRegistry）
    AI_CONFIG_MISSING_DEFAULT_MODEL(4110, "未配置默认模型（ai.models.default 缺失）"),
    AI_CONFIG_MODEL_NOT_FOUND(4111, "模型不存在或未启用"),
    AI_CONFIG_MODEL_DISABLED(4112, "模型已停用"),
    AI_CONFIG_SKILL_NOT_FOUND(4113, "Skill 未在 ai_skill_definition 注册表中"),
    AI_SKILL_DISABLED(4114, "Skill 已停用"),
    AI_SKILL_EXECUTION_FAILED(4115, "Skill 执行失败"),

    // ★★★ P1 增量：42xx 补 4 条 LLM IO（P1.5 RemoteLlmClient 异常翻译）
    AI_LLM_EMPTY_RESPONSE(4210, "LLM 返回内容为空"),
    AI_LLM_IO_ERROR(4211, "LLM 网络或解析异常"),
    AI_LLM_AUTH_FAILED(4212, "LLM 鉴权失败"),
    AI_LLM_RATE_LIMIT(4213, "LLM 调用频率超限"),

    // ★★★ P1 增量：43xx 补 6 条运行时 + 输入（P1.9 引擎 / P1.11 输入防护）
    AI_SKILL_INVALID_STATE(4320, "Skill 引擎状态非法"),
    AI_INPUT_TOO_LONG(4330, "输入文本过长"),
    AI_INPUT_INVALID_CHARSET(4331, "输入含非法字符集"),
    AI_INPUT_EMPTY(4332, "输入为空"),
    AI_INPUT_TOO_MANY_VARS(4333, "模板变量过多"),
    AI_RUNTIME_UNEXPECTED(4340, "AI 运行时出现未预期异常"),

    // ★★★ P2 增量：配置类 DB 化（2026-07-24）
    //   4121 / 4122 留空，P2.5 加密时填入 API_KEY_DECRYPT_FAIL / ENCRYPT_FAIL
    AI_PROVIDER_NOT_FOUND(4120, "Provider 不存在或未启用"),
    AI_PROVIDER_DUPLICATE_CODE(4123, "Provider code 已存在"),
    AI_MODEL_NOT_FOUND(4124, "Model 不存在或未启用"),
    AI_MODEL_DUPLICATE_CODE(4125, "Model code 已存在"),
    AI_MODEL_PROVIDER_MISMATCH(4126, "Model 引用了不存在的 Provider"),

    // P2-now 用户级隔离（2026-07-26）
    AI_CONFIG_MODEL_PRIVATE_FORBIDDEN(4127, "无权访问用户私有 Model"),
    AI_CONFIG_PROVIDER_PRIVATE_FORBIDDEN(4128, "无权访问用户私有 Provider"),
    AI_CONFIG_CONNECTIVITY_FAILED(4129, "连通性测试失败"),

    // ============================================================
    // ★★★ 6xxx 小说业务（P3-now 2026-07-26 新增，详见
    //   docs/plans/p3/2026-07-26-novel-business-design.md §2.6 状态机
    //   与 docs/业务侧要求文档/小说功能生成.md §5 业务流程）
    // ============================================================
    // 60xx 实体查询
    NOVEL_PROJECT_NOT_FOUND(6001, "小说项目不存在"),
    NOVEL_WORLDVIEW_NOT_FOUND(6002, "世界观不存在"),
    NOVEL_CHARACTER_NOT_FOUND(6003, "角色不存在"),
    NOVEL_OUTLINE_NOT_FOUND(6004, "大纲不存在"),
    NOVEL_VOLUME_NOT_FOUND(6005, "卷不存在"),
    NOVEL_CHAPTER_OUTLINE_NOT_FOUND(6006, "章节细纲不存在"),
    NOVEL_CHAPTER_NOT_FOUND(6007, "章节不存在"),
    NOVEL_CHAPTER_VERSION_NOT_FOUND(6008, "章节版本快照不存在"),

    // ============================================================
    // 60xx P4 解析业务（M2.7 新增 - 详见 docs/plans/2026-08-08-novel-parser-design.md）
    // ============================================================
    NOVEL_PARSE_JOB_NOT_FOUND(6009, "解析任务不存在"),
    NOVEL_PARSE_CHAPTER_NOT_FOUND(6010, "解析章节不存在"),
    NOVEL_PARSE_CHARACTER_NOT_FOUND(6011, "解析人物不存在"),
    NOVEL_PARSE_LOG_NOT_FOUND(6012, "解析日志不存在"),
    NOVEL_PARSE_RAG_NOT_FOUND(6013, "解析 RAG 索引不存在"),
    NOVEL_MATERIAL_NOT_FOUND(6014, "素材不存在"),

    // 61xx 生成失败
    NOVEL_OUTLINE_GENERATION_FAILED(6101, "大纲生成失败"),
    NOVEL_CHAPTER_OUTLINE_GENERATION_FAILED(6102, "细纲生成失败"),
    NOVEL_CHAPTER_GENERATION_FAILED(6103, "章节正文生成失败"),
    NOVEL_CHARACTER_GENERATION_FAILED(6104, "角色生成失败"),
    NOVEL_WORLDVIEW_GENERATION_FAILED(6105, "世界观生成失败"),

    // ============================================================
    // 61xx P4 解析生成失败（M2.7 新增）
    // ============================================================
    NOVEL_PARSE_FILE_INVALID(6106, "上传文件无效（空文件 / 编码失败 / 超大）"),
    NOVEL_PARSE_GENERATION_FAILED(6107, "解析生成失败（LLM 多次重试仍失败）"),
    NOVEL_PARSE_OUTLINE_FAILED(6108, "章纲生成失败"),
    NOVEL_PARSE_CHARACTER_EXTRACT_FAILED(6109, "人物抽取失败"),
    NOVEL_PARSE_BOOK_OUTLINE_FAILED(6110, "全书大纲生成失败"),
    NOVEL_PARSE_AGGREGATE_FAILED(6111, "跨章聚合失败"),

    // 62xx 业务状态 / 版本管理
    NOVEL_INVALID_STATUS_TRANSITION(6201, "非法的业务状态流转"),
    NOVEL_VERSION_ROLLBACK_FAILED(6202, "版本回滚失败"),
    NOVEL_VERSION_DUPLICATE_TAG(6203, "版本标签已存在"),
    NOVEL_OUTLINE_GENERATING_CONFLICT(6204, "大纲正在生成中，请稍后再试"),

    // ============================================================
    // 62xx P4 解析业务状态（M2.7 新增）
    // ============================================================
    NOVEL_PARSE_JOB_INVALID_STATE(6205, "解析任务当前状态不允许此操作"),
    NOVEL_PARSE_REVIEW_TIMEOUT(6206, "审核倒计时已超时"),
    NOVEL_PARSE_STAGE_FAILED(6207, "解析阶段执行失败"),
    NOVEL_PARSE_DUPLICATE_FILE(6208, "同名解析任务已存在，请前往进度页查看或删除后重试"),

    // 63xx 权限 / 校验
    NOVEL_PROJECT_ACCESS_DENIED(6301, "无权访问该项目"),
    NOVEL_CHAPTER_PUBLISHED_LOCKED(6302, "已发布章节不可修改"),
    NOVEL_WORLDVIEW_INCOMPLETE(6303, "世界观未填写完整，无法生成大纲"),
    NOVEL_CHARACTER_INCOMPLETE(6304, "角色设定未填写完整，无法生成章节"),

    // ============================================================
    // 63xx P4 解析权限/校验（M2.7 新增）
    // ============================================================
    NOVEL_PARSE_CHAPTER_LIMIT_EXCEEDED(6305, "解析章节数超过上限"),
    NOVEL_PARSE_FILE_TOO_LARGE(6306, "解析文件过大（超过限制）"),

    // 63xx "我的" 5 库访问权限（P4 CRUD 新增）
    NOVEL_CHARACTER_ACCESS_DENIED(6307, "无权访问该角色"),
    NOVEL_OUTLINE_ACCESS_DENIED(6308, "无权访问该大纲"),
    NOVEL_CHAPTER_ACCESS_DENIED(6309, "无权访问该章节"),
    NOVEL_MATERIAL_ACCESS_DENIED(6310, "无权访问该素材"),
    NOVEL_CHAPTER_OUTLINE_ACCESS_DENIED(6311, "无权访问该细纲"),

    // ============================================================
    // 66xx 4 层人设结构校验（P4-now 2026-08-02 新增，详见
    //   docs/plans/p4-character-template-design.md §6 + §8
    //   CharacterProfileValidator 硬校验错误码）
    // ============================================================
    NOVEL_CHARACTER_PROFILE_INVALID(6601, "角色卡结构不符合 4 层模板规范"),

    // ============================================================
    // 64xx 工作流业务（P3-now 2026-07-31 新增，详见 init-300-workflow-tables.sql）
    //   65xx 留给后续 DAG/子工作流阶段
    //   67xx 导出业务（P3-now 2026-07-31 新增）
    // ============================================================
    WORKFLOW_DEFINITION_NOT_FOUND(6401, "工作流定义不存在"),
    WORKFLOW_DEFINITION_DUPLICATE_CODE(6402, "工作流定义 code 已存在"),
    WORKFLOW_DEFINITION_NOT_PUBLISHED(6403, "工作流定义未发布，无法启动"),
    WORKFLOW_INSTANCE_NOT_FOUND(6410, "工作流实例不存在"),
    WORKFLOW_NODE_NOT_FOUND(6420, "工作流节点实例不存在"),
    WORKFLOW_NODE_INVALID_STATE_FOR_REVIEW(6421, "节点当前状态不允许评审"),
    WORKFLOW_NODE_INVALID_STATE_FOR_CHAT(6422, "节点当前状态不允许对话"),
    WORKFLOW_INVALID_TRANSITION(6430, "工作流状态流转非法"),

    // 67xx 导出业务（P3-now 2026-07-31 新增，详见 NovelExportService）
    NOVEL_EXPORT_FORMAT_INVALID(6701, "导出格式无效（仅支持 txt / md）"),
    NOVEL_EXPORT_NO_CHAPTERS(6702, "项目无符合导出条件的章节（请检查 status / currentVersionId）"),

    // ==================== 66xx 业务校验（P4 新增）====================
    // 67xx 段位已用（导出），66xx 段位预留为通用校验
    NOVEL_REVIEW_INSTRUCTION_INVALID(6610, "审核指令参数非法（如 MERGE 少于 2 章 / SPLIT 多于 1 章）");

    private final int code;
    private final String message;

    /**
     * 是否属于 AI 链路错误码（4xxx 段位）。
     *
     * <p>用于 {@code GlobalExceptionHandler} 决定是否走"AI 错误码特殊日志格式"分支，
     * 也用于 Metric 打点过滤。
     */
    public boolean isAiError() {
        return code >= 4000 && code < 5000;
    }

    /**
     * 是否属于业务链路错误码（6xxx 段位）。
     */
    public boolean isNovelError() {
        return code >= 6000 && code < 7000;
    }

    public static ResultCode of(int code) {
        for (ResultCode rc : values()) {
            if (rc.code == code) return rc;
        }
        return null;
    }
}