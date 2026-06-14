package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.find.engine.L1Tokenizer;

import java.util.*;

/**
 * 内存 BM25 评分器 — 纯 Java 实现，不依赖 PostgreSQL。
 * <p>
 * 标准 BM25 公式：score(D,Q) = Σ IDF(qi) × (f(qi,D) × (k1+1)) / (f(qi,D) + k1 × (1 - b + b × |D|/avgdl))
 */
public class L4Bm25Scorer implements L4Scorer {

    private static final double DEFAULT_K1 = 1.2;
    private static final double DEFAULT_B = 0.75;

    private final double k1;
    private final double b;
    private final L1Tokenizer tokenizer;

    private List<SearchDocument> documents = List.of();
    private List<Map<String, Integer>> termFreqs = List.of();
    private Map<String, Integer> docFreq = Map.of();
    private double avgDocLength = 0;
    private int docCount = 0;

    public L4Bm25Scorer() {
        this(DEFAULT_K1, DEFAULT_B, null);
    }

    public L4Bm25Scorer(double k1, double b, L1Tokenizer tokenizer) {
        this.k1 = k1;
        this.b = b;
        this.tokenizer = tokenizer;
    }

    /**
     * 构建 BM25 索引 — 预计算文档词频和 IDF 统计。
     */
    public void index(List<SearchDocument> docs, L1Tokenizer tokenizer) {
        if (docs == null || docs.isEmpty()) {
            this.documents = List.of();
            this.termFreqs = List.of();
            this.docFreq = Map.of();
            this.avgDocLength = 0;
            this.docCount = 0;
            return;
        }

        this.documents = List.copyOf(docs);
        this.docCount = docs.size();
        L1Tokenizer tok = tokenizer != null ? tokenizer : this.tokenizer;

        List<Map<String, Integer>> freqs = new ArrayList<>();
        Map<String, Integer> df = new HashMap<>();
        long totalLength = 0;

        for (SearchDocument doc : docs) {
            List<String> tokens = tokenizeDoc(doc, tok);
            totalLength += tokens.size();

            Map<String, Integer> tf = new HashMap<>();
            Set<String> seenInDoc = new HashSet<>();
            for (String token : tokens) {
                tf.merge(token, 1, Integer::sum);
                if (seenInDoc.add(token)) {
                    df.merge(token, 1, Integer::sum);
                }
            }
            freqs.add(tf);
        }

        this.termFreqs = freqs;
        this.docFreq = df;
        this.avgDocLength = docCount > 0 ? (double) totalLength / docCount : 0;
    }

    @Override
    public double score(SearchDocument document, String query, List<String> tokens) {
        int idx = findDocIndex(document);
        if (idx < 0) return 0;
        return scoreDocument(idx, tokens != null ? tokens : List.of());
    }

    /**
     * 搜索并返回 topK 结果。
     */
    public List<SearchResult> search(String query, List<String> queryTokens, int topK) {
        if (documents.isEmpty() || queryTokens == null || queryTokens.isEmpty()) {
            return List.of();
        }

        List<SearchResult> results = new ArrayList<>();
        for (int i = 0; i < documents.size(); i++) {
            double s = scoreDocument(i, queryTokens);
            if (s > 0) {
                results.add(new SearchResult(documents.get(i), s));
            }
        }

        results.sort(Comparator.naturalOrder());
        if (topK > 0 && results.size() > topK) {
            return results.subList(0, topK);
        }
        return results;
    }

    private double scoreDocument(int docIdx, List<String> queryTokens) {
        Map<String, Integer> tf = termFreqs.get(docIdx);
        int docLength = tf.values().stream().mapToInt(Integer::intValue).sum();
        if (docLength == 0) docLength = 1;

        double total = 0;
        for (String term : queryTokens) {
            if (term.isEmpty()) continue;
            int freq = tf.getOrDefault(term, 0);
            if (freq == 0) continue;

            double idf = idf(term);
            double numerator = freq * (k1 + 1);
            double denominator = freq + k1 * (1 - b + b * docLength / avgDocLength);
            total += idf * numerator / denominator;
        }
        return total;
    }

    /** IDF: log((N - df + 0.5) / (df + 0.5) + 1) */
    private double idf(String term) {
        int df = docFreq.getOrDefault(term, 0);
        return Math.log((docCount - df + 0.5) / (df + 0.5) + 1);
    }

    private int findDocIndex(SearchDocument document) {
        if (document == null) return -1;
        for (int i = 0; i < documents.size(); i++) {
            if (documents.get(i).getId().equals(document.getId())) {
                return i;
            }
        }
        return -1;
    }

    private List<String> tokenizeDoc(SearchDocument doc, L1Tokenizer tok) {
        String text = doc.getText();
        if (text == null || text.isEmpty()) return List.of();
        if (tok != null) {
            return tok.tokenize(text);
        }
        // 无分词器时按空格拆分
        return Arrays.asList(text.toLowerCase().split("\\s+"));
    }
}
