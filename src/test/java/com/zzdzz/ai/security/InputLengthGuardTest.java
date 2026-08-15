package com.zzdzz.ai.security;

import com.zzdzz.ai.api.form.InvokeRequest;
import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * InputLengthGuard 单元测试（P1.11 防御层）。
 *
 * <p>覆盖：空输入 / 超长输入 / 非法字符集 / 变量过多 / 变量值超长。
 */
@DisplayName("InputLengthGuard 输入防护")
class InputLengthGuardTest {

    private final InputLengthGuard guard = new InputLengthGuard();

    @Test
    @DisplayName("合法输入 → 不抛异常")
    void shouldPassValidRequest() {
        InvokeRequest req = new InvokeRequest();
        req.setSkillCode("novel.outline");
        req.setUserInput("写一个玄幻短剧大纲");
        req.setVars(Map.of("genre", "玄幻", "chapters", "12"));
        assertThatCode(() -> guard.check(req)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("skillCode 为 null → AI_INPUT_INVALID_CHARSET（regex 校验）")
    void shouldRejectNullSkillCode() {
        InvokeRequest req = new InvokeRequest();
        req.setSkillCode(null);
        req.setUserInput("hi");
        assertThatThrownBy(() -> guard.check(req))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getCode())
                .isEqualTo(ResultCode.AI_INPUT_INVALID_CHARSET.getCode());
    }

    @Test
    @DisplayName("userInput 为空 → AI_INPUT_EMPTY")
    void shouldRejectEmptyUserInput() {
        InvokeRequest req = new InvokeRequest();
        req.setSkillCode("novel.outline");
        req.setUserInput("   ");
        assertThatThrownBy(() -> guard.check(req))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getCode())
                .isEqualTo(ResultCode.AI_INPUT_EMPTY.getCode());
    }

    @Test
    @DisplayName("userInput 超 MAX_USER_INPUT_CHARS(30万) 字符 → AI_INPUT_TOO_LONG")
    void shouldRejectTooLongUserInput() {
        InvokeRequest req = new InvokeRequest();
        req.setSkillCode("novel.outline");
        req.setUserInput("a".repeat(AiConstants.MAX_USER_INPUT_CHARS + 1));
        assertThatThrownBy(() -> guard.check(req))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getCode())
                .isEqualTo(ResultCode.AI_INPUT_TOO_LONG.getCode());
    }

    @Test
    @DisplayName("skillCode 含非法字符 → AI_INPUT_INVALID_CHARSET")
    void shouldRejectInvalidSkillCode() {
        InvokeRequest req = new InvokeRequest();
        req.setSkillCode("BAD/CODE");
        req.setUserInput("hi");
        assertThatThrownBy(() -> guard.check(req))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getCode())
                .isEqualTo(ResultCode.AI_INPUT_INVALID_CHARSET.getCode());
    }

    @Test
    @DisplayName("变量个数超 50 → AI_INPUT_TOO_MANY_VARS")
    void shouldRejectTooManyVars() {
        Map<String, String> vars = new HashMap<>();
        for (int i = 0; i < 51; i++) vars.put("v" + i, "x");
        InvokeRequest req = new InvokeRequest();
        req.setSkillCode("novel.outline");
        req.setUserInput("hi");
        req.setVars(vars);
        assertThatThrownBy(() -> guard.check(req))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getCode())
                .isEqualTo(ResultCode.AI_INPUT_TOO_MANY_VARS.getCode());
    }

    @Test
    @DisplayName("变量值超 2000 字符 → AI_INPUT_TOO_LONG")
    void shouldRejectTooLongVarValue() {
        Map<String, String> vars = new HashMap<>();
        vars.put("huge", "x".repeat(2001));
        InvokeRequest req = new InvokeRequest();
        req.setSkillCode("novel.outline");
        req.setUserInput("hi");
        req.setVars(vars);
        assertThatThrownBy(() -> guard.check(req))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getCode())
                .isEqualTo(ResultCode.AI_INPUT_TOO_LONG.getCode());
    }

    @Test
    @DisplayName("null vars → 不抛异常")
    void shouldPassNullVars() {
        InvokeRequest req = new InvokeRequest();
        req.setSkillCode("novel.outline");
        req.setUserInput("hi");
        req.setVars(null);
        assertThatCode(() -> guard.check(req)).doesNotThrowAnyException();
    }
}