package com.winning.ihs.agentrt.rag.api;

import java.util.List;
import java.util.Map;

public record QueryPlan(
        QueryIntent intent,
        Map<String, String> filters,
        List<String> subQueries,
        RetrieveMode retrieveMode
) {
    public enum QueryIntent {
        FACTUAL,
        DEFINITION,
        COMPARISON,
        PROCEDURE,
        OTHER
    }

    public static QueryPlan passThrough(RetrieveMode mode) {
        return new QueryPlan(QueryIntent.OTHER, Map.of(), List.of(), mode);
    }
}