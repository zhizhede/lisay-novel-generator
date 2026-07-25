package com.zzdzz.ai.llm.router;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.llm.client.ProviderEndpoint;
import com.zzdzz.ai.persistence.entity.AiModelConfigDO;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
import com.zzdzz.ai.service.AiModelConfigService;
import com.zzdzz.ai.service.AiProviderConfigService;
import com.zzdzz.common.exception.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * ModelRouter 单元测试（P2-now 重写：不再依赖 yml，改用 Service mock）。
 *
 * <p>ModelRouter 启动期从 DB（Service）加载 Provider / Model 索引；本测试用 Mockito
 * mock Service 来驱动 ModelRouter.init()，不依赖真实数据库。
 *
 * <p>说明：P1 旧版本用 {@code AiYamlProperties} + {@code new ModelRouter(props)} 构造，
 * 已被 P2-now 移除（数据源改为 DB）。本测试反映 P2-now 的新签名。
 */
@DisplayName("ModelRouter 路由表")
class ModelRouterTest {

    private AiProviderConfigService providerService;
    private AiModelConfigService modelService;

    @BeforeEach
    void setUp() {
        providerService = mock(AiProviderConfigService.class);
        modelService = mock(AiModelConfigService.class);
    }

    /** 工厂：mock Service 返回指定 providers / models → 构建已 init 的 ModelRouter。 */
    private ModelRouter newRouter(List<AiProviderConfigDO> providers, List<AiModelConfigDO> models) {
        when(providerService.listEnabled()).thenReturn(providers);
        when(modelService.listEnabled()).thenReturn(models);
        ModelRouter r = new ModelRouter(providerService, modelService);
        r.init();
        return r;
    }

    private AiProviderConfigDO newProvider(String code, String defaultModel, int timeout) {
        AiProviderConfigDO p = new AiProviderConfigDO();
        p.setProviderCode(code);
        p.setBaseUrl("https://" + code + ".example.com/v1");
        p.setApiKey("key-" + code);
        p.setDefaultModel(defaultModel);
        p.setTimeoutMillis(timeout);
        p.setStatus(AiConstants.MODEL_STATUS_ENABLED_NUMERIC);
        return p;
    }

    private AiModelConfigDO newModel(String code, String provider, ModelType type, int priority) {
        AiModelConfigDO m = new AiModelConfigDO();
        m.setModelCode(code);
        m.setProviderCode(provider);
        m.setModelType(type.name());
        m.setMaxTokens(4096);
        m.setPriority(priority);
        m.setStatus(AiConstants.MODEL_STATUS_ENABLED_NUMERIC);
        return m;
    }

    @Test
    @DisplayName("init：DB 全量加载 → 内存索引可用")
    void shouldInitFromDb() {
        ModelRouter r = newRouter(
                List.of(newProvider("openai", "gpt-4o-mini", 60000)),
                List.of(newModel("gpt-4o-mini", "openai", ModelType.CHAT, 10))
        );
        assertThat(r.findEnabled()).hasSize(1);
        assertThat(r.findByCode("gpt-4o-mini")).isNotNull();
    }

    @Test
    @DisplayName("resolve(modelCode) → ProviderEndpoint baseUrl + apiKey 透传")
    void shouldResolveEndpoint() {
        ModelRouter r = newRouter(
                List.of(newProvider("openai", "gpt-4o-mini", 60000)),
                List.of(newModel("gpt-4o-mini", "openai", ModelType.CHAT, 10))
        );
        ProviderEndpoint ep = r.resolve("gpt-4o-mini");
        assertThat(ep.getProviderCode()).isEqualTo("openai");
        assertThat(ep.getBaseUrl()).isEqualTo("https://openai.example.com/v1");
        assertThat(ep.getApiKey()).isEqualTo("key-openai");
        assertThat(ep.getModelCode()).isEqualTo("gpt-4o-mini");
        assertThat(ep.getTimeoutMillis()).isEqualTo(60000);
    }

    @Test
    @DisplayName("resolve：Model 不存在 → AI_MODEL_NOT_FOUND 异常")
    void shouldThrowOnUnknownModel() {
        ModelRouter r = newRouter(
                List.of(newProvider("openai", "gpt-4o-mini", 60000)),
                List.of(newModel("gpt-4o-mini", "openai", ModelType.CHAT, 10))
        );
        assertThatThrownBy(() -> r.resolve("gpt-99"))
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("init：DB 抛异常 → 不阻断启动（空索引态）")
    void shouldNotFailOnDbError() {
        when(providerService.listEnabled()).thenThrow(new RuntimeException("DB down"));
        ModelRouter r = new ModelRouter(providerService, modelService);
        r.init();   // 不抛异常
        assertThat(r.findEnabled()).isEmpty();
    }

    @Test
    @DisplayName("pickDefault：按 priority 升序选 CHAT 默认模型")
    void shouldPickDefaultByPriority() {
        ModelRouter r = newRouter(
                List.of(
                        newProvider("openai", "gpt-4o-mini", 60000),
                        newProvider("deepseek", "deepseek-chat", 60000)
                ),
                List.of(
                        newModel("deepseek-chat", "deepseek", ModelType.CHAT, 5),
                        newModel("gpt-4o-mini", "openai", ModelType.CHAT, 10)
                )
        );
        assertThat(r.pickDefault(ModelType.CHAT)).isEqualTo("deepseek-chat");
    }

    @Test
    @DisplayName("findEnabled：按 priority 排序返回启用列表")
    void shouldListEnabledSorted() {
        ModelRouter r = newRouter(
                List.of(
                        newProvider("a", "a-1", 60000),
                        newProvider("b", "b-1", 60000)
                ),
                List.of(
                        newModel("a-1", "a", ModelType.CHAT, 20),
                        newModel("b-1", "b", ModelType.CHAT, 5)
                )
        );
        List<ModelConfig> enabled = r.findEnabled();
        assertThat(enabled).hasSize(2);
        assertThat(enabled.get(0).getCode()).isEqualTo("b-1");
        assertThat(enabled.get(1).getCode()).isEqualTo("a-1");
    }
}