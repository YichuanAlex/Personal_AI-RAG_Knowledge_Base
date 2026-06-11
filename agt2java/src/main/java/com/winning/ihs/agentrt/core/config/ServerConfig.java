package com.winning.ihs.agentrt.core.config;

/**
 * 服务器配置 — 描述 HTTP 服务监听端口、主机名及认证信息。
 * 镜像 TS ConfigInfoServer。
 */
public class ServerConfig {
    private int port = 5700; // 服务监听端口
    private String hostname = "0.0.0.0"; // 服务监听主机名
    private String username; // 服务认证用户名
    private String password; // 服务认证密码

    public int getPort() { return port; }
    public void setPort(int port) { this.port = port; }
    public String getHostname() { return hostname; }
    public void setHostname(String hostname) { this.hostname = hostname; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
}