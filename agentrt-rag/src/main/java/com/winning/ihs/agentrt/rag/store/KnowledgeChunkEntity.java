package com.winning.ihs.agentrt.rag.store;

import com.winning.ihs.agentrt.rag.spi.VectorRecord;

import java.time.Instant;
import java.util.Map;

/**
 * agentrt_knowledge_chunk 表实体。
 */
public class KnowledgeChunkEntity {

    private String id;
    private String docId;
    private String collection;
    private String workspaceScope;
    private int seq;
    private String content;
    private String contextPrefix;
    private float[] embedding;
    private int tokenCount;
    private String metadata;        // JSONB → JSON string
    private String sourceUri;
    private String contentHash;
    private String tokens;            // jieba 分词结果（空格分隔），用于中文全文检索
    private String status;            // active / archived
    private Instant createdAt;
    private Instant updatedAt;

    /** 检索时计算出的相关度得分（非持久化字段）。 */
    private transient double score;

    public KnowledgeChunkEntity() {}

    /** 从 VectorRecord 构建（用于写入）。 */
    public static KnowledgeChunkEntity from(VectorRecord r) {
        KnowledgeChunkEntity e = new KnowledgeChunkEntity();
        e.id = r.id();
        e.docId = r.docId();
        e.collection = r.collection();
        e.workspaceScope = r.workspaceScope();
        e.seq = r.seq();
        e.content = r.content();
        e.contextPrefix = r.contextPrefix();
        e.embedding = r.embedding();
        e.tokenCount = r.tokenCount();
        e.metadata = toJson(r.metadata());
        e.sourceUri = r.sourceUri();
        e.contentHash = r.contentHash();
        e.tokens = r.tokens();
        e.status = "active";
        e.createdAt = Instant.now();
        e.updatedAt = Instant.now();
        return e;
    }

    private static String toJson(Map<String, String> map) {
        if (map == null || map.isEmpty()) return "{}";
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> entry : map.entrySet()) {
            if (!first) sb.append(",");
            sb.append("\"").append(escape(entry.getKey())).append("\":\"")
              .append(escape(entry.getValue())).append("\"");
            first = false;
        }
        sb.append("}");
        return sb.toString();
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    // ===== getters / setters =====

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getDocId() { return docId; }
    public void setDocId(String docId) { this.docId = docId; }
    public String getCollection() { return collection; }
    public void setCollection(String collection) { this.collection = collection; }
    public String getWorkspaceScope() { return workspaceScope; }
    public void setWorkspaceScope(String workspaceScope) { this.workspaceScope = workspaceScope; }
    public int getSeq() { return seq; }
    public void setSeq(int seq) { this.seq = seq; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public String getContextPrefix() { return contextPrefix; }
    public void setContextPrefix(String contextPrefix) { this.contextPrefix = contextPrefix; }
    public float[] getEmbedding() { return embedding; }
    public void setEmbedding(float[] embedding) { this.embedding = embedding; }
    public int getTokenCount() { return tokenCount; }
    public void setTokenCount(int tokenCount) { this.tokenCount = tokenCount; }
    public String getMetadata() { return metadata; }
    public void setMetadata(String metadata) { this.metadata = metadata; }
    public String getSourceUri() { return sourceUri; }
    public void setSourceUri(String sourceUri) { this.sourceUri = sourceUri; }
    public String getContentHash() { return contentHash; }
    public void setContentHash(String contentHash) { this.contentHash = contentHash; }
    public String getTokens() { return tokens; }
    public void setTokens(String tokens) { this.tokens = tokens; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public double getScore() { return score; }
    public void setScore(double score) { this.score = score; }
}
