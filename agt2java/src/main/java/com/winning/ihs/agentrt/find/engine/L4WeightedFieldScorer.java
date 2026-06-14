package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;

import java.util.*;
import java.util.function.Function;

/**
 * 加权字段评分器 — 统一替代 McpSearchTool / CliToolSearchTool / RestSearchIndex / SkillSearchUtil 中的评分逻辑。
 * <p>
 * 对文档的多个字段分别计算匹配分数，加权求和，可选完整短语匹配加分。
 *
 * <pre>
 * L4WeightedFieldScorer scorer = L4WeightedFieldScorer.builder()
 *     .field("name",        d -&gt; d.getFields().get("name"),        3.0)
 *     .field("description", d -&gt; d.getFields().get("description"), 2.0)
 *     .field("schema",      d -&gt; d.getFields().get("schema"),      1.0)
 *     .phraseBonus(5.0)
 *     .build();
 * </pre>
 */
public class L4WeightedFieldScorer implements L4Scorer {

    private final List<FieldConfig> fields;
    private final double phraseBonus;

    private L4WeightedFieldScorer(List<FieldConfig> fields, double phraseBonus) {
        this.fields = List.copyOf(fields);
        this.phraseBonus = phraseBonus;
    }

    @Override
    public double score(SearchDocument document, String query, List<String> tokens) {
        if (document == null) return 0;
        String queryLower = query != null ? query.toLowerCase() : "";
        List<String> tokensLower = tokens != null ? tokens : List.of();

        double total = 0;

        for (FieldConfig fc : fields) {
            String fieldValue = fc.extractor.apply(document);
            if (fieldValue == null || fieldValue.isEmpty()) continue;
            String fieldLower = fieldValue.toLowerCase();

            // 完整查询匹配（字段包含整个查询文本且词边界命中）→ 双倍权重
            if (!queryLower.isEmpty() && tokenMatchesField(fieldLower, queryLower)) {
                total += fc.weight * 2;
            }

            // 逐 token 匹配（词边界匹配，避免子串误命中）
            for (String token : tokensLower) {
                if (token.isEmpty()) continue;
                if (tokenMatchesField(fieldLower, token)) {
                    total += fc.weight;
                }
            }
        }

        // 完整短语匹配加分（查询文本原样出现在文档全文中）
        if (phraseBonus > 0 && !queryLower.isEmpty()) {
            String textLower = document.getText() != null ? document.getText().toLowerCase() : "";
            if (textLower.contains(queryLower)) {
                total += phraseBonus;
            }
        }

        return total;
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * 词边界匹配 — 避免子串误匹配（如 token "get" 匹配字段 "target"）。
     */
    private boolean tokenMatchesField(String fieldLower, String token) {
        int idx = fieldLower.indexOf(token);
        while (idx >= 0) {
            boolean leftBoundary = idx == 0 || !isWordChar(fieldLower.charAt(idx - 1));
            int end = idx + token.length();
            boolean rightBoundary = end >= fieldLower.length() || !isWordChar(fieldLower.charAt(end));
            if (leftBoundary && rightBoundary) return true;
            idx = fieldLower.indexOf(token, idx + 1);
        }
        return false;
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c);
    }

    private record FieldConfig(String name, Function<SearchDocument, String> extractor, double weight) {}

    public static class Builder {
        private final List<FieldConfig> fields = new ArrayList<>();
        private double phraseBonus = 0;

        /**
         * 添加一个评分字段。
         *
         * @param name      字段名（仅用于标识，不影响逻辑）
         * @param extractor 从文档中提取字段值的函数
         * @param weight    匹配权重
         */
        public Builder field(String name, Function<SearchDocument, String> extractor, double weight) {
            fields.add(new FieldConfig(name, extractor, weight));
            return this;
        }

        /**
         * 添加基于 Map 字段的评分（便捷方法）。
         *
         * @param fieldName 字段名（从 SearchDocument.getFields() 中取值）
         * @param weight    匹配权重
         */
        public Builder mapField(String fieldName, double weight) {
            return field(fieldName, d -> d.getFields().get(fieldName), weight);
        }

        /** 完整短语匹配加分 */
        public Builder phraseBonus(double bonus) {
            this.phraseBonus = bonus;
            return this;
        }

        public L4WeightedFieldScorer build() {
            return new L4WeightedFieldScorer(fields, phraseBonus);
        }
    }
}
