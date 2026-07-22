package com.zzdzz.ai.skill.engine;

import com.zzdzz.ai.skill.model.SkillState;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.Getter;

/**
 * Skill 执行异常（带当前状态机上下文）。
 *
 * <p>RED_LINE：必须从 BizException 派生，让 GlobalExceptionHandler 统一翻译。
 */
@Getter
public class SkillExecutionException extends BizException {

    private final SkillState currentState;

    public SkillExecutionException(ResultCode rc, SkillState currentState, String message) {
        super(rc, message);
        this.currentState = currentState;
    }

    public SkillExecutionException(ResultCode rc, SkillState currentState, String message, Throwable cause) {
        super(rc, message, cause);
        this.currentState = currentState;
    }

    /**
     * 显式别名方法，便于测试与日志使用（{@code @Getter} 默认生成 {@code getCurrentState}）。
     */
    public SkillState getState() {
        return currentState;
    }
}
