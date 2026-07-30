package com.zzdzz.common.web;

import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.Outcome;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;

/**
 * Controller 统一基类。
 *
 * <p>强制规范：
 * <ul>
 *   <li>所有 Controller 必须继承本类（业务 Controller 不允许绕过）</li>
 *   <li>{@code Result.success(...)} 不允许在 Controller 直接调用（只能通过 {@code ok()} / {@code toResult()}）</li>
 *   <li>Service 返回 {@link Outcome} 时，必须通过 {@code toResult(outcome)} 转换</li>
 *   <li>Service 直接返回 VO 时，使用 {@code ok(vo)}</li>
 *   <li>失败必须抛 {@link BizException}，由 GlobalExceptionAdvice 统一处理</li>
 * </ul>
 *
 * <p>这样设计可以：
 * <ol>
 *   <li>修复 🐛 #1：Service 失败时不会被 Controller 吞成 success</li>
 *   <li>统一 Result 包装逻辑：所有 Controller 写 1 行就行</li>
 *   <li>新增业务模块时，Controller 写错的概率接近 0</li>
 * </ol>
 */
public abstract class BaseController {

    /**
     * 把 Service 返回的 Outcome 转换为 HTTP Result。
     *
     * <p>失败时抛 BizException，让 GlobalExceptionAdvice 统一接管并返回
     * {@code Result.error(code, msg)}。
     */
    protected <T> Result<T> toResult(Outcome<T> outcome) {
        if (outcome == null) {
            throw new BizException(ResultCode.INTERNAL_ERROR, "Service 返回 null Outcome");
        }
        if (outcome.isSuccess()) {
            return Result.success(outcome.getData());
        }
        throw new BizException(
            outcome.getErrorCode() == null ? ResultCode.INTERNAL_ERROR.getCode() : outcome.getErrorCode(),
            outcome.getErrorMessage() == null ? "unknown error" : outcome.getErrorMessage()
        );
    }

    /**
     * 简单成功响应（Service 直接返回 VO 时使用）。
     */
    protected <T> Result<T> ok(T data) {
        return Result.success(data);
    }

    /**
     * 空成功响应（用于删除、修改等无返回数据的场景）。
     */
    protected Result<Void> ok() {
        return Result.success();
    }

    // ============ 当前用户快捷访问（UserContext 转发） ============

    protected Long currentUserId() {
        return UserContext.getUserId();
    }

    protected String currentUsername() {
        return UserContext.getUsername();
    }

    protected String currentUserType() {
        return UserContext.getUserType();
    }

    protected boolean isAdmin() {
        return UserContext.isAdmin();
    }

    protected boolean isClient() {
        return UserContext.isClient();
    }
}
