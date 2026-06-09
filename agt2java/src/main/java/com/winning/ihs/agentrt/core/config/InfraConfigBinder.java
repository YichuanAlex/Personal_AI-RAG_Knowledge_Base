package com.winning.ihs.agentrt.core.config;

import java.util.Map;

/**
    * 基础设施配置绑定器 — datasources/server/deployment
    * 从 YamlBinder 提取
 */
class InfraConfigBinder {

    /** 绑定数据源配置 — 从 YAML 中的 datasources 映射解析每个数据源连接信息 */
    @SuppressWarnings("unchecked")
    static void bindDatasources(AgentRTProp props, Map<String, Object> root) {
        Map<String, Object> dsMap = (Map<String, Object>) root.get("datasources");
        if (dsMap == null) return;
        for (Map.Entry<String, Object> entry : dsMap.entrySet()) {
            if (entry.getValue() instanceof Map m) {
                DatasourceConfig dc = new DatasourceConfig();
                if (m.get("host") instanceof String s) dc.setHost(s);
                if (m.get("port") instanceof Number n) dc.setPort(n.intValue());
                if (m.get("username") instanceof String s) dc.setUser(s);
                else if (m.get("user") instanceof String s) dc.setUser(s);
                if (m.get("password") instanceof String s) dc.setPassword(s);
                if (m.get("database") instanceof String s) dc.setDatabase(s);
                if (m.get("url") instanceof String s) dc.setJdbcUrl(s);
                if (m.get("driver-class-name") instanceof String s) dc.setDriverClassName(s);
                else if (m.get("driverClassName") instanceof String s) dc.setDriverClassName(s);
                props.getDatasources().put(entry.getKey(), dc);
            }
        }
    }

    /** 绑定服务器配置 — 解析 HTTP 服务的端口和主机名 */
    @SuppressWarnings("unchecked")
    static void bindServer(AgentRTProp props, Map<String, Object> root) {
        Map<String, Object> serverMap = (Map<String, Object>) root.get("server");
        if (serverMap == null) return;
        if (serverMap.get("port") instanceof Number p) props.getServer().setPort(p.intValue());
        if (serverMap.get("hostname") instanceof String s) props.getServer().setHostname(s);
    }

    /** 绑定全局 rootDir 配置 */
    static void bindRootDir(AgentRTProp props, Map<String, Object> root) {
        if (root.get("rootDir") instanceof String s && !s.isBlank()) props.setRootDir(s);
    }

    /** 绑定部署配置 — 支持 deployment: cluster 与 deployment.mode 两种写法（兼容旧配置） */
    static void bindDeployment(AgentRTProp props, Map<String, Object> root) {
        Object deploymentObj = root.get("deployment");
        if (deploymentObj == null) return;
        if (deploymentObj instanceof String s && !s.isBlank()) {
            props.getDeployment().setMode(s);
            return;
        }
        if (deploymentObj instanceof Map<?, ?> deployMap) {
            Object mode = deployMap.get("mode");
            if (mode instanceof String s && !s.isBlank()) props.getDeployment().setMode(s);
        }
    }

    /**
        * 绑定主存储配置 — store: db|disk 优先；无 store 时从 deployment 映射
        * 绑定后同步 deployment.mode 以保持 API 兼容
     */
    static void bindStore(AgentRTProp props, Map<String, Object> root) {
        Object storeObj = root.get("store");
        if (storeObj instanceof String s && !s.isBlank()) {
            props.getStore().setMode(s);
        } else {
            props.getStore().setMode(props.getDeployment().getMode());
        }
        props.getDeployment().setMode(props.getStore().legacyDeploymentMode());
    }
}