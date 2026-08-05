package com.zzdzz.ai.llm.client;

import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.llm.model.LlmStreamCancellable;
import com.zzdzz.ai.llm.model.LlmStreamDelta;

import java.util.function.Consumer;

/**
 * LLM 客户端接口（抽象）。
 *
 * <p>P1 同步 {@link #chat} + P4 D-14 流式 {@link #streamChat}。
 *
 * <h3>P1 chat</h3>
 * 同步阻塞调用，等上游完整响应后返回 JSON。用于非交互场景（脚本、批处理）。
 *
 * <h3>P4 streamChat</h3>
 * 流式调用，上游每产生 token 增量回调 {@link LlmStreamDelta}。用于：
 * <ul>
 *   <li>AI 对话实验室（client-ui）打字机效果</li>
 *   <li>章节 / 细纲 / 大纲 / 素材生成的 SSE 端点</li>
 *   <li>角色档案流式生成（5 层事件流）</li>
 * </ul>
 *
 * @author novel-generator
 */
public interface LlmClient {

    /**
     * 同步调用（阻塞等完整响应）。
     */
    LlmChatResult chat(LlmChatRequest request, ProviderEndpoint endpoint);

    /**
     * 流式调用（回调式，token-by-token）。
     *
     * <p>实现语义：
     * <ul>
     *   <li>{@code onDelta} 每个 token 增量回调（DELTA），回调失败不应抛出（调用方负责吞异常）</li>
     *   <li>流完成时 onDelta 收到一条 type=COMPLETE 的回调</li>
     *   <li>出错时 onDelta 收到一条 type=ERROR 的回调</li>
     *   <li>返回的 {@link LlmStreamCancellable} 用于取消</li>
     * </ul>
     *
     * <p>注意：实现应在独立的线程执行 HTTP IO，主线程立即返回。否则会阻塞 SSE 派发。
     *
     * @param request    LLM 调用入参（isStream=true 由实现内部强制设置）
     * @param endpoint   Provider / Model 路由信息
     * @param onDelta    每个 token 增量回调（DELTA / COMPLETE / ERROR 三种 type）
     * @return 句柄（用于取消）
     */
    LlmStreamCancellable streamChat(LlmChatRequest request, ProviderEndpoint endpoint, Consumer<LlmStreamDelta> onDelta);
}