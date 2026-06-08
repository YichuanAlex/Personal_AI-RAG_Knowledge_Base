package com.winning.ihs.agentrt.base.model;

/**
    * 通用响应结果封装类 — 包含 code、message、data 三个字段
    * 提供 success/error 静态工厂方法方便构建
 */
public class Result<T> {
    private int code; // 状态码（200=成功，500=错误）
    private String message; // 消息描述
    private T data; // 响应数据

    /** 构建成功结果（带数据） */
    public static <T> Result<T> success(T data) {
        Result<T> r = new Result<>();
        r.code = 200;
        r.message = "OK";
        r.data = data;
        return r;
    }

    /** 构建成功结果（无数据） */
    public static <T> Result<T> success() {
        Result<T> r = new Result<>();
        r.code = 200;
        r.message = "OK";
        return r;
    }

    /** 构建错误结果（指定状态码和消息） */
    public static <T> Result<T> error(int code, String message) {
        Result<T> r = new Result<>();
        r.code = code;
        r.message = message;
        return r;
    }

    /** 构建错误结果（默认 500 状态码） */
    public static <T> Result<T> error(String message) {
        Result<T> r = new Result<>();
        r.code = 500;
        r.message = message;
        return r;
    }

    public Result() { }

    public int getCode() { return code; }
    public void setCode(int code) { this.code = code; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public T getData() { return data; }
    public void setData(T data) { this.data = data; }
}