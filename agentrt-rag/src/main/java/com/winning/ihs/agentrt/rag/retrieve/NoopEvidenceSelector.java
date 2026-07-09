package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.api.EvidenceSelection;
import com.winning.ihs.agentrt.rag.api.KnowledgePassage;
import com.winning.ihs.agentrt.rag.api.QueryPlan;
import com.winning.ihs.agentrt.rag.spi.EvidenceSelector;
import java.util.ArrayList;
import java.util.List;

public class NoopEvidenceSelector implements EvidenceSelector {
    @Override
    public List<EvidenceSelection> select(QueryPlan plan, List<KnowledgePassage> passages, EvidenceOpts opts) {
        List<EvidenceSelection> result = new ArrayList<>();
        for (KnowledgePassage p : passages) {
            result.add(new EvidenceSelection(
                    p.id(), p.docId(), p.content(), p.score(),
                    splitSentences(p.content(), opts.maxSentences())));
        }
        return result;
    }

    private List<String> splitSentences(String text, int max) {
        String[] parts = text.split("(?<=[。！？.!?])");
        List<String> s = new ArrayList<>();
        for (String p : parts) {
            if (s.size() >= max) break;
            p = p.trim();
            if (!p.isEmpty()) s.add(p);
        }
        return s;
    }
}