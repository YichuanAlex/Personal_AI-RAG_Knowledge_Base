package com.winning.ihs.agentrt.core.mcpsdk;

/**
    * OAuth 回调结果 record — 封装 OAuth 授权码回调的返回数据
    * 包含授权码(code)、状态令牌(state)、成功标志(success)和错误信息(error)
 */
public record CallbackResult(String code, String state, boolean success, String error) {
    /** 构建成功结果 — 包含授权码和状态令牌 */
    public static CallbackResult success(String code, String state) {
        return new CallbackResult(code, state, true, null);
    }

    /** 构建失败结果 — 仅包含错误信息 */
    public static CallbackResult failure(String error) {
        return new CallbackResult(null, null, false, error);
    }
}