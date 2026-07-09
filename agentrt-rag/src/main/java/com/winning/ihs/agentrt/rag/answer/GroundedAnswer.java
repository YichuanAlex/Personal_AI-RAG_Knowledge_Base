package com.winning.ihs.agentrt.rag.answer;

import java.util.List;

public record GroundedAnswer(
        String answer,
        List<Citation> citations,
        boolean abstained,
        String abstainReason,
        double confidence
) {}