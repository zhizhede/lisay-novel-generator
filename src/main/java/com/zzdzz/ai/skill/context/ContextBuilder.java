package com.zzdzz.ai.skill.context;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.skill.engine.SkillContext;
import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Context 构建器（Facade 模式）。
 *
 * <p>职责：把 {@link SkillDefinition#getSystemPrompt()} 模板 + {@link SkillRequest#getVars()}
 * 渲染为最终 prompt，写入 {@link SkillContext#setRenderedPrompt(String)}。
 *
 * <p>DEEP：为什么 prompt 长度校验放在这里而不是 Render 阶段？
 * 答：渲染后才能精确知道长度；同时 Renderer 已被精简。
 */
@Slf4j
@Component
public class ContextBuilder {

    /**
     * 构建 SkillContext：渲染系统 prompt。
     */
    public SkillContext build(SkillDefinition def, SkillRequest req) {
        SkillContext ctx = new SkillContext(def, req);
        String rendered = TemplateRenderer.render(def.getSystemPrompt(), req.getVars());
        if (rendered.length() > AiConstants.MAX_SYSTEM_PROMPT_CHARS) {
            throw new BizException(ResultCode.AI_INPUT_TOO_LONG,
                    "systemPrompt 渲染后超长: " + rendered.length());
        }
        int tokens = TokenEstimator.estimate(rendered);
        ctx.setAttribute("promptTokens", tokens);
        ctx.setRenderedPrompt(rendered);
        log.debug("[ContextBuilder] skill={} promptTokens={} chars={}",
                def.getCode(), tokens, rendered.length());
        return ctx;
    }
}
