package com.winning.ihs.agentrt.chat.dispatch;

import java.util.ArrayList;
import java.util.List;

/** 访问记录 — 记录工具的文件路径、执行命令、访问资源和访问级别 */
public class AccessRecord {
    private String toolName;
    private List<String> accessedPaths = new ArrayList<>();
    private List<String> executedCommands = new ArrayList<>();
    private List<String> accessedResources = new ArrayList<>();
    private String accessLevel;
    private long timestamp;

    public AccessRecord() { }

    public AccessRecord(String toolName, List<String> accessedPaths, List<String> executedCommands,
                        List<String> accessedResources, String accessLevel, long timestamp) {
        this.toolName = toolName;
        this.accessedPaths = accessedPaths;
        this.executedCommands = executedCommands;
        this.accessedResources = accessedResources;
        this.accessLevel = accessLevel;
        this.timestamp = timestamp;
    }

    public String getToolName() { return this.toolName; }

    public void setToolName(String toolName) { this.toolName = toolName; }

    public List<String> getAccessedPaths() { return this.accessedPaths; }

    public void setAccessedPaths(List<String> accessedPaths) { this.accessedPaths = accessedPaths; }

    public List<String> getExecutedCommands() { return this.executedCommands; }

    public void setExecutedCommands(List<String> executedCommands) { this.executedCommands = executedCommands; }

    public List<String> getAccessedResources() { return this.accessedResources; }

    public void setAccessedResources(List<String> accessedResources) { this.accessedResources = accessedResources; }

    public String getAccessLevel() { return accessLevel; }

    public void setAccessLevel(String accessLevel) { this.accessLevel = accessLevel; }

    public long getTimestamp() { return timestamp; }

    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }
}
