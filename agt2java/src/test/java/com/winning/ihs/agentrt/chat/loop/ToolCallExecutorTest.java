package com.winning.ihs.agentrt.chat.loop;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ToolCallExecutorTest {

    @Test
    void readOutputWithSuspendLiteralMustNotSuspend() {
        String fileBody = """
                return Map.of(
                    "__suspend", true,
                    "__suspendType", "interact"
                );
                """;
        assertThat(ToolCallExecutor.isSuspendResult(fileBody, "read")).isFalse();
        assertThat(ToolCallExecutor.isSuspendResult(fileBody, "grep")).isFalse();
    }

    @Test
    void interactToolJsonSuspendStillDetected() {
        String json = "{\"__suspend\":true,\"__suspendType\":\"interact\"}";
        assertThat(ToolCallExecutor.isSuspendResult(json, "question")).isTrue();
        assertThat(ToolCallExecutor.isSuspendResult(json, "ask_question")).isTrue();
    }

    @Test
    void todoOrchestrateStartSuspendDetected() {
        String json = "{\"started\":true,\"__suspend\":true,\"output\":\"Orchestrator started\"}";
        assertThat(ToolCallExecutor.isSuspendResult(json, "todo_orchestrate")).isTrue();
    }
}
