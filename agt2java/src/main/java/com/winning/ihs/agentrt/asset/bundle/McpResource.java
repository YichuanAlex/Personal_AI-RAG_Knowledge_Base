package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.core.config.McpConfig;

/** MCP 资源条目 — 来自 bundle 扫描。 */
public class McpResource {

    private final String name;
    private final McpConfig config;
    private final String bundleId;
    private final int priority;

    public McpResource(String name, McpConfig config, String bundleId, int priority) {
        this.name = name;
        this.config = config;
        this.bundleId = bundleId;
        this.priority = priority;
    }

    public String name() { return name; }

    public McpConfig config() { return config; }

    public String bundleId() { return bundleId; }

    public int priority() { return priority; }
}
