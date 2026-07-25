package com.zzdzz.ai.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.ai.api.form.AiModelFormReq;
import com.zzdzz.ai.api.vo.AiModelVO;
import com.zzdzz.ai.api.vo.ConnectivityTestResultVO;
import com.zzdzz.ai.service.AiConfigConnectivityService;
import com.zzdzz.ai.service.AiModelConfigService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.result.Result;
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

/**
 * Admin 端 - AI Model 配置 CRUD + 连通性测试（P2-now 2026-07-26）。
 *
 * <p>路径前缀 {@code /api/admin/ai/model}，由 AuthInterceptor 强制 ADMIN userType。
 *
 * <p>端点：
 * <ul>
 *   <li>{@code GET    /page?keyword=&pageNum=&pageSize=}   ── 分页查全局 Model</li>
 *   <li>{@code GET    /{modelCode}}                          ── 详情</li>
 *   <li>{@code POST   /}                                     ── 创建全局 Model</li>
 *   <li>{@code PUT    /{modelCode}}                          ── 更新全局 Model</li>
 *   <li>{@code PUT    /{modelCode}/status}                   ── 启/停</li>
 *   <li>{@code DELETE /{modelCode}}                          ── 软删除</li>
 *   <li>{@code POST   /{modelId}/test}                       ── 连通性测试（真实 chat）</li>
 *   <li>{@code POST   /reload}                               ── 全量 reload（admin ai:config:reload）</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/ai/model")
@RequiredArgsConstructor
public class AdminAiModelController {

    private final AiModelConfigService modelService;
    private final AiConfigConnectivityService connectivityService;
    private final com.zzdzz.ai.llm.router.ModelRouter modelRouter;

    /** 分页查全局 Model。 */
    @GetMapping("/page")
    @RequiresPermission("ai:model:list")
    public Result<PageResp<AiModelVO>> page(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "20") int pageSize) {
        Page<AiModelVO> p = modelService.pageGlobal(keyword, pageNum, pageSize);
        return Result.success(PageResp.<AiModelVO>builder()
                .current(p.getCurrent())
                .size(p.getSize())
                .total(p.getTotal())
                .records(p.getRecords())
                .build());
    }

    /** 详情（仅查 GLOBAL/owner=0）。 */
    @GetMapping("/{modelCode}")
    @RequiresPermission("ai:model:list")
    public Result<AiModelVO> get(@PathVariable String modelCode) {
        AiModelVO vo = modelService.pageGlobal(modelCode, 1, 1).getRecords().stream()
                .filter(v -> modelCode.equals(v.getModelCode()))
                .findFirst()
                .orElseThrow(() -> new com.zzdzz.common.exception.BizException(
                        com.zzdzz.common.result.ResultCode.AI_MODEL_NOT_FOUND,
                        "Model 不存在: " + modelCode));
        return Result.success(vo);
    }

    /** 创建全局 Model。 */
    @PostMapping
    @RequiresPermission("ai:model:create")
    public Result<Long> create(@Valid @RequestBody AiModelFormReq req) {
        String operator = UserContext.getUsername();
        return Result.success(modelService.createGlobal(req, operator));
    }

    /** 更新全局 Model。 */
    @PutMapping("/{modelCode}")
    @RequiresPermission("ai:model:update")
    public Result<Boolean> update(@PathVariable String modelCode,
                                  @Valid @RequestBody AiModelFormReq req) {
        req.setModelCode(modelCode);
        String operator = UserContext.getUsername();
        return Result.success(modelService.updateGlobal(modelCode, req, operator));
    }

    /** 启/停。 */
    @PutMapping("/{modelCode}/status")
    @RequiresPermission("ai:model:update")
    public Result<Boolean> updateStatus(@PathVariable String modelCode,
                                        @RequestParam Integer status) {
        String operator = UserContext.getUsername();
        return Result.success(modelService.updateStatus(modelCode, status, operator));
    }

    /** 软删除全局 Model。 */
    @DeleteMapping("/{modelCode}")
    @RequiresPermission("ai:model:delete")
    public Result<Boolean> delete(@PathVariable String modelCode) {
        String operator = UserContext.getUsername();
        return Result.success(modelService.deleteGlobal(modelCode, operator));
    }

    /** 连通性测试（真实 chat）。 */
    @PostMapping("/{modelId}/test")
    @RequiresPermission("ai:model:list")
    public Result<ConnectivityTestResultVO> test(@PathVariable Long modelId) {
        // admin 调用：currentUserId 传 0，isAdmin=true
        return Result.success(connectivityService.testByModelId(modelId, 0L, true));
    }

    /** 全量 reload（admin 运维按钮）。 */
    @PostMapping("/reload")
    @RequiresPermission("ai:config:reload")
    public Result<String> reload() {
        modelRouter.rebuild();
        log.info("[AdminAiModel] 全量 reload 完成: providers={}, models={}",
                modelRouter.findEnabled().size(), 0);
        return Result.success("reload ok");
    }
}