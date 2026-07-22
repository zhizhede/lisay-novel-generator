package com.zzdzz.ai.skill.context;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 模板渲染器（极简版）。
 *
 * <p>占位符语法：{@code ${varName}}。规则：
 * <ul>
 *   <li>变量名必须匹配 {@link AiConstants#VAR_NAME_REGEX}</li>
 *   <li>未提供的变量 → 替换为空字符串并 WARN</li>
 *   <li>变量值含 {@code ${...}} 不递归展开（防 ReDoS）</li>
 * </ul>
 *
 * <p>DEEP：为什么不直接用 Thymeleaf / Freemarker？
 * 答：避免引入额外依赖；P1 仅需简单占位符。
 */
public final class TemplateRenderer {

    private static final Pattern VAR_PATTERN = Pattern.compile(AiConstants.TEMPLATE_VAR_PATTERN);

    private TemplateRenderer() {}

    /**
     * 渲染模板。
     *
     * @param template 含 ${var} 占位符的字符串
     * @param vars     变量名 → 值
     * @return 渲染后字符串
     * @throws BizException AI_INPUT_TOO_MANY_VARS / AI_INPUT_INVALID_CHARSET
     */
    public static String render(String template, Map<String, String> vars) {
        if (template == null) {
            return "";
        }
        Matcher m = VAR_PATTERN.matcher(template);
        StringBuilder sb = new StringBuilder();
        int varCount = 0;
        while (m.find()) {
            varCount++;
            if (varCount > AiConstants.MAX_VARS_COUNT) {
                throw new BizException(ResultCode.AI_INPUT_TOO_MANY_VARS,
                        "模板变量数超过 " + AiConstants.MAX_VARS_COUNT);
            }
            String varName = m.group(1);
            if (varName == null || !varName.matches(AiConstants.VAR_NAME_REGEX)) {
                throw new BizException(ResultCode.AI_INPUT_INVALID_CHARSET,
                        "非法变量名: " + varName);
            }
            String replacement = (vars == null) ? "" : vars.getOrDefault(varName, "");
            if (replacement.length() > AiConstants.MAX_VAR_VALUE_CHARS) {
                throw new BizException(ResultCode.AI_INPUT_TOO_LONG,
                        "变量 " + varName + " 值超过 " + AiConstants.MAX_VAR_VALUE_CHARS);
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    /** 提取模板中所有变量名（去重）。 */
    public static java.util.Set<String> extractVariables(String template) {
        java.util.Set<String> vars = new java.util.LinkedHashSet<>();
        if (template == null) return vars;
        Matcher m = VAR_PATTERN.matcher(template);
        while (m.find()) {
            vars.add(m.group(1));
        }
        return vars;
    }
}
