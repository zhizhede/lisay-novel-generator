package com.zzdzz.ai.llm.client;

import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;

/**
 * LLM 调用抽象接口（Strategy 模式入口）。
 *
 * <p>实现类：{@code RemoteLlmClient}（HTTP 远程调用）。
 *
 * <p>DESIGN CONTRACT：
 * <ol>
 *   <li>实现必须是 <b>线程安全</b>（RestClient 是）</li>
 *   <li>实现不得在内部吞异常——必须抛出 {@code BizException}</li>
 *   <li>返回 null 是非法状态——必须返回 {@link LlmChatResult} 或抛异常</li>
 * </ol>
 */
public interface LlmClient {

    /**
     * Chat 调用。
     *
     * @param request  Chat 入参（不可变值对象）
     * @param provider provider 配置（含 baseUrl / apiKey / modelCode）
     * @return LLM 响应（不可变值对象，永不为 null）
     * @throws com.zzdzz.common.exception.BizException 业务异常（鉴权 / 限流 / IO / 空响应）
     */
    LlmChatResult chat(LlmChatRequest request, ProviderEndpoint endpoint);
}
