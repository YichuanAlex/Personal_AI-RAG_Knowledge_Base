package com.winning.ihs.agentrt.chat.loop;

/**
 * 推理被中止 — 如 mutex 排队期间收到 abort，跳过本次 queued prompt。
 */
public final class AbortedException extends RuntimeException {

    private final String sessionId;

    public AbortedException(String sessionId) {
        super("Session " + sessionId + " aborted");
        this.sessionId = sessionId;
    }

    public String getSessionId() {
        return sessionId;
    }
}
