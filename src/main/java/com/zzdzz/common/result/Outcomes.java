package com.zzdzz.common.result;

import com.zzdzz.common.exception.BizException;

/**
 * Outcome 静态工厂（业务结果构造器）。
 *
 * <p>提供 3 个唯一允许的 Outcome 构造路径，禁止直接 new Outcome 实现：
 * <pre>
 *   Outcomes.ok(data)              // 成功
 *   Outcomes.fail(code, msg)       // 失败（带自定义 code）
 *   Outcomes.fail(ResultCode.X)    // 失败（带预置 code）
 * </pre>
 */
public final class Outcomes {

    private Outcomes() {}

    /** 成功结果 */
    public static <T> Outcome<T> ok(T data) {
        return new OkOutcome<>(data);
    }

    /** 失败结果（自定义 code + message） */
    public static <T> Outcome<T> fail(int code, String message) {
        return new FailOutcome<>(code, message);
    }

    /** 失败结果（预置 ResultCode） */
    public static <T> Outcome<T> fail(ResultCode rc) {
        return new FailOutcome<>(rc.getCode(), rc.getMessage());
    }

    /** 失败结果（带 detail） */
    public static <T> Outcome<T> fail(ResultCode rc, String detail) {
        return new FailOutcome<>(rc.getCode(), rc.getMessage() + ": " + detail);
    }

    /**
     * 把 Outcome 失败状态转抛为 BizException（用于 Controller 层强制抛错）。
     *
     * <p>在 Service 层若已构造了 Outcome 但又想走异常路径（典型场景：调用其他 Service
     * 后用 try-catch 转为 Outcome 失败分支），可调用此方法抛出异常。
     */
    public static <T> T unwrap(Outcome<T> outcome) {
        if (outcome.isSuccess()) {
            return outcome.getData();
        }
        throw new BizException(outcome.getErrorCode(), outcome.getErrorMessage());
    }

    // ============ 内部实现 ============

    private record OkOutcome<T>(T data) implements Outcome<T> {
        @Override public boolean isSuccess() { return true; }
        @Override public T getData() { return data; }
        @Override public Integer getErrorCode() { return null; }
        @Override public String getErrorMessage() { return null; }
    }

    private record FailOutcome<T>(int code, String message) implements Outcome<T> {
        @Override public boolean isSuccess() { return false; }
        @Override public T getData() { return null; }
        @Override public Integer getErrorCode() { return code; }
        @Override public String getErrorMessage() { return message; }
    }
}
