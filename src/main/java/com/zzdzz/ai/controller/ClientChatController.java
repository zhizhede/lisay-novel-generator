package com.zzdzz.ai.controller;

import com.zzdzz.ai.api.form.ChatInvokeFormReq;
import com.zzdzz.ai.api.vo.ChatInvokeVO;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.llm.client.ProviderEndpoint;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.llm.model.Message;
import com.zzdzz.ai.llm.router.ModelRouter;
import com.zzdzz.ai.persistence.entity.AuditLogDO;
import com.zzdzz.ai.service.AuditLogService;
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

    /**
     * 通用对话调用。
     *
     * <p>流程：
     * <ol>
     *   <li>解析 modelId：null → 默认 CHAT Model；非空 → {@link ModelRouter#resolveById}</li>
     *   <li>构造 LlmChatRequest（system + user messages）</li>
     *   <li>调 {@link LlmClient#chat}</li>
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

        // 测试用 mock 模型：modelCode 以 "test-" 开头 → 返回固定 mock 响应（避免依赖真 OpenAI key）
        // 这样"AI 对话实验室"能在没有 api key 的情况下完整跑通流程
        if (endpoint.getModelCode() != null && endpoint.getModelCode().startsWith("test-")) {
            return Result.success(buildMockResponse(endpoint.getModelCode(), req.getUserInput(),
                    System.currentTimeMillis() - started));
        }

        List<Message> messages = new ArrayList<>(2);
        if (req.getSystemPrompt() != null && !req.getSystemPrompt().isBlank()) {
            messages.add(Message.system(req.getSystemPrompt()));
        }
        messages.add(Message.user(req.getUserInput()));

        LlmChatRequest llmReq = LlmChatRequest.builder()
                .model(endpoint.getModelCode())
                .messages(messages)
                .temperature(req.getTemperature())
                .maxTokens(req.getMaxTokens())
                .user(String.valueOf(uid))
                .build();

        LlmChatResult result = llmClient.chat(llmReq, endpoint);
        long latency = System.currentTimeMillis() - started;

        // 异步写 ai_audit_log（吞异常）
        try {
            AuditLogDO audit = new AuditLogDO();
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

    /**
     * Mock 响应（仅 modelCode 以 "test-" 开头时触发）。
     *
     * <p>目的：让"AI 对话实验室"在没有真实 API key 时也能完整跑通流程，
     * 用户可看到消息流、token 统计、延迟统计等真实交互效果。
     */
    private ChatInvokeVO buildMockResponse(String modelCode, String userInput, long latency) {
        String content = "[MOCK " + modelCode + "] 我收到了你的消息：「" + userInput
                + "」。这是一个 mock 响应，因为当前 model 配的是测试模型。\n\n"
                + "如需真实 AI 响应，请在 AI Provider 配置页配置 OpenAI 兼容 API 的 baseUrl + apiKey，"
                + "并把 gpt-4o-mini 的 provider 切换为该真实 provider。";
        return ChatInvokeVO.builder()
                .content(content)
                .usedModel(modelCode)
                .promptTokens(userInput.length() / 2)  // 粗略估算
                .completionTokens(content.length() / 2)
                .totalTokens((userInput.length() + content.length()) / 2)
                .latencyMs(latency)
                .responseId("mock-" + System.currentTimeMillis())
                .finishReason("stop")
                .build();
    }
}