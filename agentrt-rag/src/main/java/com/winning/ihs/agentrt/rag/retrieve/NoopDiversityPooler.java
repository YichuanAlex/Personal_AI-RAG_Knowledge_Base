package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.api.QueryPlan;
import com.winning.ihs.agentrt.rag.spi.DiversityPooler;
import com.winning.ihs.agentrt.rag.spi.ScoredRecord;
import java.util.List;

public class NoopDiversityPooler implements DiversityPooler {
    @Override
    public List<ScoredRecord> pool(QueryPlan plan, List<ScoredRecord> candidates, DiversityOpts opts) {
        return candidates;
    }
}