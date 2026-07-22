package com.zzdzz.ai.security;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.controller.InvokeRequest;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import org.springframework.stereotype.Component;

/**
 * 输入长度/字符集防御层（Defense in Depth）。
 *
 * <p>职责：在 Controller 入口对 InvokeRequest 做第一道防护。
 *
 * <p>DEEP：为什么 Bean Validation (@NotBlank/@Size) 不够？
 * 答：注解校验只做字段级，本类做跨字段（如 vars 总大小）和字符集合规。
 */
@Component
public class InputLengthGuard {

    /**
     * 防御式校验（Controller 入口先于 SkillEngine 调用）。
     */
    public void check(InvokeRequest req) {
        if (req == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "请求体不能为空");
        }
        if (req.getSkillCode() == null
                || !req.getSkillCode().matches(AiConstants.SKILL_CODE_REGEX)) {
            throw new BizException(ResultCode.AI_INPUT_INVALID_CHARSET,
                    "skillCode 必须匹配 " + AiConstants.SKILL_CODE_REGEX);
        }
        if (req.getUserInput() == null || req.getUserInput().isBlank()) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "userInput 不能为空");
        }
        if (req.getUserInput().length() > AiConstants.MAX_USER_INPUT_CHARS) {
            throw new BizException(ResultCode.AI_INPUT_TOO_LONG,
                    "userInput 长度 " + req.getUserInput().length()
                            + " 超过上限 " + AiConstants.MAX_USER_INPUT_CHARS);
        }
        if (!req.getUserInput().matches(AiConstants.ALLOWED_CHARSET_REGEX)) {
            throw new BizException(ResultCode.AI_INPUT_INVALID_CHARSET,
                    "userInput 含非法字符");
        }
        if (req.getVars() != null) {
            if (req.getVars().size() > AiConstants.MAX_VARS_COUNT) {
                throw new BizException(ResultCode.AI_INPUT_TOO_MANY_VARS,
                        "vars 数量超过 " + AiConstants.MAX_VARS_COUNT);
            }
            for (java.util.Map.Entry<String, String> e : req.getVars().entrySet()) {
                String value = e.getValue();
                // 单变量值超 2000 字符 → 拦截
                if (value != null && value.length() > AiConstants.MAX_VAR_VALUE_CHARS) {
                    throw new BizException(ResultCode.AI_INPUT_TOO_LONG,
                            "变量 " + e.getKey() + " 值长度 " + value.length()
                                    + " 超过上限 " + AiConstants.MAX_VAR_VALUE_CHARS);
                }
            }
            // vars 总大小超 MAX_INPUT_CHARS → 拦截
            int totalSize = req.getVars().values().stream()
                    .filter(v -> v != null)
                    .mapToInt(String::length)
                    .sum();
            if (totalSize > AiConstants.MAX_INPUT_CHARS) {
                throw new BizException(ResultCode.AI_INPUT_TOO_LONG,
                        "vars 总大小 " + totalSize + " 超过上限 " + AiConstants.MAX_INPUT_CHARS);
            }
        }
    }
}
