package com.zzdzz.auth.client.controller;

import com.zzdzz.auth.client.api.vo.UserInfoResp;
import com.zzdzz.common.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Client 端 "me / logout" 扁平路径别名（兼容前端历史调法）。
 *
 * <h2>背景</h2>
 * <p>P3 时期前端 {@code auth.ts} 把 baseURL 设成 {@code /api}，相对路径直接写
 * {@code /me} / {@code /logout}（最终落到 {@code /api/me} / {@code /api/logout}）。
 * 但后端真实路径是 {@code /api/client/me} 与 {@code /api/client/logout}，前缀未对齐
 * 导致前端登录后所有"me 类"调用被 Spring 当成"找不到的静态资源"，抛
 * {@code NoResourceFoundException}，菜单点击全部失效。
 *
 * <h2>为什么不在前端改</h2>
 * <ul>
 *   <li>{@code auth.ts} 是 P3 已发布的稳定面，调用方有 {@code userStore.fetchMe()}
 *       和 {@code userStore.logout()}，改 URL 要同步改 store + Auth.vue + Layout.vue</li>
 *   <li>注释 {@code Layout.vue:65} 已经把前端路径定死为 {@code /api/me}，是设计意图而非 bug</li>
 *   <li>admin 端 {@code /api/me} 没有前缀差异，前端统一认知就是 {@code /me}</li>
 * </ul>
 *
 * <h2>解法</h2>
 * <p>在后端新增薄封装别名，把 {@code /api/me} / {@code /api/logout} 转发到
 * {@link ClientController#me()} / {@link ClientController#logout()} 的业务逻辑。
 * 注意：业务方法委托给 {@link ClientController} 而非复制粘贴，避免日后改
 * {@code ClientController.me()} 时漏同步别名。
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ClientMeAliasController {

    private final ClientController clientController;

    /**
     * {@code GET /api/me} → {@code GET /api/client/me} 的别名。
     *
     * <p>直接复用 {@link ClientController#me()} 的业务逻辑。
     */
    @GetMapping("/me")
    public Result<UserInfoResp> me() {
        // 委托给 ClientController.me()：保证后续业务变更自动跟随
        return clientController.me();
    }

    /**
     * {@code POST /api/logout} → {@code POST /api/client/logout} 的别名。
     *
     * <p>同样委托给 {@link ClientController#logout(HttpServletRequest)}。
     */
    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        return clientController.logout(request);
    }
}