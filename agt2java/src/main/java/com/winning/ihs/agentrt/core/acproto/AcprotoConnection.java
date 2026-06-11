package com.winning.ihs.agentrt.core.acproto;


/**
 * ACP connection management — mirrors TS agent/acproto/AcprotoConnection.ts 1:1.
 */
public class AcprotoConnection {
    private String clientID; // 客户端标识
    private String status; // 连接状态
    private long lastActive; // 最后活跃时间戳


    public AcprotoConnection() { }


}