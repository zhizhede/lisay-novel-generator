package com.zzdzz.ai.controller;

import com.zzdzz.ai.api.form.AiProviderFormReq;
import com.zzdzz.ai.api.vo.AiProviderVO;
import com.zzdzz.ai.service.AiProviderConfigService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Client 端 - 用户私有 Provider CRUD（P2-now 2026-07-26）。
 *
 * <p>路径前缀 {@code /api/client/ai/provider}，由 AuthInterceptor 强制 CLIENT userType。
 *
 * <p>端点：
 * <ul>
 *   <li>{@code GET    /}                       ── 可见 Provider 列表（全局 + 本人私有）</li>
 *   <li>{@code GET    /{providerCode}}         ── 详情</li>
 *   <li>{@code POST   /}                       ── 创建私有 Provider（自动填 owner_user_id）</li>
 *   <li>{@code PUT    /{providerCode}}         ── 修改私有 Provider</li>
 *   <li>{@code DELETE /{providerCode}}         ── 软删除</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/client/ai/provider")
@RequiredArgsConstructor
public class ClientAiProviderController {

    private final AiProviderConfigService providerService;

    /** 当前用户可见 Provider（全局 + 本人私有）—— 用户给 Model 创建时选 Provider 用。 */
    @GetMapping
    @RequiresPermission("ai:client-provider:list")
    public Result<List<AiProviderVO>> list() {
        Long uid = UserContext.getUserId();
        if (uid == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return Result.success(providerService.listVisibleForUser(uid));
    }

    /** 详情（仅本人私有）。 */
    @GetMapping("/{providerCode}")
    @RequiresPermission("ai:client-provider:list")
    public Result<AiProviderVO> get(@PathVariable String providerCode) {
        Long uid = UserContext.getUserId();
        if (uid == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        AiProviderVO vo = providerService.listVisibleForUser(uid).stream()
                .filter(v -> providerCode.equals(v.getProviderCode()))
                .findFirst()
                .orElseThrow(() -> new BizException(
                        ResultCode.AI_CONFIG_PROVIDER_PRIVATE_FORBIDDEN,
                        "Provider 不可见或无权访问: " + providerCode));
        return Result.success(vo);
    }

    /** 创建私有 Provider。 */
    @PostMapping
    @RequiresPermission("ai:client-provider:create")
    public Result<Long> create(@Valid @RequestBody AiProviderFormReq req) {
        Long uid = UserContext.getUserId();
        if (uid == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return Result.success(providerService.createPrivate(req, uid));
    }

    /** 更新私有 Provider。 */
    @PutMapping("/{providerCode}")
    @RequiresPermission("ai:client-provider:update")
    public Result<Boolean> update(@PathVariable String providerCode,
                                  @Valid @RequestBody AiProviderFormReq req) {
        Long uid = UserContext.getUserId();
        if (uid == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        req.setProviderCode(providerCode);
        return Result.success(providerService.updatePrivate(providerCode, req, uid));
    }

    /** 软删除私有 Provider。 */
    @DeleteMapping("/{providerCode}")
    @RequiresPermission("ai:client-provider:delete")
    public Result<Boolean> delete(@PathVariable String providerCode) {
        Long uid = UserContext.getUserId();
        if (uid == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return Result.success(providerService.deletePrivate(providerCode, uid));
    }
}