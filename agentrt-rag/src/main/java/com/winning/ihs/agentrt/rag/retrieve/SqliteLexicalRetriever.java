package com.winning.ihs.agentrt.rag.retrieve;

import com.huaban.analysis.jieba.JiebaSegmenter;
import com.winning.ihs.agentrt.rag.spi.RagLexicalRetriever;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import com.winning.ihs.agentrt.rag.store.SqliteVectorStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.*;
import java.util.stream.Collectors;

/**
 * SQLite 关键词/BM25 召回 —— 基于 FTS5 chunk_fts 虚表 + bm25() 排序。
 * 对应 PgLexicalRetriever.java（PG tsvector 路径 → SQLite FTS5 路径）。
 */
public class SqliteLexicalRetriever implements RagLexicalRetriever {
    private static final Logger log = LoggerFactory.getLogger(SqliteLexicalRetriever.class);
    private final SqliteVectorStore vectorStore;
    private final JiebaSegmenter segmenter = new JiebaSegmenter();

    public SqliteLexicalRetriever(SqliteVectorStore vectorStore) { this.vectorStore = vectorStore; }

    /**
     * 将 jieba tokens 以空格拼接写入 chunk_fts（idempotent: INSERT OR REPLACE 由 chunk_id 主键保证）。
     */
    public void upsert(String chunkId, String tokens) {
        if (chunkId == null || tokens == null || tokens.isBlank()) return;
        var c = vectorStore.connection();
        try (var ps = c.prepareStatement("INSERT OR REPLACE INTO chunk_fts (chunk_id,tokens) VALUES (?,?)")) {
            ps.setString(1, chunkId);
            ps.setString(2, tokens);
            ps.executeUpdate();
            c.commit();
        } catch (Exception e) {
            log.warn("SqliteLexicalRetriever upsert fts failed for {}: {}", chunkId, e.getMessage());
        }
    }

    @Override
    public List<ScoredRecord> search(String query, List<String> tokens, int topK,
                                     Map<String, String> filters, String scope, String collection) {
        List<String> q = (tokens != null && !tokens.isEmpty()) ? tokenize(String.join(" ", tokens))
                : tokenize(query);
        if (q.isEmpty()) {
            log.debug("SqliteLexicalRetriever: no meaningful tokens for query='{}'", trunc(query));
            return List.of();
        }
        // OR 友好：任一 token 命中即可召回（对齐 PgLexicalRetriever）。
        String match = q.stream().map(SqliteLexicalRetriever::quote).collect(Collectors.joining(" OR "));
        String sc = scope == null ? "" : scope;
        String co = collection == null || collection.isBlank() ? "default" : collection;
        String sql = "SELECT c.chunk_id,c.doc_id,c.content,c.source_uri,"
                + "bm25(chunk_fts) AS rank FROM chunk_fts "
                + "JOIN chunk c ON c.chunk_id = chunk_fts.chunk_id "
                + "WHERE chunk_fts MATCH ? AND (?='' OR c.scope=? OR c.scope='') AND (?='' OR c.collection=? OR c.collection='default') "
                + "ORDER BY rank LIMIT ?";
        var c = vectorStore.connection();
        try (var ps = c.prepareStatement(sql)) {
            ps.setString(1, match);
            ps.setString(2, sc); ps.setString(3, sc);
            ps.setString(4, co); ps.setString(5, co);
            ps.setInt(6, topK);
            try (var rs = ps.executeQuery()) {
                var list = new ArrayList<ScoredRecord>();
                while (rs.next()) {
                    // bm25() 越小越相关 → 取负作为 score（越大越相关）。
                    double score = -rs.getDouble("rank");
                    list.add(new ScoredRecord(rs.getString("chunk_id"), rs.getString("doc_id"),
                            rs.getString("content"), score, new HashMap<>(), rs.getString("source_uri")));
                }
                return list;
            }
        } catch (Exception e) {
            log.warn("SqliteLexicalRetriever search err for '{}': {}", trunc(query), e.getMessage());
            return List.of();
        }
    }

    /** jieba 分词 + FTS5 安全清洗（与 PgLexicalRetriever 同语义）。 */
    public List<String> tokenize(String text) {
        if (text == null || text.isEmpty()) return List.of();
        return segmenter.sentenceProcess(text).stream()
                .filter(w -> w != null && !w.isBlank())
                .map(String::strip)
                .filter(w -> !w.isEmpty())
                .filter(SqliteLexicalRetriever::isMeaningfulToken)
                .filter(w -> !w.isEmpty())
                .collect(Collectors.toList());
    }

    private static boolean isMeaningfulToken(String w) {
        if (w.length() >= 2) return true;
        if (w.length() == 1) {
            char c = w.charAt(0);
            if (Character.isIdeographic(c)) return true;
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9') return true;
        }
        return false;
    }

    /** FTS5 引用：双引号包裹 + 内部双引号转义。 */
    private static String quote(String w) {
        return "\"" + w.replace("\"", "\"\"") + "\"";
    }

    private static String trunc(String s) {
        if (s == null) return "";
        return s.length() <= 50 ? s : s.substring(0, 50) + "…";
    }
}
