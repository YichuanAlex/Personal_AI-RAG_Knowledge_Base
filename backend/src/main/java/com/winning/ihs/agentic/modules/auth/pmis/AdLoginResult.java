package com.winning.ihs.agentic.modules.auth.pmis;

/** PMIS 工号密码校验结果（区分密码错误 vs 服务不可用）。 */
public record AdLoginResult(boolean ok, boolean passwordMismatch, String errorMessage) {

    public static AdLoginResult success() {
        return new AdLoginResult(true, false, null);
    }

    public static AdLoginResult passwordWrong() {
        return new AdLoginResult(false, true, "用户名或密码错误");
    }

    public static AdLoginResult pmisUnavailable(String message) {
        return new AdLoginResult(false, false, message);
    }
}
