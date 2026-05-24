package com.winning.ihs.agentrt.tools.agent;

import org.junit.jupiter.api.*;
import com.winning.ihs.agentrt.tools.base.ContextHolder;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PlanEnterTool 单元测试 — verify interact __suspend pattern aligns with TS PlanEnterTool 1:1.
 */
class PlanEnterToolTest {

    private PlanEnterTool tool;

    @BeforeEach
    void setUp() {
        tool = new PlanEnterTool();
        ContextHolder.setSessionID("test-session-plan-enter");
    }

    @AfterEach
    void tearDown() {
        ContextHolder.clear();
    }

    @Nested
    class Execution {

        @Test
        void returnsSuspendTrue() {
            Map<String, Object> result = tool.planEnter();
            assertThat(result).containsEntry("__suspend", true);
            assertThat(result).containsEntry("__suspendType", "interact");
            assertThat(result).containsEntry("title", "Waiting for plan mode confirmation");
            assertThat((String) result.get("output")).contains("Waiting for user to confirm");
        }

        @Test
        void includesPlanFileInOutput() {
            Map<String, Object> result = tool.planEnter();
            String output = (String) result.get("output");
            assertThat(output).contains(".agentrt");
        }

        @Test
        void createsInteractSurfaceRequest() {
            Map<String, Object> result = tool.planEnter();
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            assertThat(metadata).containsKey("surfaceId");
            assertThat((String) metadata.get("surfaceId")).startsWith("plan-enter-");
        }
    }

    @Nested
    class ToolDefinition {
        @Test
        void toolIdIsCorrect() {
            assertThat(PlanEnterTool.TOOL_ID).isEqualTo("plan_enter");
        }
    }
}