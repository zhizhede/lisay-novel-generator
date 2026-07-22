package com.zzdzz.ai.llm.router;

import lombok.Data;

/**
 * Provider 配置（绑定 application.yml 的 ai.providers.list[].xxx）。
 *
 * <pre>
 * providers:
 *   list:
 *     - code: "openai"
 *       base-url: "https://api.openai.com/v1"
 *       api-key: "${OPENAI_API_KEY}"
 *       timeout-millis: 60000
 * </pre>
 */
@Data
public class ProviderConfig {

    /** Provider 唯一编码 */
    private String code;

    /** Provider 基础 URL */
    private String baseUrl;

    /** API Key（明文，启动期从环境变量 / yml 解析） */
    private String apiKey;

    /** 默认模型编码（在该 Provider 下默认用哪个） */
    private String defaultModel;

    /** 超时（毫秒） */
    private int timeoutMillis = 60_000;
}
