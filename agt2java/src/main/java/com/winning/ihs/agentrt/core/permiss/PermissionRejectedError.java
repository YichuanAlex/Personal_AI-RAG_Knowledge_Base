package com.winning.ihs.agentrt.core.permiss;

/**
 * 用户无反馈拒绝时抛出 — 对应 TS 端 PermissionRejectedError。
 */
public class PermissionRejectedError extends RuntimeException {
    public PermissionRejectedError() {
        super("The user rejected permission to use this specific tool call.");
    }
}