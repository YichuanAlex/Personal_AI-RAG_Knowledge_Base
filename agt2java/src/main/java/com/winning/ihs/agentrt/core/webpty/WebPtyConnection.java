package com.winning.ihs.agentrt.core.webpty;


/**
 * PTY 连接管理 — 对应 TS webpty/WebPtyConnection.ts 1:1。
 *
 * TS WebPtyConnection 管理 PTY 会话的 WebSocket 连接。
 *
 * Java 版：结构 1:1 对齐（WebSocket 由 WebPtyWebSocketHandler 处理）。
 */
public class WebPtyConnection {
    private String sessionID;                  // 所属会话 ID
    private String connectionID;               // 连接唯一标识
    private long connectedAt;                  // 连接时间戳
    private boolean active = true;             // 连接是否活跃


    public WebPtyConnection() { }


}