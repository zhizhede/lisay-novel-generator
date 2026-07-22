package com.zzdzz.ai.skill.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * Skill 引擎 9 状态机（State Machine Pattern）。
 *
 * <pre>
 *   INIT → LOAD_DEFINITION → VALIDATE_INPUT → BUILD_CONTEXT
 *        → RENDER_PROMPT → CALL_LLM → PARSE_RESPONSE → DONE
 *
 *   任何一步失败 → FAILED → DONE（终态）
 * </pre>
 */
@Getter
@RequiredArgsConstructor
public enum SkillState {
    INIT("初始态"),
    LOAD_DEFINITION("加载 Skill 定义"),
    VALIDATE_INPUT("校验输入"),
    BUILD_CONTEXT("构建上下文"),
    RENDER_PROMPT("渲染 Prompt 模板"),
    CALL_LLM("调用 LLM"),
    PARSE_RESPONSE("解析 LLM 响应"),
    DONE("完成"),
    FAILED("失败（终态）");

    private final String description;
}
