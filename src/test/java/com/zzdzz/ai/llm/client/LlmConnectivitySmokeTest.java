package com.zzdzz.ai.llm.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.llm.model.Message;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * LLM 连通性冒烟测试（独立 Spring 容器，直接 new RemoteLlmClient）。
 *
 * <h3>设计目标</h3>
 * <ul>
 *   <li><b>零 Spring 依赖</b>：直接构造 {@link RemoteLlmClient}，启动毫秒级</li>
 *   <li><b>默认跳过</b>：{@code @BeforeAll} 无法解析 AI key 则自动 skip，保护 CI</li>
 *   <li><b>多场景覆盖</b>：单次 / 多模型批量 / 超时 / 鉴权失败</li>
 *   <li><b>可独立运行</b>：{@code mvn test -Dtest=LlmConnectivitySmokeTest}</li>
 * </ul>
 *
 * <h3>配置解析顺序（与 Spring Boot 一致）</h3>
 * <ol>
 *   <li>{@code src/main/resources/application-local.yml}（开发者本地真实配置，git ignored）</li>
 *   <li>{@code src/main/resources/application.yml}（仓库默认 + 占位符）</li>
 *   <li>环境变量（{@code AI_API_KEY} / {@code AI_LLM_ENDPOINT} / {@code AI_LLM_MODEL}）</li>
 *   <li>JVM 属性（{@code mvn -DAI_API_KEY=...} 或 IDEA Run Configurations VM options）</li>
 * </ol>
 * <p>占位符 {@code ${AI_API_KEY:default}} 会就地解析；命中不到变量时回落到 default。</p>
 * <p>因此 <b>从 IDEA 直接 Run 也跑得通</b>——只要
 * {@code application-local.yml} 里写了真实 key（或 {@code application.yml} 里的占位符
 * 命中环境变量）即可，跳过任何额外传参。</p>
 *
 * <h3>使用方式</h3>
 * <pre>{@code
 *   # 1) 推荐：直接在 application-local.yml 写真实 key，从 IDEA / Maven 任一入口都跑得通
 *   #    ai.providers.list[0].api-key: sk-cp-...
 *
 *   # 2) 命令行临时覆盖（CI / 一次性调试）
 *   mvn test -Dtest=LlmConnectivitySmokeTest "-DAI_API_KEY=sk-cp-..." "-DAI_CONNECTIVITY_MODELS=MiniMax-M3,MiniMax-Text-02"
 *
 *   # 3) 只跑连通性测试组（跳过单测）
 *   mvn test -Dgroups=connectivity
 * }</pre>
 *
 * <h3>可调变量（全部带默认）</h3>
 * <table border="1">
 *   <tr><th>变量</th><th>必填</th><th>默认</th><th>来源</th></tr>
 *   <tr><td>AI_API_KEY</td><td>✅</td><td>yaml 中 {@code ${AI_API_KEY:dev-fake-key-not-for-prod}}</td><td>application.yml / local / env / -D</td></tr>
 *   <tr><td>AI_LLM_ENDPOINT</td><td>❌</td><td>https://api.minimaxi.com/v1</td><td>同上</td></tr>
 *   <tr><td>AI_LLM_MODEL</td><td>❌</td><td>MiniMax-Text-01</td><td>同上</td></tr>
 *   <tr><td>AI_CONNECTIVITY_MODELS</td><td>❌</td><td>-</td><td>仅 env / -D 启用多模型测试</td></tr>
 * </table>
 *
 * @author zzdzz
 * @since 2026-07-22
 */
@Tag("connectivity")
@Tag("smoke")
@DisplayName("LLM 连通性冒烟测试")
class LlmConnectivitySmokeTest {

    private static final String DEFAULT_ENDPOINT = "https://api.minimaxi.com/v1";
    private static final String DEFAULT_MODEL = "MiniMax-M3";

    /**
     * 默认跳过：无 API Key 时整个测试类被 skip（Assumption 失败不算失败）。
     * <p>读取优先级（与 Spring Boot 一致）：</p>
     * <ol>
     *   <li>application-local.yml（开发者本地真实配置，git-ignored）</li>
     *   <li>application.yml（提交仓库的默认 + 占位符）</li>
     *   <li>环境变量 / <code>-D</code> JVM 属性（兼容 CI 与显式覆盖）</li>
     * </ol>
     * <p>占位符（{@code ${VAR:default}}）会就地展开，未在 env 命中时回落到 default。
     * 解析成功后会把值写回 {@link System#setProperty}，下游 {@code firstNonBlank(...)}
     * 复用同一套读取链路，无需再改业务代码。</p>
     */
    @BeforeAll
    static void requireApiKey() {
        // 读取 application.yml 与 application-local.yml（local 覆盖 base）
        AiYamlConfig yaml = AiYamlConfig.load();

        // 把 yml 解析结果写回 JVM 属性，让现有 firstNonBlank(...) 调用直接走通
        if (yaml.apiKey != null && !yaml.apiKey.isBlank())   System.setProperty("AI_API_KEY", yaml.apiKey);
        if (yaml.endpoint != null && !yaml.endpoint.isBlank()) System.setProperty("AI_LLM_ENDPOINT", yaml.endpoint);
        if (yaml.model != null && !yaml.model.isBlank())     System.setProperty("AI_LLM_MODEL", yaml.model);

        // env / -D 兜底（保留原有迁移路径）
        String apiKey = firstNonBlank("AI_API_KEY");
        Assumptions.assumeTrue(apiKey != null && !apiKey.isBlank(),
                "跳过 LLM 连通性测试：application.yml/application-local.yml 与 env/-D 均未提供 AI_API_KEY");

        System.out.println("\n========== LLM 连通性测试环境 ==========");
        System.out.println("API Key:   " + maskKey(apiKey));
        System.out.println("Endpoint:  " + firstNonBlank("AI_LLM_ENDPOINT", DEFAULT_ENDPOINT));
        System.out.println("Model:     " + firstNonBlank("AI_LLM_MODEL", DEFAULT_MODEL));
        if (firstNonBlank("AI_CONNECTIVITY_MODELS") != null) {
            System.out.println("Multi-Models: " + firstNonBlank("AI_CONNECTIVITY_MODELS"));
        }
        System.out.println("=========================================\n");
    }

    /**
     * 同时读 env 与 JVM 属性，env 优先。值落到 System property 后可直接命中。
     */
    private static String firstNonBlank(String key) {
        return firstNonBlank(key, null);
    }

    private static String firstNonBlank(String key, String defaultValue) {
        String v = System.getenv(key);
        if (v == null || v.isBlank()) v = System.getProperty(key);
        return (v == null || v.isBlank()) ? defaultValue : v;
    }

    // ─────────────────────────────────────────────────────────────
    // Yaml 配置解析（绕过 Spring，零容器启动）
    // ─────────────────────────────────────────────────────────────

    /** 仅保存本测试关心的三个字段，避免把整个 AiYamlProperties 暴露出来。 */
    private static final class AiYamlConfig {
        String apiKey;
        String endpoint;
        String model;

        static AiYamlConfig load() {
            AiYamlConfig cfg = new AiYamlConfig();
            // base → local 覆盖（Spring config.import 同语义）
            Map<String, Object> root = loadYamlFromClasspath("application.yml");
            Map<String, Object> local = loadYamlFromClasspath("application-local.yml");
            if (local != null && !local.isEmpty()) {
                deepMerge(root, local);
            }
            if (root.isEmpty()) {
                return cfg;
            }

            Object ai = root.get("ai");
            if (!(ai instanceof Map<?, ?>)) return cfg;

            // ai.providers.list[0]：主 Provider 的 api-key / base-url / default-model
            Object providers = ((Map<?, ?>) ai).get("providers");
            if (providers instanceof Map<?, ?>) {
                Object list = ((Map<?, ?>) providers).get("list");
                if (list instanceof List<?> && !((List<?>) list).isEmpty()) {
                    Object first = ((List<?>) list).get(0);
                    if (first instanceof Map<?, ?>) {
                        Map<?, ?> m = (Map<?, ?>) first;
                        Object apiKey   = m.get("api-key");
                        Object baseUrl  = m.get("base-url");
                        Object modelObj = m.get("default-model");
                        if (apiKey  != null) cfg.apiKey   = resolvePlaceholders(apiKey.toString());
                        if (baseUrl != null) cfg.endpoint = resolvePlaceholders(baseUrl.toString());
                        if (modelObj != null) cfg.model   = modelObj.toString();
                    }
                }
            }

            // ai.models.default-model：作为兜底
            if (cfg.model == null) {
                Object models = ((Map<?, ?>) ai).get("models");
                if (models instanceof Map<?, ?>) {
                    Object defaultModel = ((Map<?, ?>) models).get("default-model");
                    if (defaultModel != null) {
                        cfg.model = resolvePlaceholders(defaultModel.toString());
                    }
                }
            }
            return cfg;
        }

        @SuppressWarnings("unchecked")
        private static Map<String, Object> loadYamlFromClasspath(String resource) {
            Yaml yaml = new Yaml();
            try (InputStream in = new ClassPathResource(resource).getInputStream()) {
                Object loaded = yaml.load(in);
                if (loaded instanceof Map<?, ?>) {
                    return new LinkedHashMap<>((Map<String, Object>) loaded);
                }
            } catch (IOException ignored) {
                // 文件不存在 / 路径错误时静默回落到空 Map
                // （ClassPathResource.getInputStream() 找不到资源时抛 FileNotFoundException，是 IOException 子类）
            }
            return new LinkedHashMap<>();
        }

        /** 浅递归覆盖：local 优先，base 兜底。键为 String/List/Map 类型。 */
        @SuppressWarnings({"unchecked", "rawtypes"})
        private static void deepMerge(Map<String, Object> base, Map<String, Object> override) {
            for (Map.Entry<String, Object> e : override.entrySet()) {
                Object oldVal = base.get(e.getKey());
                Object newVal = e.getValue();
                if (oldVal instanceof Map && newVal instanceof Map) {
                    deepMerge((Map<String, Object>) oldVal, (Map<String, Object>) newVal);
                } else {
                    base.put(e.getKey(), newVal);
                }
            }
        }

        /**
         * 展开 {@code ${VAR:default}} 占位符。
         * 命中顺序：env → JVM 属性 → 文件内 default。
         * 多个占位符或字符串中混入普通文本都支持。
         */
        private static final Pattern PLACEHOLDER =
                Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_]*)(?::([^}]*))?}");

        private static String resolvePlaceholders(String raw) {
            if (raw == null || raw.indexOf("${") < 0) {
                return raw;
            }
            Matcher m = PLACEHOLDER.matcher(raw);
            StringBuilder out = new StringBuilder();
            while (m.find()) {
                String varName = m.group(1);
                String defVal = m.group(2);
                String resolved = System.getenv(varName);
                if (resolved == null || resolved.isBlank()) {
                    resolved = System.getProperty(varName);
                }
                if (resolved == null || resolved.isBlank()) {
                    resolved = defVal;
                }
                m.appendReplacement(out, Matcher.quoteReplacement(resolved == null ? "" : resolved));
            }
            m.appendTail(out);
            return out.toString();
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 场景 1：单次 Chat 调用（核心，必跑）
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("✅ 单次 Chat 调用：验证 Model + 网络 + Auth 三件套")
    void shouldCallLlmSuccessfully() {
        LlmClient client = newClient();
        ProviderEndpoint endpoint = defaultEndpoint();

        long start = System.currentTimeMillis();
        LlmChatResult result = client.chat(minimalRequest(), endpoint);
        long latency = System.currentTimeMillis() - start;

        report("Chat", endpoint.getModelCode(), result, latency);

        assertThat(result.getContent())
                .as("LLM 返回 content 必须非空")
                .isNotBlank();
        assertThat(result.getModel())
                .as("响应模型字段必须非空")
                .isNotBlank();
        assertThat(latency)
                .as("单次调用 latency 应 < 30s")
                .isLessThan(30_000L);
    }

    // ─────────────────────────────────────────────────────────────
    // 场景 2：多模型批量测试
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("🔁 多模型批量：env AI_CONNECTIVITY_MODELS")
    void shouldCallMultipleModels() {
        String modelsEnv = System.getenv("AI_CONNECTIVITY_MODELS");
        Assumptions.assumeTrue(modelsEnv != null && !modelsEnv.isBlank(),
                "跳过：未设置 AI_CONNECTIVITY_MODELS");

        String[] models = modelsEnv.split(",");
        LlmClient client = newClient();

        for (String model : models) {
            model = model.trim();
            if (model.isEmpty()) continue;

            ProviderEndpoint endpoint = ProviderEndpoint.builder()
                    .providerCode("minimax")
                    .baseUrl(System.getenv().getOrDefault("AI_LLM_ENDPOINT", DEFAULT_ENDPOINT))
                    .apiKey(firstNonBlank("AI_API_KEY"))
                    .modelCode(model)
                    .timeoutMillis(30_000)
                    .build();

            long start = System.currentTimeMillis();
            LlmChatResult result = client.chat(minimalRequestWithModel(model), endpoint);
            long latency = System.currentTimeMillis() - start;

            report("Multi-Model", model, result, latency);
            assertThat(result.getContent())
                    .as("模型 [%s] 返回 content 必须非空", model)
                    .isNotBlank();
        }
    }

    // ─────────────────────────────────────────────────────────────
    // 场景 3：超时（用 1ms 强制触发）
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("⏱️ 超时：1ms 超时应抛异常")
    void shouldTimeoutOnTooShortTimeout() {
        LlmHttpProperties props = new LlmHttpProperties();
        props.setConnectTimeoutMillis(1);   // 1ms 故意
        props.setReadTimeoutMillis(1);
        props.setMaxRetries(0);             // 关闭重试，直接失败
        LlmClient client = new RemoteLlmClient(props, new ObjectMapper());

        ProviderEndpoint endpoint = defaultEndpoint();

        assertThatThrownBy(() -> client.chat(minimalRequest(), endpoint))
                .as("1ms 超时应抛 SocketTimeout 或 BizException")
                .isInstanceOfAny(
                        java.net.SocketTimeoutException.class,
                        java.io.IOException.class,
                        BizException.class);
    }

    // ─────────────────────────────────────────────────────────────
    // 场景 4：鉴权失败（用假 key）
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("🔒 鉴权失败：假 key 应抛 AI_LLM_AUTH_FAILED")
    void shouldFailOnInvalidApiKey() {
        LlmClient client = newClient();
        ProviderEndpoint badEndpoint = ProviderEndpoint.builder()
                .providerCode("minimax")
                .baseUrl(System.getenv().getOrDefault("AI_LLM_ENDPOINT", DEFAULT_ENDPOINT))
                .apiKey("sk-intentionally-invalid-key-for-connectivity-test")
                .modelCode(DEFAULT_MODEL)
                .timeoutMillis(15_000)
                .build();

        assertThatThrownBy(() -> client.chat(minimalRequest(), badEndpoint))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getCode())
                .isEqualTo(ResultCode.AI_LLM_AUTH_FAILED.getCode());
    }

    // ─────────────────────────────────────────────────────────────
    // 场景 5：无效 Model code（不存在的模型）
    // ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("🚫 无效 Model：模型 code 错应抛 4xx 业务码")
    void shouldFailOnInvalidModel() {
        LlmClient client = newClient();
        ProviderEndpoint endpoint = ProviderEndpoint.builder()
                .providerCode("minimax")
                .baseUrl(System.getenv().getOrDefault("AI_LLM_ENDPOINT", DEFAULT_ENDPOINT))
                .apiKey(firstNonBlank("AI_API_KEY"))
                .modelCode("non-existent-model-xxx-9999")
                .timeoutMillis(15_000)
                .build();

        assertThatThrownBy(() -> client.chat(minimalRequestWithModel("non-existent-model-xxx-9999"), endpoint))
                .as("不存在的模型应抛 BizException（上游 MiniMax 未知 model 返回 400，包装为 BAD_REQUEST）")
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getCode())
                .isIn(
                        ResultCode.AI_LLM_BAD_REQUEST.getCode(),   // 4201 模型不存在 → 上游 400
                        ResultCode.AI_LLM_IO_ERROR.getCode(),       // 4211 网络/解析
                        ResultCode.AI_LLM_EMPTY_RESPONSE.getCode(), // 4210 空响应
                        ResultCode.AI_LLM_AUTH_FAILED.getCode());   // 4212 鉴权
    }

    // ─────────────────────────────────────────────────────────────
    // 内部 Helper
    // ─────────────────────────────────────────────────────────────

    private LlmClient newClient() {
        LlmHttpProperties props = new LlmHttpProperties();
        props.setConnectTimeoutMillis(5_000);
        props.setReadTimeoutMillis(30_000);
        props.setMaxRetries(1);   // 重试 1 次平衡速度与可靠性
        props.setUserAgent("lisay-govel-generator-connectivity-test/1.0");
        return new RemoteLlmClient(props, new ObjectMapper());
    }

    private ProviderEndpoint defaultEndpoint() {
        return ProviderEndpoint.builder()
                .providerCode("minimax")
                .baseUrl(System.getenv().getOrDefault("AI_LLM_ENDPOINT", DEFAULT_ENDPOINT))
                .apiKey(firstNonBlank("AI_API_KEY"))
                .modelCode(System.getenv().getOrDefault("AI_LLM_MODEL", DEFAULT_MODEL))
                .timeoutMillis(30_000)
                .build();
    }

    private LlmChatRequest minimalRequest() {
        return minimalRequestWithModel(
                System.getenv().getOrDefault("AI_LLM_MODEL", DEFAULT_MODEL));
    }

    private LlmChatRequest minimalRequestWithModel(String model) {
        return LlmChatRequest.builder()
                .model(model)
                .messages(List.of(Message.user("Reply with one short sentence to prove you are online.")))
                .maxTokens(30)
                .temperature(0.1)
                .user("connectivity-test")
                .build();
    }

    private void report(String tag, String model, LlmChatResult result, long latency) {
        System.out.printf("[%s] model=%-25s tokens=%-4d latency=%5dms content=%s%n",
                tag,
                truncate(model, 25),
                result.totalTokens(),
                latency,
                truncate(result.getContent(), 80));
    }

    private static String maskKey(String key) {
        if (key == null || key.length() < 8) return "***";
        return key.substring(0, 4) + "..." + key.substring(key.length() - 4);
    }

    private static String truncate(String s, int max) {
        if (s == null) return "null";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}