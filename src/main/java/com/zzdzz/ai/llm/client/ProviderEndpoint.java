package com.zzdzz.ai.llm.client;

import lombok.Builder;
import lombok.NonNull;
import lombok.Value;

/**
 * Provider 端点配置（运行时上下文）。
 *
 * <p>由 ModelRouter 在路由后传入，避免 LlmClient 直接依赖 yml 配置。
 */
@Value
@Builder
public class ProviderEndpoint {
    /** Provider 唯一标识，例如 "openai" */
    @NonNull String providerCode;

    /** Provider 基础 URL，例如 "https://api.openai.com/v1" */
    @NonNull String baseUrl;

    /** API Key（明文，不缓存到日志） */
    @NonNull String apiKey;

    /** 该 provider 下要调用的模型编码 */
    @NonNull String modelCode;

    /** 单次调用超时（毫秒） */
    int timeoutMillis;
}
