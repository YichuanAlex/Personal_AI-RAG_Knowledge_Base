package com.winning.ihs.agentrt.rag.eval;

import com.huaban.analysis.jieba.JiebaSegmenter;
import com.winning.ihs.agentrt.rag.api.KnowledgePassage;
import com.winning.ihs.agentrt.rag.spi.*;

import java.util.*;
import java.util.stream.Collectors;

/**
 * RAG 评估共享基础类 —— 避免 RAG 测试间的 DRY 违规。
 *
 * <p>提供：
 * <ul>
 *   <li>InMemoryVectorStore —— 与基线测试一致的纯内存存储</li>
 *   <li>InMemoryLexicalRetriever —— 内存词法检索引擎</li>
 *   <li>评估指标：recallAtK / mrr（per-chunk 严格匹配）</li>
 *   <li>EvalResult —— 标准化评估结果数据结构</li>
 * </ul>
 */
public abstract class RagEvalTestBase {

    // ═══════════════════════════════════════════════════════════════
    // 共享存储
    // ═══════════════════════════════════════════════════════════════

    public static class InMemoryVectorStore implements RagVectorStore {
        public final List<VectorRecord> records = new ArrayList<>();
        final JiebaSegmenter segmenter = new JiebaSegmenter();

        @Override public void ensureSchema(int d) {}
        @Override public void upsert(List<VectorRecord> r) { records.addAll(r); }
        @Override public int deleteByDoc(String docId, String scope, String collection) {
            int before = records.size();
            records.removeIf(r -> r.docId().equals(docId));
            return before - records.size();
        }
        @Override
        public List<Chunk> getAdjacentChunks(String docId, int seq, int adjacentCount, String scope, String collection) {
            return records.stream()
                    .filter(r -> r.docId().equals(docId) && Math.abs(r.seq() - seq) <= adjacentCount && r.seq() != seq)
                    .sorted(Comparator.comparingInt(VectorRecord::seq))
                    .map(r -> new Chunk(r.seq(), r.content(), r.contextPrefix(), r.tokenCount(), r.metadata()))
                    .collect(Collectors.toList());
        }
        @Override
        public List<ScoredRecord> search(float[] vec, int topK, Map<String, String> f,
                                         String scope, String col) {
            return records.stream()
                    .filter(r -> matchesScope(scope, r.workspaceScope()))
                    .filter(r -> matchesCollection(col, r.collection()))
                    .map(r -> new ScoredRecord(r.id(), r.docId(), r.content(),
                            cosine(vec, r.embedding()), r.metadata(), r.sourceUri()))
                    .sorted((a, b) -> Double.compare(b.score(), a.score()))
                    .limit(topK).collect(Collectors.toList());
        }
        static boolean matchesScope(String requested, String stored) {
            if (requested == null || requested.isEmpty()) return true;
            // 严格模式：请求了 scope 则只接受显式匹配，不接受空存储
            return requested.equals(stored);
        }
        static boolean matchesCollection(String requested, String stored) {
            return requested == null || requested.isEmpty() || "default".equals(requested)
                    || stored == null || stored.isEmpty()
                    || requested.equals(stored);
        }

        /** 注意：此 BM25 是 jieba 分词 + TF 简版，与生产 PgLexicalRetriever 的 ts_rank 不同。
         *  评估结果仅供参考，切真实 PG 后需重新跑评估。 */
        public List<ScoredRecord> lexicalSearch(String query, int topK, String scope, String collection) {
            List<String> qt = tokenize(query);
            return records.stream()
                    .filter(r -> matchesScope(scope, r.workspaceScope()))
                    .filter(r -> matchesCollection(collection, r.collection()))
                    .map(r -> new ScoredRecord(r.id(), r.docId(), r.content(),
                            bm25(qt, r), r.metadata(), r.sourceUri()))
                    .filter(r -> r.score() > 0)
                    .sorted((a, b) -> Double.compare(b.score(), a.score()))
                    .limit(topK).collect(Collectors.toList());
        }

        double bm25(List<String> qTokens, VectorRecord r) {
            double score = 0, k1 = 2, b = 0.75, avgLen = 200;
            String doc = (r.tokens() != null && !r.tokens().isEmpty()) ? r.tokens() : r.content();
            String lower = doc.toLowerCase();
            for (String qt : qTokens) {
                int tf = countIn(lower, qt.toLowerCase());
                if (tf > 0) score += (tf * (k1 + 1)) / (tf + k1 * (1 - b + b * lower.length() / avgLen));
            }
            return score;
        }

        List<String> tokenize(String t) {
            if (t == null || t.isEmpty()) return List.of();
            return segmenter.sentenceProcess(t).stream().filter(w -> w.length() > 1).toList();
        }

        static int countIn(String s, String sub) {
            int c = 0, i = 0;
            while ((i = s.indexOf(sub, i)) != -1) { c++; i += sub.length(); }
            return c;
        }

        static double cosine(float[] a, float[] b) {
            if (a == null || b == null) return 0;
            double dot = 0, na = 0, nb = 0;
            for (int i = 0; i < a.length; i++) { dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i]; }
            return (na == 0 || nb == 0) ? 0 : dot / (Math.sqrt(na) * Math.sqrt(nb));
        }
    }

    public static class InMemoryLexicalRetriever implements RagLexicalRetriever {
        final InMemoryVectorStore store;
        public InMemoryLexicalRetriever(InMemoryVectorStore s) { this.store = s; }
        @Override
        public List<ScoredRecord> search(String q, List<String> t, int topK,
                                         Map<String, String> f, String scope, String col) {
            return store.lexicalSearch(q, topK, scope, col);
        }
    }

    // ═══════════════════════════════════════════════════════════════
    // 评估指标（修复：per-chunk 严格匹配，不再 concat 全量做 contain）
    // ═══════════════════════════════════════════════════════════════

    /**
     * 评估数据结构。
     */
    public record EvalResult(double recall3, double recall5, double mrr, int zeroCount, int total,
                              Map<String, Double> byDifficulty, Map<String, Double> byCategory) {
        public String summary() {
            return String.format("r@3=%.3f r@5=%.3f MRR=%.3f zero=%.1f%% (n=%d)",
                    recall3, recall5, mrr, 100.0 * zeroCount / total, total);
        }
    }

    /**
     * Recall@K — per-chunk 严格匹配。
     * <p>修正了旧版将 top-K 全量 concat 后用 contains 的假阳性问题。
     * 现在每个期望片段必须在至少一个返回 chunk 中被包含才算命中。</p>
     */
    public static double recallAtK(List<String> expectedFragments,
                                    List<KnowledgePassage> results, int k) {
        if (expectedFragments.isEmpty()) return 1.0;
        var topK = results.stream().limit(k).toList();
        double match = expectedFragments.stream()
                .filter(f -> topK.stream().anyMatch(p -> p.content().contains(f)))
                .count();
        return match / expectedFragments.size();
    }

    /**
     * MRR — 第一个相关片段的排名倒数，按期望片段逐个查找。
     */
    public static double mrr(List<String> expectedFragments, List<KnowledgePassage> results) {
        if (expectedFragments.isEmpty()) return results.isEmpty() ? 1.0 : 0.0;
        for (int i = 0; i < results.size(); i++) {
            String c = results.get(i).content();
            for (String f : expectedFragments)
                if (c.contains(f)) return 1.0 / (i + 1);
        }
        return 0;
    }

    /**
     * 对一组查询计算完整 EvalResult。
     */
    public static EvalResult evaluate(List<QueryEval> queries,
                                       Map<String, List<KnowledgePassage>> results) {
        double sumR3 = 0, sumR5 = 0, sumMRR = 0;
        int zeroCount = 0;
        Map<String, List<Double>> byDiff = new LinkedHashMap<>();
        Map<String, List<Double>> byCat = new LinkedHashMap<>();

        for (QueryEval qe : queries) {
            List<KnowledgePassage> r = results.getOrDefault(qe.id(), List.of());
            if (r.isEmpty()) zeroCount++;
            double r3 = recallAtK(qe.expectedFragments(), r, 3);
            double r5 = recallAtK(qe.expectedFragments(), r, 5);
            double rr = mrr(qe.expectedFragments(), r);
            sumR3 += r3; sumR5 += r5; sumMRR += rr;
            byDiff.computeIfAbsent(qe.difficulty(), k -> new ArrayList<>()).add(r3);
            byCat.computeIfAbsent(qe.docCategory(), k -> new ArrayList<>()).add(r3);
        }

        int n = queries.size();
        return new EvalResult(sumR3 / n, sumR5 / n, sumMRR / n, zeroCount, n,
                avgMap(byDiff), avgMap(byCat));
    }

    private static Map<String, Double> avgMap(Map<String, List<Double>> map) {
        Map<String, Double> result = new LinkedHashMap<>();
        for (var e : map.entrySet())
            result.put(e.getKey(),
                    e.getValue().stream().mapToDouble(x -> x).average().orElse(0));
        return result;
    }

    /**
     * 单条查询的评估单元。
     */
    public record QueryEval(String id, String query, List<String> expectedFragments,
                             String difficulty, String docCategory) {}

    // ═══════════════════════════════════════════════════════════════
    // 工具
    // ═══════════════════════════════════════════════════════════════

    public static String trunc(String s, int max) {
        return s == null ? "" : s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
