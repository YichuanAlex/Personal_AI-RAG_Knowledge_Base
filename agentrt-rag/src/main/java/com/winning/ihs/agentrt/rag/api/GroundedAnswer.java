package com.winning.ihs.agentrt.rag.api;

import java.util.List;

public record GroundedAnswer(
        String answer,
        List<Citation> citations,
        boolean abstained,
        double confidence
) {
    public static GroundedAnswer abstain() {
        return new GroundedAnswer("", List.of(), true, 0.0);
    }
}