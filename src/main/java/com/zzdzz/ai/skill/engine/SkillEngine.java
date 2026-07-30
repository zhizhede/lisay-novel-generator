package com.zzdzz.ai.skill.engine;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.common.AiModuleInfo;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.llm.client.ProviderEndpoint;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.llm.model.Message;
import com.zzdzz.ai.llm.router.ModelRouter;
import com.zzdzz.ai.llm.router.ModelType;
import com.zzdzz.ai.persistence.entity.AuditLogDO;
import com.zzdzz.ai.service.AuditLogService;
import com.zzdzz.ai.skill.context.ContextBuilder;
import com.zzdzz.ai.skill.context.TokenEstimator;
import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.ai.skill.model.SkillState;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Skill 引擎（核心编排器，State Machine + Chain of Responsibility 模式）。
 *
 * <p><b>9 状态机</b>：
 * <pre>
 *   INIT → LOAD_DEFINITION → VALIDATE_INPUT → BUILD_CONTEXT
 *        → RENDER_PROMPT → CALL_LLM → PARSE_RESPONSE → DONE
 *
 *   任何一步失败 → FAILED → DONE（终态）
 * </pre>
 *
 * <p><b>审计</b>：每次调用（成功或失败）通过 {@link AuditLogService} 写入 ai_audit_log，
 * 包括 token 估算与实际值。审计异常不影响主调用。
 */
@Slf4j
@Component
public class SkillEngine {

    private final SkillRegistry registry;
    private final ContextBuilder contextBuilder;
    private final ModelRouter modelRouter;
    private final LlmClient llmClient;
    private final AuditLogService auditLogService;

    /** 全局超时守护线程池（专用，独占避免污染业务线程池）。 */
    private final ExecutorService executor = Executors.newFixedThreadPool(
            Math.max(2, Runtime.getRuntime().availableProcessors() * 2),
            r -> {
                Thread t = new Thread(r, "skill-engine-timeout-guard");
                t.setDaemon(true);
                return t;
            });

    public SkillEngine(SkillRegistry registry,
                       ContextBuilder contextBuilder,
                       ModelRouter modelRouter,
                       LlmClient llmClient,
                       AuditLogService auditLogService) {
        this.registry = registry;
        this.contextBuilder = contextBuilder;
        this.modelRouter = modelRouter;
        this.llmClient = llmClient;
        this.auditLogService = auditLogService;
    }

    public SkillResponse invoke(SkillRequest request) {
        long started = System.currentTimeMillis();
        // 用入参 traceId（如有），否则立即生成
        String traceId = (request.getTraceId() != null && !request.getTraceId().isBlank())
                ? request.getTraceId()
                : UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        MDC.put(AiConstants.MDC_TRACE_ID, traceId);

        SkillResponse resp = null;
        boolean success = false;
        Integer failureCode = null;
        String failureMessage = null;
        try {
            resp = invokeWithTimeout(request, started, traceId);
            success = true;
            return resp;
        } catch (BizException be) {
            failureCode = be.getCode();
            failureMessage = be.getMessage();
            throw be;
        } catch (Exception e) {
            failureCode = ResultCode.AI_RUNTIME_UNEXPECTED.getCode();
            failureMessage = e.getMessage();
            throw new BizException(ResultCode.AI_RUNTIME_UNEXPECTED,
                AiModuleInfo.MODULE_NAME + " 异常: " + e.getMessage(), e);
        } finally {
            MDC.remove(AiConstants.MDC_TRACE_ID);
            MDC.remove(AiConstants.MDC_SKILL_CODE);

            // 审计（吞异常）- 即使失败也要写
            try {
                SkillResponse auditResp = resp != null ? resp : SkillResponse.builder()
                    .success(success)
                    .errorCode(failureCode)
                    .errorMessage(failureMessage == null ? null : truncate(failureMessage, 500))
                    .skillCode(request.getSkillCode())
                    .latencyMillis(System.currentTimeMillis() - started)
                    .invokedAt(OffsetDateTime.now())
                    .traceId(traceId)
                    .build();
                AuditLogDO audit = buildAudit(request, auditResp);
                auditLogService.saveQuietly(audit);
            } catch (Exception e) {
                log.warn("[SkillEngine] 审计异常已忽略: {}", e.getMessage());
            }
        }
    }

    private SkillResponse invokeWithTimeout(SkillRequest request, long started, String traceId) {
        Future<SkillResponse> future = executor.submit(
                () -> doInvoke(request, started, traceId));
        try {
            return future.get(AiConstants.SKILL_GLOBAL_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException te) {
            future.cancel(true);
            log.error("[SkillEngine] 全局超时 {}ms 触发，强制中断: skill={}",
                    AiConstants.SKILL_GLOBAL_TIMEOUT_MILLIS, request.getSkillCode());
            throw new BizException(ResultCode.AI_RUNTIME_UNEXPECTED,
                    "Skill 执行超时 (>" + AiConstants.SKILL_GLOBAL_TIMEOUT_MILLIS + "ms)", te);
        } catch (java.util.concurrent.ExecutionException ee) {
            // 内部 doInvoke 抛出的异常被 ExecutionException 包裹，解包
            Throwable cause = ee.getCause();
            if (cause instanceof BizException be) {
                throw be;
            }
            log.error("[SkillEngine] 异步执行异常", ee);
            throw new BizException(ResultCode.AI_RUNTIME_UNEXPECTED,
                    "Skill 异步执行异常: " + (cause == null ? ee.getMessage() : cause.getMessage()), ee);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new BizException(ResultCode.AI_RUNTIME_UNEXPECTED,
                    "Skill 执行被中断: " + ie.getMessage(), ie);
        }
    }

    private SkillResponse doInvoke(SkillRequest request, long started, String traceId) {
        SkillState state = SkillState.INIT;
        try {
            state = SkillState.LOAD_DEFINITION;
            SkillDefinition def = registry.getRequired(request.getSkillCode());
            MDC.put(AiConstants.MDC_SKILL_CODE, request.getSkillCode());

            state = SkillState.VALIDATE_INPUT;
            validateInput(request);

            state = SkillState.BUILD_CONTEXT;
            SkillContext ctx = contextBuilder.build(def, request);
            // 用 ContextBuilder 生成的 traceId 覆盖（保持统一）
            String finalTraceId = ctx.getTraceId() != null ? ctx.getTraceId() : traceId;

            state = SkillState.RENDER_PROMPT;
            if (ctx.getRenderedPrompt() == null || ctx.getRenderedPrompt().isBlank()) {
                throw new SkillExecutionException(ResultCode.AI_PROMPT_RENDER_FAILED,
                        state, "rendered prompt 为空");
            }

            state = SkillState.CALL_LLM;
            ProviderEndpoint endpoint = modelRouter.resolve(modelRouter.getDefaultModel());
            LlmChatResult llmResult = callLlm(ctx, endpoint);

            state = SkillState.PARSE_RESPONSE;
            if (llmResult.getContent() == null || llmResult.getContent().isBlank()) {
                throw new SkillExecutionException(ResultCode.AI_LLM_EMPTY_RESPONSE,
                        state, "LLM 返回 content 为空");
            }

            state = SkillState.DONE;
            long latency = System.currentTimeMillis() - started;
            int promptTokens = TokenEstimator.estimate(
                    ctx.getRenderedPrompt() + request.getUserInput());
            return SkillResponse.builder()
                    .success(true)
                    .content(llmResult.getContent())
                    .usedModel(llmResult.getModel())
                    .skillCode(def.getCode())
                    .latencyMillis(latency)
                    .invokedAt(OffsetDateTime.now())
                    .traceId(finalTraceId)
                    .promptTokens(promptTokens)
                    .completionTokens(llmResult.getCompletionTokens())
                    .totalTokens(llmResult.totalTokens())
                    .build();

        } catch (BizException be) {
            // 不再吞成 success=false — 直接抛给外层 invokeWithTimeout 处理
            log.warn("[SkillEngine] 业务异常终止: state={} code={} msg={}",
                    state, be.getCode(), be.getMessage());
            throw be;
        } catch (Exception e) {
            // 不再吞成 success=false — 包装为 BizException 抛给外层
            log.error("[SkillEngine] 未预期异常: state={}", state, e);
            throw new BizException(ResultCode.AI_RUNTIME_UNEXPECTED,
                    AiModuleInfo.MODULE_NAME + " 异常: " + e.getMessage(), e);
        }
    }

    private void validateInput(SkillRequest req) {
        if (req.getUserInput() == null || req.getUserInput().isBlank()) {
            throw new SkillExecutionException(ResultCode.AI_INPUT_EMPTY,
                    SkillState.VALIDATE_INPUT, "userInput 不能为空");
        }
        if (req.getUserInput().length() > AiConstants.MAX_USER_INPUT_CHARS) {
            throw new SkillExecutionException(ResultCode.AI_INPUT_TOO_LONG,
                    SkillState.VALIDATE_INPUT,
                    "userInput 超长: " + req.getUserInput().length() + " > " + AiConstants.MAX_USER_INPUT_CHARS);
        }
        if (req.getSkillCode() == null || !req.getSkillCode().matches(AiConstants.SKILL_CODE_REGEX)) {
            throw new SkillExecutionException(ResultCode.AI_INPUT_INVALID_CHARSET,
                    SkillState.VALIDATE_INPUT, "skillCode 非法: " + req.getSkillCode());
        }
    }

    private LlmChatResult callLlm(SkillContext ctx, ProviderEndpoint endpoint) {
        List<Message> msgs = List.of(
                Message.system(ctx.getRenderedPrompt()),
                Message.user(ctx.getRequest().getUserInput()));
        LlmChatRequest req = LlmChatRequest.builder()
                .model(endpoint.getModelCode())
                .messages(msgs)
                .user(ctx.userId() == null ? null : String.valueOf(ctx.userId()))
                .build();
        return llmClient.chat(req, endpoint);
    }

    /** 构造审计对象（P1 只记录必要字段）。 */
    private AuditLogDO buildAudit(SkillRequest req, SkillResponse resp) {
        AuditLogDO a = new AuditLogDO();
        a.setTraceId(resp.getTraceId() != null ? resp.getTraceId() : "n/a");
        a.setSkillCode(resp.getSkillCode());
        a.setUserId(req.getUserId());
        a.setUserType(req.getUserType());
        a.setSessionId(req.getSessionId());
        a.setPromptChars(req.getUserInput() == null ? 0 : req.getUserInput().length());
        a.setResponseChars(resp.getContent() == null ? 0 : resp.getContent().length());
        a.setPromptTokensEst(resp.getPromptTokens() == null ? 0 : resp.getPromptTokens());
        a.setCompletionTokens(resp.getCompletionTokens() == null ? 0 : resp.getCompletionTokens());
        a.setTotalTokens(resp.getTotalTokens() == null ? 0 : resp.getTotalTokens());
        a.setModelUsed(resp.getUsedModel());
        a.setLatencyMs((int) Math.min(resp.getLatencyMillis(), Integer.MAX_VALUE));
        a.setSuccess(resp.isSuccess());
        a.setErrorCode(resp.getErrorCode());
        a.setErrorMessage(resp.getErrorMessage());
        a.setInvokedAt(OffsetDateTime.now());
        return a;
    }

    /** 健康检查用：列出可用模型 type。 */
    public String pickDefaultModelType() {
        return modelRouter.pickDefault(ModelType.CHAT);
    }

    private static String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
