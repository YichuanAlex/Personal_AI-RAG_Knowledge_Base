package com.winning.ihs.agentrt.find.engine;

import com.winning.ihs.agentrt.find.engine.SearchDocument;
import com.winning.ihs.agentrt.find.engine.SearchResult;
import com.winning.ihs.agentrt.find.engine.CosineSimilarity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 内存向量索引 — 线性扫描 + 余弦相似度。
 * <p>
 * 适用于文档数量较少（几百级别）的场景，如工具搜索的向量召回。
 */
public class L3VectorIndex {

    private List<SearchDocument> documents = List.of();

    public void index(List<SearchDocument> docs) {
        this.documents = docs != null ? List.copyOf(docs) : List.of();
    }

    /**
     * 按查询向量搜索 topK 最相似文档。
     */
    public List<SearchResult> search(float[] queryVector, int topK) {
        if (queryVector == null || queryVector.length == 0 || documents.isEmpty()) {
            return List.of();
        }

        List<SearchResult> results = new ArrayList<>();
        for (SearchDocument doc : documents) {
            float[] vec = doc.getVector();
            if (vec == null || vec.length == 0) continue;

            double sim = CosineSimilarity.compute(queryVector, vec);
            if (sim > 0) {
                results.add(new SearchResult(doc, sim));
            }
        }

        results.sort(Comparator.naturalOrder());
        if (topK > 0 && results.size() > topK) {
            return results.subList(0, topK);
        }
        return results;
    }

    public int size() {
        return documents.size();
    }
}
