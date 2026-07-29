package com.zzdzz.ai.controller;

import com.zzdzz.ai.api.form.ChatInvokeFormReq;
import com.zzdzz.ai.api.vo.ChatInvokeVO;
import com.zzdzz.ai.cache.ChatHistoryCacheService;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.llm.client.ProviderEndpoint;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.llm.model.Message;
import com.zzdzz.ai.llm.router.ModelRouter;
import com.zzdzz.ai.persistence.entity.AuditLogDO;
import com.zzdzz.ai.service.AuditLogService;
import com.zzdzz.ai.service.ChatMessageService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Client 端 - 通用 AI 对话测试（P3-now 2026-07-29）。
 *
 * <p>路径前缀 {@code /api/client/ai/chat}，由 AuthInterceptor 强制 CLIENT userType。
 *
 * <p>用途：仿照豆包对话框的 AI 对话测试端点。区别于 SkillInvokeController：
 * <ul>
 *   <li>SkillInvokeController：绑定到 {@code ai_skill_definition}，必须有 system_prompt 模板 + 审计字段</li>
 *   <li>本端点：通用对话，systemPrompt 可选 / userInput 直接当 user 消息</li>
 * </ul>
 *
 * <p>权限码：{@code ai:client-chat:invoke}（复用已有 client-model 权限组）。
 */
@Slf4j
@RestController
@RequestMapping("/api/client/ai/chat")
@RequiredArgsConstructor
public class ClientChatController {

    private final ModelRouter modelRouter;
    private final LlmClient llmClient;
    private final AuditLogService auditLogService;
    private final ChatMessageService chatMessageService;
    private final ChatHistoryCacheService chatHistoryCacheService;

    /**
     * 通用对话调用。
     *
     * <p>流程：
     * <ol>
     *   <li>解析 modelId：null → 默认 CHAT Model；非空 → {@link ModelRouter#resolveById}</li>
     *   <li>构造 LlmChatRequest（system + user messages）</li>
     *   <li>调 {@link LlmClient#chat}</li>
     *   <li>若 {@code sessionId} 非空 → 持久化 user + assistant 消息到 ai_chat_message</li>
     *   <li>异步写 ai_audit_log（异常吞，不阻塞主调用）</li>
     * </ol>
     */
    @PostMapping("/invoke")
    @RequiresPermission("ai:client-model:test")
    public Result<ChatInvokeVO> invoke(@Valid @RequestBody ChatInvokeFormReq req) {
        Long uid = UserContext.getUserId();
        if (uid == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }

        long started = System.currentTimeMillis();
        ProviderEndpoint endpoint = resolveEndpoint(req.getModelId(), uid);

        // 注意：dev 环境默认 model 指向 MockOpenAiServer（9999 端口），
        // 真走 LlmClient → RemoteLlmClient → HTTP 调用 → 完整 OpenAI 协议链路，
        // 不是 controller 硬编码字符串。

        // === 拼装 messages 数组（多轮上下文） ===
        // 顺序：system → 历史（按时间升序，最后 N 轮）→ 当前 userInput
        List<Message> messages = new ArrayList<>(8);
        if (req.getSystemPrompt() != null && !req.getSystemPrompt().isBlank()) {
            messages.add(Message.system(req.getSystemPrompt()));
        }
        if (req.getSessionId() != null) {
            try {
                List<com.zzdzz.ai.persistence.entity.ChatMessageDO> history =
                        chatHistoryCacheService.getRecentMessages(req.getSessionId(), uid, 20);
                for (com.zzdzz.ai.persistence.entity.ChatMessageDO m : history) {
                    if ("user".equals(m.getRole())) {
                        messages.add(Message.user(m.getContent()));
                    } else if ("assistant".equals(m.getRole())) {
                        messages.add(Message.assistant(m.getContent()));
                    }
                    // 其他 role（tool/system）跳过，避免污染 LLM 上下文
                }
            } catch (Exception e) {
                log.warn("[ClientChatController] 加载历史消息失败（已忽略，走无上下文模式）: {}", e.getMessage());
            }
        }
        messages.add(Message.user(req.getUserInput()));
        log.info("[ClientChatController] invoke: messages.size={}, history={}, system={}",
                messages.size(),
                req.getSessionId() == null ? 0 : messages.size() - (req.getSystemPrompt() != null && !req.getSystemPrompt().isBlank() ? 1 : 0) - 1,
                req.getSystemPrompt() != null && !req.getSystemPrompt().isBlank() ? 1 : 0);

        // 持久化 user 消息（先存，即使 LLM 失败也保留用户输入）
        if (req.getSessionId() != null) {
            com.zzdzz.ai.persistence.entity.ChatMessageDO userMsg;
            try {
                userMsg = chatMessageService.appendInternal(req.getSessionId(), "user", req.getUserInput());
            } catch (BizException be) {
                // session 归属校验失败（越权访问）必须抛给客户端，不能吞
                throw be;
            } catch (Exception e) {
                // 其他非业务异常（DB 抖动等）才允许吞并走无持久化路径
                log.warn("[ClientChatController] user 消息持久化失败（已忽略）: {}", e.getMessage());
                userMsg = null;
            }
            if (userMsg != null) {
                chatHistoryCacheService.onMessageAppended(uid, req.getSessionId(), userMsg);
            }
        }

        LlmChatRequest llmReq = LlmChatRequest.builder()
                .model(endpoint.getModelCode())
                .messages(messages)
                .temperature(req.getTemperature())
                .maxTokens(req.getMaxTokens())
                .user(String.valueOf(uid))
                .build();

        LlmChatResult result;
        try {
            result = llmClient.chat(llmReq, endpoint);
        } catch (Exception e) {
            // LLM 失败也要持久化（让前端能看到失败原因）
            if (req.getSessionId() != null) {
                try {
                    com.zzdzz.ai.persistence.entity.ChatMessageDO errMsg =
                            chatMessageService.appendInternal(req.getSessionId(), "assistant",
                                    "[LLM 调用失败: " + e.getMessage() + "]");
                    chatHistoryCacheService.onMessageAppended(uid, req.getSessionId(), errMsg);
                } catch (BizException be) {
                    // 越权写入失败：让前端看到真实失败原因，不吞
                    throw be;
                } catch (Exception ee) {
                    log.warn("[ClientChatController] 错误消息持久化失败: {}", ee.getMessage());
                }
            }
            throw e;  // 重新抛给 Controller 异常处理
        }
        long latency = System.currentTimeMillis() - started;

        // 持久化 assistant 消息
        if (req.getSessionId() != null) {
            com.zzdzz.ai.persistence.entity.ChatMessageDO asstMsg;
            try {
                asstMsg = chatMessageService.saveAssistant(
                        req.getSessionId(),
                        result.getContent(),
                        result.getModel(),
                        result.getPromptTokens(),
                        result.getCompletionTokens(),
                        result.totalTokens(),
                        (int) Math.min(latency, Integer.MAX_VALUE),
                        result.getFinishReason());
            } catch (BizException be) {
                // 越权写入失败：必须抛给客户端，不能吞（否则 user2 拿 user1 sessionId 会拿到 200）
                throw be;
            } catch (Exception e) {
                log.warn("[ClientChatController] 消息持久化失败（已忽略）: {}", e.getMessage());
                asstMsg = null;
            }
            if (asstMsg != null) {
                chatHistoryCacheService.onMessageAppended(uid, req.getSessionId(), asstMsg);
            }
        }

        // 异步写 ai_audit_log（吞异常）
        try {
            String traceId = java.util.UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            AuditLogDO audit = new AuditLogDO();
            audit.setTraceId(traceId);
            audit.setUserId(uid);
            audit.setUserType("CLIENT");
            audit.setSkillCode("client.chat");
            audit.setPromptChars(req.getUserInput().length());
            audit.setResponseChars(result.getContent() == null ? 0 : result.getContent().length());
            audit.setPromptTokensEst(result.getPromptTokens());
            audit.setCompletionTokens(result.getCompletionTokens());
            audit.setTotalTokens(result.totalTokens());
            audit.setModelUsed(result.getModel());
            audit.setLatencyMs((int) Math.min(latency, Integer.MAX_VALUE));
            audit.setSuccess(true);
            audit.setInvokedAt(OffsetDateTime.now());
            auditLogService.saveQuietly(audit);
        } catch (Exception e) {
            log.warn("[ClientChatController] 审计写入失败（已忽略）: {}", e.getMessage());
        }

        ChatInvokeVO vo = ChatInvokeVO.builder()
                .content(result.getContent())
                .usedModel(result.getModel())
                .promptTokens(result.getPromptTokens())
                .completionTokens(result.getCompletionTokens())
                .totalTokens(result.totalTokens())
                .latencyMs(latency)
                .responseId(result.getResponseId())
                .finishReason(result.getFinishReason())
                .build();

        return Result.success(vo);
    }

    private ProviderEndpoint resolveEndpoint(Long modelId, Long userId) {
        if (modelId == null) {
            // 用默认 Model（按 type=CHAT, is_default=1）
            String defaultModelCode = modelRouter.getDefaultModel();
            return modelRouter.resolve(defaultModelCode);
        }
        return modelRouter.resolveById(modelId, userId);
    }
}