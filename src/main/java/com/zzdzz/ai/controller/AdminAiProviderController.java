package com.zzdzz.ai.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.ai.api.form.AiProviderFormReq;
import com.zzdzz.ai.api.vo.AiProviderVO;
import com.zzdzz.ai.common.ModelScope;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
import com.zzdzz.ai.service.AiModelConfigService;
import com.zzdzz.ai.service.AiProviderConfigService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.api.vo.PageResp;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Admin 端 - AI Provider 配置 CRUD（P2-now 2026-07-26）。
 *
 * <p>路径前缀 {@code /api/admin/ai/provider}，由 AuthInterceptor 强制 ADMIN userType。
 *
 * <p>端点：
 * <ul>
 *   <li>{@code GET    /page?keyword=&pageNum=&pageSize=}         ── 分页查全局 Provider</li>
 *   <li>{@code GET    /{providerCode}}                            ── 详情</li>
 *   <li>{@code POST   /}                                          ── 创建全局 Provider</li>
 *   <li>{@code PUT    /{providerCode}}                            ── 更新（apiKey 留空=不改）</li>
 *   <li>{@code PUT    /{providerCode}/status}                     ── 启/停</li>
 *   <li>{@code DELETE /{providerCode}}                            ── 软删除</li>
 *   <li>{@code GET    /all-enabled}                               ── 启用全局 Provider 下拉（admin 用）</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/ai/provider")
@RequiredArgsConstructor
public class AdminAiProviderController {

    private final AiProviderConfigService providerService;
    private final AiModelConfigService modelConfigService;

    /** 分页查全局 Provider（仅 scope_type=GLOBAL, owner=0）。 */
    @GetMapping("/page")
    @RequiresPermission("ai:provider:list")
    public Result<PageResp<AiProviderVO>> page(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize) {
        Page<AiProviderVO> p = providerService.pageGlobal(keyword, pageNum, pageSize);
        return Result.success(PageResp.<AiProviderVO>builder()
                .current(p.getCurrent())
                .size(p.getSize())
                .total(p.getTotal())
                .records(p.getRecords())
                .build());
    }

    /** 详情（按 code）。 */
    @GetMapping("/{providerCode}")
    @RequiresPermission("ai:provider:list")
    public Result<AiProviderVO> get(@PathVariable String providerCode) {
        AiProviderConfigDO d = modelConfigService.findProviderForConnectivity(providerCode, 0L, true);
        AiProviderVO vo = providerService.toVO(d);
        if (vo == null) {
            throw new BizException(ResultCode.AI_PROVIDER_NOT_FOUND,
                    "Provider 不存在: " + providerCode);
        }
        return Result.success(vo);
    }

    /** 创建全局 Provider。 */
    @PostMapping
    @RequiresPermission("ai:provider:create")
    public Result<Long> create(@Valid @RequestBody AiProviderFormReq req) {
        String operator = UserContext.getUsername();
        return Result.success(providerService.createGlobal(req, operator));
    }

    /** 更新全局 Provider。 */
    @PutMapping("/{providerCode}")
    @RequiresPermission("ai:provider:update")
    public Result<Boolean> update(@PathVariable String providerCode,
                                  @Valid @RequestBody AiProviderFormReq req) {
        req.setProviderCode(providerCode);
        String operator = UserContext.getUsername();
        return Result.success(providerService.updateGlobal(providerCode, req, operator));
    }

    /** 启/停。 */
    @PutMapping("/{providerCode}/status")
    @RequiresPermission("ai:provider:update")
    public Result<Boolean> updateStatus(@PathVariable String providerCode,
                                        @RequestParam Integer status) {
        String operator = UserContext.getUsername();
        return Result.success(providerService.updateStatus(providerCode, status, operator));
    }

    /** 软删除。 */
    @DeleteMapping("/{providerCode}")
    @RequiresPermission("ai:provider:delete")
    public Result<Boolean> delete(@PathVariable String providerCode) {
        String operator = UserContext.getUsername();
        return Result.success(providerService.deleteGlobal(providerCode, operator));
    }

    /** 启用全局 Provider 下拉（admin 给 Model 创建时选 Provider 用）。 */
    @GetMapping("/all-enabled")
    @RequiresPermission("ai:provider:list")
    public Result<List<AiProviderVO>> listAllEnabled() {
        List<AiProviderVO> global = providerService.listVisibleForUser(0L);
        // 仅保留 GLOBAL scope 的（filter 中 lambda 类型推断失败，显式声明局部 final 副本）
        final int globalCode = ModelScope.GLOBAL.getCode();
        return Result.success(global.stream()
                .filter(v -> v.getScopeType() != null && v.getScopeType() == globalCode)
                .toList());
    }
}