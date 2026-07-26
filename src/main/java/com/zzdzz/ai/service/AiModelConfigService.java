package com.zzdzz.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.ai.api.form.AiModelFormReq;
import com.zzdzz.ai.api.vo.AiModelVO;
import com.zzdzz.ai.common.ModelScope;
import com.zzdzz.ai.internal.util.JsonHelper;
import com.zzdzz.ai.llm.router.ModelRouter;
import com.zzdzz.ai.persistence.entity.AiModelConfigDO;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
import com.zzdzz.ai.persistence.mapper.AiModelConfigMapper;
import com.zzdzz.ai.persistence.mapper.AiProviderConfigMapper;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Model 配置 Service（CRUD + 软删除 + ModelRouter 联动 + 用户级隔离）。
 *
 * <p>P2-now（2026-07-26）扩展：
 * <ul>
 *   <li>支持全局（GLOBAL/owner=0）与用户私有（USER/owner=userId）两套隔离数据</li>
 *   <li>Admin CRUD 强制只写 GLOBAL；Client CRUD 强制只写 USER</li>
 *   <li>写入/删除后调用 {@link ModelRouter#upsertModel} / {@link ModelRouter#removeModel} 增量同步内存索引</li>
 *   <li>校验 Model.providerCode 必须在可见 Provider 列表内（防绑定他人私有 Provider）</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiModelConfigService {

    private final AiModelConfigMapper modelMapper;
    private final AiProviderConfigMapper providerMapper;
    private final ModelRouter modelRouter;
    private final JsonHelper jsonHelper;

    /** ModelRouter 启动期调用：全量启用 Model。 */
    public List<AiModelConfigDO> listEnabled() {
        return modelMapper.selectAllEnabled();
    }

    /** 默认 Model（仅查 GLOBAL/owner=0）。 */
    public Optional<AiModelConfigDO> findDefaultByType(String modelType) {
        return Optional.ofNullable(modelMapper.selectDefaultByType(modelType));
    }

    /** 任意 scope 下按 code 找（ModelRouter 启动期校验用，慎用）。 */
    public boolean checkExistsByCode(String modelCode) {
        if (modelCode == null || modelCode.isBlank()) {
            return false;
        }
        LambdaQueryWrapper<AiModelConfigDO> q = new LambdaQueryWrapper<>();
        q.eq(AiModelConfigDO::getModelCode, modelCode)
                .eq(AiModelConfigDO::getDeleted, 0);
        return modelMapper.selectCount(q) > 0;
    }

    // ============ Admin 端：管理全局 Model ============

    /** Admin：分页查全局 Model（owner=0，仅 GLOBAL）。 */
    public Page<AiModelVO> pageGlobal(String keyword, int pageNum, int pageSize) {
        Page<AiModelConfigDO> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<AiModelConfigDO> q = new LambdaQueryWrapper<>();
        q.eq(AiModelConfigDO::getScopeType, ModelScope.GLOBAL.getCode())
                .eq(AiModelConfigDO::getOwnerUserId, 0L)
                .eq(AiModelConfigDO::getDeleted, 0)
                .orderByAsc(AiModelConfigDO::getPriority)
                .orderByDesc(AiModelConfigDO::getUpdateTime);
        if (keyword != null && !keyword.isBlank()) {
            q.and(w -> w.like(AiModelConfigDO::getModelCode, keyword)
                    .or().like(AiModelConfigDO::getModelName, keyword));
        }
        Page<AiModelConfigDO> result = modelMapper.selectPage(page, q);
        Page<AiModelVO> voPage = new Page<>(result.getCurrent(), result.getSize(), result.getTotal());
        voPage.setRecords(result.getRecords().stream().map(this::toVO).toList());
        return voPage;
    }

    /** Admin：创建全局 Model。 */
    @Transactional
    public Long createGlobal(AiModelFormReq req, String operator) {
        requireValidProviderForAdmin(req.getProviderCode());
        Optional<AiModelConfigDO> exist = modelMapper.selectByScopeAndOwner(
                ModelScope.GLOBAL.getCode(), 0L, req.getModelCode());
        if (exist.isPresent()) {
            throw new BizException(ResultCode.AI_MODEL_DUPLICATE_CODE,
                    "Model code 已存在: " + req.getModelCode());
        }
        AiModelConfigDO d = new AiModelConfigDO();
        applyToDO(d, req);
        d.setScopeType(ModelScope.GLOBAL.getCode());
        d.setOwnerUserId(0L);
        modelMapper.insert(d);
        modelRouter.upsertModel(d);
        log.info("[AiModel] admin 创建全局 model: code={} operator={}", req.getModelCode(), operator);
        return d.getId();
    }

    /** Admin：更新全局 Model。 */
    @Transactional
    public boolean updateGlobal(String modelCode, AiModelFormReq req, String operator) {
        Optional<AiModelConfigDO> opt = modelMapper.selectByScopeAndOwner(
                ModelScope.GLOBAL.getCode(), 0L, modelCode);
        if (opt.isEmpty()) {
            throw new BizException(ResultCode.AI_MODEL_NOT_FOUND,
                    "Model 不存在: " + modelCode);
        }
        requireValidProviderForAdmin(req.getProviderCode());
        AiModelConfigDO d = opt.get();
        applyToDO(d, req);
        boolean ok = modelMapper.updateById(d) > 0;
        if (ok) {
            modelRouter.upsertModel(d);
            log.info("[AiModel] admin 更新全局 model: code={} operator={}", modelCode, operator);
        }
        return ok;
    }

    /** Admin：删除全局 Model（软删除）。 */
    @Transactional
    public boolean deleteGlobal(String modelCode, String operator) {
        Optional<AiModelConfigDO> opt = modelMapper.selectByScopeAndOwner(
                ModelScope.GLOBAL.getCode(), 0L, modelCode);
        if (opt.isEmpty()) {
            throw new BizException(ResultCode.AI_MODEL_NOT_FOUND,
                    "Model 不存在: " + modelCode);
        }
        AiModelConfigDO d = opt.get();
        // deleted 是 BaseAuditEntity 的 public final 字段，不能 set。
        // 改用 deleteById —— @TableLogic 会自动转 UPDATE ... SET deleted=1 WHERE deleted=0
        boolean ok = modelMapper.deleteById(d.getId()) > 0;
        if (ok) {
            modelRouter.removeModel(d.getId());
            log.info("[AiModel] admin 软删除全局 model: code={} operator={}", modelCode, operator);
        }
        return ok;
    }

    /** Admin：状态切换。 */
    @Transactional
    public boolean updateStatus(String modelCode, Integer status, String operator) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException(ResultCode.BAD_REQUEST, "status 取值非法");
        }
        Optional<AiModelConfigDO> opt = modelMapper.selectByScopeAndOwner(
                ModelScope.GLOBAL.getCode(), 0L, modelCode);
        if (opt.isEmpty()) {
            throw new BizException(ResultCode.AI_MODEL_NOT_FOUND,
                    "Model 不存在: " + modelCode);
        }
        AiModelConfigDO d = opt.get();
        d.setStatus(status);
        boolean ok = modelMapper.updateById(d) > 0;
        if (ok) {
            modelRouter.upsertModel(d);
            log.info("[AiModel] admin 更新状态: code={} status={} operator={}",
                    modelCode, status, operator);
        }
        return ok;
    }

    // ============ Client 端：管理私有 Model ============

    /** Client：列出"全局 + 本人私有"可见 Model（仅 enabled=1）。 */
    public List<AiModelVO> listVisibleForUser(Long ownerUserId) {
        return modelMapper.selectVisibleToUser(ownerUserId).stream()
                .map(this::toVO)
                .toList();
    }

    /** Client：创建私有 Model。 */
    @Transactional
    public Long createPrivate(AiModelFormReq req, Long currentUserId) {
        if (currentUserId == null || currentUserId <= 0) {
            throw new BizException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        requireValidProviderForUser(req.getProviderCode(), currentUserId);

        Optional<AiModelConfigDO> exist = modelMapper.selectByScopeAndOwner(
                ModelScope.USER.getCode(), currentUserId, req.getModelCode());
        if (exist.isPresent()) {
            throw new BizException(ResultCode.AI_MODEL_DUPLICATE_CODE,
                    "你已创建同名 Model: " + req.getModelCode());
        }

        AiModelConfigDO d = new AiModelConfigDO();
        applyToDO(d, req);
        d.setScopeType(ModelScope.USER.getCode());
        d.setOwnerUserId(currentUserId);
        // 私有 Model 不允许 is_default=1（默认 Model 仅限全局）
        d.setIsDefault(0);
        modelMapper.insert(d);
        modelRouter.upsertModel(d);
        log.info("[AiModel] client 创建私有 model: code={} owner={}",
                req.getModelCode(), currentUserId);
        return d.getId();
    }

    /** Client：更新私有 Model。 */
    @Transactional
    public boolean updatePrivate(String modelCode, AiModelFormReq req, Long currentUserId) {
        if (currentUserId == null || currentUserId <= 0) {
            throw new BizException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        Optional<AiModelConfigDO> opt = modelMapper.selectByScopeAndOwner(
                ModelScope.USER.getCode(), currentUserId, modelCode);
        if (opt.isEmpty()) {
            throw new BizException(ResultCode.AI_CONFIG_MODEL_PRIVATE_FORBIDDEN,
                    "无权访问该 Model 或不存在: " + modelCode);
        }
        requireValidProviderForUser(req.getProviderCode(), currentUserId);
        AiModelConfigDO d = opt.get();
        applyToDO(d, req);
        // 私有 Model 强制 is_default=0
        d.setIsDefault(0);
        boolean ok = modelMapper.updateById(d) > 0;
        if (ok) {
            modelRouter.upsertModel(d);
            log.info("[AiModel] client 更新私有 model: code={} owner={}",
                    modelCode, currentUserId);
        }
        return ok;
    }

    /** Client：删除私有 Model。 */
    @Transactional
    public boolean deletePrivate(String modelCode, Long currentUserId) {
        if (currentUserId == null || currentUserId <= 0) {
            throw new BizException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        Optional<AiModelConfigDO> opt = modelMapper.selectByScopeAndOwner(
                ModelScope.USER.getCode(), currentUserId, modelCode);
        if (opt.isEmpty()) {
            throw new BizException(ResultCode.AI_CONFIG_MODEL_PRIVATE_FORBIDDEN,
                    "无权访问该 Model 或不存在: " + modelCode);
        }
        AiModelConfigDO d = opt.get();
        boolean ok = modelMapper.deleteById(d.getId()) > 0;
        if (ok) {
            modelRouter.removeModel(d.getId());
            log.info("[AiModel] client 软删除私有 model: code={} owner={}",
                    modelCode, currentUserId);
        }
        return ok;
    }

    // ============ 通用：连通性测试入口（admin/client 都调） ============

    /** 取一份 Model DO（已校验可见性），连通性测试 Service 用。 */
    public AiModelConfigDO findForConnectivity(Long modelId, Long currentUserId, boolean isAdmin) {
        AiModelConfigDO d = modelMapper.selectById(modelId);
        if (d == null || d.getDeleted() != 0) {
            throw new BizException(ResultCode.AI_MODEL_NOT_FOUND, "Model 不存在: id=" + modelId);
        }
        ModelScope scope = ModelScope.fromCode(d.getScopeType());
        if (scope == ModelScope.GLOBAL) {
            // 全局 Model：仅 admin 可发起连通测试（避免客户端用户消耗 admin 配额）
            if (!isAdmin) {
                throw new BizException(ResultCode.AI_CONFIG_MODEL_PRIVATE_FORBIDDEN,
                        "client 用户无权对全局 Model 发起连通性测试");
            }
            return d;
        }
        // 私有 Model：必须 owner 匹配
        if (d.getOwnerUserId() == null || !d.getOwnerUserId().equals(currentUserId)) {
            throw new BizException(ResultCode.AI_CONFIG_MODEL_PRIVATE_FORBIDDEN,
                    "无权访问该私有 Model: id=" + modelId);
        }
        return d;
    }

    /** 取 Provider DO（按 providerCode + 可见性校验）。 */
    public AiProviderConfigDO findProviderForConnectivity(String providerCode, Long currentUserId, boolean isAdmin) {
        if (providerCode == null || providerCode.isBlank()) {
            throw new BizException(ResultCode.AI_PROVIDER_NOT_FOUND, "Provider code 不能为空");
        }
        Optional<AiProviderConfigDO> opt;
        if (isAdmin) {
            // admin：仅 GLOBAL（与 createGlobal 对称）
            opt = providerMapper.selectByScopeAndOwner(
                    ModelScope.GLOBAL.getCode(), 0L, providerCode);
            if (opt.isEmpty()) {
                throw new BizException(ResultCode.AI_PROVIDER_NOT_FOUND,
                        "全局 Provider 不存在: " + providerCode);
            }
        } else {
            // client：可见 Provider = GLOBAL ∪ OWN-USER。
            // 必须与 requireValidProviderForUser 一致——client Model 引用 admin 全局 Provider 是被允许的，
            // 否则就会出现"创建 Model 通过 → 测连通失败"的口径不一致。
            // 修正 solve-days 2026-07-27 day1 复盘:曾错误限制为 strict OWN-USER,导致 client 无法用 admin 共享的全局 Provider。
            List<AiProviderConfigDO> visible = providerMapper.selectVisibleToUser(currentUserId);
            opt = visible.stream()
                    .filter(p -> providerCode.equals(p.getProviderCode()))
                    .findFirst();
            if (opt.isEmpty()) {
                throw new BizException(ResultCode.AI_PROVIDER_NOT_FOUND,
                        "Provider 不可见: " + providerCode);
            }
        }
        AiProviderConfigDO p = opt.get();
        if (p.getDeleted() != 0) {
            throw new BizException(ResultCode.AI_PROVIDER_NOT_FOUND, "Provider 已删除: " + providerCode);
        }
        return p;
    }

    // ============ 内部辅助 ============

    /** FormReq 字段拷贝到 DO（不含 scope/owner/is_default，由调用方决定）。 */
    private void applyToDO(AiModelConfigDO d, AiModelFormReq req) {
        d.setModelCode(req.getModelCode());
        d.setModelName(req.getModelName());
        d.setProviderCode(req.getProviderCode());
        d.setModelType(req.getModelType());
        d.setMaxTokens(req.getMaxTokens() == null ? 4096 : req.getMaxTokens());
        d.setPriority(req.getPriority() == null ? 100 : req.getPriority());
        d.setExtraParams(req.getExtraParams() == null ? null
                : jsonHelper.toJson(req.getExtraParams()));
        d.setStatus(req.getStatus() == null ? 1 : req.getStatus());
        d.setIsDefault(req.getIsDefault() == null ? 0
                : (Boolean.TRUE.equals(req.getIsDefault()) ? 1 : 0));
        d.setRemark(req.getRemark());
    }

    /** Admin：校验 Provider 是全局（GLOBAL/owner=0）且存在。 */
    private void requireValidProviderForAdmin(String providerCode) {
        Optional<AiProviderConfigDO> opt = providerMapper.selectByScopeAndOwner(
                ModelScope.GLOBAL.getCode(), 0L, providerCode);
        if (opt.isEmpty()) {
            throw new BizException(ResultCode.AI_MODEL_PROVIDER_MISMATCH,
                    "Provider 不存在或非全局: " + providerCode);
        }
    }

    /**
     * Client：校验 Provider 在用户可见范围（GLOBAL ∪ OWN-USER）。
     * <p>
     * 业务原则：admin 端新增的 Provider（GLOBAL scope）就是给 client 端用户共享使用的,client 创建
     * USER-scope Model 时可以直接引用这些 admin 全局 Provider。该约束需要与
     * {@link #findProviderForConnectivity} 保持口径一致——后者也允许 client 命中 GLOBAL 可见 Provider,
     * 否则会复现"建出 Model 却测不通"的失败闭环。
     */
    private void requireValidProviderForUser(String providerCode, Long currentUserId) {
        List<AiProviderConfigDO> visible = providerMapper.selectVisibleToUser(currentUserId);
        boolean ok = visible.stream().anyMatch(p -> providerCode.equals(p.getProviderCode()));
        if (!ok) {
            throw new BizException(ResultCode.AI_MODEL_PROVIDER_MISMATCH,
                    "Provider 不可见或无权使用: " + providerCode);
        }
    }

    /** Entity → VO（不直连 Provider 字段，避免循环依赖；前端可单独 GET Provider 看 apiKey）。 */
    public AiModelVO toVO(AiModelConfigDO d) {
        if (d == null) {
            return null;
        }
        return AiModelVO.builder()
                .id(d.getId())
                .modelCode(d.getModelCode())
                .modelName(d.getModelName())
                .providerCode(d.getProviderCode())
                .modelType(d.getModelType())
                .maxTokens(d.getMaxTokens())
                .priority(d.getPriority())
                .extraParams(parseJsonObject(d.getExtraParams()))
                .status(d.getStatus())
                .isDefault(Integer.valueOf(1).equals(d.getIsDefault()))
                .remark(d.getRemark())
                .scopeType(d.getScopeType())
                .ownerUserId(d.getOwnerUserId())
                .createTime(d.getCreateTime())
                .updateTime(d.getUpdateTime())
                .createdBy(d.getCreatedBy() == null ? null : String.valueOf(d.getCreatedBy()))
                .updatedBy(d.getUpdatedBy() == null ? null : String.valueOf(d.getUpdatedBy()))
                .build();
    }

    private java.util.Map<String, Object> parseJsonObject(String json) {
        // jsonHelper.toMap 内部已处理空串/异常,且返回类型为 Map<String,Object> (无 raw type 警告)
        return jsonHelper.toMap(json);
    }
}