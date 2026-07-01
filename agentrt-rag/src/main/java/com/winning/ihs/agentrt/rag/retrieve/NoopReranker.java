package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.spi.RagReranker;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;

import java.util.List;

/**
 * No-op 重排器 —— 直接透传，不做重排。
 * 当 agentrt.rag.rerank.enabled=true 时替换为 cross-encoder 实现。
 */
public class NoopReranker implements RagReranker {

    @Override
    public List<ScoredRecord> rerank(String query, List<ScoredRecord> candidates, int topN) {
        if (candidates.size() <= topN) return candidates;
        return candidates.subList(0, topN);
    }
}
