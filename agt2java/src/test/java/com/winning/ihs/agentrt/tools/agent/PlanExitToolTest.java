package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PlanExitTool 单元测试 — verify interact __suspend pattern aligns with TS PlanExitTool 1:1.
 */
class PlanExitToolTest {

    private PlanExitTool tool;

    @BeforeEach
    void setUp() {
        tool = new PlanExitTool();
        ContextHolder.setSessionID("test-session-plan-exit");
    }

    @AfterEach
    void tearDown() {
        ContextHolder.clear();
    }

    @Nested
    class Execution {

        @Test
        void returnsSuspendTrue() {
            Map<String, Object> result = tool.planExit();
            assertThat(result).containsEntry("__suspend", true);
            assertThat(result).containsEntry("__suspendType", "interact");
            assertThat(result).containsEntry("title", "Waiting for build mode confirmation");
            assertThat((String) result.get("output")).contains("Waiting for user to confirm");
        }

        @Test
        void includesPlanFileInOutput() {
            Map<String, Object> result = tool.planExit();
            String output = (String) result.get("output");
            assertThat(output).contains(".agentrt");
        }

        @Test
        void createsInteractSurfaceRequest() {
            Map<String, Object> result = tool.planExit();
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            assertThat(metadata).containsKey("surfaceId");
            assertThat((String) metadata.get("surfaceId")).startsWith("plan-exit-");
        }
    }

    @Nested
    class ToolDefinition {
        @Test
        void toolIdIsCorrect() {
            assertThat(PlanExitTool.TOOL_ID).isEqualTo("plan_exit");
        }
    }
}