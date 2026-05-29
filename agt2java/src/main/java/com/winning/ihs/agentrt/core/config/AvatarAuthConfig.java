package com.winning.ihs.agentrt.core.config;

/**
 * Avatar / Git 仓库认证配置 — 对应 TS ConfigAvatarAuth。
 */
public class AvatarAuthConfig {
    private String username;
    private String password;

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
}