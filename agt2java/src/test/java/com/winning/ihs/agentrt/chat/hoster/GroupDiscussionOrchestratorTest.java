package com.winning.ihs.agentrt.chat.hoster;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GroupDiscussionOrchestratorTest {

    @Test
    void wakePromptMentionsPause() {
        GroupDiscussionController gdc = GroupDiscussionController.forSession("ses_test_wake");
        gdc.start("stock-team");
        String prompt = GroupDiscussionOrchestrator.buildCoordinatorWakePrompt(gdc);
        assertThat(prompt).containsIgnoringCase("pauseOrchestrator");
        assertThat(prompt).containsIgnoringCase("relay");
        GroupDiscussionController.remove("ses_test_wake");
    }
}
