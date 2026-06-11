package com.winning.ihs.agentrt.base.agtdto;

/**
 * Session 创建请求 — 包含用户 ID、项目 ID、目录和标题。
 */
public class SessionCreateRequest {
    private String userId;    // 用户 ID，对齐 TS Session.create.schema
    private String projectId; // 项目 ID
    private String directory; // 工作目录
    private String title; // session 标题

    public SessionCreateRequest() { }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getProjectId() { return projectId; }
    public void setProjectId(String projectId) { this.projectId = projectId; }
    public String getDirectory() { return directory; }
    public void setDirectory(String directory) { this.directory = directory; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
}