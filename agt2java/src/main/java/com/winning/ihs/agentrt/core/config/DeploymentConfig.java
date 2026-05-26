package com.winning.ihs.agentrt.core.config;

import java.util.Map;

/**
 * 部署配置 — 描述部署模式（集群/单机）及对应参数。
 * 镜像 TS ConfigInfoDeployment。
 * cluster/standalone 子配置用 Map<String, Object> 因为 YAML 解析的值可能是
 * Boolean（如 sessionDisk: false）、Number 或 String。
 */
public class DeploymentConfig {
    private String mode = "cluster";
    private Map<String, Object> cluster = Map.of();
    private Map<String, Object> standalone = Map.of();

    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }
    public Map<String, Object> getCluster() { return cluster; }
    public void setCluster(Map<String, Object> cluster) { this.cluster = cluster; }
    public Map<String, Object> getStandalone() { return standalone; }
    public void setStandalone(Map<String, Object> standalone) { this.standalone = standalone; }
}