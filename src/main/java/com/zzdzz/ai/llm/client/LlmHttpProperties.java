package com.zzdzz.ai.llm.client;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * LLM HTTP 调用配置（绑定 application.yml 的 ai.llm.client 段）。
 *
 * <pre>
 * ai:
 *   llm:
 *     client:
 *       connect-timeout-millis: 5000
 *       read-timeout-millis: 60000
 *       max-retries: 2
 *       retry-backoff-millis: 500
 *       user-agent: "lisay-govel-generator-ai/1.0"
 * </pre>
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai.llm.client")
public class LlmHttpProperties {
    /** TCP 连接超时（毫秒）。 */
    private int connectTimeoutMillis = 5_000;

    /** HTTP 读超时（毫秒）。 */
    private int readTimeoutMillis = 60_000;

    /** 最大重试次数（不含首次）。 */
    private int maxRetries = 2;

    /** 重试退避基数（毫秒，指数退避 1x→2x→4x）。 */
    private int retryBackoffMillis = 500;

    /** User-Agent。 */
    private String userAgent = "lisay-govel-generator-ai/1.0";

    /** 自定义 HTTP Header（透传，例如 trace-id）。 */
    private Map<String, String> extraHeaders = new HashMap<>();
}
