package com.winning.ihs.agentrt.rag.retrieve;

import com.huaban.analysis.jieba.JiebaSegmenter;
import com.winning.ihs.agentrt.rag.spi.RagLexicalRetriever;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import com.winning.ihs.agentrt.rag.store.KnowledgeChunkEntity;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.stream.Collectors;

public class PgLexicalRetriever implements RagLexicalRetriever {
    private static final Logger log = LoggerFactory.getLogger(PgLexicalRetriever.class);
    private final PgVectorStore vectorStore;
    private final JiebaSegmenter segmenter = new JiebaSegmenter();

    public PgLexicalRetriever(PgVectorStore vectorStore) { this.vectorStore = vectorStore; }

    @Override
    public List<ScoredRecord> search(String query, List<String> tokens, int topK,
                                     Map<String, String> filters, String scope, String collection) {
        var queryTokens = tokenize(query);
        if (queryTokens.isEmpty()) {
            log.debug("PgLexicalRetriever: all tokens filtered out for query='{}'", trunc(query));
            return List.of();
        }
        // OR 友好：token 用 ' | ' 连接，任一词命中即可召回（避免长医学 query 多词 AND 零命中）。
        String tsquery = queryTokens.stream().collect(Collectors.joining(" | "));
        var jdbc = vectorStore.mappers();
        try {
            List<KnowledgeChunkEntity> rows = (filters != null && !filters.isEmpty())
                    ? jdbc.searchByTokensFiltered(tsquery, topK, scope, collection, filters)
                    : jdbc.searchByTokens(tsquery, topK, scope, collection);
            return rows.stream().map(r -> {
                if (r == null || r.getContent() == null) return null;
                return new ScoredRecord(r.getId(), r.getDocId(), r.getContent(),
                        r.getScore(), new HashMap<>(), r.getSourceUri());
            }).filter(Objects::nonNull).collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("PgLexicalRetriever: tsquery error for '{}', tokens=[{}]", trunc(query),
                    String.join(",", queryTokens.subList(0, Math.min(5, queryTokens.size()))));
            return List.of();
        }
    }

    /**
     * jieba 分词 + PG tsquery 安全清洗。
     *
     * <p>过滤规则（按优先级）：
     * <ol>
     *   <li>null / blank → 丢弃</li>
     *   <li>长度 &lt; 2 且非 CJK 字符 → 丢弃（中文单字保留）</li>
     *   <li>纯标点/特殊字符 → 丢弃</li>
     *   <li>PG tsquery 特殊字符 ('&', '|', '!', '(', ')', ':') → 用反斜杠转义</li>
     *   <li>单引号 → 用双单引号转义（PG '' 语法）</li>
     * </ol>
     */
    public List<String> tokenize(String text) {
        if (text == null || text.isEmpty()) return List.of();
        return segmenter.sentenceProcess(text).stream()
                .filter(w -> w != null && !w.isBlank())
                .map(String::strip)
                .filter(w -> !w.isEmpty())
                .filter(PgLexicalRetriever::isMeaningfulToken)
                .map(PgLexicalRetriever::escapeTsquery)
                .filter(w -> !w.isEmpty())
                .collect(Collectors.toList());
    }

    /** 判断 token 是否有检索意义：CJK 汉字、字母数字、或长度≥2 的混合字符。 */
    private static boolean isMeaningfulToken(String w) {
        if (w.length() >= 2) return true;
        if (w.length() == 1) {
            char c = w.charAt(0);
            // 单个 CJK 汉字保留（如「心」「肺」——在某些语境下有意义）
            if (Character.isIdeographic(c)) return true;
            // 单个 ASCII 字母/数字保留（如「A」「1」）
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9') return true;
        }
        return false;
    }

    /**
     * 转义 PG tsquery 特殊字符，防止 tsquery 注入/语法错（to_tsquery 严格解析）。
     *
     * <p>逃逸顺序：反斜杠 -> 操作符 (& | ! ( ) :) -> 单引号('')。
     * token 间由调用方以 ' | ' 拼接为 OR，单 token 内的 '|' 等会被此处转义为字面量，
     * 不会污染 OR 语义。
     */
    private static String escapeTsquery(String w) {
        return w.replace("\\", "\\\\")
                .replace("&", "\\&")
                .replace("|", "\\|")
                .replace("!", "\\!")
                .replace("(", "\\(")
                .replace(")", "\\)")
                .replace(":", "\\:")
                .replace("'", "''");
    }

    private static String trunc(String s) {
        if (s == null) return "";
        return s.length() <= 50 ? s : s.substring(0, 50) + "…";
    }
}
