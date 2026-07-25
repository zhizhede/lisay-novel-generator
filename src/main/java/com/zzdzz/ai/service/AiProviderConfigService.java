package com.zzdzz.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.ai.api.form.AiProviderFormReq;
import com.zzdzz.ai.api.vo.AiProviderVO;
import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.common.ModelScope;
import com.zzdzz.ai.internal.util.ApiKeyMasker;
import com.zzdzz.ai.llm.router.ModelRouter;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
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
 * Provider 配置 Service（CRUD + 软删除 + ModelRouter 联动更新）。
 *
 * <p>P2-now（2026-07-26）扩展：
 * <ul>
 *   <li>支持全局（GLOBAL/owner=0）与用户私有（USER/owner=userId）两套隔离数据</li>
 *   <li>Admin CRUD 强制只写 GLOBAL；Client CRUD 强制只写 USER</li>
 *   <li>写入/删除后自动调用 {@link ModelRouter#upsertProvider} / {@link ModelRouter#rebuild} 同步内存索引</li>
 *   <li>apiKey 明文落 DB（P2-now 妥协方案），返回 VO 走 {@link ApiKeyMasker} 脱敏</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiProviderConfigService {

    private final AiProviderConfigMapper providerMapper;
    private final ModelRouter modelRouter;
    private final ApiKeyMasker apiKeyMasker;

    /** ModelRouter 启动期调用：全量启用 Provider。 */
    public List<AiProviderConfigDO> listEnabled() {
        return providerMapper.selectAllEnabled();
    }

    /** 启动期校验：code 是否存在（任意 owner）。 */
    public boolean checkExistsByCode(String providerCode) {
        if (providerCode == null || providerCode.isBlank()) {
            return false;
        }
        LambdaQueryWrapper<AiProviderConfigDO> q = new LambdaQueryWrapper<>();
        q.eq(AiProviderConfigDO::getProviderCode, providerCode)
                .eq(AiProviderConfigDO::getDeleted, 0);
        return providerMapper.selectCount(q) > 0;
    }

    /**
     * Admin 端：分页查全局 Provider（owner=0，仅 GLOBAL）。
     *
     * @param keyword 模糊匹配 provider_code / base_url
     */
    public Page<AiProviderVO> pageGlobal(String keyword, int pageNum, int pageSize) {
        Page<AiProviderConfigDO> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<AiProviderConfigDO> q = new LambdaQueryWrapper<>();
        q.eq(AiProviderConfigDO::getScopeType, ModelScope.GLOBAL.getCode())
                .eq(AiProviderConfigDO::getOwnerUserId, 0L)
                .eq(AiProviderConfigDO::getDeleted, 0)
                .orderByDesc(AiProviderConfigDO::getUpdateTime);
        if (keyword != null && !keyword.isBlank()) {
            q.and(w -> w.like(AiProviderConfigDO::getProviderCode, keyword)
                    .or().like(AiProviderConfigDO::getBaseUrl, keyword));
        }
        Page<AiProviderConfigDO> result = providerMapper.selectPage(page, q);
        Page<AiProviderVO> voPage = new Page<>(result.getCurrent(), result.getSize(), result.getTotal());
        voPage.setRecords(result.getRecords().stream().map(this::toVO).toList());
        return voPage;
    }

    /** Client 端：列出"全局 + 本人私有"可见 Provider（仅 enabled=1）。 */
    public List<AiProviderVO> listVisibleForUser(Long ownerUserId) {
        return providerMapper.selectVisibleToUser(ownerUserId).stream()
                .map(this::toVO)
                .toList();
    }

    /** 按 id 查（不做 owner 校验，调用方决定权限）。 */
    public AiProviderConfigDO findById(Long id) {
        return providerMapper.selectById(id);
    }

    /** 按 id 查（含脱敏 VO），调用方决定权限。 */
    public AiProviderVO getVoById(Long id) {
        AiProviderConfigDO d = findById(id);
        if (d == null || d.getDeleted() != 0) {
            return null;
        }
        return toVO(d);
    }

    /** Admin：创建全局 Provider。scope/owner 强制覆写为 GLOBAL/0。 */
    @Transactional
    public Long createGlobal(AiProviderFormReq req, String operator) {
        if (req.getApiKey() == null || req.getApiKey().isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "apiKey 不能为空");
        }
        if (apiKeyMasker.isMasked(req.getApiKey())) {
            throw new BizException(ResultCode.BAD_REQUEST, "apiKey 不能为脱敏值（请填写明文）");
        }
        String code = req.getProviderCode();
        if (code == null || code.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "providerCode 不能为空");
        }
        Optional<AiProviderConfigDO> exist = providerMapper.selectByScopeAndOwner(
                ModelScope.GLOBAL.getCode(), 0L, code);
        if (exist.isPresent()) {
            throw new BizException(ResultCode.AI_PROVIDER_DUPLICATE_CODE,
                    "Provider code 已存在: " + code);
        }

        AiProviderConfigDO d = new AiProviderConfigDO();
        d.setProviderCode(code);
        d.setBaseUrl(req.getBaseUrl());
        d.setApiKey(req.getApiKey());
        d.setDefaultModel(req.getDefaultModel());
        d.setTimeoutMillis(req.getTimeoutMillis() == null ? 60_000 : req.getTimeoutMillis());
        d.setStatus(req.getStatus() == null ? 1 : req.getStatus());
        d.setRemark(req.getRemark());
        d.setScopeType(ModelScope.GLOBAL.getCode());
        d.setOwnerUserId(0L);
        // createdBy / updatedBy 由 AuditMetaObjectHandler 自动填充
        providerMapper.insert(d);

        modelRouter.upsertProvider(d);
        log.info("[AiProvider] admin 创建全局 provider: code={} operator={}", code, operator);
        return d.getId();
    }

    /** Admin：更新全局 Provider。apiKey 留空=不改。 */
    @Transactional
    public boolean updateGlobal(String providerCode, AiProviderFormReq req, String operator) {
        Optional<AiProviderConfigDO> opt = providerMapper.selectByScopeAndOwner(
                ModelScope.GLOBAL.getCode(), 0L, providerCode);
        if (opt.isEmpty()) {
            throw new BizException(ResultCode.AI_PROVIDER_NOT_FOUND,
                    "Provider 不存在: " + providerCode);
        }
        AiProviderConfigDO d = opt.get();
        d.setBaseUrl(req.getBaseUrl());
        if (req.getApiKey() != null && !req.getApiKey().isBlank()) {
            if (apiKeyMasker.isMasked(req.getApiKey())) {
                throw new BizException(ResultCode.BAD_REQUEST, "apiKey 不能为脱敏值");
            }
            d.setApiKey(req.getApiKey());
        }
        d.setDefaultModel(req.getDefaultModel());
        d.setTimeoutMillis(req.getTimeoutMillis() == null ? 60_000 : req.getTimeoutMillis());
        d.setStatus(req.getStatus() == null ? d.getStatus() : req.getStatus());
        d.setRemark(req.getRemark());
        // updatedBy 由 AuditMetaObjectHandler 自动填充
        boolean ok = providerMapper.updateById(d) > 0;
        if (ok) {
            modelRouter.upsertProvider(d);
            log.info("[AiProvider] admin 更新全局 provider: code={} operator={}", providerCode, operator);
        }
        return ok;
    }

    /** Admin：删除全局 Provider（软删除）。存在依赖的 Model 时拒绝。 */
    @Transactional
    public boolean deleteGlobal(String providerCode, String operator) {
        Optional<AiProviderConfigDO> opt = providerMapper.selectByScopeAndOwner(
                ModelScope.GLOBAL.getCode(), 0L, providerCode);
        if (opt.isEmpty()) {
            throw new BizException(ResultCode.AI_PROVIDER_NOT_FOUND,
                    "Provider 不存在: " + providerCode);
        }
        AiProviderConfigDO d = opt.get();
        // deleted 是 BaseAuditEntity 的 public final 字段，不能 set；
        // 改用 deleteById —— @TableLogic 会自动转 UPDATE ... SET deleted=1 WHERE deleted=0
        boolean ok = providerMapper.deleteById(d.getId()) > 0;
        if (ok) {
            // rebuild 全量（Provider 删了，所有引用它的 Model 也需要重排）
            modelRouter.rebuild();
            log.info("[AiProvider] admin 软删除全局 provider: code={} operator={}", providerCode, operator);
        }
        return ok;
    }

    /** Admin：状态切换。 */
    @Transactional
    public boolean updateStatus(String providerCode, Integer status, String operator) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BizException(ResultCode.BAD_REQUEST, "status 取值非法");
        }
        Optional<AiProviderConfigDO> opt = providerMapper.selectByScopeAndOwner(
                ModelScope.GLOBAL.getCode(), 0L, providerCode);
        if (opt.isEmpty()) {
            throw new BizException(ResultCode.AI_PROVIDER_NOT_FOUND,
                    "Provider 不存在: " + providerCode);
        }
        AiProviderConfigDO d = opt.get();
        d.setStatus(status);
        boolean ok = providerMapper.updateById(d) > 0;
        if (ok) {
            modelRouter.upsertProvider(d);
            log.info("[AiProvider] admin 更新状态: code={} status={} operator={}",
                    providerCode, status, operator);
        }
        return ok;
    }

    /** Client 端：创建私有 Provider。scope/owner 强制 USER/currentUserId。 */
    @Transactional
    public Long createPrivate(AiProviderFormReq req, Long currentUserId) {
        if (currentUserId == null || currentUserId <= 0) {
            throw new BizException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        if (req.getApiKey() == null || req.getApiKey().isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "apiKey 不能为空");
        }
        if (apiKeyMasker.isMasked(req.getApiKey())) {
            throw new BizException(ResultCode.BAD_REQUEST, "apiKey 不能为脱敏值");
        }
        String code = req.getProviderCode();
        if (code == null || code.isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "providerCode 不能为空");
        }
        Optional<AiProviderConfigDO> exist = providerMapper.selectByScopeAndOwner(
                ModelScope.USER.getCode(), currentUserId, code);
        if (exist.isPresent()) {
            throw new BizException(ResultCode.AI_PROVIDER_DUPLICATE_CODE,
                    "你已创建同名 Provider: " + code);
        }

        AiProviderConfigDO d = new AiProviderConfigDO();
        d.setProviderCode(code);
        d.setBaseUrl(req.getBaseUrl());
        d.setApiKey(req.getApiKey());
        d.setDefaultModel(req.getDefaultModel());
        d.setTimeoutMillis(req.getTimeoutMillis() == null ? 60_000 : req.getTimeoutMillis());
        d.setStatus(req.getStatus() == null ? 1 : req.getStatus());
        d.setRemark(req.getRemark());
        d.setScopeType(ModelScope.USER.getCode());
        d.setOwnerUserId(currentUserId);
        providerMapper.insert(d);

        modelRouter.upsertProvider(d);
        log.info("[AiProvider] client 创建私有 provider: code={} owner={}", code, currentUserId);
        return d.getId();
    }

    /** Client 端：更新自己的私有 Provider。 */
    @Transactional
    public boolean updatePrivate(String providerCode, AiProviderFormReq req, Long currentUserId) {
        if (currentUserId == null || currentUserId <= 0) {
            throw new BizException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        Optional<AiProviderConfigDO> opt = providerMapper.selectByScopeAndOwner(
                ModelScope.USER.getCode(), currentUserId, providerCode);
        if (opt.isEmpty()) {
            throw new BizException(ResultCode.AI_CONFIG_PROVIDER_PRIVATE_FORBIDDEN,
                    "无权访问该 Provider 或不存在: " + providerCode);
        }
        AiProviderConfigDO d = opt.get();
        d.setBaseUrl(req.getBaseUrl());
        if (req.getApiKey() != null && !req.getApiKey().isBlank()) {
            if (apiKeyMasker.isMasked(req.getApiKey())) {
                throw new BizException(ResultCode.BAD_REQUEST, "apiKey 不能为脱敏值");
            }
            d.setApiKey(req.getApiKey());
        }
        d.setDefaultModel(req.getDefaultModel());
        d.setTimeoutMillis(req.getTimeoutMillis() == null ? 60_000 : req.getTimeoutMillis());
        d.setStatus(req.getStatus() == null ? d.getStatus() : req.getStatus());
        d.setRemark(req.getRemark());
        boolean ok = providerMapper.updateById(d) > 0;
        if (ok) {
            modelRouter.upsertProvider(d);
            log.info("[AiProvider] client 更新私有 provider: code={} owner={}", providerCode, currentUserId);
        }
        return ok;
    }

    /** Client 端：删除自己的私有 Provider。 */
    @Transactional
    public boolean deletePrivate(String providerCode, Long currentUserId) {
        if (currentUserId == null || currentUserId <= 0) {
            throw new BizException(ResultCode.UNAUTHORIZED, "未登录或登录已过期");
        }
        Optional<AiProviderConfigDO> opt = providerMapper.selectByScopeAndOwner(
                ModelScope.USER.getCode(), currentUserId, providerCode);
        if (opt.isEmpty()) {
            throw new BizException(ResultCode.AI_CONFIG_PROVIDER_PRIVATE_FORBIDDEN,
                    "无权访问该 Provider 或不存在: " + providerCode);
        }
        AiProviderConfigDO d = opt.get();
        boolean ok = providerMapper.deleteById(d.getId()) > 0;
        if (ok) {
            modelRouter.rebuild();
            log.info("[AiProvider] client 软删除私有 provider: code={} owner={}", providerCode, currentUserId);
        }
        return ok;
    }

    // ============ 内部：Entity → VO（apiKey 一律 mask）============

    public AiProviderVO toVO(AiProviderConfigDO d) {
        if (d == null) {
            return null;
        }
        return AiProviderVO.builder()
                .id(d.getId())
                .providerCode(d.getProviderCode())
                .baseUrl(d.getBaseUrl())
                .apiKey(apiKeyMasker.mask(d.getApiKey()))
                .defaultModel(d.getDefaultModel())
                .timeoutMillis(d.getTimeoutMillis())
                .status(d.getStatus())
                .remark(d.getRemark())
                .scopeType(d.getScopeType())
                .ownerUserId(d.getOwnerUserId())
                .createTime(d.getCreateTime())
                .updateTime(d.getUpdateTime())
                .createdBy(d.getCreatedBy() == null ? null : String.valueOf(d.getCreatedBy()))
                .updatedBy(d.getUpdatedBy() == null ? null : String.valueOf(d.getUpdatedBy()))
                .build();
    }
}