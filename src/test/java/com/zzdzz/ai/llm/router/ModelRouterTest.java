package com.zzdzz.ai.llm.router;

import com.zzdzz.ai.persistence.entity.AiModelConfigDO;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
import com.zzdzz.ai.persistence.mapper.AiModelConfigMapper;
import com.zzdzz.ai.persistence.mapper.AiProviderConfigMapper;
import com.zzdzz.ai.llm.client.ProviderEndpoint;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * ModelRouter 单元测试（P2-now 适配）。
 *
 * <p>P2-now（2026-07-26）扩展：ModelRouter 接收 {@code AiProviderConfigMapper +
 * AiModelConfigMapper}（{@code @RequiredArgsConstructor}），启动期全量加载到三层索引：
 * {@code idIndex / globalModelIdSet / userPrivateModelIndex}。本测试用 Mockito mock mapper，
 * 不依赖真实数据库。
 *
 * <p>测试覆盖：
 * <ul>
 *   <li>启动期 DB 加载 → 内存索引可用</li>
 *   <li>DB 抛异常 → 不阻断启动（空索引态）</li>
 *   <li>{@code resolveById} 三层校验（GLOBAL 放行 / USER 必须 owner 匹配 / model+provider 存在）</li>
 *   <li>{@code upsertModel} / {@code removeModel} 增量更新三层索引</li>
 *   <li>{@code pickDefault} 按 priority 升序</li>
 * </ul>
 */
@DisplayName("ModelRouter 路由表")
class ModelRouterTest {

    private AiProviderConfigMapper providerMapper;
    private AiModelConfigMapper modelMapper;
    private ModelRouter router;

    @BeforeEach
    void setUp() {
        providerMapper = Mockito.mock(AiProviderConfigMapper.class);
        modelMapper = Mockito.mock(AiModelConfigMapper.class);
        // 默认空数据集，单测可覆盖
        when(providerMapper.selectAllEnabled()).thenReturn(List.of());
        when(modelMapper.selectAllEnabled()).thenReturn(List.of());
        router = new ModelRouter(providerMapper, modelMapper);
        router.init();
    }

    /** 工厂：mock mapper 返回指定 providers / models → 构建已 init 的 ModelRouter。 */
    private ModelRouter newRouter(List<AiProviderConfigDO> providers, List<AiModelConfigDO> models) {
        when(providerMapper.selectAllEnabled()).thenReturn(providers);
        when(modelMapper.selectAllEnabled()).thenReturn(models);
        ModelRouter r = new ModelRouter(providerMapper, modelMapper);
        r.init();
        return r;
    }

    private AiProviderConfigDO newProvider(long id, String code, String defaultModel, int timeout) {
        AiProviderConfigDO p = new AiProviderConfigDO();
        p.setId(id);
        p.setProviderCode(code);
        p.setBaseUrl("https://" + code + ".example.com/v1");
        p.setApiKey("key-" + code);
        p.setDefaultModel(defaultModel);
        p.setTimeoutMillis(timeout);
        p.setStatus(1);              // 启用
        p.setScopeType(0);           // GLOBAL
        p.setOwnerUserId(0L);
        return p;
    }

    private AiModelConfigDO newGlobalModel(long id, String code, String provider, ModelType type,
                                          int priority, boolean enabled) {
        AiModelConfigDO m = new AiModelConfigDO();
        m.setId(id);
        m.setModelCode(code);
        m.setProviderCode(provider);
        m.setModelType(type.name());
        m.setMaxTokens(4096);
        m.setPriority(priority);
        m.setStatus(enabled ? 1 : 0);
        m.setIsDefault(0);
        m.setScopeType(0);           // GLOBAL
        m.setOwnerUserId(0L);
        return m;
    }

    private AiModelConfigDO newPrivateModel(long id, String code, String provider, ModelType type,
                                           int priority, long ownerUserId) {
        AiModelConfigDO m = newGlobalModel(id, code, provider, type, priority, true);
        m.setScopeType(1);           // USER 私有
        m.setOwnerUserId(ownerUserId);
        m.setIsDefault(0);           // 私有不允许 is_default=1
        return m;
    }

    // ============== 启动期加载 ==============

    @Test
    @DisplayName("init：DB 全量加载 → idIndex / globalModelIdSet / userPrivateModelIndex 三层索引可用")
    void shouldInitFromDb() {
        ModelRouter r = newRouter(
                List.of(newProvider(1L, "openai", "gpt-4o-mini", 60000)),
                List.of(
                        newGlobalModel(10L, "gpt-4o-mini", "openai", ModelType.CHAT, 10, true),
                        newPrivateModel(20L, "user-only-1", "openai", ModelType.CHAT, 5, 100L)
                )
        );

        // findByCode → modelIndex（兼容 P1）
        assertThat(r.findByCode("gpt-4o-mini")).isNotNull();
        assertThat(r.findByCode("user-only-1")).isNotNull();

        // P2-now 三层索引
        assertThat(r.globalModelIds()).containsExactly(10L);
        assertThat(r.privateModelIdsOf(100L)).containsExactly(20L);
        assertThat(r.privateModelIdsOf(999L)).isEmpty();
        assertThat(r.globalModelCount()).isEqualTo(1);
        assertThat(r.privateOwnerCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("init：DB 抛异常 → 不阻断启动（空索引态）")
    void shouldNotFailOnDbError() {
        when(providerMapper.selectAllEnabled()).thenThrow(new RuntimeException("DB down"));
        ModelRouter r = new ModelRouter(providerMapper, modelMapper);
        r.init();   // 不抛异常
        assertThat(r.findEnabled()).isEmpty();
        assertThat(r.globalModelCount()).isZero();
        assertThat(r.privateOwnerCount()).isZero();
    }

    @Test
    @DisplayName("init：DB 返回空 → 索引为空但进程正常")
    void shouldHandleEmptyDb() {
        ModelRouter r = newRouter(List.of(), List.of());
        assertThat(r.findEnabled()).isEmpty();
        assertThat(r.globalModelIds()).isEmpty();
        assertThat(r.privateOwnerCount()).isZero();
    }

    // ============== resolveById 三层校验 ==============

    @Nested
    @DisplayName("resolveById 三层校验")
    class ResolveById {

        @Test
        @DisplayName("GLOBAL model：任意 userId（含 null）放行 → ProviderEndpoint baseUrl+apiKey 透传")
        void shouldPassForGlobalModel() {
            ModelRouter r = newRouter(
                    List.of(newProvider(1L, "openai", "gpt-4o-mini", 60000)),
                    List.of(newGlobalModel(10L, "gpt-4o-mini", "openai", ModelType.CHAT, 10, true))
            );

            // 任意 userId（包括 null / 999 都不影响 GLOBAL 模型放行）
            ProviderEndpoint ep = r.resolveById(10L, 999L);
            assertThat(ep.getProviderCode()).isEqualTo("openai");
            assertThat(ep.getBaseUrl()).isEqualTo("https://openai.example.com/v1");
            assertThat(ep.getApiKey()).isEqualTo("key-openai");
            assertThat(ep.getModelCode()).isEqualTo("gpt-4o-mini");
            assertThat(ep.getTimeoutMillis()).isEqualTo(60000);
        }

        @Test
        @DisplayName("USER 私有 model + 匹配 userId → 放行")
        void shouldPassForPrivateModelWithOwner() {
            ModelRouter r = newRouter(
                    List.of(newProvider(1L, "openai", "gpt-4o-mini", 60000)),
                    List.of(newPrivateModel(20L, "user-only-1", "openai", ModelType.CHAT, 5, 100L))
            );
            ProviderEndpoint ep = r.resolveById(20L, 100L);
            assertThat(ep.getModelCode()).isEqualTo("user-only-1");
            assertThat(ep.getApiKey()).isEqualTo("key-openai");
        }

        @Test
        @DisplayName("USER 私有 model + 不匹配 userId → AI_CONFIG_MODEL_PRIVATE_FORBIDDEN")
        void shouldForbidPrivateModelCrossUser() {
            ModelRouter r = newRouter(
                    List.of(newProvider(1L, "openai", "gpt-4o-mini", 60000)),
                    List.of(newPrivateModel(20L, "user-only-1", "openai", ModelType.CHAT, 5, 100L))
            );
            // user 200 试图访问 user 100 的私有 model → 4127
            assertThatThrownBy(() -> r.resolveById(20L, 200L))
                    .isInstanceOf(BizException.class)
                    .extracting(e -> ((BizException) e).getCode())
                    .isEqualTo(ResultCode.AI_CONFIG_MODEL_PRIVATE_FORBIDDEN.getCode());
        }

        @Test
        @DisplayName("USER 私有 model + null userId → 4127（拒绝匿名访问）")
        void shouldForbidPrivateModelWithNullUserId() {
            ModelRouter r = newRouter(
                    List.of(newProvider(1L, "openai", "gpt-4o-mini", 60000)),
                    List.of(newPrivateModel(20L, "user-only-1", "openai", ModelType.CHAT, 5, 100L))
            );
            assertThatThrownBy(() -> r.resolveById(20L, null))
                    .isInstanceOf(BizException.class)
                    .extracting(e -> ((BizException) e).getCode())
                    .isEqualTo(ResultCode.AI_CONFIG_MODEL_PRIVATE_FORBIDDEN.getCode());
        }

        @Test
        @DisplayName("modelId 不存在 → AI_MODEL_NOT_FOUND")
        void shouldRejectUnknownModelId() {
            ModelRouter r = newRouter(
                    List.of(newProvider(1L, "openai", "gpt-4o-mini", 60000)),
                    List.of(newGlobalModel(10L, "gpt-4o-mini", "openai", ModelType.CHAT, 10, true))
            );
            assertThatThrownBy(() -> r.resolveById(999L, 0L))
                    .isInstanceOf(BizException.class)
                    .extracting(e -> ((BizException) e).getCode())
                    .isEqualTo(ResultCode.AI_MODEL_NOT_FOUND.getCode());
        }

        @Test
        @DisplayName("model 存在但 Provider 被禁用 → AI_PROVIDER_NOT_FOUND（兜底）")
        void shouldRejectWhenProviderMissing() {
            // 只注册 model，不注册 provider（模拟 provider 被禁用的场景）
            when(providerMapper.selectAllEnabled()).thenReturn(List.of());
            ModelRouter r = new ModelRouter(providerMapper, modelMapper);
            // mockModelMapper 单独注册：
            when(modelMapper.selectAllEnabled()).thenReturn(
                    List.of(newGlobalModel(10L, "gpt-4o-mini", "openai", ModelType.CHAT, 10, true))
            );
            r.init();

            assertThatThrownBy(() -> r.resolveById(10L, 0L))
                    .isInstanceOf(BizException.class)
                    .extracting(e -> ((BizException) e).getCode())
                    .isEqualTo(ResultCode.AI_PROVIDER_NOT_FOUND.getCode());
        }

        @Test
        @DisplayName("resolve(modelCode)（P1 兼容入口）→ 全局 model 可解析")
        void shouldResolveByCodeForGlobal() {
            ModelRouter r = newRouter(
                    List.of(newProvider(1L, "openai", "gpt-4o-mini", 60000)),
                    List.of(newGlobalModel(10L, "gpt-4o-mini", "openai", ModelType.CHAT, 10, true))
            );
            ProviderEndpoint ep = r.resolve("gpt-4o-mini");
            assertThat(ep.getProviderCode()).isEqualTo("openai");
        }

        @Test
        @DisplayName("resolve(modelCode)：未知 model → AI_MODEL_NOT_FOUND")
        void shouldThrowOnUnknownModelCode() {
            ModelRouter r = newRouter(
                    List.of(newProvider(1L, "openai", "gpt-4o-mini", 60000)),
                    List.of(newGlobalModel(10L, "gpt-4o-mini", "openai", ModelType.CHAT, 10, true))
            );
            assertThatThrownBy(() -> r.resolve("gpt-99"))
                    .isInstanceOf(BizException.class);
        }
    }

    // ============== 增量 upsertModel / removeModel ==============

    @Nested
    @DisplayName("增量更新三层索引")
    class IncrementalUpdate {

        @Test
        @DisplayName("upsertModel 新增 GLOBAL model → idIndex + globalModelIdSet 注册")
        void shouldUpsertGlobalModel() {
            ModelRouter r = newRouter(List.of(), List.of());
            assertThat(r.globalModelCount()).isZero();

            AiModelConfigDO newModel = newGlobalModel(10L, "gpt-4o-mini", "openai", ModelType.CHAT, 10, true);
            when(providerMapper.selectAllEnabled()).thenReturn(List.of(newProvider(1L, "openai", "gpt-4o-mini", 60000)));
            r.upsertModel(newModel);

            assertThat(r.findByCode("gpt-4o-mini")).isNotNull();
            assertThat(r.globalModelIds()).containsExactly(10L);
        }

        @Test
        @DisplayName("upsertModel 新增 USER 私有 model → idIndex + userPrivateModelIndex 注册")
        void shouldUpsertPrivateModel() {
            ModelRouter r = newRouter(List.of(), List.of());
            AiModelConfigDO newModel = newPrivateModel(20L, "user-only-1", "openai", ModelType.CHAT, 5, 100L);
            r.upsertModel(newModel);

            assertThat(r.findByCode("user-only-1")).isNotNull();
            assertThat(r.globalModelIds()).isEmpty();
            assertThat(r.privateModelIdsOf(100L)).containsExactly(20L);
            assertThat(r.privateModelIdsOf(999L)).isEmpty();
        }

        @Test
        @DisplayName("removeModel GLOBAL → 三层索引全清")
        void shouldRemoveGlobalModel() {
            ModelRouter r = newRouter(
                    List.of(newProvider(1L, "openai", "gpt-4o-mini", 60000)),
                    List.of(newGlobalModel(10L, "gpt-4o-mini", "openai", ModelType.CHAT, 10, true))
            );
            assertThat(r.globalModelIds()).containsExactly(10L);

            r.removeModel(10L);

            assertThat(r.findByCode("gpt-4o-mini")).isNull();
            assertThat(r.globalModelIds()).isEmpty();
        }

        @Test
        @DisplayName("removeModel USER 私有 → 仅该 owner 的 Set 清理，空 Set 自动释放")
        void shouldRemovePrivateModel() {
            ModelRouter r = newRouter(
                    List.of(newProvider(1L, "openai", "gpt-4o-mini", 60000)),
                    List.of(newPrivateModel(20L, "user-only-1", "openai", ModelType.CHAT, 5, 100L))
            );
            assertThat(r.privateModelIdsOf(100L)).containsExactly(20L);

            r.removeModel(20L);

            assertThat(r.privateModelIdsOf(100L)).isEmpty();
            // Set 为空后 entrySet.removeIf 触发，key 被释放
            assertThat(r.privateOwnerCount()).isZero();
        }

        @Test
        @DisplayName("removeModel id 不存在 → 静默 no-op")
        void shouldIgnoreRemoveOnMissingId() {
            ModelRouter r = newRouter(List.of(), List.of());
            r.removeModel(999L);   // 不抛异常
            assertThat(r.globalModelCount()).isZero();
        }
    }

    // ============== pickDefault / getDefaultModel ==============

    @Test
    @DisplayName("pickDefault(CHAT)：按 priority 升序选第一个启用 model")
    void shouldPickDefaultByPriority() {
        ModelRouter r = newRouter(
                List.of(
                        newProvider(1L, "openai", "gpt-4o-mini", 60000),
                        newProvider(2L, "deepseek", "deepseek-chat", 60000)
                ),
                List.of(
                        newGlobalModel(11L, "deepseek-chat", "deepseek", ModelType.CHAT, 5, true),
                        newGlobalModel(10L, "gpt-4o-mini", "openai", ModelType.CHAT, 10, true)
                )
        );
        assertThat(r.pickDefault(ModelType.CHAT)).isEqualTo("deepseek-chat");
    }

    @Test
    @DisplayName("getDefaultModel：查 DB（is_default=1）→ 返回 model code")
    void shouldGetDefaultFromDb() {
        AiModelConfigDO def = newGlobalModel(99L, "gpt-4o-mini", "openai", ModelType.CHAT, 1, true);
        def.setIsDefault(1);
        when(modelMapper.selectDefaultByType(ModelType.CHAT.name())).thenReturn(def);

        ModelRouter r = new ModelRouter(providerMapper, modelMapper);
        r.init();
        assertThat(r.getDefaultModel()).isEqualTo("gpt-4o-mini");
    }

    @Test
    @DisplayName("getDefaultModel：DB 无默认 → AI_CONFIG_MISSING_DEFAULT_MODEL")
    void shouldThrowWhenNoDefault() {
        when(modelMapper.selectDefaultByType(anyString())).thenReturn(null);
        ModelRouter r = new ModelRouter(providerMapper, modelMapper);
        r.init();
        assertThatThrownBy(r::getDefaultModel)
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getCode())
                .isEqualTo(ResultCode.AI_CONFIG_MISSING_DEFAULT_MODEL.getCode());
    }

    // ============== findEnabled 排序 ==============

    @Test
    @DisplayName("findEnabled：按 priority 升序，禁用 model 过滤")
    void shouldListEnabledSorted() {
        ModelRouter r = newRouter(
                List.of(
                        newProvider(1L, "a", "a-1", 60000),
                        newProvider(2L, "b", "b-1", 60000)
                ),
                List.of(
                        newGlobalModel(10L, "a-1", "a", ModelType.CHAT, 20, true),
                        newGlobalModel(11L, "b-1", "b", ModelType.CHAT, 5, true),
                        newGlobalModel(12L, "a-disabled", "a", ModelType.CHAT, 1, false)
                )
        );
        List<ModelConfig> enabled = r.findEnabled();
        assertThat(enabled).hasSize(2);
        assertThat(enabled.get(0).getCode()).isEqualTo("b-1");
        assertThat(enabled.get(1).getCode()).isEqualTo("a-1");
    }
}