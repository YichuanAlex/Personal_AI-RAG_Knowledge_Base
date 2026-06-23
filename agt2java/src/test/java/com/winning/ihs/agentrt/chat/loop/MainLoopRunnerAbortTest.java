package com.winning.ihs.agentrt.chat.loop;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class MainLoopRunnerAbortTest {

    @Test
    void requestAbortAlwaysSetsFlagEvenWhenPromptStateNotBusy() {
        MainLoopRunner runner = new MainLoopRunner();
        String sessionId = "ses_abort_test";

        runner.requestAbort(sessionId);

        assertThat(MainLoopRunner.isAbortRequested(sessionId)).isTrue();
        assertThat(AbortControl.getAbortReason(sessionId)).isEqualTo(AbortReason.USER_ABORT);
        MainLoopRunner.clearAbortRequest(sessionId);
        assertThat(MainLoopRunner.isAbortRequested(sessionId)).isFalse();
    }

    @Test
    void requestAbortSetsFlagWhenBusyEntryPresent() {
        MainLoopRunner runner = new MainLoopRunner();
        String sessionId = "ses_abort_busy";
        PromptStateEntry entry = new PromptStateEntry(new AtomicBoolean(true));
        runner.getPromptStates().put(sessionId, entry);

        runner.requestAbort(sessionId, AbortReason.MENTION_JUMP);

        assertThat(MainLoopRunner.isAbortRequested(sessionId)).isTrue();
        assertThat(AbortControl.reasonCode(sessionId)).isEqualTo("mention_jump");
        MainLoopRunner.clearAbortRequest(sessionId);
        runner.getPromptStates().remove(sessionId);
    }

    /** mention jump 等抢占路径：busy 时 abort 须保留，直到新 MainLoop 持锁后再 clear。 */
    @Test
    void abortRemainsSetWhileMutexHeldByRunningLoop() {
        MainLoopRunner runner = new MainLoopRunner();
        String sessionId = "ses_preempt_race";
        PromptStateEntry entry = new PromptStateEntry(new AtomicBoolean(true));
        runner.getPromptStates().put(sessionId, entry);

        runner.requestAbort(sessionId, AbortReason.MENTION_JUMP);
        assertThat(MainLoopRunner.isAbortRequested(sessionId)).isTrue();

        entry.busy.set(false);
        MainLoopRunner.clearAbortRequest(sessionId);
        assertThat(MainLoopRunner.isAbortRequested(sessionId)).isFalse();
    }

    @Test
    void queuedPromptSkippedWhenAbortWhileWaitingForMutex() throws Exception {
        MainLoopRunner runner = new MainLoopRunner();
        String sessionId = "ses_queue_abort";
        PromptStateEntry entry = new PromptStateEntry(new AtomicBoolean(true));
        runner.getPromptStates().put(sessionId, entry);

        CountDownLatch queued = new CountDownLatch(1);
        Thread waiter = new Thread(() -> {
            queued.countDown();
            ChatMessage result = runner.mainLoopPublic(sessionId);
            assertThat(result).isNull();
        }, "queue-abort-test");
        waiter.start();
        assertThat(queued.await(2, TimeUnit.SECONDS)).isTrue();

        runner.requestAbort(sessionId, AbortReason.USER_ABORT);
        entry.busy.set(false);
        synchronized (entry) {
            entry.notifyAll();
        }

        waiter.join(3000);
        assertThat(waiter.isAlive()).isFalse();
        assertThat(MainLoopRunner.isAbortRequested(sessionId)).isTrue();
        MainLoopRunner.clearAbortRequest(sessionId);
    }
}
