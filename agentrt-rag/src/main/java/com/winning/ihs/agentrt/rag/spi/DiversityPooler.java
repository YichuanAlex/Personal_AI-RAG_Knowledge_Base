package com.winning.ihs.agentrt.rag.spi;

import com.winning.ihs.agentrt.rag.api.QueryPlan;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import java.util.List;

/**
 * Diversity Pooler — 聚合去重同 parent/page 过度集中候选。
 * Stub until Flash-2 implements.
 */
public interface DiversityPooler {
    List<ScoredRecord> pool(QueryPlan plan, List<ScoredRecord> candidates, DiversityOpts opts);

    record DiversityOpts(int maxPerParent, int maxPerDoc) {
        public static DiversityOpts defaults() { return new DiversityOpts(3, 5); }
    }
}