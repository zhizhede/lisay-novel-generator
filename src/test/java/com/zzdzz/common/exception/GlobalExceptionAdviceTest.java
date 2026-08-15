package com.zzdzz.common.exception;

import com.fasterxml.jackson.core.JsonLocation;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.InvalidFormatException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import com.zzdzz.common.exception.errorcode.ErrorCodeTranslatorChain;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * GlobalExceptionAdvice 单元测试（Q4 重构 4 个新 @ExceptionHandler）。
 *
 * <p>覆盖：
 * <ul>
 *   <li>2110 JSON_SYNTAX_ERROR：cause = JsonParseException</li>
 *   <li>2111 FIELD_TYPE_MISMATCH：cause = InvalidFormatException</li>
 *   <li>2112 FIELD_FORMAT_INVALID：cause = MismatchedInputException（非 InvalidFormat）</li>
 *   <li>2113 UNSUPPORTED_MEDIA_TYPE：HttpMediaTypeNotSupportedException</li>
 *   <li>兜底：cause 不是 Jackson 异常时返回 2000 BAD_REQUEST</li>
 * </ul>
 *
 * <p>注意：使用 standaloneSetup，绕过 @ControllerAdvice 的扫描和 ErrorCodeTranslatorChain 的依赖。
 */
@DisplayName("GlobalExceptionAdvice 单元测试（请求体格式错误细分）")
class GlobalExceptionAdviceTest {

    private GlobalExceptionAdvice advice;

    @BeforeEach
    void setUp() {
        // ErrorCodeTranslatorChain 在本测试不涉及（只测请求体格式错误分支）
        // 传 null 触发 handleInfra 的兼容分支
        advice = new GlobalExceptionAdvice(null);
    }

    @Nested
    @DisplayName("2110 JSON_SYNTAX_ERROR")
    class JsonSyntaxError {

        @Test
        @DisplayName("cause 是 JsonParseException 时返回 2110")
        void shouldReturn2110ForJsonParseException() throws IOException {
            // 构造 JsonParseException（JsonLocation 构造参数：sourceRef, totalOffset, lineNr, colNr）
            JsonLocation loc = new JsonLocation(null, 100L, 12, 5);
            JsonParseException jpe = new JsonParseException(null, "Unexpected character ('}' (code 125))", loc);

            HttpMessageNotReadableException e = wrapWithCause(jpe);
            Result<Void> r = advice.handleUnreadable(e);

            assertThat(r.getCode()).isEqualTo(2110);
            assertThat(r.getMessage())
                    .startsWith("JSON 语法错误:")
                    .contains("Unexpected character")
                    .contains("line: 12")
                    .contains("column: 5");
        }

        @Test
        @DisplayName("cause 是 JsonParseException 时 Result.error 自动注入 traceId=null（MDC 空）")
        void shouldHaveNullTraceId() throws IOException {
            JsonParseException jpe = new JsonParseException(null, "syntax error");
            Result<Void> r = advice.handleUnreadable(wrapWithCause(jpe));
            assertThat(r.getTraceId()).isNull();
        }
    }

    @Nested
    @DisplayName("2111 FIELD_TYPE_MISMATCH")
    class FieldTypeMismatch {

        @Test
        @DisplayName("cause 是 InvalidFormatException 时返回 2111")
        void shouldReturn2111ForInvalidFormatException() throws IOException {
            // InvalidFormatException 模拟：String 塞给 Long 字段
            InvalidFormatException ife = InvalidFormatException.from(
                    (JsonParser) null,
                    "Cannot deserialize value of type `java.lang.Long` from String \"abc\"",
                    "abc",
                    Long.class);

            HttpMessageNotReadableException e = wrapWithCause(ife);
            Result<Void> r = advice.handleUnreadable(e);

            assertThat(r.getCode()).isEqualTo(2111);
            assertThat(r.getMessage())
                    .startsWith("字段类型错误:")
                    .contains("Long")
                    .contains("abc");
        }
    }

    @Nested
    @DisplayName("2112 FIELD_FORMAT_INVALID")
    class FieldFormatInvalid {

        @Test
        @DisplayName("cause 是 MismatchedInputException（非 InvalidFormatException）时返回 2112")
        void shouldReturn2112ForMismatchedInputException() throws IOException {
            // MismatchedInputException 是抽象类，用 from() 工厂构造
            JsonMappingException.Reference ref = new JsonMappingException.Reference(null, "publishDate");
            MismatchedInputException mie = MismatchedInputException.from(
                    (JsonParser) null,
                    java.time.LocalDate.class,
                    "Cannot deserialize value of type `java.time.LocalDate` from String \"2026-13-32\"");

            HttpMessageNotReadableException e = wrapWithCause(mie);
            Result<Void> r = advice.handleUnreadable(e);

            assertThat(r.getCode()).isEqualTo(2112);
            assertThat(r.getMessage())
                    .startsWith("字段格式错误:")
                    .contains("LocalDate")
                    .contains("2026-13-32");
        }

        @Test
        @DisplayName("InvalidFormatException 优先匹配 2111（子类判定顺序：先 2111 再 2112）")
        void shouldPrioritizeInvalidFormatOverMismatchedInput() throws IOException {
            // 验证 instanceof 链顺序：InvalidFormatException extends MismatchedInputException
            InvalidFormatException ife = InvalidFormatException.from(
                    (JsonParser) null, "type error", "x", Integer.class);

            Result<Void> r = advice.handleUnreadable(wrapWithCause(ife));
            // 必须命中 2111，不是 2112
            assertThat(r.getCode()).isEqualTo(2111);
        }
    }

    @Nested
    @DisplayName("2113 UNSUPPORTED_MEDIA_TYPE")
    class UnsupportedMediaType {

        @Test
        @DisplayName("Content-Type 是 text/plain 时返回 2113")
        void shouldReturn2113ForTextPlain() {
            // Spring 6.x：HttpMediaTypeNotSupportedException(String contentType, ...) 构造时
            // getContentType() 会从 String 解析为 MediaType 对象，所以能从 e.getContentType() 拿回
            HttpMediaTypeNotSupportedException e =
                    new HttpMediaTypeNotSupportedException(MediaType.TEXT_PLAIN,
                            Arrays.asList(MediaType.APPLICATION_JSON));
            Result<Void> r = advice.handleUnsupportedMediaType(e);

            assertThat(r.getCode()).isEqualTo(2113);
            assertThat(r.getMessage())
                    .startsWith("不支持的 Content-Type:")
                    .contains("text/plain");
        }

        @Test
        @DisplayName("Content-Type 是 application/xml 时返回 2113")
        void shouldReturn2113ForApplicationXml() {
            HttpMediaTypeNotSupportedException e =
                    new HttpMediaTypeNotSupportedException(MediaType.APPLICATION_XML,
                            Arrays.asList(MediaType.APPLICATION_JSON));
            Result<Void> r = advice.handleUnsupportedMediaType(e);

            assertThat(r.getCode()).isEqualTo(2113);
            assertThat(r.getMessage()).contains("application/xml");
        }

        @Test
        @DisplayName("使用 ResultCode.UNSUPPORTED_MEDIA_TYPE 常量构造（验证码值一致性）")
        void shouldMatchResultCodeConstant() {
            assertThat(ResultCode.UNSUPPORTED_MEDIA_TYPE.getCode()).isEqualTo(2113);
            HttpMediaTypeNotSupportedException e =
                    new HttpMediaTypeNotSupportedException(MediaType.TEXT_PLAIN,
                            Arrays.asList(MediaType.APPLICATION_JSON));
            Result<Void> r = advice.handleUnsupportedMediaType(e);
            assertThat(r.getCode()).isEqualTo(ResultCode.UNSUPPORTED_MEDIA_TYPE.getCode());
        }
    }

    @Nested
    @DisplayName("兜底：非 Jackson 子异常")
    class Fallback {

        @Test
        @DisplayName("cause 不是 Jackson 异常时返回 2000 BAD_REQUEST（保持兼容）")
        void shouldFallbackToBadRequest() throws IOException {
            // 模拟 HttpMessageNotReadableException 包装一个非 Jackson 异常
            RuntimeException otherCause = new RuntimeException("some other error");
            HttpMessageNotReadableException e = new HttpMessageNotReadableException(
                    "Request body is missing", otherCause, mockHttpInputMessage());

            Result<Void> r = advice.handleUnreadable(e);
            assertThat(r.getCode()).isEqualTo(2000);
            assertThat(r.getMessage()).isEqualTo("请求体格式错误");
        }
    }

    /**
     * 工具方法：用 Jackson 子异常包装成 HttpMessageNotReadableException。
     */
    private HttpMessageNotReadableException wrapWithCause(Throwable jacksonCause) {
        return new HttpMessageNotReadableException(
                "JSON parse error", jacksonCause, mockHttpInputMessage());
    }

    private HttpInputMessage mockHttpInputMessage() {
        return new HttpInputMessage() {
            @Override
            public java.io.InputStream getBody() {
                return new ByteArrayInputStream(new byte[0]);
            }
            @Override
            public org.springframework.http.HttpHeaders getHeaders() {
                return new org.springframework.http.HttpHeaders();
            }
        };
    }
}
