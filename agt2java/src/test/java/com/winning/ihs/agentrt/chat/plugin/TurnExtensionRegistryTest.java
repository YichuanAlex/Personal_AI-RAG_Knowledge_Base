package com.winning.ihs.agentrt.chat.plugin;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.SystemMessage;

import static org.assertj.core.api.Assertions.assertThat;

class TurnExtensionRegistryTest {

    @BeforeEach
    void setUp() {
        TurnExtensionRegistry.clearForTests();
    }

    @AfterEach
    void tearDown() {
        TurnExtensionRegistry.clearForTests();
    }

    @Test
    void strongestVerdictWins() {
        TurnExtensionRegistry.register(new TurnExtension() {
            @Override
            public String id() { return "weak"; }
            @Override
            public int order() { return 1; }
            @Override
            public boolean supports(TurnContext ctx) { return true; }
            @Override
            public TurnExtensionResult onPhase(TurnPhase phase, TurnContext ctx) {
                return TurnExtensionResult.pass();
            }
        });
        TurnExtensionRegistry.register(new TurnExtension() {
            @Override
            public String id() { return "strong"; }
            @Override
            public int order() { return 2; }
            @Override
            public boolean supports(TurnContext ctx) { return true; }
            @Override
            public TurnExtensionResult onPhase(TurnPhase phase, TurnContext ctx) {
                return TurnExtensionResult.complete("done");
            }
        });

        TurnContext ctx = TurnContext.forSession(null, null, "build", "test");
        TurnPhaseOutcome outcome = TurnExtensionRegistry.run(TurnPhase.BEFORE_END_TURN, ctx);
        assertThat(outcome.verdict()).isEqualTo(TurnVerdict.COMPLETE);
    }

    @Test
    void retryVerdictSetsNudge() {
        TurnExtensionRegistry.register(new TurnExtension() {
            @Override
            public String id() { return "nudge"; }
            @Override
            public boolean supports(TurnContext ctx) { return true; }
            @Override
            public TurnExtensionResult onPhase(TurnPhase phase, TurnContext ctx) {
                return TurnExtensionResult.retry(new SystemMessage("retry please"), "test retry");
            }
        });
        TurnContext ctx = TurnContext.forSession(null, null, "build", "hello");
        TurnPhaseOutcome outcome = TurnExtensionRegistry.run(TurnPhase.BEFORE_END_TURN, ctx);
        assertThat(outcome.shouldContinueLoop()).isTrue();
        assertThat(outcome.nudge()).isNotNull();
    }
}
