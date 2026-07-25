package com.zzdzz.ai.llm.router;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;

/**
 * 已废弃：P1 yml 配置 → P2 DB 配置迁移后，{@code AiYamlProperties} 类已删除。
 *
 * <p>本测试原用于回归保护"yml 字段绑定"（{@code ai.models.default-model} 必须绑定到
 * {@code Models.defaultModel} 字段，P1 历史 bug 是 Spring relaxed binding 不会自动转换）。
 * P2-now 把配置源从 yml 迁到 DB（{@code ai_provider_config} / {@code ai_model_config}），
 * 本测试保护的回归场景不存在，整文件标记 {@code @Disabled}。
 *
 * <p>P2 等价测试由 {@code ModelRouterTest}（Service mock 单元测试）承担，集成路径由
 * {@code AiConfigDbIntegrationTest} 承担（启动期从 DB 加载 Provider / Model）。
 *
 * @see com.zzdzz.ai.persistence.entity.AiProviderConfigDO P2-now 等价配置实体
 * @see com.zzdzz.ai.persistence.entity.AiModelConfigDO    P2-now 等价配置实体
 */
@Disabled("P2-now: 配置从 yml 迁到 DB（DEVELOPMENT-STANDARDS §3 + §3.5），"
        + "本测试保护的回归场景不存在。详见 AiProviderConfigDO / AiModelConfigDO。")
@DisplayName("AiYamlPropertiesBindingTest（已废弃）")
class AiYamlPropertiesBindingTest {
    // 整文件 @Disabled。P2 等价测试见 ModelRouterTest（单元测试）+ 集成测试。
}