package com.winning.ihs.agentrt.rag.store;

import java.time.Instant;

/**
 * agentrt_knowledge_doc 表实体。
 */
public class KnowledgeDocEntity {

    private String docId;
    private String collection;
    private String workspaceScope;
    private String title;
    private String sourceUri;
    private String fullTextRef;
    private String metadata;
    private Instant ingestedAt;

    public KnowledgeDocEntity() {}

    // ===== getters / setters =====

    public String getDocId() { return docId; }
    public void setDocId(String docId) { this.docId = docId; }
    public String getCollection() { return collection; }
    public void setCollection(String collection) { this.collection = collection; }
    public String getWorkspaceScope() { return workspaceScope; }
    public void setWorkspaceScope(String workspaceScope) { this.workspaceScope = workspaceScope; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getSourceUri() { return sourceUri; }
    public void setSourceUri(String sourceUri) { this.sourceUri = sourceUri; }
    public String getFullTextRef() { return fullTextRef; }
    public void setFullTextRef(String fullTextRef) { this.fullTextRef = fullTextRef; }
    public String getMetadata() { return metadata; }
    public void setMetadata(String metadata) { this.metadata = metadata; }
    public Instant getIngestedAt() { return ingestedAt; }
    public void setIngestedAt(Instant ingestedAt) { this.ingestedAt = ingestedAt; }
}
