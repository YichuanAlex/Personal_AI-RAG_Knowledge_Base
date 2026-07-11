package com.winning.ihs.agentrt.rag.store;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.RagVectorStore;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import com.winning.ihs.agentrt.rag.spi.VectorRecord;
import com.winning.ihs.agentrt.rag.spi.Chunk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/** pgvector VectorStore —— JDBC 直连，零 MyBatis。DataSource 由 Spring 托管注入。 */
public class PgVectorStore implements RagVectorStore {
    private static final Logger log = LoggerFactory.getLogger(PgVectorStore.class);
    private final RagProperties props;
    private final DataSource dataSource;
    private volatile boolean schemaReady;

    public PgVectorStore(RagProperties p, DataSource dataSource) { this.props = p; this.dataSource = dataSource; }

    public JDBCMappers mappers() { return new JDBCMappers(dataSource); }



    @Override public void ensureSchema(int dim) {
        if (schemaReady) return;
        synchronized (this) { if (schemaReady) return;
            try (var c = dataSource.getConnection(); var s = c.createStatement()) {
                s.execute("CREATE TABLE IF NOT EXISTS agentrt_knowledge_doc (doc_id TEXT PRIMARY KEY, collection TEXT DEFAULT 'default', workspace_scope TEXT DEFAULT '', title TEXT, source_uri TEXT, ingested_at TIMESTAMPTZ DEFAULT now())");
                s.execute("CREATE TABLE IF NOT EXISTS agentrt_knowledge_chunk (id TEXT PRIMARY KEY, doc_id TEXT NOT NULL, collection TEXT DEFAULT 'default', workspace_scope TEXT DEFAULT '', seq INT DEFAULT 0, content TEXT, context_prefix TEXT, tokens TEXT, embedding vector(" + dim + "), token_count INT DEFAULT 0, metadata JSONB DEFAULT '{}', source_uri TEXT, content_hash TEXT, status TEXT DEFAULT 'active', created_at TIMESTAMPTZ DEFAULT now(), updated_at TIMESTAMPTZ DEFAULT now(), parent_id TEXT, children_ids JSONB DEFAULT '[]', chunk_level INT DEFAULT 0, heading_path TEXT, page_no INT DEFAULT 0, region_ids JSONB DEFAULT '[]', bbox JSONB, source_spans JSONB)");
                try { s.execute("CREATE INDEX IF NOT EXISTS ikc_emb ON agentrt_knowledge_chunk USING hnsw (embedding vector_cosine_ops)"); } catch (Exception ig) {}
                try { s.execute("CREATE INDEX IF NOT EXISTS idx_knowledge_chunk_tokens_fts ON agentrt_knowledge_chunk USING GIN (to_tsvector('simple', coalesce(tokens, content)))"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS tokens TEXT"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS metadata JSONB DEFAULT '{}'"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS parent_id TEXT"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS children_ids JSONB DEFAULT '[]'"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS chunk_level INT DEFAULT 0"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS heading_path TEXT"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS page_no INT DEFAULT 0"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS region_ids JSONB DEFAULT '[]'"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS bbox JSONB"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS source_spans JSONB"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_doc ADD COLUMN IF NOT EXISTS content_hash TEXT"); } catch (Exception ig) {}
                try { s.execute("CREATE INDEX IF NOT EXISTS idx_knowledge_doc_content_hash ON agentrt_knowledge_doc(content_hash)"); } catch (Exception ig) {}
                schemaReady = true;
                log.info("RAG schema ready (dim={})", dim);
            } catch (Exception e) { log.error("RAG schema failed", e); }
        }
    }

    @Override public void upsert(List<VectorRecord> recs) {
        if (recs == null || recs.isEmpty()) return;
        int dim = recs.get(0).embedding() != null ? recs.get(0).embedding().length : props.getEmbedding().getDimension();
        ensureSchema(dim);
        try (var c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                for (var r : recs) upsertDoc(c, r);
                for (var r : recs) upsertChunk(c, r);
                c.commit();
                log.info("RAG upserted {} chunks", recs.size());
            } catch (Exception e) { c.rollback(); throw e; }
        } catch (Exception e) { log.error("RAG upsert failed: {}", e.getMessage()); }
    }

    private void upsertDoc(Connection c, VectorRecord r) throws SQLException {
        try (var ps = c.prepareStatement(
                "INSERT INTO agentrt_knowledge_doc (doc_id,collection,workspace_scope,title,source_uri,ingested_at) VALUES (?,?,?,?,?,?) ON CONFLICT(doc_id) DO UPDATE SET title=EXCLUDED.title,source_uri=EXCLUDED.source_uri,ingested_at=EXCLUDED.ingested_at")) {
            ps.setString(1, r.docId()); ps.setString(2, r.collection()); ps.setString(3, r.workspaceScope());
            ps.setString(4, r.title()); ps.setString(5, r.sourceUri());
            ps.setTimestamp(6, Timestamp.from(Instant.now()));
            ps.executeUpdate();
        }
    }

    private void upsertChunk(Connection c, VectorRecord r) throws SQLException {
        // dedup
        try (var ps = c.prepareStatement("SELECT content_hash FROM agentrt_knowledge_chunk WHERE doc_id=? AND content_hash=? LIMIT 1")) {
            ps.setString(1, r.docId()); ps.setString(2, hashContent(r.content()));
            try (var rs = ps.executeQuery()) { if (rs.next()) return; }
        }
        boolean hasEmbedding = r.embedding() != null && r.embedding().length > 0;
        // Conditional hierarchical columns: only include if at least one is set
        String sql;
        if (r.parentChunkId() != null || r.chunkLevel() != null) {
            sql = hasEmbedding
                ? "INSERT INTO agentrt_knowledge_chunk (id,doc_id,collection,workspace_scope,seq,content,context_prefix,tokens,embedding,token_count,metadata,source_uri,content_hash,created_at,updated_at,parent_id,children_ids,chunk_level,heading_path,page_no,region_ids,bbox,source_spans) VALUES (?,?,?,?,?,?,?,?,?::vector,?,?::jsonb,?,?,?,?,?,?::jsonb,?,?,?,?::jsonb,?::jsonb,?::jsonb) ON CONFLICT(id) DO UPDATE SET content=EXCLUDED.content,context_prefix=EXCLUDED.context_prefix,tokens=EXCLUDED.tokens,embedding=EXCLUDED.embedding,token_count=EXCLUDED.token_count,metadata=EXCLUDED.metadata,source_uri=EXCLUDED.source_uri,content_hash=EXCLUDED.content_hash,updated_at=EXCLUDED.updated_at,parent_id=EXCLUDED.parent_id,children_ids=EXCLUDED.children_ids,chunk_level=EXCLUDED.chunk_level,heading_path=EXCLUDED.heading_path,page_no=EXCLUDED.page_no,region_ids=EXCLUDED.region_ids,bbox=EXCLUDED.bbox,source_spans=EXCLUDED.source_spans"
                : "INSERT INTO agentrt_knowledge_chunk (id,doc_id,collection,workspace_scope,seq,content,context_prefix,tokens,token_count,metadata,source_uri,content_hash,created_at,updated_at,parent_id,children_ids,chunk_level,heading_path,page_no,region_ids,bbox,source_spans) VALUES (?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?::jsonb,?,?,?,?::jsonb,?::jsonb,?::jsonb) ON CONFLICT(id) DO UPDATE SET content=EXCLUDED.content,context_prefix=EXCLUDED.context_prefix,tokens=EXCLUDED.tokens,token_count=EXCLUDED.token_count,metadata=EXCLUDED.metadata,source_uri=EXCLUDED.source_uri,content_hash=EXCLUDED.content_hash,updated_at=EXCLUDED.updated_at,parent_id=EXCLUDED.parent_id,children_ids=EXCLUDED.children_ids,chunk_level=EXCLUDED.chunk_level,heading_path=EXCLUDED.heading_path,page_no=EXCLUDED.page_no,region_ids=EXCLUDED.region_ids,bbox=EXCLUDED.bbox,source_spans=EXCLUDED.source_spans";
        } else {
            sql = hasEmbedding
                ? "INSERT INTO agentrt_knowledge_chunk (id,doc_id,collection,workspace_scope,seq,content,context_prefix,tokens,embedding,token_count,metadata,source_uri,content_hash,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?::vector,?,?::jsonb,?,?,?,?) ON CONFLICT(id) DO UPDATE SET content=EXCLUDED.content,context_prefix=EXCLUDED.context_prefix,tokens=EXCLUDED.tokens,embedding=EXCLUDED.embedding,token_count=EXCLUDED.token_count,metadata=EXCLUDED.metadata,source_uri=EXCLUDED.source_uri,content_hash=EXCLUDED.content_hash,updated_at=EXCLUDED.updated_at"
                : "INSERT INTO agentrt_knowledge_chunk (id,doc_id,collection,workspace_scope,seq,content,context_prefix,tokens,token_count,metadata,source_uri,content_hash,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?,?) ON CONFLICT(id) DO UPDATE SET content=EXCLUDED.content,context_prefix=EXCLUDED.context_prefix,tokens=EXCLUDED.tokens,token_count=EXCLUDED.token_count,metadata=EXCLUDED.metadata,source_uri=EXCLUDED.source_uri,content_hash=EXCLUDED.content_hash,updated_at=EXCLUDED.updated_at";
        }
        try (var ps = c.prepareStatement(sql)) {
            ps.setString(1, r.docId()+"#"+r.seq()); ps.setString(2, r.docId()); ps.setString(3, r.collection());
            ps.setString(4, r.workspaceScope()); ps.setInt(5, r.seq()); ps.setString(6, r.content());
            ps.setString(7, r.contextPrefix()); ps.setString(8, r.tokens());
            int idx = 9;
            if (hasEmbedding) { ps.setString(idx++, vecStr(r.embedding())); }
            ps.setInt(idx++, r.tokenCount());
            ps.setString(idx++, metadataJson(r.metadata()));
            ps.setString(idx++, r.sourceUri()); ps.setString(idx++, r.contentHash());
            ps.setTimestamp(idx++, Timestamp.from(Instant.now())); ps.setTimestamp(idx, Timestamp.from(Instant.now()));

            if (r.parentChunkId() != null || r.chunkLevel() != null) {
                idx++; // skip past the updated_at above
                ps.setString(idx++, r.parentChunkId());
                ps.setString(idx++, r.childrenChunkIds() != null ? r.childrenChunkIds() : "[]");
                ps.setInt(idx++, r.chunkLevel() != null ? r.chunkLevel() : 0);
                ps.setString(idx++, r.headingPath());
                ps.setInt(idx++, r.pageNo() != null ? r.pageNo() : 0);
                ps.setString(idx++, r.regionIds() != null ? r.regionIds() : "[]");
                ps.setString(idx++, r.bbox());
                ps.setString(idx, r.sourceSpans());
            }

            ps.executeUpdate();
        }
    }

    @Override public List<ScoredRecord> search(float[] qv, int k, Map<String,String> f, String scope, String coll) {
        try (var c = dataSource.getConnection();
             var ps = c.prepareStatement("SELECT id,doc_id,content,source_uri,metadata,parent_id,children_ids,chunk_level,heading_path,page_no,(1-(embedding<=>?::vector)) AS s FROM agentrt_knowledge_chunk WHERE status='active' AND embedding IS NOT NULL AND (?='' OR workspace_scope=? OR workspace_scope='') AND (?='' OR collection=? OR collection='default') ORDER BY embedding<=>?::vector LIMIT ?")) {
            ps.setString(1, vecStr(qv)); ps.setString(2, scope); ps.setString(3, scope);
            ps.setString(4, coll); ps.setString(5, coll);
            ps.setString(6, vecStr(qv)); ps.setInt(7, k);
            try (var rs = ps.executeQuery()) {
                var list = new ArrayList<ScoredRecord>();
                while (rs.next()) {
                    Map<String, String> meta = new LinkedHashMap<>(parseMetadata(rs.getString(5)));
                    String parentId = rs.getString(6);
                    if (parentId != null && !parentId.isEmpty()) meta.put("parentChunkId", parentId);
                    String childrenIds = rs.getString(7);
                    if (childrenIds != null && !childrenIds.isEmpty() && !"[]".equals(childrenIds)) meta.put("childrenChunkIds", childrenIds);
                    int chunkLevel = rs.getInt(8);
                    if (!rs.wasNull()) meta.put("chunkLevel", String.valueOf(chunkLevel));
                    String headingPath = rs.getString(9);
                    if (headingPath != null && !headingPath.isEmpty()) meta.put("headingPath", headingPath);
                    int pageNo = rs.getInt(10);
                    if (!rs.wasNull()) meta.put("pageNo", String.valueOf(pageNo));
                    list.add(new ScoredRecord(rs.getString(1), rs.getString(2), rs.getString(3), rs.getDouble(11), meta, rs.getString(4)));
                }
                return list;
            }
        } catch (Exception e) { log.error("RAG search err", e); return List.of(); }
    }

    @Override public List<String> findDocIdsByContentHash(String contentHash, String scope, String coll) {
        if (contentHash == null || contentHash.isBlank()) return List.of();
        try (var c = dataSource.getConnection();
             var ps = c.prepareStatement(
                "SELECT doc_id FROM agentrt_knowledge_doc WHERE content_hash=? "
                + "AND (?='' OR workspace_scope=?) AND (?='' OR collection=?)")) {
            ps.setString(1, contentHash);
            ps.setString(2, scope); ps.setString(3, scope);
            ps.setString(4, coll); ps.setString(5, coll);
            try (var rs = ps.executeQuery()) {
                var out = new ArrayList<String>();
                while (rs.next()) out.add(rs.getString(1));
                return out;
            }
        } catch (Exception e) { log.warn("findDocIdsByContentHash err: {}", e.getMessage()); return List.of(); }
    }

    @Override public void setDocContentHash(String docId, String contentHash) {
        if (docId == null || contentHash == null) return;
        try (var c = dataSource.getConnection();
             var ps = c.prepareStatement("UPDATE agentrt_knowledge_doc SET content_hash=? WHERE doc_id=?")) {
            ps.setString(1, contentHash); ps.setString(2, docId);
            ps.executeUpdate();
        } catch (Exception e) { log.warn("setDocContentHash err: {}", e.getMessage()); }
    }

    @Override public int deleteByDoc(String id, String scope, String coll) {
        try (var c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            int n = 0;
            try (var ps = c.prepareStatement("DELETE FROM agentrt_knowledge_chunk WHERE doc_id=? AND (?='' OR workspace_scope=? OR workspace_scope='') AND (?='' OR collection=? OR collection='default')")) {
                ps.setString(1, id); ps.setString(2, scope); ps.setString(3, scope); ps.setString(4, coll); ps.setString(5, coll);
                n = ps.executeUpdate();
            }
            try (var ps = c.prepareStatement("DELETE FROM agentrt_knowledge_doc WHERE doc_id=? AND (?='' OR workspace_scope=? OR workspace_scope='') AND (?='' OR collection=? OR collection='default')")) {
                ps.setString(1, id); ps.setString(2, scope); ps.setString(3, scope); ps.setString(4, coll); ps.setString(5, coll);
                ps.executeUpdate();
            }
            c.commit();
            log.info("RAG deleted {}: {} chunks", id, n);
            return n;
        } catch (Exception e) { log.error("RAG delete err", e); return 0; }
    }

/** small-to-big: 获取相邻 chunk 内容。 */
    @Override
    public List<Chunk> getAdjacentChunks(String docId, int seq, int adjacentCount,
                                           String scope, String collection) {
        try (var c = dataSource.getConnection();
             var ps = c.prepareStatement(
                     "SELECT seq, content FROM agentrt_knowledge_chunk WHERE doc_id=? AND seq>=? AND seq<=? AND status='active' AND seq!=? ORDER BY seq LIMIT ?")) {
            ps.setString(1, docId);
            ps.setInt(2, Math.max(0, seq - adjacentCount));
            ps.setInt(3, seq + adjacentCount);
            ps.setInt(4, seq);
            ps.setInt(5, adjacentCount * 2);
            try (var rs = ps.executeQuery()) {
                List<Chunk> list = new ArrayList<>();
                while (rs.next())
                    list.add(new Chunk(rs.getInt(1), rs.getString(2), null, 0, Map.of()));
                return list;
            }
        } catch (Exception e) {
            log.debug("smallToBig: getAdjacentChunks failed for {}/{}: {}", docId, seq, e.getMessage());
            return List.of();
        }
    }

    @Override
    public List<VectorRecord> getChildrenByParentId(String parentChunkId, String scope, String collection) {
        try (var c = dataSource.getConnection();
             var ps = c.prepareStatement(
                     "SELECT id,doc_id,collection,workspace_scope,seq,content,context_prefix,token_count,metadata,source_uri,content_hash,tokens,parent_id,children_ids,chunk_level,heading_path,page_no,region_ids,bbox,source_spans FROM agentrt_knowledge_chunk WHERE parent_id=? AND status='active' AND (?='' OR workspace_scope=? OR workspace_scope='') AND (?='' OR collection=? OR collection='default') ORDER BY seq")) {
            ps.setString(1, parentChunkId);
            ps.setString(2, scope); ps.setString(3, scope);
            ps.setString(4, collection); ps.setString(5, collection);
            try (var rs = ps.executeQuery()) {
                List<VectorRecord> list = new ArrayList<>();
                while (rs.next()) {
                    list.add(readVectorRecord(rs));
                }
                return list;
            }
        } catch (Exception e) {
            log.debug("getChildrenByParentId failed for {}: {}", parentChunkId, e.getMessage());
            return List.of();
        }
    }

    @Override
    public VectorRecord getChunkById(String chunkId, String scope, String collection) {
        try (var c = dataSource.getConnection();
             var ps = c.prepareStatement(
                     "SELECT id,doc_id,collection,workspace_scope,seq,content,context_prefix,token_count,metadata,source_uri,content_hash,tokens,parent_id,children_ids,chunk_level,heading_path,page_no,region_ids,bbox,source_spans FROM agentrt_knowledge_chunk WHERE id=? AND status='active' AND (?='' OR workspace_scope=? OR workspace_scope='') AND (?='' OR collection=? OR collection='default')")) {
            ps.setString(1, chunkId);
            ps.setString(2, scope); ps.setString(3, scope);
            ps.setString(4, collection); ps.setString(5, collection);
            try (var rs = ps.executeQuery()) {
                if (rs.next()) return readVectorRecord(rs);
                return null;
            }
        } catch (Exception e) {
            log.debug("getChunkById failed for {}: {}", chunkId, e.getMessage());
            return null;
        }
    }

    private VectorRecord readVectorRecord(ResultSet rs) throws SQLException {
        return new VectorRecord(
                rs.getString("id"), rs.getString("doc_id"),
                rs.getString("collection"), rs.getString("workspace_scope"),
                rs.getInt("seq"), rs.getString("content"),
                rs.getString("context_prefix"), null, /* embedding not returned */
                rs.getInt("token_count"),
                parseMetadata(rs.getString("metadata")),
                rs.getString("source_uri"), rs.getString("content_hash"),
                null, /* title not in chunk table */
                rs.getString("tokens"),
                rs.getString("parent_id"),
                rs.getString("children_ids"),
                rs.getObject("chunk_level") != null ? rs.getInt("chunk_level") : null,
                rs.getString("heading_path"),
                rs.getObject("page_no") != null ? rs.getInt("page_no") : null,
                rs.getString("region_ids"),
                rs.getString("bbox"),
                rs.getString("source_spans")
        );
    }

    private Map<String, String> parseMetadata(String json) {
        if (json == null || json.isBlank() || "{}".equals(json)) return Map.of();
        Map<String, String> result = new LinkedHashMap<>();
        try {
            String inner = json.trim();
            if (inner.startsWith("{") && inner.endsWith("}")) {
                inner = inner.substring(1, inner.length() - 1);
            }
            if (inner.isBlank()) return result;
            String[] pairs = inner.split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)");
            for (String pair : pairs) {
                int colon = pair.indexOf(':');
                if (colon < 0) continue;
                String key = pair.substring(0, colon).trim().replaceAll("^\"|\"$", "");
                String val = pair.substring(colon + 1).trim().replaceAll("^\"|\"$", "");
                result.put(key, unescapeJson(val));
            }
        } catch (Exception e) {
            log.debug("parseMetadata failed: {}", e.getMessage());
        }
        return result;
    }

    private static String unescapeJson(String s) {
        return s.replace("\\\"", "\"").replace("\\\\", "\\");
    }

    static String vecStr(float[] v) {
        if (v == null || v.length == 0) return "[]";
        var sb = new StringBuilder("["); for (int i=0; i<v.length; i++) { if (i>0) sb.append(","); sb.append(v[i]); }
        return sb.append("]").toString();
    }
    public static String hashContent(String c) {
        try { var d = MessageDigest.getInstance("SHA-256").digest(c.getBytes(java.nio.charset.StandardCharsets.UTF_8)); var sb = new StringBuilder(); for (byte b : d) sb.append(String.format("%02x", b)); return sb.substring(0, 16); }
        catch (NoSuchAlgorithmException e) { return Integer.toHexString(c.hashCode()); }
    }

    static String metadataJson(Map<String, String> map) {
        if (map == null || map.isEmpty()) return "{}";
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> entry : map.entrySet()) {
            if (!first) sb.append(",");
            sb.append("\"").append(jsonEscape(entry.getKey())).append("\":\"")
                    .append(jsonEscape(entry.getValue())).append("\"");
            first = false;
        }
        return sb.append("}").toString();
    }

    private static String jsonEscape(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (ch < 0x20) sb.append(String.format("\\u%04x", (int) ch));
                    else sb.append(ch);
                }
            }
        }
        return sb.toString();
    }
}
