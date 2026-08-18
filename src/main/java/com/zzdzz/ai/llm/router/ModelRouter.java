package com.zzdzz.ai.llm.router;

import com.zzdzz.ai.persistence.entity.AiModelConfigDO;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
import com.zzdzz.ai.persistence.mapper.AiModelConfigMapper;
import com.zzdzz.ai.persistence.mapper.AiProviderConfigMapper;
import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.common.ModelScope;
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
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListSet;
import java.util.stream.Collectors;

/**
 * LLM Model 路由：DB → in-memory index，启动期全量加载，运行时按 modelId / userId 解析。
 *
 * <p>P2-now（2026-07-26）扩展：除原有 {@code modelIndex / providerIndex / modelsByType} 外，
 * 增加三层用户级隔离索引：
 * <ul>
 *   <li>{@code idIndex}：所有有效 model 的 id → config 主索引（运行时路由唯一入口）</li>
 *   <li>{@code userPrivateModelIndex}：userId → 私有 modelId 集合（用户私有 model 隔离）</li>
 *   <li>{@code globalModelIdSet}：所有 GLOBAL modelId 集合（无需遍历）</li>
 * </ul>
 *
 * <p>热重载：CRUD 端点改 DB 后调用 {@link #upsertModel} / {@link #removeModel} 增量更新索引；
 * 旧的 {@code rebuild()} 仅在 admin 端"全量 reload"按钮下使用。
 *
 * <p>数据流：
 * <pre>
 *   init() → mapper.selectAllEnabled() 全量加载
 *          → 三个索引：idIndex / userPrivateModelIndex / globalModelIdSet
 *          → providerIndex / modelIndex / modelsByType（兼容 P1 resolve(modelCode)）
 *   CRUD  → upsertModel/removeModel 增量更新上述索引
 *   路由  → resolveById(modelId, userId) 三层校验 → ProviderEndpoint
 * </pre>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ModelRouter {

    private final AiProviderConfigMapper providerMapper;
    private final AiModelConfigMapper modelMapper;

    // ──────── 原有 P1 索引（保留 resolve(modelCode) 兼容）────────
    private final Map<String, ModelConfig> modelIndex = new ConcurrentHashMap<>();
    private final Map<String, ProviderConfig> providerIndex = new ConcurrentHashMap<>();
    private final Map<ModelType, List<ModelConfig>> modelsByType = new EnumMap<>(ModelType.class);

    // ──────── P2-now 用户级隔离索引（2026-07-26 新增）────────
    /** 主索引：所有有效 model 的 id → 内存快照（运行时路由唯一入口）。 */
    private final Map<Long, ModelConfig> idIndex = new ConcurrentHashMap<>();

    /** 用户私有索引：userId → 私有 modelId 集合（按用户隔离，仅存 id 不存 VO）。 */
    private final Map<Long, Set<Long>> userPrivateModelIndex = new ConcurrentHashMap<>();

    /** 全局 modelId 集合（缓存所有 GLOBAL modelId，无需遍历全量数据）。 */
    private final Set<Long> globalModelIdSet = new ConcurrentSkipListSet<>();

    /**
     * 启动期初始化。失败-软化：DB 异常或数据为空都打 WARN，不阻断应用启动。
     * <p>业务侧调 LLM 时若发现 provider/model 缺失再抛 BizException(4120/4124)。
     */
    @PostConstruct
    public void init() {
        try {
            rebuild();
            log.info("[ModelRouter] DB 初始化完成: providers={}, models={}, globalModels={}, privateOwners={}",
                    providerIndex.size(), modelIndex.size(), globalModelIdSet.size(), userPrivateModelIndex.size());
        } catch (Exception e) {
            log.error("[ModelRouter] DB 初始化失败，进入空索引态（业务调用时会 4120/4124 报错）", e);
        }
    }

    /** 重建所有索引（供热重载场景调用，admin 端"全量 reload"按钮触发）。 */
    public synchronized void rebuild() {
        modelIndex.clear();
        providerIndex.clear();
        modelsByType.clear();
        idIndex.clear();
        userPrivateModelIndex.clear();
        globalModelIdSet.clear();

        for (AiProviderConfigDO p : providerMapper.selectAllEnabled()) {
            // [2026-08-19 修复] 同 provider_code 存在多条（GLOBAL + USER 私有）时，
            // 必须保证 GLOBAL（scope_type=0）优先，USER 私有配置不得覆盖全局配置。
            // 背景：DB 中 GLOBAL minimax(base_url=/v1) 与 USER minimax(base_url=anthropic
            //       误配) 并存，SQL 按 scope_type ASC 加载 → USER 后写覆盖 GLOBAL →
            //       所有引用 minimax 的 model 请求 .../anthropic/chat/completions → 404。
            if (p.getScopeType() != null && ModelScope.USER.getCode() == p.getScopeType()) {
                // USER 私有：仅当该 code 尚无任何记录时才登记（GLOBAL 已存在则让位）
                providerIndex.putIfAbsent(p.getProviderCode(), toProviderConfig(p));
            } else {
                // GLOBAL / 未知 scope：始终覆盖（全局配置优先）
                providerIndex.put(p.getProviderCode(), toProviderConfig(p));
            }
        }

        for (AiModelConfigDO m : modelMapper.selectAllEnabled()) {
            ModelConfig cfg = toModelConfig(m);
            modelIndex.put(m.getModelCode(), cfg);
            idIndex.put(m.getId(), cfg);
            ModelScope scope = ModelScope.fromCode(m.getScopeType());
            if (scope == ModelScope.GLOBAL) {
                globalModelIdSet.add(m.getId());
            } else {
                userPrivateModelIndex
                        .computeIfAbsent(m.getOwnerUserId() == null ? 0L : m.getOwnerUserId(),
                                k -> ConcurrentHashMap.newKeySet())
                        .add(m.getId());
            }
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

    // ============ 增量更新 API（P2-now CRUD 端点用）============

    /**
     * 单条 upsert：DB 写入后调用本方法更新内存索引。
     * <p>不做 DB 写——调用方负责事务一致性。
     *
     * @param model 已包含 DB 完整字段（含 id / scopeType / ownerUserId / status）
     */
    public synchronized void upsertModel(AiModelConfigDO model) {
        if (model == null || model.getId() == null) {
            throw new IllegalArgumentException("upsertModel 要求 model.id 非空");
        }
        // 1) 取出旧值（如果有），若 scope/owner 变化则从旧维度索引移除
        ModelConfig oldCfg = idIndex.get(model.getId());
        Long oldId = model.getId();
        ModelScope oldScope = oldCfg == null ? null : inferScopeFromOldConfig(oldCfg, oldId);

        ModelConfig cfg = toModelConfig(model);
        modelIndex.put(model.getModelCode(), cfg);
        idIndex.put(oldId, cfg);

        // 2) 新维度索引注册
        ModelScope newScope = ModelScope.fromCode(model.getScopeType());
        if (newScope == ModelScope.GLOBAL) {
            globalModelIdSet.add(oldId);
            // 若是 USER → GLOBAL 迁移，从私有索引移除
            if (oldScope == ModelScope.USER) {
                Long oldOwner = findOwnerByModelIdInOldState(oldId);
                if (oldOwner != null) {
                    removeFromUserPrivateIndex(oldOwner, oldId);
                }
            }
        } else {
            Long owner = model.getOwnerUserId() == null ? 0L : model.getOwnerUserId();
            userPrivateModelIndex
                    .computeIfAbsent(owner, k -> ConcurrentHashMap.newKeySet())
                    .add(oldId);
            // 若是 GLOBAL → USER 迁移，从 globalModelIdSet 移除
            if (oldScope == ModelScope.GLOBAL) {
                globalModelIdSet.remove(oldId);
            }
        }

        // 3) modelsByType 重建（涉及 priority 变化）
        for (ModelType t : ModelType.values()) {
            List<ModelConfig> sorted = idIndex.values().stream()
                    .filter(c -> c.getType() == t)
                    .filter(ModelConfig::isEnabled)
                    .sorted(Comparator.comparingInt(ModelConfig::getPriority))
                    .collect(Collectors.toList());
            modelsByType.put(t, sorted);
        }
        log.debug("[ModelRouter] upsertModel id={} scope={} owner={} ok",
                model.getId(), newScope, model.getOwnerUserId());
    }

    /** 单条 remove（软删除后调用）。 */
    public synchronized void removeModel(Long modelId) {
        if (modelId == null) {
            return;
        }
        ModelConfig cfg = idIndex.remove(modelId);
        if (cfg == null) {
            return;
        }
        modelIndex.remove(cfg.getCode(), cfg);
        globalModelIdSet.remove(modelId);
        // 用户私有索引移除（遍历一次 Map 找到持有方）
        userPrivateModelIndex.forEach((owner, ids) -> {
            if (ids.remove(modelId)) {
                // Set 为空则释放 key
            }
        });
        userPrivateModelIndex.entrySet().removeIf(e -> e.getValue().isEmpty());

        // 重建 modelsByType
        for (ModelType t : ModelType.values()) {
            List<ModelConfig> sorted = idIndex.values().stream()
                    .filter(c -> c.getType() == t)
                    .filter(ModelConfig::isEnabled)
                    .sorted(Comparator.comparingInt(ModelConfig::getPriority))
                    .collect(Collectors.toList());
            modelsByType.put(t, sorted);
        }
        log.debug("[ModelRouter] removeModel id={} ok", modelId);
    }

    /**
     * 单条 Provider upsert（P2-now 暂未做 Provider 增量更新，保留入口）。
     * <p>当前使用方式：CRUD 后调用 {@link #rebuild()} 全量重建；后续可优化为增量。
     */
    public void upsertProvider(AiProviderConfigDO provider) {
        // 简单实现：触发重建
        rebuild();
    }

    /** 辅助：根据旧 cfg + id 反查 scope（仅在 upsertModel 内部用，避免引入第二份元数据）。 */
    private ModelScope inferScopeFromOldConfig(ModelConfig cfg, Long modelId) {
        if (globalModelIdSet.contains(modelId)) {
            return ModelScope.GLOBAL;
        }
        for (Set<Long> ids : userPrivateModelIndex.values()) {
            if (ids.contains(modelId)) {
                return ModelScope.USER;
            }
        }
        return null;
    }

    /** 辅助：从 userPrivateModelIndex 中找 modelId 的归属 owner。 */
    private Long findOwnerByModelIdInOldState(Long modelId) {
        for (Map.Entry<Long, Set<Long>> e : userPrivateModelIndex.entrySet()) {
            if (e.getValue().contains(modelId)) {
                return e.getKey();
            }
        }
        return null;
    }

    private void removeFromUserPrivateIndex(Long owner, Long modelId) {
        Set<Long> ids = userPrivateModelIndex.get(owner);
        if (ids != null) {
            ids.remove(modelId);
            if (ids.isEmpty()) {
                userPrivateModelIndex.remove(owner);
            }
        }
    }

    // ============ 查询 API（运行时只读）============

    /**
     * 按 modelId + userId 解析出 provider + endpoint（推荐入口，P2-now 默认）。
     *
     * <p>三层校验：
     * <ol>
     *   <li>modelId 是否存在 + 未禁用</li>
     *   <li>GLOBAL：所有用户可调；USER：owner_user_id 必须等于传入 userId</li>
     *   <li>所属 Provider 必须存在且未禁用</li>
     * </ol>
     *
     * @param modelId 目标 Model 主键（避免 code 在 GLOBAL/USER 间冲突）
     * @param userId  当前登录用户 ID（admin 调用时传 0 即可，仅 GLOBAL 路由可放行）
     */
    public ProviderEndpoint resolveById(Long modelId, Long userId) {
        if (modelId == null) {
            throw new BizException(ResultCode.AI_MODEL_NOT_FOUND, "modelId 不能为空");
        }
        ModelConfig model = idIndex.get(modelId);
        if (model == null) {
            // [2026-08-19 自愈] 内存未命中：DB 可能被 SQL 直改（新增/改名），rebuild 一次再查。
            // 背景：运维直接 UPDATE ai_model_config 不走 Service 层，内存索引不会联动刷新。
            log.info("[ModelRouter] resolveById 内存未命中，触发自愈 rebuild 后重查: id={}", modelId);
            rebuild();
            model = idIndex.get(modelId);
            if (model == null) {
                throw new BizException(ResultCode.AI_MODEL_NOT_FOUND, "Model 不存在或已禁用: id=" + modelId);
            }
        } else {
            // [2026-08-19 自愈] 内存命中但 DB 已被 SQL 直改（典型：model_code 改名）→ 实时比对，不一致则 rebuild。
            // 背景：进程启动后 SQL 直改 DB（如 minimax → MiniMax-Text-01），内存快照过期 →
            //       请求体透传旧 model 名 → 上游 400 unknown model。
            AiModelConfigDO latest = modelMapper.selectById(modelId);
            if (latest != null) {
                boolean codeChanged = !latest.getModelCode().equals(model.getCode());
                boolean disabledInDb = latest.getStatus() == null
                        || latest.getStatus() != AiConstants.MODEL_STATUS_ENABLED_NUMERIC;
                if (codeChanged || disabledInDb) {
                    log.warn("[ModelRouter] DB 与内存不一致，触发自愈 rebuild: id={} memCode={} dbCode={} dbStatus={}",
                            modelId, model.getCode(), latest.getModelCode(), latest.getStatus());
                    rebuild();
                    model = idIndex.get(modelId);
                    if (model == null) {
                        throw new BizException(ResultCode.AI_MODEL_NOT_FOUND,
                                "Model 不存在或已禁用: id=" + modelId);
                    }
                }
            }
        }

        // 校验 scope
        boolean isGlobal = globalModelIdSet.contains(modelId);
        if (!isGlobal) {
            // USER 私有：必须 owner 匹配
            Long owner = findOwnerByModelIdInOldState(modelId);
            if (owner == null || userId == null || !owner.equals(userId)) {
                throw new BizException(ResultCode.AI_CONFIG_MODEL_PRIVATE_FORBIDDEN,
                        "无权访问该用户私有 Model: id=" + modelId);
            }
        }

        ProviderConfig provider = providerIndex.get(model.getProvider());
        if (provider == null) {
            throw new BizException(ResultCode.AI_PROVIDER_NOT_FOUND,
                    "Provider 不存在或未启用: " + model.getProvider()
                            + "（被 Model " + model.getCode() + " 引用）");
        }
        return ProviderEndpoint.builder()
                .providerCode(provider.getCode())
                .baseUrl(provider.getBaseUrl())
                .apiKey(provider.getApiKey())
                .modelCode(model.getCode())
                .timeoutMillis(provider.getTimeoutMillis())
                .build();
    }

    /**
     * 按 modelCode 解析（P1 兼容入口，P2-now 仍保留）。
     * <p>仅用于全局 model；USER 私有 model 必须用 {@link #resolveById(Long, Long)}。
     */
    public ProviderEndpoint resolve(String modelCode) {
        ModelConfig model = findByCode(modelCode);
        if (model == null) {
            // [2026-08-19 自愈] 内存未命中：DB 可能被 SQL 直改（model_code 改名），rebuild 一次再查。
            // 典型场景：getDefaultModel() 实时查 DB 返回新 code，而内存 modelIndex 还是旧 code。
            log.info("[ModelRouter] resolve 内存未命中，触发自愈 rebuild 后重查: code={}", modelCode);
            rebuild();
            model = findByCode(modelCode);
            if (model == null) {
                throw new BizException(ResultCode.AI_MODEL_NOT_FOUND,
                        "Model 不存在或未启用: " + modelCode);
            }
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
        AiModelConfigDO defaultModel = modelMapper.selectDefaultByType(ModelType.CHAT.name());
        if (defaultModel == null) {
            throw new BizException(
                    ResultCode.AI_CONFIG_MISSING_DEFAULT_MODEL,
                    "默认 CHAT 模型未配置（ai_model_config.is_default=1 行缺失）");
        }
        return defaultModel.getModelCode();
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

    // ============ 运行时观察（admin 调试用）============

    public int globalModelCount() {
        return globalModelIdSet.size();
    }

    public int privateOwnerCount() {
        return userPrivateModelIndex.size();
    }

    public Set<Long> globalModelIds() {
        return Set.copyOf(globalModelIdSet);
    }

    public Set<Long> privateModelIdsOf(Long ownerUserId) {
        return Optional.ofNullable(userPrivateModelIndex.get(ownerUserId))
                .map(Set::copyOf)
                .orElseGet(Set::of);
    }
}