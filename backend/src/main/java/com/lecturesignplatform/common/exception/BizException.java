package com.lecturesignplatform.common.exception;

import com.lecturesignplatform.common.result.ResultCode;
import lombok.Getter;

/**
 * 业务异常。所有可预期的失败都抛这个，由 {@link GlobalExceptionHandler} 统一转成 {@code Result}。
 *
 * <p>禁止用 {@code RuntimeException("xxx")} 表达业务失败——那样前端拿不到错误码，也没法区分
 * "名额已满"和"系统异常"。系统级异常（NullPointerException 等）不要 catch 后再包装，
 * 交给全局处理器兜底即可。</p>
 */
@Getter
public class BizException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int code;

    public BizException(ResultCode resultCode) {
        super(resultCode.getMessage());
        this.code = resultCode.getCode();
    }

    /** 带更具体提示语，例如"名额已满，已加入候补第 3 位" */
    public BizException(ResultCode resultCode, String message) {
        super(message);
        this.code = resultCode.getCode();
    }

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    /** 业务失败不需要堆栈，省掉填充开销 */
    @Override
    public synchronized Throwable fillInStackTrace() {
        return this;
    }
}
