package com.zzdzz.common.result;

/**
 * 业务结果统一契约（领域层，不感知 HTTP）。
 *
 * <p>Service 必须通过 {@link Outcomes#ok(Object)} / {@link Outcomes#fail(int, String)}
 * 表达结果，禁止直接返回 {@code success=false} 的对象（避免 Controller 适配层吞错误码）。
 *
 * <p>设计原则：
 * <ul>
 *   <li>Service 失败时直接抛 {@link com.zzdzz.common.exception.BizException}，
 *       简单场景可用 {@link Outcomes#fail(int, String)} 返回 Outcome</li>
 *   <li>Controller 通过 {@code BaseController.toResult(Outcome)} 统一转换为 HTTP 响应</li>
 *   <li>任何 Outcome.isSuccess()=false 的情况，Controller 都必须抛 BizException，
 *       让 GlobalExceptionAdvice 统一生成 Result.error(code, msg)</li>
 * </ul>
 *
 * @param <T> 业务数据类型
 */
public interface Outcome<T> {

    /** 是否成功 */
    boolean isSuccess();

    /** 成功数据（失败时为 null） */
    T getData();

    /** 业务错误码（成功时为 null） */
    Integer getErrorCode();

    /** 错误描述（成功时为 null） */
    String getErrorMessage();
}
