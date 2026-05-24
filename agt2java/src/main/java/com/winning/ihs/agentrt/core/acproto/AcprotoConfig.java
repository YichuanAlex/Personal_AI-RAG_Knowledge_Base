package com.winning.ihs.agentrt.core.acproto;


/**
 * ACP configuration — mirrors TS agent/acproto/AcprotoConfig.ts 1:1.
 */
public class AcprotoConfig {
    private boolean enabled = false; // 是否启用 ACP
    private int maxClients = 5; // 最大客户端连接数
    private int timeout = 30000; // 超时时间（毫秒）


    public AcprotoConfig() { }

    public AcprotoConfig(boolean enabled) {
        this.enabled = enabled;
    }


}