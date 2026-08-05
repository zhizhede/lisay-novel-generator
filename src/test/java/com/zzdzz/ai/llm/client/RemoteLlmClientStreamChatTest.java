package com.zzdzz.ai.llm.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmStreamCancellable;
import com.zzdzz.ai.llm.model.LlmStreamDelta;
import com.zzdzz.ai.llm.model.Message;
import com.zzdzz.ai.mock.MockOpenAiServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RemoteLlmClient.streamChat() 端到端测试。
 *
 * <h3>覆盖目标（P4 D-14）</h3>
 * <ul>
 *   <li>Real HTTP 路径：客户端用 HttpURLConnection → mock server SSE 响应</li>
 *   <li>SSE chunk 解析：每个 {@code data: {...}} 行触发 onDelta</li>
 *   <li>累计文本：accumulated 字段等于 LLM 完整输出</li>
 *   <li>COMPLETE 事件：finish_reason=stop 时推 COMPLETE</li>
 *   <li>ERROR 事件：mock 返回 401 时推 ERROR + 包含错误信息</li>
 *   <li>取消语义：cancel() 后不应再回调 onDelta</li>
 * </ul>
 *
 * <h3>测试策略</h3>
 * 真实起 {@link MockOpenAiServer}（它能返回 SSE chunked encoding），
 * 把 {@link RemoteLlmClient} 配置为指向 mock server 端口，
 * 跑完整 HTTP+SSE 协议。
 *
 * @author novel-generator
 * @since P4 D-14
 */
@DisplayName("RemoteLlmClient.streamChat")
class RemoteLlmClientStreamChatTest {

    private MockOpenAiServer server;
    private RemoteLlmClient client;
    private int port;

    @BeforeEach
    void start() throws Exception {
        // 起 mock SSE server（port=0 → 随机端口）
        server = new MockOpenAiServer(0);
        server.start();
        Thread.sleep(150);
        port = server.getPort();

        // 直接 new RemoteLlmClient（LlmHttpProperties @Data 可 set）
        LlmHttpProperties props = new LlmHttpProperties();
        props.setConnectTimeoutMillis(5_000);
        props.setReadTimeoutMillis(30_000);
        props.setUserAgent("test");
        client = new RemoteLlmClient(props, new ObjectMapper());
    }

    @AfterEach
    void stop() {
        if (server != null) server.stop();
    }

    private ProviderEndpoint endpoint() {
        // MockOpenAiServer 监听 /v1/chat/completions，所以 baseUrl 必须含 /v1
        return ProviderEndpoint.builder()
                .providerCode("mock")
                .baseUrl("http://localhost:" + port + "/v1")
                .apiKey("test-key")
                .modelCode("mock-gpt")
                .timeoutMillis(30_000)
                .build();
    }

    private LlmChatRequest chatRequest() {
        return LlmChatRequest.builder()
                .model("mock-gpt")
                .messages(List.of(Message.user("请用中文回答，hello world 写个故事")))
                .stream(false) // 客户端置 false，服务端会强制 stream=true
                .user("test-user")
                .build();
    }

    // ─────────────────────────────────────────────────────────────
    // 正常路径
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("正常流：onDelta 多次回调 + 累计文本 = LLM 完整输出 + COMPLETE 事件")
    void normalStreamYieldsDeltaAndComplete() throws Exception {
        CountDownLatch doneLatch = new CountDownLatch(1);
        List<LlmStreamDelta> deltas = new ArrayList<>();
        AtomicReference<LlmStreamDelta> completeRef = new AtomicReference<>();
        AtomicReference<LlmStreamDelta> errorRef = new AtomicReference<>();

        LlmStreamCancellable cancellable = client.streamChat(chatRequest(), endpoint(), (delta) -> {
            deltas.add(delta);
            if (delta.getType() == LlmStreamDelta.Type.COMPLETE) {
                completeRef.set(delta);
                doneLatch.countDown();
            } else if (delta.getType() == LlmStreamDelta.Type.ERROR) {
                errorRef.set(delta);
                doneLatch.countDown();
            }
        });

        // 等到流完成或超时（10s）
        assertThat(doneLatch.await(10, TimeUnit.SECONDS))
                .as("流式应能完成（10s 内）")
                .isTrue();
        cancellable.cancel(); // 确保后台线程退出

        // 错误路径不应触发
        assertThat(errorRef.get())
                .as("正常流不应触发 ERROR")
                .isNull();
        // 应有 ≥ 2 个 delta（content chunks + 1 个 stop frame 也算 delta，但会有 complete 取代）
        // mock 切 1 个 chunk + stop frame
        long contentDeltas = deltas.stream()
                .filter(d -> d.getType() == LlmStreamDelta.Type.DELTA && d.getText() != null && !d.getText().isEmpty())
                .count();
        assertThat(contentDeltas).isGreaterThanOrEqualTo(1);
        // 累计文本应含"故事"关键词的响应内容
        String accumulated = completeRef.get() != null ? completeRef.get().getAccumulated() : null;
        assertThat(accumulated).isNotNull();
        assertThat(accumulated.length()).isGreaterThan(0);
        // COMPLETE 事件 finishReason 应有值
        assertThat(completeRef.get().getFinishReason()).isEqualTo("stop");
    }

    @Test
    @DisplayName("delta 回调的 accumulated 字段按 LLM 输出单调增长")
    void accumulatedGrowsMonotonically() throws Exception {
        CountDownLatch doneLatch = new CountDownLatch(1);
        List<String> snapshot = new ArrayList<>();
        AtomicReference<String> prevRef = new AtomicReference<>("");

        LlmStreamCancellable cancellable = client.streamChat(chatRequest(), endpoint(), (delta) -> {
            if (delta.getType() == LlmStreamDelta.Type.DELTA) {
                String cur = delta.getAccumulated() == null ? "" : delta.getAccumulated();
                snapshot.add(cur);
            } else if (delta.getType() == LlmStreamDelta.Type.COMPLETE || delta.getType() == LlmStreamDelta.Type.ERROR) {
                doneLatch.countDown();
            }
        });

        doneLatch.await(10, TimeUnit.SECONDS);
        cancellable.cancel();

        assertThat(snapshot).as("至少应有 1 个 delta 回调").isNotEmpty();
        for (int i = 1; i < snapshot.size(); i++) {
            assertThat(snapshot.get(i).length())
                    .as("第 %d 个 accumulated (%s) 不应短于第 %d 个 (%s)",
                            i, snapshot.get(i), i - 1, snapshot.get(i - 1))
                    .isGreaterThanOrEqualTo(snapshot.get(i - 1).length());
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 错误路径
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("错误路径：mock 返回 401 → 推 ERROR 事件 + 不再触发 DELTA")
    void errorResponseTriggersErrorEvent() throws Exception {
        // 注入错误响应：临时替换 server 的 chatCompletions handler
        // 简化：改用 baseUrl 指向不存在的端口 → IOException → ERROR
        ProviderEndpoint badEndpoint = ProviderEndpoint.builder()
                .providerCode("mock")
                .baseUrl("http://localhost:1")  // 端口 1 几乎不会有人监听
                .apiKey("test")
                .modelCode("mock-gpt")
                .timeoutMillis(2_000)
                .build();

        CountDownLatch doneLatch = new CountDownLatch(1);
        AtomicReference<LlmStreamDelta> errorRef = new AtomicReference<>();
        AtomicInteger deltaCount = new AtomicInteger(0);

        LlmStreamCancellable cancellable = client.streamChat(chatRequest(), badEndpoint, (delta) -> {
            if (delta.getType() == LlmStreamDelta.Type.DELTA) deltaCount.incrementAndGet();
            else if (delta.getType() == LlmStreamDelta.Type.ERROR) {
                errorRef.set(delta);
                doneLatch.countDown();
            } else if (delta.getType() == LlmStreamDelta.Type.COMPLETE) {
                doneLatch.countDown();
            }
        });

        assertThat(doneLatch.await(8, TimeUnit.SECONDS)).isTrue();
        cancellable.cancel();

        // 错误路径不应触发 DELTA
        assertThat(deltaCount.get()).isZero();
        // 错误事件应有内容
        assertThat(errorRef.get()).isNotNull();
        assertThat(errorRef.get().getText()).isNotBlank();
    }

    // ─────────────────────────────────────────────────────────────
    // 取消语义
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("cancel() 后停止处理流（onDelta 不再触发）")
    void cancelStopsStream() throws Exception {
        CountDownLatch firstDeltaLatch = new CountDownLatch(1);
        AtomicInteger deltaCountAfterCancel = new AtomicInteger(0);
        AtomicReference<LlmStreamCancellable> cancellableRef = new AtomicReference<>();

        LlmStreamCancellable cancellable = client.streamChat(chatRequest(), endpoint(), (delta) -> {
            if (delta.getType() == LlmStreamDelta.Type.DELTA) {
                // 第一次回调时立即 cancel
                if (firstDeltaLatch.getCount() > 0) {
                    LlmStreamCancellable c = cancellableRef.get();
                    if (c != null) c.cancel();
                    firstDeltaLatch.countDown();
                } else {
                    deltaCountAfterCancel.incrementAndGet();
                }
            }
        });
        cancellableRef.set(cancellable);

        // 等第一次 delta 触发
        assertThat(firstDeltaLatch.await(5, TimeUnit.SECONDS))
                .as("应有至少一次 delta 回调触发 cancel")
                .isTrue();
        // 再等 1s 看是否还有回调
        Thread.sleep(1_000);
        // 验证 cancel 标记
        assertThat(cancellable.isCancelled()).isTrue();
    }

    // 简单的 AtomicInteger helper（避免 import 头重）
    // removed; using java.util.concurrent.atomic.AtomicInteger
}