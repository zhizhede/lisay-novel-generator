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

    // 2xxx 业务
    BAD_REQUEST(2000, "请求参数错误"),
    DATA_NOT_FOUND(2001, "数据不存在"),
    DATA_ALREADY_EXISTS(2002, "数据已存在"),

    // 3xxx 系统
    INTERNAL_ERROR(3000, "服务器内部错误"),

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
    AI_REACH_MAX_TOOL_LOOP(4302, "触达 max_tool_loop 上限");

    private final int code;
    private final String message;

    /**
     * 是否属于 AI 链路错误码（4xxx 段位）。
     *
     * <p>用于 {@code GlobalExceptionHandler} 决定是否走"AI 错误码特殊日志格式"分支，
     * 也用于 Metric 打点过滤。
     */
    public boolean isAiError() {
        return code >= 4100 && code <= 4399;
    }
}