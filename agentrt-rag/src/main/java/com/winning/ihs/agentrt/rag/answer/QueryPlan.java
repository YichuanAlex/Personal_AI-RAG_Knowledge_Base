package com.winning.ihs.agentrt.rag.answer;

import java.util.List;

public record QueryPlan(
        String query,
        List<String> subQueries,
        List<String> requiredSources
) {}