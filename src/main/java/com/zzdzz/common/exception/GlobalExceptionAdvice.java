package com.zzdzz.common.exception;

import com.zzdzz.common.exception.errorcode.ErrorCodeTranslatorChain;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

/**
 * 全局异常处理（重构版，2026-07-30）。
 *
     * <p>设计改进：
     * <ul>
     *   <li>🆕 集成 {@link ErrorCodeTranslatorChain}：基建异常（乐观锁、唯一约束等）
     *       通过责任链映射到业务错误码，不再全部走 3000 兜底</li>
     *   <li>🆕 补充 Web 异常族（405/400 等），返回精准业务码</li>
     *   <li>🆕 MethodArgumentNotValidException 返回 BAD_REQUEST 而非 2000（语义更准）</li>
     * </ul>
 *
 * <p>修复的关键 bug：
 * <ul>
 *   <li>🐛 #2：OptimisticLockingFailureException 现在 → 3001 OPTIMISTIC_LOCK
 *       （之前 → 3000 INTERNAL_ERROR）</li>
 *   <li>🆕 DataIntegrityViolationException 现在按 constraint name 路由到
 *       4123/4125/1009/6201/3006（之前 → 3000）</li>
 * </ul>
 */
@Slf4j
@RestControllerAdvice
@RequiredArgsConstructor
public class GlobalExceptionAdvice {

    private final ErrorCodeTranslatorChain translatorChain;

    // ============ 业务异常（最高优先级） ============

    /** 业务异常 - Service 主动抛 BizException */
    @ExceptionHandler(BizException.class)
    public Result<Void> handleBiz(BizException e) {
        log.warn("BizException: code={}, msg={}", e.getCode(), e.getMessage());
        return Result.error(e.getCode(), e.getMessage());
    }

    // ============ 基建异常族（走责任链 → 业务错误码） ============

    /**
     * 乐观锁冲突、DB 唯一约束、外键冲突等 → 业务错误码映射。
     *
     * <p>具体路由由 {@link ErrorCodeTranslatorChain} 决定（可插拔）。
     */
    @ExceptionHandler({
        OptimisticLockingFailureException.class,
        DataIntegrityViolationException.class,
        DuplicateKeyException.class
    })
    public Result<Void> handleInfra(Throwable t) {
        if (translatorChain == null) {
            // 兼容测试场景：standaloneSetup 传 null
            return handleAnyThrowable(t);
        }
        Integer bizCode = translatorChain.mapToBizErrorCode(t);
        if (bizCode != null) {
            log.warn("Infra exception → biz code {}: {}", bizCode, t.getMessage());
            return Result.error(bizCode, t.getMessage());
        }
        // 责任链不识别 → 兜底
        return handleAnyThrowable(t);
    }

    // ============ Web 框架异常族 ============

    /** HTTP 方法不允许（DELETE on GET-only） */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public Result<Void> handleMethodNotAllowed(HttpRequestMethodNotSupportedException e) {
        log.warn("Method not allowed: {}", e.getMessage());
        return Result.error(ResultCode.METHOD_NOT_ALLOWED);
    }

    /** 缺少必填 query/form 参数 */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public Result<Void> handleMissingParam(MissingServletRequestParameterException e) {
        String msg = "缺少必填参数: " + e.getParameterName();
        log.warn("{}", msg);
        return Result.error(ResultCode.BAD_REQUEST.getCode(), msg);
    }

    /** 请求体格式错误（JSON 解析失败） */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Void> handleUnreadable(HttpMessageNotReadableException e) {
        log.warn("Request body unreadable: {}", e.getMessage());
        return Result.error(ResultCode.BAD_REQUEST.getCode(), "请求体格式错误");
    }

    // ============ Bean Validation 异常 ============

    /** @Valid / @Validated 校验失败 */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result<Void> handleValidation(MethodArgumentNotValidException e) {
        String msg = e.getBindingResult().getFieldErrors().stream()
            .map(FieldError::getDefaultMessage)
            .collect(Collectors.joining("; "));
        log.warn("Validation failed: {}", msg);
        return Result.error(ResultCode.BAD_REQUEST.getCode(), msg);
    }

    // ============ 兜底 ============

    @ExceptionHandler(Exception.class)
    public Result<Void> handleAny(Exception e) {
        log.error("Unexpected exception", e);
        return Result.error(ResultCode.INTERNAL_ERROR);
    }

    /** 兜底（Throwable - 包含 Error 子类） */
    @ExceptionHandler(Throwable.class)
    public Result<Void> handleAnyThrowable(Throwable t) {
        log.error("Unexpected throwable", t);
        return Result.error(ResultCode.INTERNAL_ERROR);
    }
}
