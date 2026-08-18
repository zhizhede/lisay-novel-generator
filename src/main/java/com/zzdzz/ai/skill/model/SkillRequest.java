package com.zzdzz.ai.skill.model;

import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;

import java.util.Map;

/**
 * Skill 调用入参（来自 HTTP / Job / MQ 等入口）。
 *
 * <p>与 InvokeRequest DTO 解耦——Controller 负责 DTO → SkillRequest 转换。
 */
@Value
@Builder(toBuilder = true)
public class SkillRequest {

    /** 必填：Skill 编码 */
    @NonNull String skillCode;

    /** 必填：用户输入文本 */
    @NonNull String userInput;

    /** 可选：模板变量 ${var} 的实际取值 */
    @Singular("var")
    Map<String, String> vars;

    /** 可选：会话 ID（用于多轮对话，P2 真正用） */
    String sessionId;

    /** 可选：调用方用户 ID（用于日志与限流） */
    Long userId;

    /** 可选：指定使用的模型 ID（null → 引擎按默认模型路由） */
    Long modelId;

    /** 可选：匿名设备身份（前端 localStorage 持久化 UUID，userId 为空时填写，用于审计） */
    String guestId;

    /** 可选：用户类型 ADMIN / CLIENT / ANON（用于审计分析） */
    String userType;

    /** 可选：MDC traceId 透传（外部已有则复用，没则引擎内生成） */
    String traceId;
}
