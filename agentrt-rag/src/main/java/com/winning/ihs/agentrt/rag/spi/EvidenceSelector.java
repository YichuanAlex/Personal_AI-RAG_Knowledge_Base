package com.winning.ihs.agentrt.rag.spi;

import com.winning.ihs.agentrt.rag.api.EvidenceSelection;
import com.winning.ihs.agentrt.rag.api.QueryPlan;
import com.winning.ihs.agentrt.rag.api.KnowledgePassage;
import java.util.List;

/**
 * Evidence Selector — 句/段级证据筛选。
 * Stub until Flash-2 implements.
 */
public interface EvidenceSelector {
    List<EvidenceSelection> select(QueryPlan plan, List<KnowledgePassage> passages, EvidenceOpts opts);

    record EvidenceOpts(int maxSentences, double minRelevance) {
        public static EvidenceOpts defaults() { return new EvidenceOpts(3, 0.3); }
    }
}