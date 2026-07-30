package com.zzdzz.auth.common.controller;

import com.zzdzz.common.result.Result;
import lombok.Data;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;

/**
 * 健康检查接口（白名单，免登录）。
 *
 * <p>提供 3 个端点：
 * <ul>
 *   <li>{@code GET /api/health} - 通用健康检查（前端 Home.vue 调用）</li>
 *   <li>{@code GET /api/admin/health} - 管理后台健康检查</li>
 *   <li>{@code GET /api/auth/health} - 客户端 auth 域健康检查</li>
 * </ul>
 *
 * <p>三个端点都在 {@code AuthInterceptor.WHITE_LIST} 中，无需登录即可访问。
 * 当前实现仅返回当前时间戳，验证后端进程存活。
 *
 * <p>未来可扩展：DB ping、Redis ping、上游依赖健康检查。
 */
@RestController
@RequestMapping("/api")
public class HealthController {

    @GetMapping({"/health", "/admin/health", "/auth/health", "/client/health"})
    public Result<HealthResp> health() {
        HealthResp resp = new HealthResp();
        resp.setStatus("UP");
        resp.setTimestamp(OffsetDateTime.now().toString());
        return Result.success(resp);
    }

    @Data
    public static class HealthResp {
        /** 状态：UP / DOWN */
        private String status;
        /** 服务端时间戳（ISO 8601） */
        private String timestamp;
    }
}