package com.winning.ihs.agentrt.core.config;

import java.util.Map;

/**
 * 基础设施配置绑定器 — datasources/server/deployment。
 * 从 YamlBinder 提取。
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
                if (m.get("user") instanceof String s) dc.setUser(s);
                if (m.get("password") instanceof String s) dc.setPassword(s);
                if (m.get("database") instanceof String s) dc.setDatabase(s);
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

    /** 绑定部署配置 — 解析部署模式（cluster/standalone）及对应参数 */
    @SuppressWarnings("unchecked")
    static void bindDeployment(AgentRTProp props, Map<String, Object> root) {
        Map<String, Object> deployMap = (Map<String, Object>) root.get("deployment");
        if (deployMap == null) return;
        if (deployMap.get("mode") instanceof String s) props.getDeployment().setMode(s);
        if (deployMap.get("rootDir") instanceof String s) props.getDeployment().setRootDir(s);
        // cluster/standalone 的值可以是 Boolean/Number/String，故用 Map<String, Object>
        if (deployMap.get("cluster") instanceof Map<?, ?> m) props.getDeployment().setCluster((Map<String, Object>) m);
        if (deployMap.get("standalone") instanceof Map<?, ?> m) props.getDeployment().setStandalone((Map<String, Object>) m);
    }
}