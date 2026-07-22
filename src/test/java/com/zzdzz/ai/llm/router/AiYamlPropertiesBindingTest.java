package com.zzdzz.ai.llm.router;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AiYamlProperties yml 绑定真实测试（P1 缺陷修复后的回归保护）。
 *
 * <p>P1 历史 bug：{@code AiYamlProperties.Models.defaultModel} 字段名是驼峰，
 * 但 application.yml 写的是 {@code default:}（无连字符），Spring relaxed binding 不会自动转换，
 * 导致 {@code props.getModels().getDefaultModel()} 返回 null → invoke 触发 4110 业务错误。
 *
 * <p>本测试确保 yml 改动后真的能绑定上，避免回归。
 */
@DisplayName("AiYamlProperties yml 绑定验证（防 P1 defaultModel=null 回归）")
@SpringBootTest
@ActiveProfiles("test")
class AiYamlPropertiesBindingTest {

    @Autowired
    AiYamlProperties props;

    @Autowired
    ModelRouter modelRouter;

    @Test
    @DisplayName("ai.models.default-model → Models.defaultModel 必须非 null")
    void shouldBindDefaultModel() {
        String def = props.getModels().getDefaultModel();
        assertThat(def)
                .as("application.yml 的 ai.models.default-model 必须绑定到 Models.defaultModel 字段")
                .isNotBlank()
                .isEqualTo("test-model");        // application-test.yml 覆盖为 test-model
    }

    @Test
    @DisplayName("ai.providers.list[] → Providers.list 必须 ≥1 条")
    void shouldBindProviders() {
        assertThat(props.getProviders().getList())
                .as("application.yml 的 providers.list 必须至少 1 条 provider")
                .isNotEmpty();
        ProviderConfig p = props.getProviders().getList().get(0);
        assertThat(p.getCode()).isNotBlank();
        assertThat(p.getBaseUrl())
                .as("baseUrl 必须从 yml 或 ${AI_LLM_ENDPOINT} 解析到")
                .isNotBlank();
        assertThat(p.getApiKey())
                .as("apiKey 必须存在（test profile 可为 placeholder）")
                .isNotNull();
    }

    @Test
    @DisplayName("ai.models.list[] → Models.list 必须 ≥1 条")
    void shouldBindModels() {
        assertThat(props.getModels().getList())
                .as("models.list 必须至少 1 个模型")
                .isNotEmpty();
        ModelConfig m = props.getModels().getList().get(0);
        assertThat(m.getCode()).isNotBlank();
        assertThat(m.getProvider()).isNotBlank();
        assertThat(m.isEnabled()).isTrue();
    }

    @Test
    @DisplayName("ModelRouter.getDefaultModel() 真实调用能拿到 default（不再 4110）")
    void shouldResolveDefaultModel() {
        assertThat(modelRouter.getDefaultModel())
                .as("ModelRouter.getDefaultModel() 必须能从 yml 读到 default-model 字段")
                .isEqualTo("test-model");        // application-test.yml 覆盖
    }
}