package com.lecturesignplatform.common.result;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 统一响应体。全项目所有接口必须返回 {@code Result<T>}，禁止直接返回实体或 Map。
 *
 * <p>约定：{@code code == 0} 表示成功，非 0 一律视为业务失败，
 * 前端拦截器只看 {@code code}，不看 HTTP 状态码（HTTP 状态始终 200）。</p>
 *
 * @param <T> 业务数据类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Result<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 业务状态码，0 为成功，其余见 {@link ResultCode} */
    private int code;

    /** 提示信息，失败时前端直接 toast 显示 */
    private String msg;

    /** 业务数据，失败时为 null */
    private T data;

    /**
     * 是否成功。加 {@code @JsonIgnore} 是必要的：Jackson 会把 {@code isSuccess()}
     * 序列化成响应体里的 {@code "success": true} 字段，而前端只认 {@code code}，
     * 多出来的字段是噪音，也会让接口文档看起来结构不清晰。
     */
    @JsonIgnore
    public boolean isSuccess() {
        return this.code == ResultCode.SUCCESS.getCode();
    }

    public static <T> Result<T> ok() {
        return new Result<>(ResultCode.SUCCESS.getCode(), ResultCode.SUCCESS.getMessage(), null);
    }

    public static <T> Result<T> ok(T data) {
        return new Result<>(ResultCode.SUCCESS.getCode(), ResultCode.SUCCESS.getMessage(), data);
    }

    public static <T> Result<T> ok(String msg, T data) {
        return new Result<>(ResultCode.SUCCESS.getCode(), msg, data);
    }

    public static <T> Result<T> fail(ResultCode resultCode) {
        return new Result<>(resultCode.getCode(), resultCode.getMessage(), null);
    }

    /** 覆盖默认提示语，用于带上更具体的信息（如"名额已满，已加入候补第 3 位"） */
    public static <T> Result<T> fail(ResultCode resultCode, String msg) {
        return new Result<>(resultCode.getCode(), msg, null);
    }

    public static <T> Result<T> fail(int code, String msg) {
        return new Result<>(code, msg, null);
    }
}
