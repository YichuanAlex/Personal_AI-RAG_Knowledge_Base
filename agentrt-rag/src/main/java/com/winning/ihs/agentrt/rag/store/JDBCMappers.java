package com.winning.ihs.agentrt.rag.store;

import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.util.*;

/**
 * JDBC Mapper 层 —— 零 MyBatis，纯 JDBC PreparedStatement。
 * 供 PgLexicalRetriever 和 DefaultRagService 使用。
 */
public class JDBCMappers {
    private static final Logger log = LoggerFactory.getLogger(JDBCMappers.class);
    private final DataSource ds;

    JDBCMappers(DataSource ds) { this.ds = ds; }

    public List<KnowledgeDocRow> listDocs(String collection, String scope, String keyword, int offset, int limit) {
        StringBuilder sql = new StringBuilder("""
            SELECT d.doc_id, d.title, d.collection, d.workspace_scope, d.source_uri,
                   d.ingested_at AS created_at, d.ingested_at AS updated_at,
                   (SELECT string_agg(c.content, E'\n\n---\n\n' ORDER BY c.seq)
                    FROM agentrt_knowledge_chunk c
                    WHERE c.doc_id = d.doc_id AND c.status = 'active') AS summary,
                   (SELECT count(*) FROM agentrt_knowledge_chunk c
                    WHERE c.doc_id = d.doc_id AND c.status = 'active') AS chunk_count
            FROM agentrt_knowledge_doc d WHERE 1=1 """);
        List<Object> params = new ArrayList<>();
        if (collection != null && !collection.isEmpty()) { sql.append(" AND d.collection = ?"); params.add(collection); }
        if (scope != null && !scope.isEmpty()) { sql.append(" AND (d.workspace_scope = ? OR d.workspace_scope = '')"); params.add(scope); }
        if (keyword != null && !keyword.isEmpty()) {
            sql.append(" AND (d.title ILIKE ? OR EXISTS (SELECT 1 FROM agentrt_knowledge_chunk c WHERE c.doc_id = d.doc_id AND c.content ILIKE ?))");
            params.add("%" + keyword + "%"); params.add("%" + keyword + "%");
        }
        sql.append(" ORDER BY d.ingested_at DESC LIMIT ? OFFSET ?");
        params.add(limit); params.add(offset);

        try (var c = ds.getConnection(); var ps = c.prepareStatement(sql.toString())) {
            for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));
            try (var rs = ps.executeQuery()) {
                var rows = new ArrayList<KnowledgeDocRow>();
                while (rs.next()) {
                    var row = new KnowledgeDocRow();
                    row.setDocId(rs.getString("doc_id"));
                    row.setTitle(rs.getString("title"));
                    row.setCollection(rs.getString("collection"));
                    row.setWorkspaceScope(rs.getString("workspace_scope"));
                    row.setSourceUri(rs.getString("source_uri"));
                    row.setChunkCount(rs.getInt("chunk_count"));
                    row.setSummary(rs.getString("summary"));
                    Timestamp ca = rs.getTimestamp("created_at");
                    row.setCreatedAt(ca != null ? ca.toInstant() : null);
                    Timestamp ua = rs.getTimestamp("updated_at");
                    row.setUpdatedAt(ua != null ? ua.toInstant() : null);
                    rows.add(row);
                }
                return rows;
            }
        } catch (Exception e) { log.error("JDBC listDocs failed", e); return List.of(); }
    }

    public List<KnowledgeChunkRow> listChunksByDocId(String docId) {
        String sql = """
            SELECT id, doc_id, seq, content, context_prefix, token_count, status
            FROM agentrt_knowledge_chunk
            WHERE doc_id = ? AND status = 'active' ORDER BY seq""";
        try (var c = ds.getConnection(); var ps = c.prepareStatement(sql)) {
            ps.setString(1, docId);
            try (var rs = ps.executeQuery()) {
                var rows = new ArrayList<KnowledgeChunkRow>();
                while (rs.next()) {
                    rows.add(new KnowledgeChunkRow(
                            rs.getString("id"), rs.getString("doc_id"),
                            rs.getInt("seq"), rs.getString("content"),
                            rs.getString("context_prefix"), rs.getInt("token_count"),
                            rs.getString("status")));
                }
                return rows;
            }
        } catch (Exception e) { log.error("JDBC listChunksByDocId failed", e); return List.of(); }
    }

public record KnowledgeChunkRow(String id, String docId, int seq,
                                      String content, String contextPrefix,
                                      int tokenCount, String status) {}

    public List<ChunkTreeNodeRow> listChunksFull(String docId) {
        String sql = """
            SELECT id, doc_id, seq, content, token_count, metadata,
                   parent_id, chunk_level, heading_path, bbox, page_no
            FROM agentrt_knowledge_chunk
            WHERE doc_id = ? AND status = 'active'
            ORDER BY seq""";
        try (var c = ds.getConnection(); var ps = c.prepareStatement(sql)) {
            ps.setString(1, docId);
            try (var rs = ps.executeQuery()) {
                var rows = new ArrayList<ChunkTreeNodeRow>();
                while (rs.next()) {
                    String metaJson = rs.getString("metadata");
                    String blockRole = extractJsonString(metaJson, "blockRole");
                    String chunkRole = extractJsonString(metaJson, "chunkRole");
                    String statementOrdinal = extractJsonString(metaJson, "statementOrdinal");
                    rows.add(new ChunkTreeNodeRow(
                            rs.getString("id"), rs.getInt("seq"),
                            rs.getObject("chunk_level") != null ? rs.getInt("chunk_level") : null,
                            rs.getString("content"),
                            rs.getInt("token_count"),
                            blockRole,
                            rs.getString("bbox"),
                            rs.getString("heading_path"),
                            rs.getString("parent_id"),
                            rs.getObject("page_no") != null ? rs.getInt("page_no") : null,
                            chunkRole,
                            statementOrdinal
                    ));
                }
                return rows;
            }
        } catch (Exception e) { log.error("JDBC listChunksFull failed", e); return List.of(); }
    }

    /** 从 metadata JSON 中裸取一个字符串值(避免引入 JSON 解析依赖, 与 blockRole 旧逻辑一致)。 */
    private static String extractJsonString(String metaJson, String key) {
        if (metaJson == null) return "";
        String needle = "\"" + key + "\"";
        try {
            int idx = metaJson.indexOf(needle);
            if (idx < 0) return "";
            int valStart = metaJson.indexOf('"', idx + needle.length() + 1) + 1;
            int valEnd = metaJson.indexOf('"', valStart);
            if (valStart > 0 && valEnd > valStart) {
                return metaJson.substring(valStart, valEnd);
            }
        } catch (Exception ignored) {}
        return "";
    }

    public record ChunkTreeNodeRow(String id, int seq, Integer chunkLevel,
                                    String content, int tokenCount, String blockRole,
                                    String bbox, String headingPath, String parentChunkId,
                                    Integer pageNo, String chunkRole, String statementOrdinal) {}

    public List<KnowledgeChunkEntity> searchByVector(String queryVector, int limit, String scope, String collection) {
        String sql = """
            SELECT id, doc_id, content, context_prefix, metadata, source_uri,
                   (1 - (embedding <=> ?::vector)) AS score
            FROM agentrt_knowledge_chunk
            WHERE status = 'active' AND embedding IS NOT NULL
              AND (? = '' OR workspace_scope = ? OR workspace_scope = '')
              AND (? = '' OR collection = ? OR collection = 'default')
            ORDER BY embedding <=> ?::vector LIMIT ?""";
        return chunkQuery(sql, List.of(queryVector, scope, scope, collection, collection, queryVector, limit));
    }

    public List<KnowledgeChunkEntity> searchByVectorFiltered(String queryVector, int limit, String scope, String collection, Map<String, String> filters) {
        StringBuilder sql = new StringBuilder("""
            SELECT id, doc_id, content, context_prefix, metadata, source_uri,
                   (1 - (embedding <=> ?::vector)) AS score
            FROM agentrt_knowledge_chunk
            WHERE status = 'active' AND embedding IS NOT NULL
              AND (? = '' OR workspace_scope = ? OR workspace_scope = '')
              AND (? = '' OR collection = ? OR collection = 'default') """);
        List<Object> params = new ArrayList<>(List.of(queryVector, scope, scope, collection, collection));
        if (filters != null) {
            for (var e : filters.entrySet()) {
                sql.append(" AND metadata @> ?::jsonb");
                params.add("{\"" + e.getKey() + "\":\"" + e.getValue() + "\"}");
            }
        }
        sql.append(" ORDER BY embedding <=> ?::vector LIMIT ?");
        params.add(queryVector);
        params.add(limit);
        return chunkQuery(sql.toString(), params);
    }

    public List<KnowledgeChunkEntity> searchByTokens(String tsquery, int limit, String scope, String collection) {
        String sql = """
            SELECT id, doc_id, content, context_prefix, metadata, source_uri,
                   ts_rank(to_tsvector('simple', coalesce(tokens, content)), to_tsquery('simple', ?)) AS score
            FROM agentrt_knowledge_chunk
            WHERE status = 'active'
              AND to_tsvector('simple', coalesce(tokens, content)) @@ to_tsquery('simple', ?)
              AND (? = '' OR workspace_scope = ? OR workspace_scope = '')
              AND (? = '' OR collection = ? OR collection = 'default')
            ORDER BY score DESC LIMIT ?""";
        try (var c = ds.getConnection(); var ps = c.prepareStatement(sql)) {
            ps.setString(1, tsquery); ps.setString(2, tsquery);
            ps.setString(3, scope); ps.setString(4, scope);
            ps.setString(5, collection); ps.setString(6, collection);
            ps.setInt(7, limit);
            return toChunks(ps.executeQuery());
        } catch (Exception e) { log.error("JDBC searchByTokens failed", e); return List.of(); }
    }

    public List<KnowledgeChunkEntity> searchByTokensFiltered(String tsquery, int limit, String scope, String collection, Map<String, String> filters) {
        StringBuilder sql = new StringBuilder("""
            SELECT id, doc_id, content, context_prefix, metadata, source_uri,
                   ts_rank(to_tsvector('simple', coalesce(tokens, content)), to_tsquery('simple', ?)) AS score
            FROM agentrt_knowledge_chunk
            WHERE status = 'active'
              AND to_tsvector('simple', coalesce(tokens, content)) @@ to_tsquery('simple', ?)
              AND (? = '' OR workspace_scope = ? OR workspace_scope = '')
              AND (? = '' OR collection = ? OR collection = 'default') """);
        if (filters != null) {
            for (var e : filters.entrySet()) {
                sql.append(" AND metadata @> ?::jsonb");
            }
        }
        sql.append(" ORDER BY score DESC LIMIT ?");
        try (var c = ds.getConnection(); var ps = c.prepareStatement(sql.toString())) {
            int idx = 1;
            ps.setString(idx++, tsquery);
            ps.setString(idx++, tsquery);
            ps.setString(idx++, scope);
            ps.setString(idx++, scope);
            ps.setString(idx++, collection);
            ps.setString(idx++, collection);
            if (filters != null) {
                for (var e : filters.entrySet()) {
                    ps.setString(idx++, "{\"" + e.getKey() + "\":\"" + e.getValue() + "\"}");
                }
            }
            ps.setInt(idx, limit);
            return toChunks(ps.executeQuery());
        } catch (Exception e) { log.error("JDBC searchByTokensFiltered failed", e); return List.of(); }
    }

    private List<KnowledgeChunkEntity> chunkQuery(String sql, List<Object> params) {
        try (var c = ds.getConnection(); var ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.size(); i++) {
                Object p = params.get(i);
                if (p instanceof Integer) ps.setInt(i + 1, (Integer) p);
                else ps.setString(i + 1, (String) p);
            }
            return toChunks(ps.executeQuery());
        } catch (Exception e) { log.error("JDBC chunkQuery failed", e); return List.of(); }
    }

    private List<KnowledgeChunkEntity> toChunks(ResultSet rs) throws SQLException {
        var list = new ArrayList<KnowledgeChunkEntity>();
        while (rs.next()) {
            var e = new KnowledgeChunkEntity();
            e.setId(rs.getString("id")); e.setDocId(rs.getString("doc_id"));
            e.setContent(rs.getString("content")); e.setContextPrefix(rs.getString("context_prefix"));
            e.setMetadata(rs.getString("metadata")); e.setSourceUri(rs.getString("source_uri"));
            e.setScore(rs.getDouble("score")); list.add(e);
        }
        return list;
    }
}
