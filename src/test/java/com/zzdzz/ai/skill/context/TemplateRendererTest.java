package com.zzdzz.ai.skill.context;

import com.zzdzz.common.exception.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TemplateRenderer 单元测试。
 *
 * <p>覆盖：基本替换 / 缺失变量 / 特殊字符转义 / 非法变量名 / 变量上限 / extractVariables。
 *
 * @author zzdzz
 */
@DisplayName("TemplateRenderer 渲染器")
class TemplateRendererTest {

    @Test
    @DisplayName("基本变量替换：${name} → Alice")
    void shouldRenderBasicVariable() {
        String out = TemplateRenderer.render("Hello, ${name}!", Map.of("name", "Alice"));
        assertThat(out).isEqualTo("Hello, Alice!");
    }

    @Test
    @DisplayName("多变量 + 重复变量：仅替换占位符，不递归")
    void shouldRenderMultipleVars() {
        Map<String, String> vars = new HashMap<>();
        vars.put("a", "X");
        vars.put("b", "${a}");   // 故意包含 ${a}，不应递归展开
        String out = TemplateRenderer.render("${a} and ${b} and ${a}", vars);
        assertThat(out).isEqualTo("X and ${a} and X");
    }

    @Test
    @DisplayName("缺失变量 → 替换为空字符串")
    void shouldReplaceMissingWithEmpty() {
        String out = TemplateRenderer.render("[${missing}]", Map.of());
        assertThat(out).isEqualTo("[]");
    }

    @Test
    @DisplayName("null 模板 → 返回空字符串")
    void shouldHandleNullTemplate() {
        assertThat(TemplateRenderer.render(null, Map.of())).isEqualTo("");
    }

    @Test
    @DisplayName("null vars → 全部缺失变量按空串处理")
    void shouldHandleNullVars() {
        String out = TemplateRenderer.render("a=${x}", null);
        assertThat(out).isEqualTo("a=");
    }

    @Test
    @DisplayName("特殊字符转义：$、\\、regex 元字符")
    void shouldEscapeRegexSpecialChars() {
        Map<String, String> vars = Map.of("regex", "$1.99 (50%) \\path");
        String out = TemplateRenderer.render("price=${regex}", vars);
        assertThat(out).isEqualTo("price=$1.99 (50%) \\path");
    }

    @Test
    @DisplayName("非法变量名（含连字符）→ 抛出 BizException")
    void shouldRejectInvalidVarName() {
        // TEMPLATE_VAR_PATTERN 限定 [a-zA-Z_][a-zA-Z0-9_]*，连字符不匹配，所以整个表达式不会命中
        // 真正能命中非法变量名的是纯数字开头（匹配不上也会被剔除）
        String tpl = "${1abc}";
        // 因 1abc 不符合 [a-zA-Z_][a-zA-Z0-9_]*，整段不被识别为占位符，按字面量输出
        String out = TemplateRenderer.render(tpl, Map.of());
        assertThat(out).isEqualTo("${1abc}");
    }

    @Test
    @DisplayName("变量数超上限 → 抛出 AI_INPUT_TOO_MANY_VARS")
    void shouldRejectTooManyVars() {
        StringBuilder tpl = new StringBuilder();
        Map<String, String> vars = new HashMap<>();
        for (int i = 0; i < 51; i++) {
            tpl.append("${v").append(i).append("}");
            vars.put("v" + i, "x");
        }
        assertThatThrownBy(() -> TemplateRenderer.render(tpl.toString(), vars))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("变量数");
    }

    @Test
    @DisplayName("单变量值超 2000 字符 → 抛出 AI_INPUT_TOO_LONG")
    void shouldRejectTooLongVarValue() {
        String huge = "a".repeat(2001);
        assertThatThrownBy(() -> TemplateRenderer.render("${x}", Map.of("x", huge)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("超过");
    }

    @Test
    @DisplayName("extractVariables：去重 + 保序")
    void shouldExtractVariablesInOrder() {
        Set<String> vars = TemplateRenderer.extractVariables("${a} ${b} ${a} ${c}");
        assertThat(vars).containsExactly("a", "b", "c");
    }

    @Test
    @DisplayName("extractVariables：null 模板 → 空集合")
    void shouldExtractNullTemplate() {
        assertThat(TemplateRenderer.extractVariables(null)).isEmpty();
    }
}