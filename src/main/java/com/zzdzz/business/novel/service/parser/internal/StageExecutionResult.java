package com.zzdzz.business.novel.service.parser.internal;

/**
 * 阶段执行结果。
 *
 * <p>用于 {@link AbstractParseStageService} 模板方法中，子类返回执行结果，
 * 基类根据 {@code success} 决定推进 / 失败处理。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public final class StageExecutionResult {

    private final boolean success;
    private final String errorCode;
    private final String errorMessage;

    private StageExecutionResult(boolean success, String errorCode, String errorMessage) {
        this.success = success;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
    }

    public static StageExecutionResult success() {
        return new StageExecutionResult(true, null, null);
    }

    public static StageExecutionResult failure(String errorCode, String errorMessage) {
        return new StageExecutionResult(false, errorCode, errorMessage);
    }

    public boolean isSuccess() {
        return success;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }
}