package com.zzdzz.ai.llm.router;

import com.zzdzz.ai.persistence.entity.AiModelConfigDO;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
import com.zzdzz.ai.service.AiModelConfigService;
import com.zzdzz.ai.service.AiProviderConfigService;
import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.llm.client.ProviderEndpoint;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * LLM Model 路由：DB → in-memory index，启动期由 SkillRegistryInitializer 触发 init()。
 *
 * <p>P2-now：数据源从 yml 改为 DB（ai_provider_config / ai_model_config）。
 * 启动期 listEnabled() 全量加载；运行时只读内存。
 * <p>热重载：P2-now 不支持；改 DB 后需重启。P2-later 加 @Refresh 或 Admin trigger。
 *
 * <p>数据流：
 * <pre>
 *   init() → providerService.listEnabled() + modelService.listEnabled()
 *          → Entity → ProviderConfig/ModelConfig（值对象）
 *          → 三个索引：modelIndex / providerIndex / modelsByType
 * </pre>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ModelRouter {

    private final AiProviderConfigService providerService;
    private final AiModelConfigService modelService;

    private final Map<String, ModelConfig> modelIndex = new ConcurrentHashMap<>();
    private final Map<String, ProviderConfig> providerIndex = new ConcurrentHashMap<>();
    private final Map<ModelType, List<ModelConfig>> modelsByType = new EnumMap<>(ModelType.class);

    /**
     * 启动期初始化。失败-软化：DB 异常或数据为空都打 WARN，不阻断应用启动。
     * <p>业务侧调 LLM 时若发现 provider/model 缺失再抛 BizException(4120/4124)。
     */
    @PostConstruct
    public void init() {
        try {
            rebuild();
            log.info("[ModelRouter] DB 初始化完成: providers={}, models={}, byType={}",
                    providerIndex.size(), modelIndex.size(), modelsByType.size());
        } catch (Exception e) {
            log.error("[ModelRouter] DB 初始化失败，进入空索引态（业务调用时会 4120/4124 报错）", e);
        }
    }

    /** 重建所有索引（供热重载场景调用，P2-now 仅 init 用）。 */
    public void rebuild() {
        modelIndex.clear();
        providerIndex.clear();
        modelsByType.clear();

        for (AiProviderConfigDO p : providerService.listEnabled()) {
            providerIndex.put(p.getProviderCode(), toProviderConfig(p));
        }

        for (AiModelConfigDO m : modelService.listEnabled()) {
            modelIndex.put(m.getModelCode(), toModelConfig(m));
        }

        for (ModelType t : ModelType.values()) {
            List<ModelConfig> sorted = modelIndex.values().stream()
                    .filter(c -> c.getType() == t)
                    .filter(ModelConfig::isEnabled)
                    .sorted(Comparator.comparingInt(ModelConfig::getPriority))
                    .collect(Collectors.toList());
            modelsByType.put(t, sorted);
        }
    }

    private ProviderConfig toProviderConfig(AiProviderConfigDO p) {
        ProviderConfig c = new ProviderConfig();
        c.setCode(p.getProviderCode());
        c.setBaseUrl(p.getBaseUrl());
        c.setApiKey(p.getApiKey());
        c.setDefaultModel(p.getDefaultModel());
        c.setTimeoutMillis(p.getTimeoutMillis() != null ? p.getTimeoutMillis() : 60_000);
        return c;
    }

    private ModelConfig toModelConfig(AiModelConfigDO m) {
        ModelConfig c = new ModelConfig();
        c.setCode(m.getModelCode());
        c.setProvider(m.getProviderCode());
        try {
            c.setType(ModelType.valueOf(m.getModelType()));
        } catch (Exception e) {
            log.warn("[ModelRouter] 未知 model_type={}，按 CHAT 处理: model={}",
                    m.getModelType(), m.getModelCode());
            c.setType(ModelType.CHAT);
        }
        c.setEnabled(m.getStatus() != null && m.getStatus() == AiConstants.MODEL_STATUS_ENABLED_NUMERIC);
        c.setPriority(m.getPriority() != null ? m.getPriority() : 100);
        c.setMaxTokens(m.getMaxTokens() != null ? m.getMaxTokens() : 4096);
        return c;
    }

    // ============ 查询 API（运行时只读）============

    /** 按 modelCode 解析出 provider + endpoint；找不到抛 4124。 */
    public ProviderEndpoint resolve(String modelCode) {
        ModelConfig model = findByCode(modelCode);
        if (model == null) {
            throw new BizException(ResultCode.AI_MODEL_NOT_FOUND,
                    "Model 不存在或未启用: " + modelCode);
        }
        ProviderConfig provider = providerIndex.get(model.getProvider());
        if (provider == null) {
            throw new BizException(ResultCode.AI_PROVIDER_NOT_FOUND,
                    "Provider 不存在或未启用: " + model.getProvider()
                            + "（被 Model " + modelCode + " 引用）");
        }
        return ProviderEndpoint.builder()
                .providerCode(provider.getCode())
                .baseUrl(provider.getBaseUrl())
                .apiKey(provider.getApiKey())
                .modelCode(model.getCode())
                .timeoutMillis(provider.getTimeoutMillis())
                .build();
    }

    /** 取指定类型的默认 Model code（按 priority 升序的第一个）。找不到抛 4124。 */
    public String pickDefault(ModelType type) {
        List<ModelConfig> list = modelsByType.get(type);
        if (list == null || list.isEmpty()) {
            throw new BizException(ResultCode.AI_MODEL_NOT_FOUND,
                    "该类型无启用 Model: " + type);
        }
        return list.get(0).getCode();
    }

    /**
     * 取全局默认 CHAT Model code（is_default=1）。
     * <p>查 DB（不走内存索引），保证改 DB 后立即生效（不需要 rebuild）。
     */
    public String getDefaultModel() {
        return modelService.findDefaultByType(ModelType.CHAT)
                .map(AiModelConfigDO::getModelCode)
                .orElseThrow(() -> new BizException(
                        ResultCode.AI_CONFIG_MISSING_DEFAULT_MODEL,
                        "默认 CHAT 模型未配置（ai_model_config.is_default=1 行缺失）"));
    }

    /** 列出所有启用的 Model（运行时调试 / Admin 端点用）。 */
    public List<ModelConfig> findEnabled() {
        return modelIndex.values().stream()
                .filter(ModelConfig::isEnabled)
                .sorted(Comparator.comparingInt(ModelConfig::getPriority))
                .collect(Collectors.toList());
    }

    /** 按 code 查 Model（内存索引；找不到返回 null，调用方决定是否抛错）。 */
    public ModelConfig findByCode(String modelCode) {
        if (modelCode == null || modelCode.isBlank()) {
            return null;
        }
        return modelIndex.get(modelCode);
    }
}
