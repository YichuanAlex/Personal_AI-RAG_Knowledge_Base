package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.api.EvidencePacket;
import com.winning.ihs.agentrt.rag.api.GroundedAnswer;
import com.winning.ihs.agentrt.rag.spi.GroundedAnswerService;

public class NoopGroundedAnswerService implements GroundedAnswerService {
    @Override
    public GroundedAnswer answer(EvidencePacket packet) {
        if (!packet.hasEvidence()) return GroundedAnswer.abstain();
        StringBuilder sb = new StringBuilder();
        for (var ev : packet.evidence()) {
            if (!sb.isEmpty()) sb.append("\n");
            sb.append(ev.content());
        }
        return new GroundedAnswer(sb.toString(), packet.citations(), false, 0.5);
    }
}