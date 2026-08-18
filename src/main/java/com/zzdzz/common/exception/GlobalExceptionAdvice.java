package com.zzdzz.common.exception;

import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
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
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.stream.Collectors;

/**
 * 全局异常处理（重构版，2026-07-30 + Q4 重构 2026-08-15）。
 *
 * <p>设计改进：
 * <ul>
 *   <li>🆕 集成 {@link ErrorCodeTranslatorChain}：基建异常（乐观锁、唯一约束等）
 *       通过责任链映射到业务错误码，不再全部走 3000 兜底</li>
 *   <li>🆕 补充 Web 异常族（405/400/404 等），返回精准业务码</li>
 *   <li>🆕 MethodArgumentNotValidException 返回 BAD_REQUEST 而非 2000（语义更准）</li>
 *   <li>🆕 NoResourceFoundException 返回 DATA_NOT_FOUND 而非 INTERNAL_ERROR
 *       （URL 拼错/路由缺失不再污染 ERROR 日志）</li>
 *   <li>🆕 [Q4 重构 2026-08-15] 请求体格式错误细分 4 类（2110-2113）：
 *       <ul>
 *         <li>2110 JSON_SYNTAX_ERROR：JsonParseException（缺括号/逗号等）</li>
 *         <li>2111 FIELD_TYPE_MISMATCH：InvalidFormatException（String→Long 等）</li>
 *         <li>2112 FIELD_FORMAT_INVALID：MismatchedInputException（非 InvalidFormat）</li>
 *         <li>2113 UNSUPPORTED_MEDIA_TYPE：HttpMediaTypeNotSupportedException</li>
 *       </ul>
 *   </li>
 * </ul>
 *
 * <p>修复的关键 bug：
 * <ul>
 *   <li>🐛 #2：OptimisticLockingFailureException 现在 → 3001 OPTIMISTIC_LOCK
 *       （之前 → 3000 INTERNAL_ERROR）</li>
 *   <li>🆕 DataIntegrityViolationException 现在按 constraint name 路由到
 *       4123/4125/1009/6201/3006（之前 → 3000）</li>
 *   <li>🆕 [Q4] 请求体格式错误细分 4 类，前端可针对 code 走不同 UI 提示</li>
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

    /**
     * 静态资源未找到（前端 URL 拼错或后端路由缺失时的兜底）。
     *
     * <p>典型场景：P3-Day 0 阶段 client-ui 把 {@code /api/me} 拼成了错误路径
     * （实际是 {@code /api/client/me}），Spring 6.x 默认 fallback 到
     * {@code ResourceHttpRequestHandler} 抛 {@link NoResourceFoundException}，
     * 被 {@code Exception} 兜底当成 ERROR 打印，污染日志。
     *
     * <p>用 {@code DATA_NOT_FOUND(2001)} 而非新建 {@code NOT_FOUND} 通用码 —— 避免
     * 破坏现有 12+ 个 {@code *_NOT_FOUND} 业务码的命名一致性（按"数据不存在"理解最自然）。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public Result<Void> handleNoResource(NoResourceFoundException e) {
        String path = e.getResourcePath();
        String msg = "请求路径不存在: " + (path == null ? "" : "/" + path);
        log.warn("Static resource not found: {}", msg);
        return Result.error(ResultCode.DATA_NOT_FOUND.getCode(), msg);
    }

    /** 缺少必填 query/form 参数 */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public Result<Void> handleMissingParam(MissingServletRequestParameterException e) {
        String msg = "缺少必填参数: " + e.getParameterName();
        log.warn("{}", msg);
        return Result.error(ResultCode.BAD_REQUEST.getCode(), msg);
    }

    /**
     * [2026-08-19 新增] 上传文件超过 multipart 大小限制。
     *
     * <p>背景：TXT 长篇小说可达 10MB+，Spring 默认 max-request-size=10MB 直接拒绝，
     * 此前无专门 handler → 走 3000 兜底（误导性"服务器内部错误"）。
     * 现返回 6306 NOVEL_PARSE_FILE_TOO_LARGE + 人类可读大小提示。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public Result<Void> handleMaxUploadSize(MaxUploadSizeExceededException e) {
        long max = e.getMaxUploadSize();
        String limit = max > 0 ? formatBytes(max) : "未知";
        String msg = "上传文件过大（当前限制 " + limit + "），请压缩后重试";
        log.warn("Max upload size exceeded: {} (limit={})", e.getMessage(), limit);
        return Result.error(ResultCode.NOVEL_PARSE_FILE_TOO_LARGE.getCode(), msg);
    }

    private static String formatBytes(long bytes) {
        if (bytes >= 1024 * 1024) {
            return (bytes / 1024 / 1024) + "MB";
        }
        if (bytes >= 1024) {
            return (bytes / 1024) + "KB";
        }
        return bytes + "B";
    }

    /**
     * [Q4 重构 2026-08-15] 请求体格式错误细分：按 cause Jackson 子异常类型分发到 2110/2111/2112。
     *
     * <p>判定顺序（重要）：
     * <ol>
     *   <li>{@link JsonParseException} → 2110（语法错：缺括号/逗号/引号等）</li>
     *   <li>{@link InvalidFormatException} → 2111（字段类型错：String→Long 等；
     *       注意 InvalidFormatException 是 MismatchedInputException 子类，必须先判）</li>
     *   <li>{@link MismatchedInputException} → 2112（字段格式错：日期/枚举值等非类型问题）</li>
     *   <li>兜底：返回 2000 BAD_REQUEST + "请求体格式错误"（保持兼容）</li>
     * </ol>
     *
     * <p>message 策略：透传 Jackson 原生 message（含行号列号/字段路径/期望类型）+ 业务前缀。
     * 不做正则解析异常 message —— Jackson 原生 message 已经包含足够信息。
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result<Void> handleUnreadable(HttpMessageNotReadableException e) {
        Throwable cause = e.getCause();
        String rawMsg = cause != null ? cause.getMessage() : e.getMessage();

        if (cause instanceof JsonParseException jpe) {
            log.warn("JSON syntax error: {}", rawMsg);
            return Result.error(ResultCode.JSON_SYNTAX_ERROR.getCode(),
                    "JSON 语法错误: " + rawMsg);
        }
        if (cause instanceof InvalidFormatException ife) {
            log.warn("Field type mismatch: {}", rawMsg);
            return Result.error(ResultCode.FIELD_TYPE_MISMATCH.getCode(),
                    "字段类型错误: " + rawMsg);
        }
        if (cause instanceof MismatchedInputException mie) {
            log.warn("Field format invalid: {}", rawMsg);
            return Result.error(ResultCode.FIELD_FORMAT_INVALID.getCode(),
                    "字段格式错误: " + rawMsg);
        }
        // 兜底：保持原行为（2000 + 硬编码 message），不破坏既有 E2E 断言
        log.warn("Request body unreadable: {}", rawMsg);
        return Result.error(ResultCode.BAD_REQUEST.getCode(), "请求体格式错误");
    }

    /**
     * [Q4 重构 2026-08-15 新增] Content-Type 错误 / 缺失。
     *
     * <p>触发场景：前端发 text/plain / application/xml / 没设 Content-Type 等。
     * 原本由 Spring 默认 415 返回 + 框架默认 body，与项目其他 Result 响应体格式不一致。
     * 现在统一返回 2113 + 标准 Result 体。
     */
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public Result<Void> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException e) {
        String contentType = e.getContentType() != null ? e.getContentType().toString() : "(none)";
        String msg = "不支持的 Content-Type: " + contentType + " (期望 application/json)";
        log.warn("Unsupported media type: {}", contentType);
        return Result.error(ResultCode.UNSUPPORTED_MEDIA_TYPE.getCode(), msg);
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
