package com.zzdzz.ai.controller;

import com.zzdzz.ai.api.form.AiModelFormReq;
import com.zzdzz.ai.api.vo.AiModelVO;
import com.zzdzz.ai.api.vo.ConnectivityTestResultVO;
import com.zzdzz.ai.service.AiConfigConnectivityService;
import com.zzdzz.ai.service.AiModelConfigService;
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
 * Client 端 - 用户私有 Model CRUD + 连通性测试（P2-now 2026-07-26）。
 *
 * <p>路径前缀 {@code /api/client/ai/model}，由 AuthInterceptor 强制 CLIENT userType。
 *
 * <p>端点：
 * <ul>
 *   <li>{@code GET    /}                       ── 可见 Model 列表（全局 + 本人私有）</li>
 *   <li>{@code POST   /}                       ── 创建私有 Model（owner_user_id=当前用户）</li>
 *   <li>{@code PUT    /{modelCode}}            ── 修改本人私有 Model</li>
 *   <li>{@code DELETE /{modelCode}}            ── 软删除本人私有 Model</li>
 *   <li>{@code POST   /{modelId}/test}         ── 连通性测试（仅本人私有 Model）</li>
 * </ul>
 *
 * <p>注意：全局 Model 在此只读（不可编辑/不可测，避免消耗 admin 配额）。
 */
@Slf4j
@RestController
@RequestMapping("/api/client/ai/model")
@RequiredArgsConstructor
public class ClientAiModelController {

    private final AiModelConfigService modelService;
    private final AiConfigConnectivityService connectivityService;

    /** 可见 Model 列表（全局只读 + 本人私有可编辑）—— 双区块数据源。 */
    @GetMapping
    @RequiresPermission("ai:client-model:list")
    public Result<List<AiModelVO>> list() {
        Long uid = UserContext.getUserId();
        if (uid == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return Result.success(modelService.listVisibleForUser(uid));
    }

    /** 创建私有 Model。 */
    @PostMapping
    @RequiresPermission("ai:client-model:create")
    public Result<Long> create(@Valid @RequestBody AiModelFormReq req) {
        Long uid = UserContext.getUserId();
        if (uid == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return Result.success(modelService.createPrivate(req, uid));
    }

    /** 修改本人私有 Model（SQL 强制 owner 过滤，非本人 → 4127）。 */
    @PutMapping("/{modelCode}")
    @RequiresPermission("ai:client-model:update")
    public Result<Boolean> update(@PathVariable String modelCode,
                                  @Valid @RequestBody AiModelFormReq req) {
        Long uid = UserContext.getUserId();
        if (uid == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        req.setModelCode(modelCode);
        return Result.success(modelService.updatePrivate(modelCode, req, uid));
    }

    /** 软删除本人私有 Model。 */
    @DeleteMapping("/{modelCode}")
    @RequiresPermission("ai:client-model:delete")
    public Result<Boolean> delete(@PathVariable String modelCode) {
        Long uid = UserContext.getUserId();
        if (uid == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return Result.success(modelService.deletePrivate(modelCode, uid));
    }

    /** 连通性测试（仅本人私有 Model；全局 Model 由 admin 在 /api/admin/ai/model/{id}/test 调用）。 */
    @PostMapping("/{modelId}/test")
    @RequiresPermission("ai:client-model:test")
    public Result<ConnectivityTestResultVO> test(@PathVariable Long modelId) {
        Long uid = UserContext.getUserId();
        if (uid == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return Result.success(connectivityService.testByModelId(modelId, uid, false));
    }
}