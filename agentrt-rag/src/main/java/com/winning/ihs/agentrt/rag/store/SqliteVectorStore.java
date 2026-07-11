package com.winning.ihs.agentrt.rag.store;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.api.ChunkTreeNode;
import com.winning.ihs.agentrt.rag.api.KnowledgeChunk;
import com.winning.ihs.agentrt.rag.api.KnowledgeDoc;
import com.winning.ihs.agentrt.rag.spi.Chunk;
import com.winning.ihs.agentrt.rag.spi.RagVectorStore;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import com.winning.ihs.agentrt.rag.spi.VectorRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * SQLite 向量存储 —— 暴力 cosine 检索（不引入 sqlite-vec 原生扩展）。
 * 单文件库路径来自 RagProperties.store.sqlitePath。
 * 对应 PgVectorStore.java（逐一对译 SQL 为 SQLite 方言）。
 */
public class SqliteVectorStore implements RagVectorStore {
    private static final Logger log = LoggerFactory.getLogger(SqliteVectorStore.class);
    private final RagProperties props;
    private final Connection conn;
    private volatile boolean schemaReady;

    public SqliteVectorStore(RagProperties p) {
        this.props = p;
        String raw = p.getStore().getSqlitePath();
        String path = raw.replace("${user.dir}", System.getProperty("user.dir", "."));
        try {
            var dir = new java.io.File(path).getParentFile();
            if (dir != null) dir.mkdirs();
            var c = DriverManager.getConnection("jdbc:sqlite:" + path);
            c.setAutoCommit(false);
            this.conn = c;
            log.info("SqliteVectorStore opened: {}", path);
        } catch (SQLException e) {
            throw new IllegalStateException("SqliteVectorStore open failed: " + path, e);
        }
    }

    /** 供 SqliteLexicalRetriever 复用同一 SQLite 连接（同包/检索协作）。 */
    public Connection connection() { return conn; }

    @Override
    public synchronized void ensureSchema(int dim) {
        if (schemaReady) return;
        try (var s = conn.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS doc (doc_id TEXT PRIMARY KEY, scope TEXT DEFAULT '', collection TEXT DEFAULT 'default', content_hash TEXT, meta_json TEXT DEFAULT '{}')");
            s.execute("CREATE TABLE IF NOT EXISTS chunk (chunk_id TEXT PRIMARY KEY, doc_id TEXT NOT NULL, seq INT DEFAULT 0, parent_chunk_id TEXT, scope TEXT DEFAULT '', collection TEXT DEFAULT 'default', content TEXT, meta_json TEXT DEFAULT '{}', vector BLOB)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_chunk_doc ON chunk(doc_id)");
            s.execute("CREATE INDEX IF NOT EXISTS idx_chunk_scope_coll ON chunk(scope, collection)");
            s.execute("CREATE VIRTUAL TABLE IF NOT EXISTS chunk_fts USING fts5(chunk_id UNINDEXED, tokens)");
            conn.commit();
            addColumnIfMissing(s, "chunk", "source_uri", "TEXT");
            addColumnIfMissing(s, "chunk", "content_hash", "TEXT");
            addColumnIfMissing(s, "chunk", "tokens", "TEXT");
            conn.commit();
            schemaReady = true;
            log.info("RAG sqlite schema ready (dim={})", dim);
        } catch (SQLException e) {
            log.error("RAG sqlite schema failed", e);
        }
    }

    private void addColumnIfMissing(Statement s, String table, String column, String type) throws SQLException {
        try (var rs = s.executeQuery("PRAGMA table_info(" + table + ")")) {
            boolean exists = false;
            while (rs.next()) {
                if (column.equalsIgnoreCase(rs.getString("name"))) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                s.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + type);
                log.info("Added missing column {}.{}", table, column);
            }
        }
    }

    @Override
    public void upsert(List<VectorRecord> recs) {
        if (recs == null || recs.isEmpty()) return;
        int dim = recs.get(0).embedding() != null ? recs.get(0).embedding().length : props.getEmbedding().getDimension();
        ensureSchema(dim);
        synchronized (this) {
            try {
                for (var r : recs) upsertDoc(r);
                for (var r : recs) upsertChunk(r);
                conn.commit();
                log.info("RAG upserted {} chunks (sqlite)", recs.size());
            } catch (Exception e) {
                try { conn.rollback(); } catch (SQLException ignore) {}
                log.error("RAG sqlite upsert failed: {}", e.getMessage());
            }
        }
    }

    private void upsertDoc(VectorRecord r) throws SQLException {
        try (var ps = conn.prepareStatement(
                "INSERT INTO doc (doc_id,scope,collection,content_hash,meta_json) VALUES (?,?,?,?,?) "
                        + "ON CONFLICT(doc_id) DO UPDATE SET scope=excluded.scope,collection=excluded.collection,content_hash=excluded.content_hash,meta_json=excluded.meta_json")) {
            ps.setString(1, r.docId());
            ps.setString(2, r.workspaceScope());
            ps.setString(3, r.collection());
            ps.setString(4, r.contentHash());
            Map<String, String> meta = new LinkedHashMap<>(r.metadata() == null ? Map.of() : r.metadata());
            if (r.title() != null) meta.put("title", r.title());
            ps.setString(5, metadataJson(meta));
            ps.executeUpdate();
        }
    }

    private void upsertChunk(VectorRecord r) throws SQLException {
        String chunkId = r.id() != null ? r.id() : r.docId() + "#" + r.seq();
        try (var ps = conn.prepareStatement(
                "INSERT INTO chunk (chunk_id,doc_id,seq,parent_chunk_id,scope,collection,content,meta_json,vector) VALUES (?,?,?,?,?,?,?,?,?) "
                        + "ON CONFLICT(chunk_id) DO UPDATE SET doc_id=excluded.doc_id,seq=excluded.seq,parent_chunk_id=excluded.parent_chunk_id,scope=excluded.scope,collection=excluded.collection,content=excluded.content,meta_json=excluded.meta_json,vector=excluded.vector")) {
            ps.setString(1, chunkId);
            ps.setString(2, r.docId());
            ps.setInt(3, r.seq());
            ps.setString(4, r.parentChunkId());
            ps.setString(5, r.workspaceScope());
            ps.setString(6, r.collection());
            ps.setString(7, r.content());
            ps.setString(8, metadataJson(r.metadata()));
            ps.setBytes(9, r.embedding() != null ? toBlob(r.embedding()) : null);
            ps.executeUpdate();
        }
        // FTS 索引：jieba tokens 以空格拼接（Idempotent: INSERT OR REPLACE 由主键 chunk_id 保证）
        if (r.tokens() != null && !r.tokens().isBlank()) {
            try (var ps = conn.prepareStatement("INSERT OR REPLACE INTO chunk_fts (chunk_id,tokens) VALUES (?,?)")) {
                ps.setString(1, chunkId);
                ps.setString(2, r.tokens());
                ps.executeUpdate();
            }
        }
    }

    @Override
    public synchronized List<ScoredRecord> search(float[] qv, int k, Map<String, String> f, String scope, String coll) {
        if (qv == null || qv.length == 0) return List.of();
        ensureSchema(qv.length);
        String sc = scope == null ? "" : scope;
        String co = coll == null || coll.isBlank() ? "default" : coll;
        try (var ps = conn.prepareStatement(
                "SELECT chunk_id,doc_id,content,meta_json,vector FROM chunk WHERE vector IS NOT NULL "
                        + "AND (?='' OR scope=? OR scope='') AND (?='' OR collection=? OR collection='default')")) {
            ps.setString(1, sc); ps.setString(2, sc);
            ps.setString(3, co); ps.setString(4, co);
            try (var rs = ps.executeQuery()) {
                var scored = new ArrayList<ScoredRecord>();
                while (rs.next()) {
                    float[] v = fromBlob(rs.getBytes("vector"));
                    if (v == null || v.length == 0) continue;
                    double sim = cosine(qv, v);
                    Map<String, String> meta = new LinkedHashMap<>(parseMetadata(rs.getString("meta_json")));
                    scored.add(new ScoredRecord(rs.getString("chunk_id"), rs.getString("doc_id"),
                            rs.getString("content"), sim, meta, null));
                }
                scored.sort((a, b) -> Double.compare(b.score(), a.score()));
                return scored.size() <= k ? scored : new ArrayList<>(scored.subList(0, k));
            }
        } catch (Exception e) {
            log.error("RAG sqlite search err", e);
            return List.of();
        }
    }

    @Override
    public synchronized int deleteByDoc(String id, String scope, String coll) {
        ensureSchema(props.getEmbedding().getDimension());
        String sc = scope == null ? "" : scope;
        String co = coll == null || coll.isBlank() ? "default" : coll;
        try (var ps = conn.prepareStatement(
                "SELECT chunk_id FROM chunk WHERE doc_id=? AND (?='' OR scope=? OR scope='') AND (?='' OR collection=? OR collection='default')")) {
            ps.setString(1, id); ps.setString(2, sc); ps.setString(3, sc); ps.setString(4, co); ps.setString(5, co);
            try (var rs = ps.executeQuery()) {
                try (var del = conn.prepareStatement("DELETE FROM chunk_fts WHERE chunk_id=?")) {
                    while (rs.next()) { del.setString(1, rs.getString(1)); del.addBatch(); }
                    del.executeBatch();
                }
            }
            int n;
            try (var ps2 = conn.prepareStatement("DELETE FROM chunk WHERE doc_id=? AND (?='' OR scope=? OR scope='') AND (?='' OR collection=? OR collection='default')")) {
                ps2.setString(1, id); ps2.setString(2, sc); ps2.setString(3, sc); ps2.setString(4, co); ps2.setString(5, co);
                n = ps2.executeUpdate();
            }
            try (var ps3 = conn.prepareStatement("DELETE FROM doc WHERE doc_id=?")) {
                ps3.setString(1, id); ps3.executeUpdate();
            }
            conn.commit();
            log.info("RAG sqlite deleted {}: {} chunks", id, n);
            return n;
        } catch (Exception e) {
            try { conn.rollback(); } catch (SQLException ignore) {}
            log.error("RAG sqlite delete err", e);
            return 0;
        }
    }

    @Override
    public synchronized List<Chunk> getAdjacentChunks(String docId, int seq, int adjacentCount, String scope, String collection) {
        ensureSchema(props.getEmbedding().getDimension());
        try (var ps = conn.prepareStatement(
                "SELECT seq,content,meta_json FROM chunk WHERE doc_id=? AND seq>=? AND seq<=? AND seq!=? ORDER BY seq LIMIT ?")) {
            ps.setString(1, docId);
            ps.setInt(2, Math.max(0, seq - adjacentCount));
            ps.setInt(3, seq + adjacentCount);
            ps.setInt(4, seq);
            ps.setInt(5, adjacentCount * 2);
            try (var rs = ps.executeQuery()) {
                List<Chunk> list = new ArrayList<>();
                while (rs.next()) list.add(new Chunk(rs.getInt(1), rs.getString(2), null, 0, parseMetadata(rs.getString(3))));
                return list;
            }
        } catch (Exception e) {
            log.debug("sqlite smallToBig getAdjacentChunks failed for {}/{}: {}", docId, seq, e.getMessage());
            return List.of();
        }
    }

    @Override
    public synchronized List<VectorRecord> getChildrenByParentId(String parentChunkId, String scope, String collection) {
        ensureSchema(props.getEmbedding().getDimension());
        try (var ps = conn.prepareStatement(
                "SELECT chunk_id,doc_id,collection,scope,seq,content,meta_json,source_uri,content_hash,tokens,parent_chunk_id FROM chunk WHERE parent_chunk_id=? AND (?='' OR scope=? OR scope='') AND (?='' OR collection=? OR collection='default') ORDER BY seq")) {
            ps.setString(1, parentChunkId);
            ps.setString(2, scope == null ? "" : scope); ps.setString(3, scope == null ? "" : scope);
            ps.setString(4, collection == null ? "" : collection); ps.setString(5, collection == null ? "" : collection);
            try (var rs = ps.executeQuery()) {
                List<VectorRecord> list = new ArrayList<>();
                while (rs.next()) list.add(readVectorRecord(rs));
                return list;
            }
        } catch (Exception e) {
            log.debug("sqlite getChildrenByParentId failed for {}: {}", parentChunkId, e.getMessage());
            return List.of();
        }
    }

    @Override
    public synchronized VectorRecord getChunkById(String chunkId, String scope, String collection) {
        ensureSchema(props.getEmbedding().getDimension());
        try (var ps = conn.prepareStatement(
                "SELECT chunk_id,doc_id,collection,scope,seq,content,meta_json,source_uri,content_hash,tokens,parent_chunk_id FROM chunk WHERE chunk_id=? AND (?='' OR scope=? OR scope='') AND (?='' OR collection=? OR collection='default')")) {
            ps.setString(1, chunkId);
            ps.setString(2, scope == null ? "" : scope); ps.setString(3, scope == null ? "" : scope);
            ps.setString(4, collection == null ? "" : collection); ps.setString(5, collection == null ? "" : collection);
            try (var rs = ps.executeQuery()) {
                if (rs.next()) return readVectorRecord(rs);
                return null;
            }
        } catch (Exception e) {
            log.debug("sqlite getChunkById failed for {}: {}", chunkId, e.getMessage());
            return null;
        }
    }

    public synchronized List<KnowledgeDoc> listDocs(String collection, String scope, String keyword, int offset, int limit) {
        ensureSchema(props.getEmbedding().getDimension());
        String sc = scope == null ? "" : scope;
        String co = collection == null ? "" : collection;
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        int start = Math.max(0, offset);
        int max = limit > 0 ? limit : 50;
        try (var ps = conn.prepareStatement("""
                SELECT d.doc_id,d.scope,d.collection,d.meta_json,
                       (SELECT count(*) FROM chunk c WHERE c.doc_id=d.doc_id) AS chunk_count,
                       (SELECT c.content FROM chunk c WHERE c.doc_id=d.doc_id ORDER BY c.seq LIMIT 1) AS summary
                FROM doc d
                WHERE (?='' OR d.scope=? OR d.scope='')
                  AND (?='' OR d.collection=? OR d.collection='default')
                ORDER BY d.doc_id DESC
                """)) {
            ps.setString(1, sc); ps.setString(2, sc);
            ps.setString(3, co); ps.setString(4, co);
            try (var rs = ps.executeQuery()) {
                List<KnowledgeDoc> all = new ArrayList<>();
                while (rs.next()) {
                    Map<String, String> meta = parseMetadata(rs.getString("meta_json"));
                    String title = firstNonBlank(meta.get("title"), rs.getString("doc_id"));
                    String summary = rs.getString("summary");
                    if (!kw.isBlank()) {
                        String haystack = (title + "\n" + (summary == null ? "" : summary)).toLowerCase(Locale.ROOT);
                        if (!haystack.contains(kw)) continue;
                    }
                    all.add(new KnowledgeDoc(
                            rs.getString("doc_id"),
                            title,
                            rs.getString("collection"),
                            rs.getString("scope"),
                            rs.getInt("chunk_count"),
                            meta.get("sourceUri"),
                            summary != null && summary.length() > 500 ? summary.substring(0, 500) : summary,
                            null,
                            null
                    ));
                }
                if (start >= all.size()) return List.of();
                int end = Math.min(all.size(), start + max);
                return new ArrayList<>(all.subList(start, end));
            }
        } catch (Exception e) {
            log.error("RAG sqlite listDocs err", e);
            return List.of();
        }
    }

    public synchronized List<KnowledgeChunk> listChunksByDocId(String docId) {
        ensureSchema(props.getEmbedding().getDimension());
        try (var ps = conn.prepareStatement(
                "SELECT seq,content FROM chunk WHERE doc_id=? ORDER BY seq")) {
            ps.setString(1, docId);
            try (var rs = ps.executeQuery()) {
                List<KnowledgeChunk> rows = new ArrayList<>();
                while (rs.next()) {
                    rows.add(new KnowledgeChunk(rs.getInt("seq"), rs.getString("content"), null, 0));
                }
                return rows;
            }
        } catch (Exception e) {
            log.error("RAG sqlite listChunksByDocId err", e);
            return List.of();
        }
    }

    public synchronized List<ChunkTreeNode> listChunksFull(String docId) {
        ensureSchema(props.getEmbedding().getDimension());
        try (var ps = conn.prepareStatement(
                "SELECT chunk_id,seq,parent_chunk_id,content,meta_json FROM chunk WHERE doc_id=? ORDER BY seq")) {
            ps.setString(1, docId);
            try (var rs = ps.executeQuery()) {
                List<ChunkTreeNode> rows = new ArrayList<>();
                while (rs.next()) {
                    Map<String, String> meta = parseMetadata(rs.getString("meta_json"));
                    Map<String, String> nodeMeta = new LinkedHashMap<>();
                    putIfPresent(nodeMeta, "chunkRole", meta.get("chunkRole"));
                    putIfPresent(nodeMeta, "statementOrdinal", meta.get("statementOrdinal"));
                    rows.add(new ChunkTreeNode(
                            rs.getString("chunk_id"),
                            rs.getInt("seq"),
                            parseNullableInt(meta.get("chunkLevel")),
                            rs.getString("content"),
                            0,
                            firstNonBlank(meta.get("blockRole"), ""),
                            meta.get("bbox"),
                            meta.get("headingPath"),
                            rs.getString("parent_chunk_id"),
                            parseNullableInt(meta.get("pageNo")),
                            nodeMeta
                    ));
                }
                return rows;
            }
        } catch (Exception e) {
            log.error("RAG sqlite listChunksFull err", e);
            return List.of();
        }
    }

    private VectorRecord readVectorRecord(ResultSet rs) throws SQLException {
        return new VectorRecord(
                rs.getString("chunk_id"), rs.getString("doc_id"),
                rs.getString("collection"), rs.getString("scope"),
                rs.getInt("seq"), rs.getString("content"),
                null, null, 0,
                parseMetadata(rs.getString("meta_json")),
                rs.getString("source_uri"), rs.getString("content_hash"),
                null, rs.getString("tokens"),
                rs.getString("parent_chunk_id"),
                null, null, null, null, null, null, null);
    }

    @Override
    public synchronized List<String> findDocIdsByContentHash(String contentHash, String scope, String coll) {
        if (contentHash == null || contentHash.isBlank()) return List.of();
        ensureSchema(props.getEmbedding().getDimension());
        try (var ps = conn.prepareStatement(
                "SELECT doc_id FROM doc WHERE content_hash=? AND (?='' OR scope=?) AND (?='' OR collection=?)")) {
            ps.setString(1, contentHash);
            ps.setString(2, scope == null ? "" : scope); ps.setString(3, scope == null ? "" : scope);
            ps.setString(4, coll == null ? "" : coll); ps.setString(5, coll == null ? "" : coll);
            try (var rs = ps.executeQuery()) {
                var out = new ArrayList<String>();
                while (rs.next()) out.add(rs.getString(1));
                return out;
            }
        } catch (Exception e) {
            log.warn("sqlite findDocIdsByContentHash err: {}", e.getMessage());
            return List.of();
        }
    }

    @Override
    public synchronized void setDocContentHash(String docId, String contentHash) {
        if (docId == null || contentHash == null) return;
        ensureSchema(props.getEmbedding().getDimension());
        try (var ps = conn.prepareStatement("UPDATE doc SET content_hash=? WHERE doc_id=?")) {
            ps.setString(1, contentHash); ps.setString(2, docId);
            ps.executeUpdate();
            conn.commit();
        } catch (Exception e) {
            log.warn("sqlite setDocContentHash err: {}", e.getMessage());
        }
    }

    // ===== 向量序列化（little-endian float32） =====
    static byte[] toBlob(float[] v) {
        ByteBuffer bb = ByteBuffer.allocate(v.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : v) bb.putFloat(f);
        return bb.array();
    }

    static float[] fromBlob(byte[] b) {
        if (b == null || b.length % 4 != 0) return new float[0];
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        float[] v = new float[b.length / 4];
        for (int i = 0; i < v.length; i++) v[i] = bb.getFloat();
        return v;
    }

    static double cosine(float[] a, float[] b) {
        if (a.length != b.length) return 0d;
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        if (na == 0 || nb == 0) return 0d;
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    static String hashContent(String c) {
        try {
            var d = MessageDigest.getInstance("SHA-256").digest(c.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(c.hashCode());
        }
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

    static Map<String, String> parseMetadata(String json) {
        if (json == null || json.isBlank() || "{}".equals(json)) return Map.of();
        Map<String, String> result = new LinkedHashMap<>();
        try {
            String inner = json.trim();
            if (inner.startsWith("{") && inner.endsWith("}")) inner = inner.substring(1, inner.length() - 1);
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

    private static String firstNonBlank(String first, String fallback) {
        return first != null && !first.isBlank() ? first : fallback;
    }

    private static void putIfPresent(Map<String, String> map, String key, String value) {
        if (value != null && !value.isBlank()) {
            map.put(key, value);
        }
    }

    private static Integer parseNullableInt(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String unescapeJson(String s) {
        return s.replace("\\\"", "\"").replace("\\\\", "\\");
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
