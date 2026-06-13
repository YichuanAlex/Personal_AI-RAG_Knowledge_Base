package com.winning.ihs.agentrt.find.index;

import com.winning.ihs.agentrt.find.model.SearchDocument;
import com.winning.ihs.agentrt.find.token.Tokenizer;

import java.util.*;

/**
 * 通用倒排索引 — 从 RestPartitionSearchIndex 泛化。
 * <p>
 * token → 文档索引集合，支持取交集缩小候选集。
 */
public class InvertedIndex {

    private final List<SearchDocument> documents;
    private final Map<String, Set<Integer>> inverted;

    private InvertedIndex(List<SearchDocument> documents, Map<String, Set<Integer>> inverted) {
        this.documents = List.copyOf(documents);
        this.inverted = inverted;
    }

    /**
     * 构建倒排索引。
     *
     * @param docs      文档列表
     * @param tokenizer 分词器（用于索引构建）
     * @param textExtractor 从文档提取索引文本的函数
     */
    public static InvertedIndex build(List<SearchDocument> docs, Tokenizer tokenizer,
                                      java.util.function.Function<SearchDocument, String> textExtractor) {
        if (docs == null || docs.isEmpty()) {
            return new InvertedIndex(List.of(), Map.of());
        }

        Map<String, Set<Integer>> inverted = new HashMap<>();
        for (int i = 0; i < docs.size(); i++) {
            String text = textExtractor != null ? textExtractor.apply(docs.get(i)) : docs.get(i).getText();
            if (text == null) text = "";
            List<String> tokens = tokenizer != null ? tokenizer.tokenize(text) : List.of(text.toLowerCase());

            for (String token : tokens) {
                if (token.isEmpty()) continue;
                inverted.computeIfAbsent(token, k -> new HashSet<>()).add(i);
            }
        }
        return new InvertedIndex(docs, inverted);
    }

    /** 使用文档 text 字段构建索引 */
    public static InvertedIndex build(List<SearchDocument> docs, Tokenizer tokenizer) {
        return build(docs, tokenizer, SearchDocument::getText);
    }

    public int size() {
        return documents.size();
    }

    /**
     * 取 token 对应的文档索引交集 — 缩小候选集。
     *
     * @return 候选文档索引集合，null 表示无匹配
     */
    public Set<Integer> intersect(List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) return null;

        Set<Integer> candidates = null;
        for (String token : tokens) {
            Set<Integer> posting = inverted.get(token);
            if (posting == null || posting.isEmpty()) continue;

            if (candidates == null) {
                candidates = new HashSet<>(posting);
            } else {
                candidates.retainAll(posting);
            }
        }
        return candidates;
    }

    /**
     * 取 token 对应的文档索引并集 — 扩大召回。
     */
    public Set<Integer> union(List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) return Set.of();

        Set<Integer> candidates = new HashSet<>();
        for (String token : tokens) {
            Set<Integer> posting = inverted.get(token);
            if (posting != null) {
                candidates.addAll(posting);
            }
        }
        return candidates;
    }

    public SearchDocument getDocument(int index) {
        if (index < 0 || index >= documents.size()) return null;
        return documents.get(index);
    }

    public List<SearchDocument> getAllDocuments() {
        return documents;
    }
}
