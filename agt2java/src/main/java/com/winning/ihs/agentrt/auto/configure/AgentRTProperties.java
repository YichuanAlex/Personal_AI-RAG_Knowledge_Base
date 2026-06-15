package com.winning.ihs.agentrt.auto.configure;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "agentrt")
public class AgentRTProperties {

    private boolean enabled = true;
    private AgentRTDeployMode mode = AgentRTDeployMode.STANDALONE;
    private String rootDir = ".run";
    private String store = "db";
    private final Web web = new Web();
    private final Persistence persistence = new Persistence();
    private final Datasource datasource = new Datasource();
    private final Jpa jpa = new Jpa();
    private final Mybatis mybatis = new Mybatis();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public AgentRTDeployMode getMode() { return mode; }
    public void setMode(AgentRTDeployMode mode) { this.mode = mode; }
    public String getRootDir() { return rootDir; }
    public void setRootDir(String rootDir) { this.rootDir = rootDir; }
    public String getStore() { return store; }
    public void setStore(String store) { this.store = store; }
    public Web getWeb() { return web; }
    public Persistence getPersistence() { return persistence; }
    public Datasource getDatasource() { return datasource; }
    public Jpa getJpa() { return jpa; }
    public Mybatis getMybatis() { return mybatis; }

    public String normalizedBasePath() {
        String p = web.getBasePath();
        if (p == null || p.isBlank()) {
            return "";
        }
        return p.endsWith("/") ? p.substring(0, p.length() - 1) : p;
    }

    public static class Web {
        private String basePath = "";
        private boolean corsEnabled = true;

        public String getBasePath() { return basePath; }
        public void setBasePath(String basePath) { this.basePath = basePath == null ? "" : basePath; }
        public boolean isCorsEnabled() { return corsEnabled; }
        public void setCorsEnabled(boolean corsEnabled) { this.corsEnabled = corsEnabled; }
    }

    public static class Persistence {
        private String schema = "public";

        public String getSchema() { return schema; }
        public void setSchema(String schema) { this.schema = schema; }
    }

    public static class Datasource {
        private String url;
        private String username;
        private String password;
        private String driverClassName = "org.postgresql.Driver";
        private final Pool pool = new Pool();

        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        public String getDriverClassName() { return driverClassName; }
        public void setDriverClassName(String driverClassName) { this.driverClassName = driverClassName; }
        public Pool getPool() { return pool; }

        public static class Pool {
            private int minimumIdle = 5;
            private int maximumPoolSize = 20;
            private long idleTimeout = 300_000L;
            private long maxLifetime = 1_800_000L;      // 30 分钟，避免被中间网络设备杀连接后重建太频繁
            private long connectionTimeout = 30_000L;
            private long initializationFailTimeout = 1L; // 1ms 快速失败，不再无限重试阻塞启动
            private String connectionTestQuery = "SELECT 1"; // 空闲连接健康检查，防止池中 dead 连接
            private String name = "AgentRTHikariPool";

            public int getMinimumIdle() { return minimumIdle; }
            public void setMinimumIdle(int minimumIdle) { this.minimumIdle = minimumIdle; }
            public int getMaximumPoolSize() { return maximumPoolSize; }
            public void setMaximumPoolSize(int maximumPoolSize) { this.maximumPoolSize = maximumPoolSize; }
            public long getIdleTimeout() { return idleTimeout; }
            public void setIdleTimeout(long idleTimeout) { this.idleTimeout = idleTimeout; }
            public long getMaxLifetime() { return maxLifetime; }
            public void setMaxLifetime(long maxLifetime) { this.maxLifetime = maxLifetime; }
            public long getConnectionTimeout() { return connectionTimeout; }
            public void setConnectionTimeout(long connectionTimeout) { this.connectionTimeout = connectionTimeout; }
            public long getInitializationFailTimeout() { return initializationFailTimeout; }
            public void setInitializationFailTimeout(long initializationFailTimeout) { this.initializationFailTimeout = initializationFailTimeout; }
            public String getConnectionTestQuery() { return connectionTestQuery; }
            public void setConnectionTestQuery(String connectionTestQuery) { this.connectionTestQuery = connectionTestQuery; }
            public String getName() { return name; }
            public void setName(String name) { this.name = name; }
        }
    }

    public static class Jpa {
        private final Hibernate hibernate = new Hibernate();
        private boolean showSql = false;
        private boolean openInView = false;

        public Hibernate getHibernate() { return hibernate; }
        public boolean isShowSql() { return showSql; }
        public void setShowSql(boolean showSql) { this.showSql = showSql; }
        public boolean isOpenInView() { return openInView; }
        public void setOpenInView(boolean openInView) { this.openInView = openInView; }

        public static class Hibernate {
            private String ddlAuto = "update";

            public String getDdlAuto() { return ddlAuto; }
            public void setDdlAuto(String ddlAuto) { this.ddlAuto = ddlAuto; }
        }
    }

    public static class Mybatis {
        private String mapperLocations = "classpath:mapper/*.xml";
        private String typeAliasesPackage = "com.winning.ihs.agentrt.model.entity";
        private boolean mapUnderscoreToCamelCase = true;

        public String getMapperLocations() { return mapperLocations; }
        public void setMapperLocations(String mapperLocations) { this.mapperLocations = mapperLocations; }
        public String getTypeAliasesPackage() { return typeAliasesPackage; }
        public void setTypeAliasesPackage(String typeAliasesPackage) { this.typeAliasesPackage = typeAliasesPackage; }
        public boolean isMapUnderscoreToCamelCase() { return mapUnderscoreToCamelCase; }
        public void setMapUnderscoreToCamelCase(boolean mapUnderscoreToCamelCase) {
            this.mapUnderscoreToCamelCase = mapUnderscoreToCamelCase;
        }
    }
}
