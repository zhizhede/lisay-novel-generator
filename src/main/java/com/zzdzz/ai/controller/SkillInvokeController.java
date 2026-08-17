package com.zzdzz.ai.controller;

import com.zzdzz.ai.api.form.InvokeRequest;
import com.zzdzz.ai.api.vo.InvokeResponse;
import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.security.InputLengthGuard;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.web.BaseController;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Skill 调用 HTTP 入口（P1 阶段唯一对外入口）。
 *
 * <p>路径：{@code POST /api/client/ai/skill/invoke}（在 client 端点下，由 AuthInterceptor 强制要求 CLIENT userType）。
 *
 * <p>责任链：HTTP → InputLengthGuard → DTO 转 SkillRequest → SkillEngine → SkillResponse → DTO
 *
 * <p>2026-07-30 重构：
 * <ul>
 *   <li>继承 {@link BaseController}，统一 Controller 适配逻辑</li>
 *   <li>修复 🐛 #1：失败时由 SkillEngine 抛 BizException（不再吞成 success=false），
 *       GlobalExceptionAdvice 统一返回正确业务码</li>
 *   <li>使用 {@code currentUserId()}/{@code currentUserType()} 替代 UserContext 直调</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/client/ai/skill")
@RequiredArgsConstructor
public class SkillInvokeController extends BaseController {

    private final SkillEngine engine;
    private final InputLengthGuard guard;

    @PostMapping("/invoke")
    public Result<InvokeResponse> invoke(@Valid @RequestBody InvokeRequest req,
                                         @RequestHeader(value = "X-Guest-Id", required = false) String guestId) {
        // 1. 输入防护
        guard.check(req);

        // 2. traceId：MDC 优先（如有 upstream 网关注入），其次用户传，最后 Controller 生成
        //    [Q3 重构 2026-08-15] 末尾的 MDC.put 移到 if 内：
        //    - 上游 TraceFilter 已塞 MDC → if 分支不进入，不再重复 put（冗余且徒增 MDC 写）
        //    - 上游没塞（单元测试 / 非 HTTP 调用）→ 进入 fallback 分支后才 put（traceId 在当前线程的唯一来源）
        String traceId = MDC.get(AiConstants.MDC_KEY_TRACE_ID);
        if (traceId == null || traceId.isBlank()) {
            traceId = (req.getTraceId() != null && !req.getTraceId().isBlank())
                    ? req.getTraceId()
                    : UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            MDC.put(AiConstants.MDC_KEY_TRACE_ID, traceId);
        }

        // 3. 当前用户上下文（可能未登录 — 匿名开放 Skill 调用）
        Long userId = safeGet(UserContext::getUserId);
        String userType = safeGet(UserContext::getUserType);
        if (userId == null) {
            userType = "ANON";
        }

        SkillRequest skillReq = SkillRequest.builder()
                .skillCode(req.getSkillCode())
                .userInput(req.getUserInput())
                .vars(req.getVars())
                .sessionId(req.getSessionId())
                .userId(userId)
                .guestId(userId == null ? guestId : null)
                .userType(userType)
                .traceId(traceId)
                .build();

        // 4. 调用 Service，失败时直接抛 BizException（由 GlobalExceptionAdvice 接管）
        return ok(InvokeResponse.from(engine.invoke(skillReq)));
    }

    /**
     * 安全访问 UserContext（公开 Skill 容错 — 未登录时不抛 NPE）。
     */
    private <T> T safeGet(java.util.function.Supplier<T> supplier) {
        try {
            return supplier.get();
        } catch (Exception ignore) {
            return null;
        }
    }
}
