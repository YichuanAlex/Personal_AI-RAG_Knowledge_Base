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
        String tsquery = queryTokens.stream().collect(Collectors.joining(" "));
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

    private static boolean isMeaningfulToken(String w) {
        if (w.length() >= 2) return true;
        if (w.length() == 1) {
            char c = w.charAt(0);
            if (Character.isIdeographic(c)) return true;
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9') return true;
        }
        return false;
    }

    private static String escapeTsquery(String w) {
        return w.replace("'", "''");
    }

    private static String trunc(String s) {
        if (s == null) return "";
        return s.length() <= 50 ? s : s.substring(0, 50) + "…";
    }
}
