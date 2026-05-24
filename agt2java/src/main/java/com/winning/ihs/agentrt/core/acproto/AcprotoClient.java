package com.winning.ihs.agentrt.core.acproto;

import java.util.List;

/**
 * ACP client definition — mirrors TS agent/acproto/AcprotoClient.ts 1:1.
 */
public class AcprotoClient {
    private String id; // 客户端唯一标识
    private String name; // 客户端名称
    private String type; // 客户端类型
    private List<String> capabilities; // 客户端支持的能力列表
    private boolean connected; // 是否已连接

    public AcprotoClient() { }

    public AcprotoClient(String id, String name, String type, List<String> capabilities, boolean connected) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.capabilities = capabilities;
        this.connected = connected;
    }

    public String getId() { return this.id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return this.name; }
    public void setName(String name) { this.name = name; }
    public String getType() { return this.type; }
    public void setType(String type) { this.type = type; }
    public List<String> getCapabilities() { return this.capabilities; }
    public void setCapabilities(List<String> capabilities) { this.capabilities = capabilities; }
    public boolean isConnected() { return this.connected; }
    public void setConnected(boolean connected) { this.connected = connected; }
}