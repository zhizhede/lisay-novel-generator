package com.zzdzz.ai.controller;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.HashMap;
import java.util.Map;

/**
 * Skill 调用入参 DTO（HTTP 层）。
 *
 * <p>与 SkillRequest 解耦：Controller 负责 DTO → SkillRequest 转换 + 输入防护。
 */
@Data
public class InvokeRequest {

    @NotBlank(message = "skillCode 不能为空")
    @Size(max = 64, message = "skillCode 长度 ≤ 64")
    private String skillCode;

    @NotBlank(message = "userInput 不能为空")
    @Size(max = 4000, message = "userInput 长度 ≤ 4000")
    private String userInput;

    /** 模板变量 ${var} 取值 */
    private Map<String, String> vars = new HashMap<>();

    /** 会话 ID（可选） */
    @Size(max = 64)
    private String sessionId;

    /** 可选：调用方 traceId（不传则在 SkillEngine 生成 UUID） */
    @Size(max = 64)
    private String traceId;
}
