package com.winning.ihs.agentrt.core.config;

/**
 * 数据源配置 — 描述一个数据库连接的信息。
 * 镜像 TS ConfigInfoDatasource。
 */
public class DatasourceConfig {
    private String host = "localhost"; // 数据库主机地址
    private int port = 5433; // 数据库端口
    private String user; // 数据库用户名
    private String password; // 数据库密码
    private String database; // 数据库名称
    private String jdbcUrl; // 完整 JDBC URL（优先于 host/port/database 拼接）
    private String driverClassName; // JDBC 驱动类名（如 oracle.jdbc.OracleDriver）

    public String getHost() { return host; }
    public void setHost(String host) { this.host = host; }
    public int getPort() { return port; }
    public void setPort(int port) { this.port = port; }
    public String getUser() { return user; }
    public void setUser(String user) { this.user = user; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getDatabase() { return database; }
    public void setDatabase(String database) { this.database = database; }
    public String getJdbcUrl() { return jdbcUrl; }
    public void setJdbcUrl(String jdbcUrl) { this.jdbcUrl = jdbcUrl; }
    public String getDriverClassName() { return driverClassName; }
    public void setDriverClassName(String driverClassName) { this.driverClassName = driverClassName; }
}