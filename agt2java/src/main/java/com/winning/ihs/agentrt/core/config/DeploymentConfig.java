package com.winning.ihs.agentrt.core.config;

import java.util.Map;

/**
 * 部署配置 — 描述部署模式（集群/单机）及对应参数。
 * 镜像 TS ConfigInfoDeployment。
 */
public class DeploymentConfig {
    private String mode = "cluster"; // 部署模式：cluster 或 standalone
    private Map<String, String> cluster = Map.of(); // 集群模式下的额外配置参数
    private Map<String, String> standalone = Map.of(); // 单机模式下的额外配置参数

    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }
    public Map<String, String> getCluster() { return cluster; }
    public void setCluster(Map<String, String> cluster) { this.cluster = cluster; }
    public Map<String, String> getStandalone() { return standalone; }
    public void setStandalone(Map<String, String> standalone) { this.standalone = standalone; }
}