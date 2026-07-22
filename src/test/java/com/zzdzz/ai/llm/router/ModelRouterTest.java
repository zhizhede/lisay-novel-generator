package com.zzdzz.ai.llm.router;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.llm.client.ProviderEndpoint;
import com.zzdzz.common.exception.BizException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * ModelRouter 单元测试（Strategy 模式入口）。
 */
@DisplayName("ModelRouter 模型路由")
class ModelRouterTest {

    private ModelRouter router;

    @BeforeEach
    void setUp() {
        AiYamlProperties props = new AiYamlProperties();
        props.getModels().setDefaultModel("gpt-4o-mini");

        ModelConfig m1 = new ModelConfig();
        m1.setCode("gpt-4o-mini");
        m1.setProvider("openai");
        m1.setType(ModelType.CHAT);
        m1.setEnabled(true);
        m1.setPriority(10);

        ModelConfig m2 = new ModelConfig();
        m2.setCode("gpt-4o");
        m2.setProvider("openai");
        m2.setType(ModelType.CHAT);
        m2.setEnabled(true);
        m2.setPriority(20);

        ModelConfig disabled = new ModelConfig();
        disabled.setCode("old-model");
        disabled.setProvider("openai");
        disabled.setType(ModelType.CHAT);
        disabled.setEnabled(false);

        props.getModels().setList(List.of(m1, m2, disabled));

        ProviderConfig p1 = new ProviderConfig();
        p1.setCode("openai");
        p1.setBaseUrl("https://api.openai.com/v1");
        p1.setApiKey("test-key");
        p1.setDefaultModel("gpt-4o-mini");
        p1.setTimeoutMillis(60000);
        props.getProviders().setList(List.of(p1));

        router = new ModelRouter(props);
        router.init();  // 显式触发索引初始化
    }

    @Test
    @DisplayName("getDefaultModel：返回全局默认")
    void shouldReturnDefaultModel() {
        assertThat(router.getDefaultModel()).isEqualTo("gpt-4o-mini");
    }

    @Test
    @DisplayName("resolve：合法模型 → 返回 ProviderEndpoint")
    void shouldResolveValidModel() {
        ProviderEndpoint ep = router.resolve("gpt-4o-mini");
        assertThat(ep.getProviderCode()).isEqualTo("openai");
        assertThat(ep.getBaseUrl()).isEqualTo("https://api.openai.com/v1");
        assertThat(ep.getModelCode()).isEqualTo("gpt-4o-mini");
        assertThat(ep.getApiKey()).isEqualTo("test-key");
        assertThat(ep.getTimeoutMillis()).isEqualTo(60000);
    }

    @Test
    @DisplayName("resolve：null/blank → 走默认模型")
    void shouldResolveNullToDefault() {
        assertThat(router.resolve(null).getModelCode()).isEqualTo("gpt-4o-mini");
        assertThat(router.resolve("").getModelCode()).isEqualTo("gpt-4o-mini");
        assertThat(router.resolve("  ").getModelCode()).isEqualTo("gpt-4o-mini");
    }

    @Test
    @DisplayName("resolve：已禁用模型 → AI_CONFIG_MODEL_DISABLED")
    void shouldRejectDisabledModel() {
        assertThatThrownBy(() -> router.resolve("old-model"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("停用");
    }

    @Test
    @DisplayName("resolve：不存在的模型 → AI_CONFIG_MODEL_NOT_FOUND")
    void shouldRejectUnknownModel() {
        assertThatThrownBy(() -> router.resolve("nope"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不存在");
    }

    @Test
    @DisplayName("未配置 defaultModel → AI_CONFIG_MISSING_DEFAULT_MODEL")
    void shouldRejectMissingDefault() {
        AiYamlProperties empty = new AiYamlProperties();
        ModelRouter r2 = new ModelRouter(empty);
        assertThatThrownBy(() -> r2.getDefaultModel())
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("findEnabled：仅返回 enabled 模型")
    void shouldListEnabledModels() {
        assertThat(router.findEnabled())
                .extracting(ModelConfig::getCode)
                .containsExactly("gpt-4o-mini", "gpt-4o");
    }

    @Test
    @DisplayName("默认状态常量：MODEL_STATUS_ENABLED = ENABLED")
    void shouldExposeStatusConstants() {
        assertThat(AiConstants.MODEL_STATUS_ENABLED).isEqualTo("ENABLED");
    }
}