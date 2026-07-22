package com.zzdzz.ai.llm.router;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 顶层配置（绑定 application.yml 的 ai 段）。
 *
 * <p>DEEP：为什么把 Provider / Model 配置都集中在 yml 而不是 DB？
 * 答：Provider 信息含敏感凭证（apiKey），放 yml + 环境变量更安全（P2 起会迁移到 Vault）。
 *
 * <pre>
 * ai:
 *   models:
 *     default: "gpt-4o-mini"
 *     list:
 *       - code: "gpt-4o-mini"
 *         provider: "openai"
 *         type: CHAT
 *         enabled: true
 *   providers:
 *     list:
 *       - code: "openai"
 *         base-url: "https://api.openai.com/v1"
 *         api-key: "${OPENAI_API_KEY}"
 * </pre>
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai")
public class AiYamlProperties {

    private Models models = new Models();
    private Providers providers = new Providers();

    @Data
    public static class Models {
        /** 全局默认模型编码 */
        private String defaultModel;
        private List<ModelConfig> list = new ArrayList<>();
    }

    @Data
    public static class Providers {
        private List<ProviderConfig> list = new ArrayList<>();
    }
}
