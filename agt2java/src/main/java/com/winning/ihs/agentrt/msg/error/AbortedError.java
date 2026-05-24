package com.winning.ihs.agentrt.msg.error;

/**
 * Aborted error — mirrors TS MessageError.AbortedError.
 */
// 消息中止错误，对应 TS 侧的 MessageError.AbortedError 类型
public class AbortedError {
    private String name = "MessageAbortedError"; // 错误名称，固定为 MessageAbortedError
    private String message; // 错误描述信息

    public AbortedError() { }
    // 带错误信息的构造方法
    public AbortedError(String message) { this.message = message; }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }

    // 构建器模式入口
    public static AbortedErrorBuilder builder() { return new AbortedErrorBuilder(); }

    // 中止错误的构建器类
    public static class AbortedErrorBuilder {
        private String message; // 待构建的错误信息
        public AbortedErrorBuilder message(String message) { this.message = message; return this; } // 设置错误信息
        // 构建并返回 AbortedError 实例
        public AbortedError build() { return new AbortedError(message); }
    }
}