package com.winning.ihs.agentrt.core.permiss;

import java.util.List;
import java.util.Map;

/**
 * 权限审批请求 — 对应 TS 端 PermissionSchemas.Request。
 */
public class PermissionRequest {
    private String id;                      // 请求唯一标识
    private String sessionID;               // 关联的 Session ID
    private String permission;              // 权限域/工具名称
    private List<String> patterns;          // 模式列表
    private Map<String, Object> metadata;   // 请求元数据
    private List<String> always;            // "always" 回复时要批准的模式
    private ToolRef tool;                   // 工具引用（消息ID + 调用ID）

    public PermissionRequest() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }

    public String getSessionID() { return sessionID; }
    public void setSessionID(String sessionID) { this.sessionID = sessionID; }

    public String getPermission() { return permission; }
    public void setPermission(String permission) { this.permission = permission; }

    public List<String> getPatterns() { return patterns; }
    public void setPatterns(List<String> patterns) { this.patterns = patterns; }

    public Map<String, Object> getMetadata() { return metadata; }
    public void setMetadata(Map<String, Object> metadata) { this.metadata = metadata; }

    public List<String> getAlways() { return always; }
    public void setAlways(List<String> always) { this.always = always; }

    public ToolRef getTool() { return tool; }
    public void setTool(ToolRef tool) { this.tool = tool; }

    @Override
    public String toString() {
        return "Request{id='" + id + "', sessionID='" + sessionID + "', permission='" + permission
                + "', patterns=" + patterns + "}";
    }
}