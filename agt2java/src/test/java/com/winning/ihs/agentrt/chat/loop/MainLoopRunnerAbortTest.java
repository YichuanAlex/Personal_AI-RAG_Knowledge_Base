package com.winning.ihs.agentrt.chat.loop;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class MainLoopRunnerAbortTest {

    @Test
    void requestAbortAlwaysSetsFlagEvenWhenPromptStateNotBusy() {
        MainLoopRunner runner = new MainLoopRunner();
        String sessionId = "ses_abort_test";

        runner.requestAbort(sessionId);

        assertThat(MainLoopRunner.isAbortRequested(sessionId)).isTrue();
        MainLoopRunner.clearAbortRequest(sessionId);
        assertThat(MainLoopRunner.isAbortRequested(sessionId)).isFalse();
    }

    @Test
    void requestAbortSetsFlagWhenBusyEntryPresent() {
        MainLoopRunner runner = new MainLoopRunner();
        String sessionId = "ses_abort_busy";
        PromptStateEntry entry = new PromptStateEntry(new AtomicBoolean(true));
        runner.getPromptStates().put(sessionId, entry);

        runner.requestAbort(sessionId);

        assertThat(MainLoopRunner.isAbortRequested(sessionId)).isTrue();
        MainLoopRunner.clearAbortRequest(sessionId);
        runner.getPromptStates().remove(sessionId);
    }
}
