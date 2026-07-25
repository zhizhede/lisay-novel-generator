package com.zzdzz.ai.service;

import com.zzdzz.ai.api.vo.ConnectivityTestResultVO;
import com.zzdzz.ai.common.ModelScope;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.llm.client.ProviderEndpoint;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.llm.model.Message;
import com.zzdzz.ai.persistence.entity.AiModelConfigDO;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 连通性测试 Service（P2-now 2026-07-26）。
 *
 * <p>走真实 chat：发超短 prompt（{@code max_tokens=1, prompt="ping"}），校验
 * baseUrl+apiKey+modelCode 整条链路。失败不抛异常（异常翻译成 ConnectivityTestResultVO 字段）。
 *
 * <p>适用：
 * <ul>
 *   <li>admin 端：测试全局 Model</li>
 *   <li>client 端：测试自己私有 Model（必须 owner 匹配）</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiConfigConnectivityService {

    private final LlmClient llmClient;
    private final AiModelConfigService modelConfigService;

    /**
     * 测指定 model 的连通性（同时验证 Provider）。
     *
     * @param modelId        目标 Model 主键
     * @param currentUserId  当前登录用户（client 端必填；admin 调用可传 null/0）
     * @param isAdmin        调用方是否 admin（仅 admin 可测全局 Model）
     */
    public ConnectivityTestResultVO testByModelId(Long modelId, Long currentUserId, boolean isAdmin) {
        long start = System.currentTimeMillis();
        AiModelConfigDO model = modelConfigService.findForConnectivity(modelId, currentUserId, isAdmin);
        AiProviderConfigDO provider = modelConfigService.findProviderForConnectivity(
                model.getProviderCode(), currentUserId, isAdmin);

        // 构造 ProviderEndpoint
        ProviderEndpoint endpoint = ProviderEndpoint.builder()
                .providerCode(provider.getProviderCode())
                .baseUrl(provider.getBaseUrl())
                .apiKey(provider.getApiKey())
                .modelCode(model.getModelCode())
                .timeoutMillis(provider.getTimeoutMillis() == null ? 60_000 : provider.getTimeoutMillis())
                .build();

        // 构造超短 chat 请求
        LlmChatRequest req = LlmChatRequest.builder()
                .model(model.getModelCode())
                .message(Message.user("ping"))
                .maxTokens(1)
                .stream(false)
                .build();

        try {
            LlmChatResult result = llmClient.chat(req, endpoint);
            long latency = System.currentTimeMillis() - start;
            log.info("[Connectivity] 测试成功: modelId={} modelCode={} provider={} latency={}ms",
                    modelId, model.getModelCode(), provider.getProviderCode(), latency);
            return ConnectivityTestResultVO.builder()
                    .success(true)
                    .httpStatus(200)
                    .responseSnippet(truncate(result.getContent(), 500))
                    .latencyMillis(latency)
                    .usedModelCode(model.getModelCode())
                    .usedProviderCode(provider.getProviderCode())
                    .testedAt(OffsetDateTime.now())
                    .build();
        } catch (BizException e) {
            return failVO(e, modelId, model, provider, start);
        } catch (HttpClientErrorException e) {
            return ConnectivityTestResultVO.builder()
                    .success(false)
                    .httpStatus(e.getStatusCode().value())
                    .errorMessage(truncate(e.getResponseBodyAsString(), 500))
                    .errorCode(ResultCode.AI_CONFIG_CONNECTIVITY_FAILED.getCode())
                    .latencyMillis(System.currentTimeMillis() - start)
                    .usedModelCode(model.getModelCode())
                    .usedProviderCode(provider.getProviderCode())
                    .testedAt(OffsetDateTime.now())
                    .build();
        } catch (Exception e) {
            log.warn("[Connectivity] 测试异常: modelId={} err={}", modelId, e.toString());
            return ConnectivityTestResultVO.builder()
                    .success(false)
                    .httpStatus(0)
                    .errorMessage("未预期异常: " + e.getMessage())
                    .errorCode(ResultCode.AI_CONFIG_CONNECTIVITY_FAILED.getCode())
                    .latencyMillis(System.currentTimeMillis() - start)
                    .usedModelCode(model.getModelCode())
                    .usedProviderCode(provider.getProviderCode())
                    .testedAt(OffsetDateTime.now())
                    .build();
        }
    }

    private ConnectivityTestResultVO failVO(BizException e, Long modelId,
                                            AiModelConfigDO model, AiProviderConfigDO provider,
                                            long start) {
        long latency = System.currentTimeMillis() - start;
        log.warn("[Connectivity] 测试失败: modelId={} code={} msg={}",
                modelId, e.getCode(), e.getMessage());
        return ConnectivityTestResultVO.builder()
                .success(false)
                .httpStatus(inferHttpStatus(e.getCode()))
                .errorMessage(truncate(e.getMessage(), 500))
                .errorCode(e.getCode())
                .latencyMillis(latency)
                .usedModelCode(model.getModelCode())
                .usedProviderCode(provider.getProviderCode())
                .testedAt(OffsetDateTime.now())
                .build();
    }

    /** 把业务错误码映射成 HTTP 状态码（仅展示用，方便前端分辨 4xx / 5xx）。 */
    private int inferHttpStatus(int bizCode) {
        if (bizCode == ResultCode.AI_LLM_AUTH_FAILED.getCode()) {
            return 401;
        }
        if (bizCode == ResultCode.AI_LLM_RATE_LIMIT.getCode()) {
            return 429;
        }
        if (bizCode == ResultCode.AI_LLM_BAD_REQUEST.getCode()) {
            return 400;
        }
        if (bizCode == ResultCode.AI_LLM_TIMEOUT_OR_5XX.getCode()) {
            return 504;
        }
        if (bizCode == ResultCode.AI_LLM_EMPTY_RESPONSE.getCode()) {
            return 502;
        }
        if (bizCode == ResultCode.AI_LLM_IO_ERROR.getCode()) {
            return 502;
        }
        return 500;
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}