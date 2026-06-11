package com.winning.ihs.agentrt.chat.handler;

/** 循环后结果类型 — 对应 TS AfterLoopResult = "compact" | "stop" | "continue" */
public enum AfterLoopResult {
    COMPACT,
    STOP,
    CONTINUE,
    SUSPEND
}
