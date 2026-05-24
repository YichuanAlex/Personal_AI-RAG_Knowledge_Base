package com.winning.ihs.agentrt.core.acproto;

/**
 * Transport layer for ACP — mirrors TS agent/acproto/AcprotoTransport.ts 1:1.
 */
public class AcprotoTransport {

    /** 传输层类型枚举 */
    public enum TransportType {
        WEBSOCKET, // WebSocket 传输
        HTTP, // HTTP 传输
        STDIO // 标准输入输出传输
    }
}