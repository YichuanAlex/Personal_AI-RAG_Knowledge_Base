package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchResult;

import java.util.*;

/**
 * 多路召回结果合并策略 — L5，紧接 L4 打分之后。
 */
public enum L5MergeStrategy {

    /**
     * 加权去重 — 按文档 id 去重，保留首次出现（通常向量路优先）。
     */
    WEIGHTED_DEDUP {
        @Override
        public List<SearchResult> merge(List<List<SearchResult>> recallResults, double[] weights) {
            Map<String, SearchResult> dedup = new LinkedHashMap<>();
            for (int i = 0; i < recallResults.size(); i++) {
                List<SearchResult> lane = recallResults.get(i);
                double weight = i < weights.length ? weights[i] : 1.0;
                if (lane == null) continue;
                for (SearchResult r : lane) {
                    String id = r.document().getId();
                    if (!dedup.containsKey(id)) {
                        dedup.put(id, new SearchResult(r.document(), r.score() * weight));
                    }
                }
            }
            List<SearchResult> merged = new ArrayList<>(dedup.values());
            merged.sort(Comparator.naturalOrder());
            return merged;
        }
    },

    /**
     * RRF (Reciprocal Rank Fusion) — score = Σ weight_i / (k + rank_i)。
     */
    RRF {
        private static final int K = 60;

        @Override
        public List<SearchResult> merge(List<List<SearchResult>> recallResults, double[] weights) {
            Map<String, Double> rrfScores = new HashMap<>();
            Map<String, SearchResult> docMap = new HashMap<>();

            for (int i = 0; i < recallResults.size(); i++) {
                List<SearchResult> lane = recallResults.get(i);
                double weight = i < weights.length ? weights[i] : 1.0;
                if (lane == null) continue;

                for (int rank = 0; rank < lane.size(); rank++) {
                    SearchResult r = lane.get(rank);
                    String id = r.document().getId();
                    docMap.putIfAbsent(id, r);
                    rrfScores.merge(id, weight / (K + rank + 1), Double::sum);
                }
            }

            List<SearchResult> merged = new ArrayList<>();
            for (Map.Entry<String, Double> e : rrfScores.entrySet()) {
                SearchResult orig = docMap.get(e.getKey());
                merged.add(new SearchResult(orig.document(), e.getValue()));
            }
            merged.sort(Comparator.naturalOrder());
            return merged;
        }
    },

    /**
     * 交叉验证 — 只保留在所有召回路中都出现的文档。
     */
    INTERSECTION {
        @Override
        public List<SearchResult> merge(List<List<SearchResult>> recallResults, double[] weights) {
            if (recallResults == null || recallResults.isEmpty()) return List.of();

            Set<String> intersection = null;
            Map<String, SearchResult> docMap = new HashMap<>();

            for (List<SearchResult> lane : recallResults) {
                if (lane == null || lane.isEmpty()) return List.of();
                Set<String> ids = new HashSet<>();
                for (SearchResult r : lane) {
                    ids.add(r.document().getId());
                    docMap.putIfAbsent(r.document().getId(), r);
                }
                if (intersection == null) {
                    intersection = ids;
                } else {
                    intersection.retainAll(ids);
                }
            }

            if (intersection == null || intersection.isEmpty()) return List.of();

            List<SearchResult> merged = new ArrayList<>();
            for (String id : intersection) {
                merged.add(docMap.get(id));
            }
            merged.sort(Comparator.naturalOrder());
            return merged;
        }
    };

    /**
     * 合并多路召回结果。
     *
     * @param recallResults 各路召回结果
     * @param weights       各路权重（RRF 和 WEIGHTED_DEDUP 使用）
     */
    public abstract List<SearchResult> merge(List<List<SearchResult>> recallResults, double[] weights);
}