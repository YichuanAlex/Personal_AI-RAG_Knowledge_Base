package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.core.config.DatasourceConfig;

import java.util.LinkedHashMap;
import java.util.Map;

/** 工作区级数据源连接凭据（运行时内存，按 workspace + datasource 隔离） */
public class WorkspaceDbConnectionContext {

    private String datasourceId = "";
    private String jdbcUrl = "";
    private String username = "";
    private String password = "";
    private String driverClassName = "";
    private int connectionTimeoutMs = 5_000;
    private String status = "disconnected";
    private long connectedAt;

    public String getDatasourceId() {
        return datasourceId;
    }

    public void setDatasourceId(String datasourceId) {
        this.datasourceId = datasourceId != null ? datasourceId.trim() : "";
    }

    public String getJdbcUrl() {
        return jdbcUrl;
    }

    public void setJdbcUrl(String jdbcUrl) {
        this.jdbcUrl = jdbcUrl != null ? jdbcUrl.trim() : "";
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username != null ? username.trim() : "";
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password != null ? password : "";
    }

    public String getDriverClassName() {
        return driverClassName;
    }

    public void setDriverClassName(String driverClassName) {
        this.driverClassName = driverClassName != null ? driverClassName.trim() : "";
    }

    public int getConnectionTimeoutMs() {
        return connectionTimeoutMs;
    }

    public void setConnectionTimeoutMs(int connectionTimeoutMs) {
        this.connectionTimeoutMs = connectionTimeoutMs > 0 ? connectionTimeoutMs : 5_000;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status != null ? status.trim() : "disconnected";
    }

    public long getConnectedAt() {
        return connectedAt;
    }

    public void setConnectedAt(long connectedAt) {
        this.connectedAt = connectedAt;
    }

    public boolean isConnected() {
        return "connected".equalsIgnoreCase(status);
    }

    public boolean hasCredentials() {
        return jdbcUrl != null && !jdbcUrl.isBlank()
                && username != null && !username.isBlank()
                && password != null && !password.isBlank();
    }

    public DatasourceConfig toDatasourceConfig() {
        DatasourceConfig cfg = new DatasourceConfig();
        cfg.setJdbcUrl(jdbcUrl);
        cfg.setUser(username);
        cfg.setPassword(password);
        if (driverClassName != null && !driverClassName.isBlank()) {
            cfg.setDriverClassName(driverClassName);
        }
        return cfg;
    }

    public Map<String, Object> authMap() {
        Map<String, Object> auth = new LinkedHashMap<>();
        auth.put("jdbcUrl", jdbcUrl);
        auth.put("username", username);
        auth.put("password", password);
        auth.put("driverClassName", driverClassName != null ? driverClassName : "");
        auth.put("connectionTimeoutMs", String.valueOf(connectionTimeoutMs));
        return auth;
    }

    public Map<String, String> publicView() {
        Map<String, String> view = new LinkedHashMap<>();
        view.put("status", isConnected() ? "connected" : "disconnected");
        if (datasourceId != null && !datasourceId.isBlank()) {
            view.put("datasourceId", datasourceId);
        }
        if (username != null && !username.isBlank()) {
            view.put("username", username);
        }
        if (jdbcUrl != null && !jdbcUrl.isBlank()) {
            view.put("jdbcUrl", jdbcUrl);
        }
        return view;
    }
}
