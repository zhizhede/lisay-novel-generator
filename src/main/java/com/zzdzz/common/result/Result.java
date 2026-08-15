package com.zzdzz.common.result;

import com.zzdzz.common.context.TraceContext;
import lombok.Data;

/**
 * 统一响应体
 *
 * @param <T> 数据类型
 */
@Data
public class Result<T> {

    /** 业务状态码：0=成功 */
    private int code;

    /** 提示信息 */
    private String message;

    /** 业务数据 */
    private T data;

    /** 时间戳（毫秒） */
    private long timestamp;

    /**
     * traceId（P3-now 2026-08-15 新增）。
     *
     * <p>由 success/error 静态方法在创建 Result 时自动从 MDC 注入，
     * 调用方无需关心，31+ 现有 Controller 调用点零修改。
     *
     * <p>取值规则：
     * <ul>
     *   <li>MDC 有 traceId（来自 TraceFilter 注入或 upstream 网关透传）→ 自动填入</li>
     *   <li>MDC 无 traceId（单元测试 / 非 HTTP 调用）→ {@code null}，前端可显示 "(no-trace)"</li>
     * </ul>
     *
     * <p>注意：本字段为 {@code null} 时仍会被 Jackson 序列化输出（前端可识别 null）；
     * 后续可加 {@code @JsonInclude(JsonInclude.Include.NON_NULL)} 优化日志/响应体积。
     */
    private String traceId;

    public Result() {
        this.timestamp = System.currentTimeMillis();
    }

    public static <T> Result<T> success() {
        return success(null);
    }

    public static <T> Result<T> success(T data) {
        Result<T> r = new Result<>();
        r.setCode(0);
        r.setMessage("success");
        r.setData(data);
        // [P3-now 2026-08-15] 自动从 MDC 注入 traceId（grilling #1 锁定方案 C）
        r.setTraceId(TraceContext.getCurrentTraceId());
        return r;
    }

    public static <T> Result<T> error(int code, String message) {
        Result<T> r = new Result<>();
        r.setCode(code);
        r.setMessage(message);
        // [P3-now 2026-08-15] 自动从 MDC 注入 traceId
        r.setTraceId(TraceContext.getCurrentTraceId());
        return r;
    }

    public static <T> Result<T> error(ResultCode rc) {
        // [P3-now 2026-08-15] error(ResultCode) 内部转调 error(int, String)，自动继承 traceId 注入逻辑
        return error(rc.getCode(), rc.getMessage());
    }
}
