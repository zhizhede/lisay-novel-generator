package com.zzdzz.ai.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 连通性测试结果 VO（P2-now 2026-07-26）。
 *
 * <p>走真实 chat：发一个超短 prompt（{@code max_tokens=1, prompt="ping"}），
 * 200/401/超时/网络异常都如实回填。
 */
@Value
@Builder(toBuilder = true)
public class ConnectivityTestResultVO {

    /** 是否成功（HTTP 2xx + 拿到非空 content 即视为成功）。 */
    boolean success;

    /** HTTP 状态码（无 HTTP 层错误时填 0）。 */
    int httpStatus;

    /** 远端响应原文（截前 500 字符，避免日志爆炸）。 */
    String responseSnippet;

    /** 错误信息（失败时填；成功时为 null）。 */
    String errorMessage;

    /** 错误码（成功时为 null；失败时为 {@link com.zzdzz.common.result.ResultCode} code）。 */
    Integer errorCode;

    /** 耗时毫秒。 */
    long latencyMillis;

    /** 实际使用的模型 code（与请求传入一致）。 */
    String usedModelCode;

    /** 实际使用的 provider code。 */
    String usedProviderCode;

    OffsetDateTime testedAt;
}