package com.winning.ihs.agentrt.base.server;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.util.Base64;
import java.util.Map;

/**
 * Server authentication — mirrors TS ServerAuth.ts 1:1.
 *
 * @Component, validates API key/token for requests.
 * Method: authenticate(String token) → boolean
 * Method: getAuthHeader() → String
 */
public class ServerAuth {

    public ServerAuth() { INSTANCE = this; }
    public static volatile ServerAuth INSTANCE;
    /** 服务端统一日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(ServerAuth.class);


    /**
     * Authenticate a request token — mirrors TS ServerAuth.authenticate(token).
     * Checks against configured server username/password.
     */

    public boolean authenticate(String token) {
        if (token == null || token.isEmpty()) {
            return false;
        }

        String username = AgentRTProp.INSTANCE.getServer().getUsername();
        String password = AgentRTProp.INSTANCE.getServer().getPassword();

        // 若未配置鉴权，允许所有请求通过
        if (username == null || username.isEmpty()) {
            return true;
        }

        // 解码 Basic Auth 令牌：Base64(username:password)
        try {
            String decoded = new String(Base64.getDecoder().decode(token));
            String[] parts = decoded.split(":", 2);
            if (parts.length != 2) {
                return false;
            }
            return parts[0].equals(username) && parts[1].equals(password);
        } catch (Exception e) {
            log.warn("Auth token decode failed: {}", e.getMessage());
            return false;
        }
    }

    /**
     * Get the expected auth header value — mirrors TS ServerAuth.getAuthHeader().
     * Returns Base64-encoded username:password for Basic auth.
     */
    public String getAuthHeader() {
        String username = AgentRTProp.INSTANCE.getServer().getUsername();
        String password = AgentRTProp.INSTANCE.getServer().getPassword();

        if (username == null || username.isEmpty()) {
            return "";
        }

        return "Basic " + Base64.getEncoder().encodeToString(
                (username + ":" + (password != null ? password : "")).getBytes()
        );
    }
}