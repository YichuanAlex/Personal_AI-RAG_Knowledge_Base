package com.winning.ihs.agentrt.core.config;

/**
 * 部署配置 — 仅描述部署模式（集群/单机）。
 * 镜像 TS ConfigInfoDeployment。
 */
public class DeploymentConfig {
    private String mode = "cluster";

    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }
}