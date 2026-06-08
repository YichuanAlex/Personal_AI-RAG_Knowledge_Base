package com.winning.ihs.agentrt.core.config;

import java.util.List;

/**
    * Skills 配置 — 本地路径与远程 URL 列表，以及禁用外部技能的开关
 */
public class SkillsConfig {
    private List<String> paths = List.of(); // 本地技能文件路径列表
    private List<String> urls = List.of(); // 远程技能 URL 列表
    private boolean disableExternal = false; // 是否禁用外部（远程）技能
    private boolean forceRefresh = false;    // 是否强制重新下载已缓存的远程技能文件

    public List<String> getPaths() { return paths; }
    public void setPaths(List<String> paths) { this.paths = paths; }
    public List<String> getUrls() { return urls; }
    public void setUrls(List<String> urls) { this.urls = urls; }
    public boolean isDisableExternal() { return disableExternal; }
    public void setDisableExternal(boolean disableExternal) { this.disableExternal = disableExternal; }
    public boolean isForceRefresh() { return forceRefresh; }
    public void setForceRefresh(boolean forceRefresh) { this.forceRefresh = forceRefresh; }
}