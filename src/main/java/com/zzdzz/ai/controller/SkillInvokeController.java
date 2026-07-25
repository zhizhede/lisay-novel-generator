package com.zzdzz.ai.controller;

import com.zzdzz.ai.api.form.InvokeRequest;
import com.zzdzz.ai.api.vo.InvokeResponse;
import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.security.InputLengthGuard;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Skill 调用 HTTP 入口（P1 阶段唯一对外入口）。
 *
 * <p>路径：{@code POST /api/client/ai/skill/invoke}（在 client 端点下，由 AuthInterceptor 强制要求 CLIENT userType）。
 *
 * <p>责任链：HTTP → InputLengthGuard → DTO 转 SkillRequest → SkillEngine → SkillResponse → DTO
 */
@Slf4j
@RestController
@RequestMapping("/api/client/ai/skill")
@RequiredArgsConstructor
public class SkillInvokeController {

    private final SkillEngine engine;
    private final InputLengthGuard guard;

    @PostMapping("/invoke")
    public Result<InvokeResponse> invoke(@Valid @RequestBody InvokeRequest req) {
        // 1. 输入防护
        guard.check(req);

        // 2. traceId：MDC 优先（如有 upstream 网关注入），其次用户传，最后 Controller 生成
        String traceId = MDC.get(AiConstants.MDC_TRACE_ID);
        if (traceId == null || traceId.isBlank()) {
            traceId = (req.getTraceId() != null && !req.getTraceId().isBlank())
                    ? req.getTraceId()
                    : java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }
        MDC.put(AiConstants.MDC_TRACE_ID, traceId);

        // 3. 当前用户上下文（可能未登录）
        Long userId = null;
        String userType = null;
        try {
            userId = UserContext.getUserId();
            userType = UserContext.getUserType();
        } catch (Exception ignore) {
            // 公开 Skill 容错
        }

        SkillRequest skillReq = SkillRequest.builder()
                .skillCode(req.getSkillCode())
                .userInput(req.getUserInput())
                .vars(req.getVars())
                .sessionId(req.getSessionId())
                .userId(userId)
                .userType(userType)
                .traceId(traceId)
                .build();
        return Result.success(InvokeResponse.from(engine.invoke(skillReq)));
    }
}
