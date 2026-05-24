package com.winning.ihs.agentrt.core.permiss;

/**
 * 权限错误类型 — 对应 TS 端 ProviderAuth 相关错误。
 * 用户拒绝权限时抛出，包含反馈信息或相关规则集。
 */

/** 用户带反馈拒绝时抛出 — 对应 TS 端 PermissionCorrectedError */
class PermissionCorrectedError extends RuntimeException {
    private final String feedback;  // 用户反馈信息

    public PermissionCorrectedError(String feedback) {
        super("The user rejected permission with feedback: " + feedback);
        this.feedback = feedback;
    }

    public String getFeedback() { return feedback; }
}

/** 配置规则拒绝时抛出 — 对应 TS 端 PermissionDeniedError */
class PermissionDeniedError extends RuntimeException {
    private final Ruleset ruleset;  // 相关的拒绝规则集

    public PermissionDeniedError(Ruleset ruleset) {
        super("The user has specified a rule which prevents you from using this specific tool call. "
                + "Relevant rules: " + ruleset);
        this.ruleset = ruleset;
    }

    public Ruleset getRuleset() { return ruleset; }
}