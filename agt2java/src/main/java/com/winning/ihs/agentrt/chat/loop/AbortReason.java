package com.winning.ihs.agentrt.chat.loop;

/**
 * 推理中止原因 — 用于日志归因与线上排查。
 */
public enum AbortReason {
    USER_ABORT("user_abort"),
    MENTION_JUMP("mention_jump"),
    JOB_TIMEOUT("job_timeout"),
    JOB_ORPHAN("job_orphan"),
    HEADLESS_INTERRUPTED("headless_interrupted");

    private final String code;

    AbortReason(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }
}
