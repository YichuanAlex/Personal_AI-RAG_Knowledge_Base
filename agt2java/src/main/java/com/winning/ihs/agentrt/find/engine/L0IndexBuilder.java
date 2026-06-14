package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.L1Tokenizer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * L0 倒排索引构建 — prepare 阶段入口，对标 compact 的 L0 基础设施层。
 */
public final class L0IndexBuilder {

    private L0IndexBuilder() {}

    public static L3InvertedIndex build(List<SearchDocument> docs, L1Tokenizer tokenizer,
                                        Function<SearchDocument, String> textExtractor) {
        if (docs == null || docs.isEmpty()) {
            return new L3InvertedIndex(List.of(), Map.of());
        }

        Map<String, Set<Integer>> inverted = new HashMap<>();
        for (int i = 0; i < docs.size(); i++) {
            String text = textExtractor != null ? textExtractor.apply(docs.get(i)) : docs.get(i).getText();
            if (text == null) {
                text = "";
            }
            List<String> tokens = tokenizer != null ? tokenizer.tokenize(text) : List.of(text.toLowerCase());

            for (String token : tokens) {
                if (token.isEmpty()) {
                    continue;
                }
                inverted.computeIfAbsent(token, k -> new HashSet<>()).add(i);
            }
        }
        return new L3InvertedIndex(docs, inverted);
    }

    public static L3InvertedIndex build(List<SearchDocument> docs, L1Tokenizer tokenizer) {
        return build(docs, tokenizer, SearchDocument::getText);
    }
}
