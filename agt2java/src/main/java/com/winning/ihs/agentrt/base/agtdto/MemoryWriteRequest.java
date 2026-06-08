package com.winning.ihs.agentrt.base.agtdto;

/**
    * 记忆写入请求 — 包含目录、路径、内容、类型和描述
 */
public class MemoryWriteRequest {
    private String directory; // 记忆目录
    private String userId; // 用户ID（可选，默认从请求上下文获取）
    private String path; // 记忆路径
    private String content; // 记忆内容
    private String type; // 记忆类型（可选，7子类之一，未指定时自动推断）
    private String description; // 记忆描述（可选）

    public MemoryWriteRequest() { }

    public String getDirectory() { return directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}