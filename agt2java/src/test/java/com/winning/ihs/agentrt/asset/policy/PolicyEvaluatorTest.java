package com.winning.ihs.agentrt.asset.policy;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PolicyEvaluatorTest {

    @Test
    void wildcardAllowWithDenyBlocksSpecificItem() {
        assertThat(PolicyEvaluator.evaluate(
                java.util.List.of("*"),
                java.util.List.of("bash"),
                java.util.List.of(),
                "read")).isEqualTo(PolicyEvaluator.Action.ALLOW);
        assertThat(PolicyEvaluator.evaluate(
                java.util.List.of("*"),
                java.util.List.of("bash"),
                java.util.List.of(),
                "bash")).isEqualTo(PolicyEvaluator.Action.DENY);
    }

    @Test
    void explicitAllowListGrantsOnlyListedItems() {
        assertThat(PolicyEvaluator.evaluate(
                java.util.List.of("主线预测"),
                java.util.List.of(),
                java.util.List.of(),
                "主线预测")).isEqualTo(PolicyEvaluator.Action.ALLOW);
        assertThat(PolicyEvaluator.evaluate(
                java.util.List.of("主线预测"),
                java.util.List.of(),
                java.util.List.of(),
                "主线龙一")).isEqualTo(PolicyEvaluator.Action.DENY);
    }

    @Test
    void nullPolicyMeansAllowAll() {
        assertThat(PolicyEvaluator.evaluate(null, "anything"))
                .isEqualTo(PolicyEvaluator.Action.ALLOW);
    }
}
