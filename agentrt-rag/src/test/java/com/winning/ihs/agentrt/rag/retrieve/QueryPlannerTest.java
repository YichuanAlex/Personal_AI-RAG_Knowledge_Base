package com.winning.ihs.agentrt.rag.retrieve;

import com.winning.ihs.agentrt.rag.api.QueryPlan;
import com.winning.ihs.agentrt.rag.api.RagQuery;
import com.winning.ihs.agentrt.rag.api.RetrieveMode;
import org.junit.jupiter.api.Test;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class QueryPlannerTest {

    final QueryPlanner planner = new QueryPlanner();

    @Test
    void classifyDefinition() {
        assertEquals(QueryPlan.QueryIntent.DEFINITION,
                planner.plan(q("什么是糖尿病")).intent());
        assertEquals(QueryPlan.QueryIntent.DEFINITION,
                planner.plan(q("什么叫 COPD")).intent());
        assertEquals(QueryPlan.QueryIntent.DEFINITION,
                planner.plan(q("定义心力衰竭")).intent());
    }

    @Test
    void classifyComparison() {
        assertEquals(QueryPlan.QueryIntent.COMPARISON,
                planner.plan(q("二甲双胍和胰岛素哪个好")).intent());
        assertEquals(QueryPlan.QueryIntent.COMPARISON,
                planner.plan(q("高血压与糖尿病对比")).intent());
        assertEquals(QueryPlan.QueryIntent.COMPARISON,
                planner.plan(q("奥希替尼 vs 吉非替尼")).intent());
    }

    @Test
    void classifyProcedure() {
        assertEquals(QueryPlan.QueryIntent.PROCEDURE,
                planner.plan(q("如何控制血糖")).intent());
        assertEquals(QueryPlan.QueryIntent.PROCEDURE,
                planner.plan(q("化疗步骤是什么")).intent());
    }

    @Test
    void classifyFactual() {
        assertEquals(QueryPlan.QueryIntent.FACTUAL,
                planner.plan(q("哪些药物用于降压")).intent());
        assertEquals(QueryPlan.QueryIntent.FACTUAL,
                planner.plan(q("高血压有哪些症状")).intent());
    }

    @Test
    void extractFilters() {
        QueryPlan plan = planner.plan(q("糖尿病的饮食建议"));
        assertTrue(plan.filters().containsKey("disease"));
        assertEquals("糖尿病", plan.filters().get("disease"));

        plan = planner.plan(q("心血管内科高血压治疗"));
        assertTrue(plan.filters().containsKey("department"));
    }

    @Test
    void extractDrugFilter() {
        QueryPlan plan = planner.plan(q("二甲双胍对糖尿病效果"));
        assertTrue(plan.filters().containsKey("drug"));
        assertEquals("二甲双胍", plan.filters().get("drug"));
    }

    @Test
    void passThroughOnEmpty() {
        QueryPlan plan = planner.plan(q(""));
        assertEquals(QueryPlan.QueryIntent.OTHER, plan.intent());
        assertTrue(plan.filters().isEmpty());
    }

    @Test
    void passThroughOnGibberish() {
        QueryPlan plan = planner.plan(q("asdf qwer zxcv"));
        assertEquals(QueryPlan.QueryIntent.OTHER, plan.intent());
    }

    @Test
    void comparisonSplitsSubQueries() {
        QueryPlan plan = planner.plan(q("二甲双胍 vs 胰岛素 哪个好"));
        assertEquals(QueryPlan.QueryIntent.COMPARISON, plan.intent());
        assertFalse(plan.subQueries().isEmpty());
    }

    @Test
    void factualWithFilterShouldUpgradeMode() {
        RagQuery query = new RagQuery("糖尿病有什么症状", "", "default", null, 5, 0, RetrieveMode.HYBRID);
        QueryPlan plan = planner.plan(query);
        assertEquals(QueryPlan.QueryIntent.FACTUAL, plan.intent());
        assertFalse(plan.filters().isEmpty());
    }

    private static RagQuery q(String text) {
        return new RagQuery(text, "", "default", null, 5, 0, RetrieveMode.HYBRID);
    }
}