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
        if (queryTokens.isEmpty()) return List.of();
        String tsquery = queryTokens.stream().map(t -> t.replace("'", "''")).collect(Collectors.joining(" | "));
        var jdbc = vectorStore.mappers();
        List<KnowledgeChunkEntity> rows = (filters != null && !filters.isEmpty())
                ? jdbc.searchByTokensFiltered(tsquery, topK, scope, collection, filters)
                : jdbc.searchByTokens(tsquery, topK, scope, collection);
        return rows.stream().map(r -> {
            if (r == null || r.getContent() == null) return null;
            return new ScoredRecord(r.getId(), r.getDocId(), r.getContent(), r.getScore(), new HashMap<>(), r.getSourceUri());
        }).filter(Objects::nonNull).collect(Collectors.toList());
    }

    public List<String> tokenize(String text) {
        if (text == null || text.isEmpty()) return List.of();
        return segmenter.sentenceProcess(text).stream().filter(w -> w != null && w.length() > 1).collect(Collectors.toList());
    }
}
