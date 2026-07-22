package com.zzdzz.ai.llm.router;

import com.zzdzz.ai.llm.client.ProviderEndpoint;
import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 模型路由器（Strategy 模式入口）。
 *
 * <p>职责：根据 SkillDefinition / 业务规则 → 选出 ProviderConfig + ModelConfig，
 * 封装为 {@link ProviderEndpoint} 交给 {@code LlmClient}。
 *
 * <p>设计原则：Tell-Don't-Ask（Martin Fowler）——调用方只问"给我 endpoint"，路由细节全部隐藏。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ModelRouter {

    private final AiYamlProperties props;

    /** 启动期构造的查找表：modelCode → ModelConfig。 */
    private final Map<String, ModelConfig> modelIndex = new ConcurrentHashMap<>();

    /** 启动期构造的查找表：providerCode → ProviderConfig。 */
    private final Map<String, ProviderConfig> providerIndex = new ConcurrentHashMap<>();

    /** 启动期构造：ModelType → 优先级最高的 ENABLED 模型列表。 */
    private final Map<ModelType, List<ModelConfig>> modelsByType = new ConcurrentHashMap<>();

    /**
     * 启动期初始化（在 SkillRegistryInitializer 之前）。
     */
    public void init() {
        modelIndex.clear();
        providerIndex.clear();
        modelsByType.clear();

        if (props.getProviders().getList() != null) {
            for (ProviderConfig p : props.getProviders().getList()) {
                providerIndex.put(p.getCode(), p);
            }
        }
        if (props.getModels().getList() != null) {
            for (ModelConfig m : props.getModels().getList()) {
                modelIndex.put(m.getCode(), m);
            }
        }
        // 按 ModelType 分组，按 priority 升序
        for (ModelType t : ModelType.values()) {
            List<ModelConfig> sorted = modelIndex.values().stream()
                    .filter(m -> m.getType() == t)
                    .filter(ModelConfig::isEnabled)
                    .sorted(Comparator.comparingInt(ModelConfig::getPriority))
                    .collect(Collectors.toList());
            modelsByType.put(t, sorted);
        }
        log.info("[ModelRouter] 初始化完成: providers={}, models={}, defaultModel={}",
                providerIndex.size(), modelIndex.size(), props.getModels().getDefaultModel());
    }

    /**
     * 解析为可用的 ProviderEndpoint。
     *
     * @param modelCode 目标模型编码；传 null 时使用默认模型
     * @return ProviderEndpoint（不可变值对象）
     * @throws BizException AI_CONFIG_* 系列错误码
     */
    public ProviderEndpoint resolve(String modelCode) {
        ModelConfig model = resolveModel(modelCode);
        ProviderConfig provider = resolveProvider(model.getProvider());
        if (!provider.getCode().equals(model.getProvider())) {
            throw new BizException(ResultCode.AI_CONFIG_MODEL_NOT_FOUND,
                    "模型 " + model.getCode() + " 关联 provider " + model.getProvider() + " 未配置");
        }
        return ProviderEndpoint.builder()
                .providerCode(provider.getCode())
                .baseUrl(provider.getBaseUrl())
                .apiKey(provider.getApiKey())
                .modelCode(model.getCode())
                .timeoutMillis(provider.getTimeoutMillis())
                .build();
    }

    /** 返回该 type 下优先级最高的可用模型代码（用于 fallback）。 */
    public String pickDefault(ModelType type) {
        List<ModelConfig> list = modelsByType.getOrDefault(type, List.of());
        if (list.isEmpty()) {
            return null;
        }
        return list.get(0).getCode();
    }

    /** 取全局默认模型。 */
    public String getDefaultModel() {
        String def = props.getModels().getDefaultModel();
        if (def == null || def.isBlank()) {
            throw new BizException(ResultCode.AI_CONFIG_MISSING_DEFAULT_MODEL,
                    "ai.models.default 未配置");
        }
        return def;
    }

    /**
     * 返回所有 ENABLED 模型（按优先级升序），用于 Admin 后台展示。
     */
    public List<ModelConfig> findEnabled() {
        return modelIndex.values().stream()
                .filter(ModelConfig::isEnabled)
                .sorted(Comparator.comparingInt(ModelConfig::getPriority))
                .collect(Collectors.toList());
    }

    /**
     * 按 modelCode 取模型配置（不存在时返回 null，不抛异常）。
     */
    public ModelConfig findByCode(String modelCode) {
        return modelIndex.get(modelCode);
    }

    // ─────────────────────────────────────────────────────────────
    // 内部
    // ─────────────────────────────────────────────────────────────

    private ModelConfig resolveModel(String modelCode) {
        String code = (modelCode == null || modelCode.isBlank())
                ? getDefaultModel()
                : modelCode;
        ModelConfig m = modelIndex.get(code);
        if (m == null) {
            throw new BizException(ResultCode.AI_CONFIG_MODEL_NOT_FOUND,
                    "模型不存在: " + code);
        }
        if (!m.isEnabled()) {
            throw new BizException(ResultCode.AI_CONFIG_MODEL_DISABLED,
                    "模型已停用: " + code);
        }
        return m;
    }

    private ProviderConfig resolveProvider(String providerCode) {
        ProviderConfig p = providerIndex.get(providerCode);
        if (p == null) {
            throw new BizException(ResultCode.AI_CONFIG_MODEL_NOT_FOUND,
                    "Provider 未配置: " + providerCode);
        }
        if (p.getApiKey() == null || p.getApiKey().isBlank()) {
            throw new BizException(ResultCode.AI_LLM_AUTH_FAILED,
                    "Provider " + providerCode + " 缺 apiKey");
        }
        return p;
    }
}
