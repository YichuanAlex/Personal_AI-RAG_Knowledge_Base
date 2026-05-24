package com.winning.ihs.agentrt.base.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.Map;

/**
 * Server configuration holder — mirrors TS Server.ts 1:1.
 *
 * Holds server port, host, etc.
 * Reads from AgentRTProperties.
 */
public class Server {
    public static volatile Server INSTANCE;
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(Server.class);

    // 构造时打印服务器配置信息
    public Server() {
        log.info("Server config: port={}, hostname={}",
                AgentRTProp.INSTANCE.getServer().getPort(),
                AgentRTProp.INSTANCE.getServer().getHostname());
        INSTANCE = this;
    }

    /**
     * Get server port — mirrors TS Server.port.
     */

    public int getPort() {
        return AgentRTProp.INSTANCE.getServer().getPort();
    }

    /**
     * Get server hostname — mirrors TS Server.hostname.
     */
    public String getHostname() {
        return AgentRTProp.INSTANCE.getServer().getHostname();
    }

    /**
     * Check if auth is configured — mirrors TS Server.hasAuth.
     */
    public boolean hasAuth() {
        String username = AgentRTProp.INSTANCE.getServer().getUsername();
        return username != null && !username.isEmpty();
    }

    /**
     * Get full server address string.
     */
    public String getAddress() {
        return AgentRTProp.INSTANCE.getServer().getHostname() + ":" + AgentRTProp.INSTANCE.getServer().getPort();
    }

        /** 获取服务端日志记录器实例 */
    public static final Logger getLog() { return log; }
    }
