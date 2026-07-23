package com.zzdzz.ai.llm.router;

import com.zzdzz.ai.llm.client.LlmHttpProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Provider 配置装载器（yml → ProviderConfig 索引）
 *
 * <p>P1 实际：仅作哨兵 + 启动期日志确认 yml 段已绑定。
 * {@link ModelRouter} 仍直接注入 {@link AiYamlProperties} 自建索引（P1 单 Provider 简化设计）。
 *
 * <p>P2 起会承担"装配"职责：从 {@link ProviderConfig} 列表构建可路由索引，
 * 支持多 Provider 实例 + 热 reload。
 *
 * @author novel-generator
 * @since P1
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class ProviderConfigLoader {

    private final AiYamlProperties yml;
    private final LlmHttpProperties llmProps;

    @PostConstruct
    void onLoad() {
        List<ProviderConfig> providers =
                yml.getProviders() != null ? yml.getProviders().getList() : null;
        int providerCount = providers != null ? providers.size() : 0;

        int modelCount = (yml.getModels() != null && yml.getModels().getList() != null)
                ? yml.getModels().getList().size() : 0;

        // 取首个 Provider 的关键字段做摘要日志
        String firstProviderCode = "<unset>";
        String firstEndpoint = "<unset>";
        boolean firstHasApiKey = false;
        if (providers != null && !providers.isEmpty()) {
            ProviderConfig first = providers.get(0);
            if (first.getCode() != null) firstProviderCode = first.getCode();
            if (first.getBaseUrl() != null) firstEndpoint = first.getBaseUrl();
            firstHasApiKey = first.getApiKey() != null && !first.getApiKey().isBlank();
        }

        log.info("[ProviderConfigLoader] P1 哨兵就绪: firstProvider={}, endpoint={}, apiKey={}, providers={} 条, models={} 条",
                firstProviderCode, firstEndpoint,
                firstHasApiKey ? "***已配置***" : "<unset>",
                providerCount, modelCount);
    }
}
