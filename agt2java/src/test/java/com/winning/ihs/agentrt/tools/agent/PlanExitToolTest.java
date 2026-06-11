package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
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
        PlanTransitionStore.rememberOriginAgent("test-session-plan-exit", "dev");
    }

    @AfterEach
    void tearDown() {
        PlanTransitionStore.clear("test-session-plan-exit");
        ContextHolder.clear();
    }

    @Nested
    class Execution {

        @Test
        void returnsSuspendTrue() {
            Map<String, Object> result = tool.planExit();
            assertThat(result).containsEntry("__suspend", true);
            assertThat(result).containsKey("title");
            assertThat(result).containsKey("output");
        }

        @Test
        void metadataContainsPlanFile() {
            Map<String, Object> result = tool.planExit();
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            // planFile 在 metadata 中而非 output 中
            assertThat(metadata).containsKey("planFile");
            assertThat((String) metadata.get("planFile")).contains(".agentrt");
        }

        @Test
        void metadataContainsAutoSwitchAndOriginAgent() {
            Map<String, Object> result = tool.planExit();
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            assertThat(metadata).containsEntry("autoSwitch", true);
            assertThat(metadata).containsEntry("agent", "dev");
            assertThat(metadata).containsEntry("originAgent", "dev");
            assertThat(metadata).containsEntry("autoExecutePlanTodos", true);
        }

        @Test
        void noOriginAgentMeansManualExecutionOnly() {
            PlanTransitionStore.clear("test-session-plan-exit");

            Map<String, Object> result = tool.planExit();
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");

            assertThat(metadata).containsEntry("autoSwitch", false);
            assertThat(metadata).containsEntry("autoExecutePlanTodos", false);
            assertThat(metadata).containsEntry("requiresManualExecution", true);
            assertThat(metadata).doesNotContainKeys("agent", "originAgent");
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