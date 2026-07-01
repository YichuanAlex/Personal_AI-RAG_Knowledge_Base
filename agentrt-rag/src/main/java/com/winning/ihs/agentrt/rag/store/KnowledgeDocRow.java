package com.winning.ihs.agentrt.rag.store;

import java.time.Instant;

/**
 * listDocs SQL 结果行 —— MyBatis 自动映射（下划线→驼峰）。
 */
public class KnowledgeDocRow {

    private String docId;
    private String title;
    private String collection;
    private String workspaceScope;
    private String sourceUri;
    private Instant createdAt;
    private Instant updatedAt;
    private String summary;
    private int chunkCount;

    public String getDocId() { return docId; }
    public void setDocId(String docId) { this.docId = docId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getCollection() { return collection; }
    public void setCollection(String collection) { this.collection = collection; }
    public String getWorkspaceScope() { return workspaceScope; }
    public void setWorkspaceScope(String workspaceScope) { this.workspaceScope = workspaceScope; }
    public String getSourceUri() { return sourceUri; }
    public void setSourceUri(String sourceUri) { this.sourceUri = sourceUri; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public int getChunkCount() { return chunkCount; }
    public void setChunkCount(int chunkCount) { this.chunkCount = chunkCount; }
}
