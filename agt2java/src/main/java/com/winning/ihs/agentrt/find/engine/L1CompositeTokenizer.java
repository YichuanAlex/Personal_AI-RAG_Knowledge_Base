package com.winning.ihs.agentrt.find.engine;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 组合分词器 — 将多个分词器的结果合并，可选去重。
 * <p>
 * 典型用法：L1SimpleTokenizer（英文/符号拆分）+ L1JiebaTokenizer（中文词级分词），
 * 统一替代原 McpSearchTool / CliToolSearchTool / RestSearchIndex 中分散的分词逻辑。
 *
 * <pre>
 * L1CompositeTokenizer tokenizer = L1CompositeTokenizer.defaultTokenizer();
 * List&lt;String&gt; tokens = tokenizer.tokenize("查询A股日K线");
 * </pre>
 */
public class L1CompositeTokenizer implements L1Tokenizer {

    private final List<L1Tokenizer> tokenizers;
    private final boolean deduplicate;

    private L1CompositeTokenizer(List<L1Tokenizer> tokenizers, boolean deduplicate) {
        this.tokenizers = List.copyOf(tokenizers);
        this.deduplicate = deduplicate;
    }

    @Override
    public List<String> tokenize(String text) {
        if (text == null || text.isEmpty()) {
            return List.of();
        }
        if (deduplicate) {
            LinkedHashSet<String> set = new LinkedHashSet<>();
            for (L1Tokenizer t : tokenizers) {
                set.addAll(t.tokenize(text));
            }
            return new ArrayList<>(set);
        } else {
            List<String> all = new ArrayList<>();
            for (L1Tokenizer t : tokenizers) {
                all.addAll(t.tokenize(text));
            }
            return all;
        }
    }

    /** 创建默认组合分词器（Simple + Jieba SEARCH + 去重） */
    public static L1CompositeTokenizer defaultTokenizer() {
        return builder()
                .add(new L1SimpleTokenizer())
                .add(new L1JiebaTokenizer())
                .deduplicate(true)
                .build();
    }

    /** 回退到字级中文分词（无 jieba 依赖场景或 A/B 对比） */
    public static L1CompositeTokenizer legacyCharTokenizer() {
        return builder()
                .add(new L1SimpleTokenizer())
                .add(new L1ChineseCharTokenizer())
                .deduplicate(true)
                .build();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private final List<L1Tokenizer> tokenizers = new ArrayList<>();
        private boolean deduplicate = true;

        public Builder add(L1Tokenizer tokenizer) {
            tokenizers.add(tokenizer);
            return this;
        }

        public Builder deduplicate(boolean deduplicate) {
            this.deduplicate = deduplicate;
            return this;
        }

        public L1CompositeTokenizer build() {
            return new L1CompositeTokenizer(tokenizers, deduplicate);
        }
    }
}
