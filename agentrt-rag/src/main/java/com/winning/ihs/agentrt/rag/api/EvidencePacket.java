package com.winning.ihs.agentrt.rag.api;

import java.util.List;

public record EvidencePacket(
        QueryPlan queryPlan,
        List<EvidenceSelection> evidence,
        List<Citation> citations
) {
    public boolean hasEvidence() { return evidence != null && !evidence.isEmpty(); }
}