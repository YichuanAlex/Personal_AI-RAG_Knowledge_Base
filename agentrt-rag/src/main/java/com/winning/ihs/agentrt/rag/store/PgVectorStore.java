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
                s.execute("CREATE TABLE IF NOT EXISTS agentrt_knowledge_chunk (id TEXT PRIMARY KEY, doc_id TEXT NOT NULL, collection TEXT DEFAULT 'default', workspace_scope TEXT DEFAULT '', seq INT DEFAULT 0, content TEXT, context_prefix TEXT, tokens TEXT, embedding vector(" + dim + "), token_count INT DEFAULT 0, metadata JSONB DEFAULT '{}', source_uri TEXT, content_hash TEXT, status TEXT DEFAULT 'active', created_at TIMESTAMPTZ DEFAULT now(), updated_at TIMESTAMPTZ DEFAULT now())");
                try { s.execute("CREATE INDEX IF NOT EXISTS ikc_emb ON agentrt_knowledge_chunk USING hnsw (embedding vector_cosine_ops)"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS tokens TEXT"); } catch (Exception ig) {}
                try { s.execute("ALTER TABLE agentrt_knowledge_chunk ADD COLUMN IF NOT EXISTS metadata JSONB DEFAULT '{}'"); } catch (Exception ig) {}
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
        String sql = hasEmbedding
            ? "INSERT INTO agentrt_knowledge_chunk (id,doc_id,collection,workspace_scope,seq,content,context_prefix,tokens,embedding,token_count,source_uri,content_hash,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?::vector,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET content=EXCLUDED.content,context_prefix=EXCLUDED.context_prefix,tokens=EXCLUDED.tokens,embedding=EXCLUDED.embedding,token_count=EXCLUDED.token_count,source_uri=EXCLUDED.source_uri,content_hash=EXCLUDED.content_hash,updated_at=EXCLUDED.updated_at"
            : "INSERT INTO agentrt_knowledge_chunk (id,doc_id,collection,workspace_scope,seq,content,context_prefix,tokens,token_count,source_uri,content_hash,created_at,updated_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET content=EXCLUDED.content,context_prefix=EXCLUDED.context_prefix,tokens=EXCLUDED.tokens,token_count=EXCLUDED.token_count,source_uri=EXCLUDED.source_uri,content_hash=EXCLUDED.content_hash,updated_at=EXCLUDED.updated_at";
        try (var ps = c.prepareStatement(sql)) {
            ps.setString(1, r.docId()+"#"+r.seq()); ps.setString(2, r.docId()); ps.setString(3, r.collection());
            ps.setString(4, r.workspaceScope()); ps.setInt(5, r.seq()); ps.setString(6, r.content());
            ps.setString(7, r.contextPrefix()); ps.setString(8, r.tokens());
            int idx = 9;
            if (hasEmbedding) { ps.setString(idx++, vecStr(r.embedding())); }
            ps.setInt(idx++, r.tokenCount());
            ps.setString(idx++, r.sourceUri()); ps.setString(idx++, r.contentHash());
            ps.setTimestamp(idx++, Timestamp.from(Instant.now())); ps.setTimestamp(idx, Timestamp.from(Instant.now()));
            ps.executeUpdate();
        }
    }

    @Override public List<ScoredRecord> search(float[] qv, int k, Map<String,String> f, String scope, String coll) {
        try (var c = dataSource.getConnection();
             var ps = c.prepareStatement("SELECT id,doc_id,content,source_uri,(1-(embedding<=>?::vector)) AS s FROM agentrt_knowledge_chunk WHERE status='active' AND embedding IS NOT NULL AND (?='' OR workspace_scope=? OR workspace_scope='') AND (?='' OR collection=? OR collection='default') ORDER BY embedding<=>?::vector LIMIT ?")) {
            ps.setString(1, vecStr(qv)); ps.setString(2, scope); ps.setString(3, scope);
            ps.setString(4, coll); ps.setString(5, coll);
            ps.setString(6, vecStr(qv)); ps.setInt(7, k);
            try (var rs = ps.executeQuery()) {
                var list = new ArrayList<ScoredRecord>();
                while (rs.next()) list.add(new ScoredRecord(rs.getString(1), rs.getString(2), rs.getString(3), rs.getDouble(5), Map.of(), rs.getString(4)));
                return list;
            }
        } catch (Exception e) { log.error("RAG search err", e); return List.of(); }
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

    static String vecStr(float[] v) {
        if (v == null || v.length == 0) return "[]";
        var sb = new StringBuilder("["); for (int i=0; i<v.length; i++) { if (i>0) sb.append(","); sb.append(v[i]); }
        return sb.append("]").toString();
    }
    public static String hashContent(String c) {
        try { var d = MessageDigest.getInstance("SHA-256").digest(c.getBytes(java.nio.charset.StandardCharsets.UTF_8)); var sb = new StringBuilder(); for (byte b : d) sb.append(String.format("%02x", b)); return sb.substring(0, 16); }
        catch (NoSuchAlgorithmException e) { return Integer.toHexString(c.hashCode()); }
    }
}
