package com.zzdzz.ai.llm.client;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.llm.model.LlmStreamCancellable;
import com.zzdzz.ai.llm.model.LlmStreamDelta;
import com.zzdzz.ai.llm.model.Message;
import com.zzdzz.ai.llm.model.MessageRole;
import com.zzdzz.ai.common.AiModuleInfo;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 远程 LLM HTTP 调用实现（基于 Spring 6.1+ 同步 RestClient，免 webflux 依赖）。
 *
 * <p>异常翻译矩阵（P1.5.5）：
 * <table>
 *   <tr><th>上游异常</th><th>翻译成 ResultCode</th></tr>
 *   <tr><td>401 / 403</td><td>AI_LLM_AUTH_FAILED</td></tr>
 *   <tr><td>400 (含 "rate_limit")</td><td>AI_LLM_RATE_LIMIT</td></tr>
 *   <tr><td>400 (其他)</td><td>AI_LLM_BAD_REQUEST</td></tr>
 *   <tr><td>429</td><td>AI_LLM_RATE_LIMIT</td></tr>
 *   <tr><td>5xx</td><td>AI_LLM_TIMEOUT_OR_5XX</td></tr>
 *   <tr><td>SocketTimeout</td><td>AI_LLM_TIMEOUT_OR_5XX</td></tr>
 *   <tr><td>JsonProcessing</td><td>AI_LLM_EMPTY_RESPONSE</td></tr>
 *   <tr><td>其他 IOException</td><td>AI_LLM_IO_ERROR</td></tr>
 * </table>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RemoteLlmClient implements LlmClient {

    private final LlmHttpProperties props;
    private final ObjectMapper objectMapper;

    @Override
    public LlmChatResult chat(LlmChatRequest request, ProviderEndpoint endpoint) {
        if (request == null || endpoint == null) {
            throw new BizException(ResultCode.AI_LLM_BAD_REQUEST, "request/endpoint 不能为空");
        }
        return doChatWithRetry(request, endpoint);
    }

    // ─────────────────────────────────────────────────────────────
    // 内部：带指数退避的重试
    // ─────────────────────────────────────────────────────────────

    private LlmChatResult doChatWithRetry(LlmChatRequest request, ProviderEndpoint endpoint) {
        BizException lastEx = null;
        int attempts = props.getMaxRetries() + 1;
        for (int i = 0; i < attempts; i++) {
            try {
                return doChatOnce(request, endpoint);
            } catch (BizException be) {
                lastEx = be;
                if (!isRetryable(be) || i == attempts - 1) {
                    throw be;
                }
                sleepBeforeRetry(i);
                log.warn("[LLM] 第 {} 次重试: code={}, msg={}", i + 1, be.getCode(), be.getMessage());
            }
        }
        throw lastEx != null ? lastEx
                : new BizException(ResultCode.AI_LLM_IO_ERROR, "LLM 重试耗尽");
    }

    private boolean isRetryable(BizException be) {
        int code = be.getCode();
        return code == ResultCode.AI_LLM_TIMEOUT_OR_5XX.getCode()
                || code == ResultCode.AI_LLM_IO_ERROR.getCode()
                || code == ResultCode.AI_LLM_RATE_LIMIT.getCode();
    }

    private void sleepBeforeRetry(int attemptIndex) {
        long backoff = (long) (props.getRetryBackoffMillis() * Math.pow(2, attemptIndex));
        try {
            Thread.sleep(backoff);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 内部：单次调用
    // ─────────────────────────────────────────────────────────────

    private LlmChatResult doChatOnce(LlmChatRequest request, ProviderEndpoint endpoint) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(props.getConnectTimeoutMillis()));
        factory.setReadTimeout(Duration.ofMillis(props.getReadTimeoutMillis()));

        RestClient.Builder builder = RestClient.builder()
                .baseUrl(endpoint.getBaseUrl())
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + endpoint.getApiKey())
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .defaultHeader(HttpHeaders.USER_AGENT, props.getUserAgent());

        // 透传自定义 header（在 build 之前一次性应用到 builder）
        props.getExtraHeaders().forEach(builder::defaultHeader);
        RestClient restClient = builder.build();

        try {
            String body = objectMapper.writeValueAsString(toWirePayload(request));
            String rawResponse = restClient.post()
                    .uri("/chat/completions")
                    .body(body)
                    .retrieve()
                    .body(String.class);

            if (rawResponse == null || rawResponse.isBlank()) {
                throw new BizException(ResultCode.AI_LLM_EMPTY_RESPONSE, "LLM 返回为空");
            }
            return parseResponse(rawResponse);
        } catch (BizException be) {
            throw be;
        } catch (HttpClientErrorException e) {
            throw translateClientError(e);
        } catch (HttpServerErrorException e) {
            throw new BizException(ResultCode.AI_LLM_TIMEOUT_OR_5XX,
                    "LLM 5xx: " + e.getStatusCode(), e);
        } catch (ResourceAccessException e) {
            if (e.getCause() instanceof SocketTimeoutException) {
                throw new BizException(ResultCode.AI_LLM_TIMEOUT_OR_5XX,
                        "LLM 调用超时", e);
            }
            throw new BizException(ResultCode.AI_LLM_IO_ERROR, "LLM 网络异常", e);
        } catch (JsonProcessingException e) {
            throw new BizException(ResultCode.AI_LLM_EMPTY_RESPONSE,
                    "LLM 响应 JSON 解析失败", e);
        } catch (RestClientException e) {
            throw new BizException(ResultCode.AI_LLM_IO_ERROR,
                    "LLM 调用失败: " + e.getMessage(), e);
        } catch (Exception e) {
            throw new BizException(ResultCode.AI_RUNTIME_UNEXPECTED,
                    "AI 运行时未预期异常: " + AiModuleInfo.MODULE_NAME, e);
        }
    }

    private BizException translateClientError(HttpClientErrorException e) {
        HttpStatusCode status = e.getStatusCode();
        String body = e.getResponseBodyAsString();
        if (status.value() == 401 || status.value() == 403) {
            return new BizException(ResultCode.AI_LLM_AUTH_FAILED,
                    "LLM 鉴权失败: " + status.value(), e);
        }
        if (status.value() == 429) {
            return new BizException(ResultCode.AI_LLM_RATE_LIMIT,
                    "LLM 频率超限 (429)", e);
        }
        if (status.value() == 400 && body != null && body.toLowerCase().contains("rate_limit")) {
            return new BizException(ResultCode.AI_LLM_RATE_LIMIT,
                    "LLM 频率超限 (rate_limit in 400)", e);
        }
        return new BizException(ResultCode.AI_LLM_BAD_REQUEST,
                "LLM 4xx: " + status.value() + " body=" + truncate(body, 200), e);
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    // ─────────────────────────────────────────────────────────────
    // 线协议转换
    // ─────────────────────────────────────────────────────────────

    private Object toWirePayload(LlmChatRequest req) {
        // 简化版：直接用 Map，避免额外 wire-dto 类
        java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("model", req.getModel());
        payload.put("stream", req.isStream());
        List<java.util.Map<String, Object>> msgs = new ArrayList<>();
        for (Message m : req.getMessages()) {
            java.util.Map<String, Object> node = new java.util.LinkedHashMap<>();
            node.put("role", m.getRole().getWireValue());
            node.put("content", m.getContent());
            msgs.add(node);
        }
        payload.put("messages", msgs);
        if (req.getTemperature() != null) payload.put("temperature", req.getTemperature());
        if (req.getTopP() != null) payload.put("top_p", req.getTopP());
        if (req.getMaxTokens() != null) payload.put("max_tokens", req.getMaxTokens());
        if (req.getUser() != null) payload.put("user", req.getUser());
        return payload;
    }

    private LlmChatResult parseResponse(String raw) {
        try {
            JsonNode root = objectMapper.readTree(raw);
            String model = root.path("model").asText(null);
            JsonNode choices = root.path("choices");
            if (choices.isMissingNode() || !choices.isArray() || choices.size() == 0) {
                throw new BizException(ResultCode.AI_LLM_EMPTY_RESPONSE,
                        "LLM 响应缺 choices 数组");
            }
            JsonNode first = choices.get(0);
            JsonNode message = first.path("message");
            String content = message.path("content").asText("");
            String finishReason = first.path("finish_reason").asText("stop");

            JsonNode usage = root.path("usage");
            int promptTokens = usage.path("prompt_tokens").asInt(0);
            int completionTokens = usage.path("completion_tokens").asInt(0);
            String responseId = root.path("id").asText(null);

            return LlmChatResult.builder()
                    .model(model)
                    .content(content)
                    .promptTokens(promptTokens)
                    .completionTokens(completionTokens)
                    .finishReason(finishReason)
                    .responseId(responseId)
                    .build();
        } catch (JsonProcessingException e) {
            throw new BizException(ResultCode.AI_LLM_EMPTY_RESPONSE,
                    "LLM 响应 JSON 解析失败", e);
        }
    }

    // ─────────────────────────────────────────────────────────────
    // P4 D-14: streamChat 流式调用
    // ─────────────────────────────────────────────────────────────

    @Override
    public LlmStreamCancellable streamChat(LlmChatRequest request,
                                           ProviderEndpoint endpoint,
                                           java.util.function.Consumer<LlmStreamDelta> onDelta) {
        if (request == null || endpoint == null || onDelta == null) {
            throw new BizException(ResultCode.AI_LLM_BAD_REQUEST, "request/endpoint/onDelta 不能为空");
        }
        AtomicBoolean cancelled = new AtomicBoolean(false);

        // 流式强制 stream=true（即使入参未设置，也保证线协议正确）
        LlmChatRequest streamRequest = request.isStream()
                ? request
                : request.toBuilder().stream(true).build();

        Thread worker = new Thread(() -> {
            HttpURLConnection conn = null;
            StringBuilder accumulated = new StringBuilder();
            try {
                String wireBody = objectMapper.writeValueAsString(toWirePayload(streamRequest));
                conn = openStreamingConnection(endpoint, wireBody);

                int status = conn.getResponseCode();
                if (status / 100 != 2) {
                    String errBody = readErrorBody(conn);
                    throw new BizException(ResultCode.AI_LLM_BAD_REQUEST,
                            "LLM 流式 HTTP " + status + ": " + truncate(errBody, 200));
                }

                try (InputStream is = conn.getInputStream();
                     BufferedReader reader = new BufferedReader(
                             new InputStreamReader(is, StandardCharsets.UTF_8))) {

                    String line;
                    while (!cancelled.get() && (line = reader.readLine()) != null) {
                        if (!line.startsWith("data:")) {
                            // 跳过空行 / event: / id: / retry: 等
                            continue;
                        }
                        String data = line.substring(5).trim();
                        if (data.isEmpty()) continue;
                        if ("[DONE]".equals(data)) {
                            // 收到结束标记，推 COMPLETE
                            safeEmit(onDelta, LlmStreamDelta.builder()
                                    .type(LlmStreamDelta.Type.COMPLETE)
                                    .text("")
                                    .accumulated(accumulated.toString())
                                    .finishReason("stop")
                                    .build());
                            return;
                        }

                        // 解析 JSON chunk
                        JsonNode node = objectMapper.readTree(data);
                        JsonNode choice = node.path("choices");
                        if (choice.isMissingNode() || !choice.isArray() || choice.size() == 0) {
                            // 某些实现发送 usage-only / metadata-only 帧，直接跳过
                            continue;
                        }
                        JsonNode first = choice.get(0);
                        JsonNode delta = first.path("delta");
                        String deltaContent = delta.path("content").asText("");
                        String finishReason = first.path("finish_reason").asText(null);

                        if (!deltaContent.isEmpty()) {
                            accumulated.append(deltaContent);
                            safeEmit(onDelta, LlmStreamDelta.builder()
                                    .type(LlmStreamDelta.Type.DELTA)
                                    .text(deltaContent)
                                    .accumulated(accumulated.toString())
                                    .build());
                        }
                        if (finishReason != null && !finishReason.isBlank() && !"null".equals(finishReason)) {
                            // 同步收到 finish_reason 时也推送 COMPLETE
                            safeEmit(onDelta, LlmStreamDelta.builder()
                                    .type(LlmStreamDelta.Type.COMPLETE)
                                    .text("")
                                    .accumulated(accumulated.toString())
                                    .finishReason(finishReason)
                                    .promptTokens(node.path("usage").path("prompt_tokens").asInt(0))
                                    .completionTokens(node.path("usage").path("completion_tokens").asInt(0))
                                    .responseId(node.path("id").asText(null))
                                    .build());
                            return;
                        }
                    }
                }
            } catch (BizException be) {
                log.warn("[LLM-stream] 业务异常: {}", be.getMessage());
                safeEmit(onDelta, LlmStreamDelta.builder()
                        .type(LlmStreamDelta.Type.ERROR)
                        .text(be.getMessage())
                        .accumulated(accumulated.toString())
                        .build());
            } catch (Exception e) {
                log.warn("[LLM-stream] 未知异常: {}", e.toString());
                if (cancelled.get()) return; // 用户取消，不算错误
                safeEmit(onDelta, LlmStreamDelta.builder()
                        .type(LlmStreamDelta.Type.ERROR)
                        .text("LLM 流式异常: " + e.getMessage())
                        .accumulated(accumulated.toString())
                        .build());
            } finally {
                if (conn != null) conn.disconnect();
            }
        }, "llm-stream-" + System.nanoTime());
        worker.setDaemon(true);
        worker.start();

        return new LlmStreamCancellable() {
            @Override public void cancel() { cancelled.set(true); }
            @Override public boolean isCancelled() { return cancelled.get(); }
        };
    }

    private HttpURLConnection openStreamingConnection(ProviderEndpoint endpoint, String wireBody) throws IOException {
        URL url = new URL(endpoint.getBaseUrl() + "/chat/completions");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setConnectTimeout(props.getConnectTimeoutMillis());
        conn.setReadTimeout(props.getReadTimeoutMillis());
        conn.setRequestProperty(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
        conn.setRequestProperty(HttpHeaders.AUTHORIZATION, "Bearer " + endpoint.getApiKey());
        conn.setRequestProperty(HttpHeaders.USER_AGENT, props.getUserAgent());
        conn.setRequestProperty("Accept", "text/event-stream");
        // P4 D-14 真数据 E2E 修复：禁用 HttpURLConnection 自动加的 Expect: 100-continue header
        // （mock server 不处理此 header，会返回 405）
        conn.setRequestProperty("Expect", "");
        // 透传自定义 header
        props.getExtraHeaders().forEach(conn::setRequestProperty);
        try (java.io.OutputStream os = conn.getOutputStream()) {
            os.write(wireBody.getBytes(StandardCharsets.UTF_8));
        }
        return conn;
    }

    private String readErrorBody(HttpURLConnection conn) {
        try (InputStream es = conn.getErrorStream();
             BufferedReader r = es == null ? null : new BufferedReader(new InputStreamReader(es, StandardCharsets.UTF_8))) {
            if (r == null) return "";
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
            return sb.toString();
        } catch (Exception e) {
            return "<no body>";
        }
    }

    private void safeEmit(java.util.function.Consumer<LlmStreamDelta> c, LlmStreamDelta d) {
        try { c.accept(d); } catch (Exception ex) { log.warn("[LLM-stream] onDelta 回调异常: {}", ex.toString()); }
    }
}
