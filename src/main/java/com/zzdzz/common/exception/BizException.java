package com.zzdzz.common.exception;

import com.zzdzz.common.result.ResultCode;
import lombok.Getter;

/**
 * 业务异常
 */
@Getter
public class BizException extends RuntimeException {

    private final int code;

    public BizException(ResultCode rc) {
        super(rc.getMessage());
        this.code = rc.getCode();
    }

    public BizException(ResultCode rc, String message) {
        super(message);
        this.code = rc.getCode();
    }

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    public BizException(ResultCode rc, Throwable cause) {
        super(rc.getMessage(), cause);
        this.code = rc.getCode();
    }

    public BizException(ResultCode rc, String message, Throwable cause) {
        super(message, cause);
        this.code = rc.getCode();
    }
}