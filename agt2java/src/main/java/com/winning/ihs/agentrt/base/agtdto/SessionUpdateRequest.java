package com.winning.ihs.agentrt.base.agtdto;

/**
    * Session 更新请求 — 包含标题和归档状态
 */
public class SessionUpdateRequest {
    private String title; // 新标题
    private Boolean archived; // 是否归档

    public SessionUpdateRequest() { }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public Boolean getArchived() { return archived; }
    public void setArchived(Boolean archived) { this.archived = archived; }
}