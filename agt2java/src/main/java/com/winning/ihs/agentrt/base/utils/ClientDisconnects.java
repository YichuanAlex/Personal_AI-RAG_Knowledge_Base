package com.winning.ihs.agentrt.base.utils;

import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import java.io.IOException;

/**
    * 客户端断连检测 — 检测异步/SSE 连接的客户端断开（Broken pipe 等）
    * 这些是预期行为，不应作为服务器错误记录或写入 JSON 错误响应
 */
public final class ClientDisconnects {

    private ClientDisconnects() {} // 禁止实例化

    /** 判断异常是否为客户端断连导致的 */
    public static boolean isDisconnect(Throwable t) {
        for (Throwable cur = t; cur != null; cur = cur.getCause()) {
            if (cur instanceof AsyncRequestNotUsableException) {
                return true;
            }
            if (cur instanceof IOException io) {
                String msg = io.getMessage();
                if (msg != null && (msg.contains("Broken pipe") || msg.contains("Connection reset"))) {
                    return true;
                }
            }
            String msg = cur.getMessage();
            if (msg != null && (msg.contains("disconnected client")
                    || msg.contains("Broken pipe")
                    || msg.contains("Connection reset"))) {
                return true;
            }
        }
        return false;
    }
}
