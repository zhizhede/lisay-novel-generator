package com.zzdzz.ai.skill.engine;

import com.zzdzz.ai.skill.model.SkillState;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SkillExecutionException 契约测试。
 *
 * <p>校验：异常携带 state 信息 + 继承 BizException + cause 透传。
 */
@DisplayName("SkillExecutionException 状态机异常")
class SkillExecutionExceptionTest {

    @Test
    @DisplayName("ResultCode + state 双构造：state 可读")
    void shouldExposeState() {
        SkillExecutionException ex = new SkillExecutionException(
                ResultCode.AI_LLM_EMPTY_RESPONSE, SkillState.PARSE_RESPONSE, "空响应");
        assertThat(ex.getCode()).isEqualTo(ResultCode.AI_LLM_EMPTY_RESPONSE.getCode());
        assertThat(ex.getState()).isEqualTo(SkillState.PARSE_RESPONSE);
        assertThat(ex.getMessage()).isEqualTo("空响应");
    }

    @Test
    @DisplayName("ResultCode + state + cause：cause 透传")
    void shouldChainCause() {
        Throwable root = new IllegalStateException("底层");
        SkillExecutionException ex = new SkillExecutionException(
                ResultCode.AI_LLM_IO_ERROR, SkillState.CALL_LLM, "网络异常", root);
        assertThat(ex.getCause()).isSameAs(root);
        assertThat(ex.getState()).isEqualTo(SkillState.CALL_LLM);
    }

    @Test
    @DisplayName("继承 BizException：可被全局异常处理器捕获")
    void shouldExtendBizException() {
        SkillExecutionException ex = new SkillExecutionException(
                ResultCode.AI_CONFIG_SKILL_NOT_FOUND, SkillState.LOAD_DEFINITION, "未找到");
        assertThat(ex).isInstanceOf(BizException.class);
    }
}