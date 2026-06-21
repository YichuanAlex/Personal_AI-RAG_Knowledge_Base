package com.winning.ihs.agentrt.chat.group;

/** 群组用户话语分类（v0.6）。 */
public enum UtteranceKind {
    OPEN_TOPIC,
    DIRECT_QA,
    /** 点评/评价会话内已有内容，非重做全量分析 */
    DIRECT_REVIEW,
    DIRECT_TASK,
    CONTINUE,
    /** 用户 /结束 — 请求总管收尾并 pauseOrchestrator */
    CLOSE_REQUEST,
    EXECUTE,
    NEUTRAL
}
