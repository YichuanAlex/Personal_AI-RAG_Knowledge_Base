package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * L3 倒排召回 — token → 文档 posting，支持 union / intersect 缩小候选集。
 */
public class L3InvertedIndex {

    private final List<SearchDocument> documents;
    private final Map<String, Set<Integer>> inverted;

    L3InvertedIndex(List<SearchDocument> documents, Map<String, Set<Integer>> inverted) {
        this.documents = List.copyOf(documents);
        this.inverted = inverted;
    }

    public int size() {
        return documents.size();
    }

    /** 取 token 对应的文档索引交集 — 缩小候选集。null 表示无匹配。 */
    public Set<Integer> intersect(List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            return null;
        }

        Set<Integer> candidates = null;
        for (String token : tokens) {
            Set<Integer> posting = inverted.get(token);
            if (posting == null || posting.isEmpty()) {
                continue;
            }

            if (candidates == null) {
                candidates = new HashSet<>(posting);
            } else {
                candidates.retainAll(posting);
            }
        }
        return candidates;
    }

    /** 取 token 对应的文档索引并集 — 扩大召回。 */
    public Set<Integer> union(List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            return Set.of();
        }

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
        if (index < 0 || index >= documents.size()) {
            return null;
        }
        return documents.get(index);
    }

    public List<SearchDocument> getAllDocuments() {
        return documents;
    }
}
