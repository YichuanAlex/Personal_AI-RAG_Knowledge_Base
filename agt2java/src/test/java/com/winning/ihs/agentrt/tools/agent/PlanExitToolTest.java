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
            assertThat(result).containsEntry("title", "Build Agent");
            // auto-switch 模式：输出提示自动切换，不再等待用户确认
            assertThat(((String) result.get("output")).toLowerCase()).contains("build mode");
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
        void metadataContainsAutoSwitchAndAgentBuild() {
            Map<String, Object> result = tool.planExit();
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            assertThat(metadata).containsEntry("autoSwitch", true);
            assertThat(metadata).containsEntry("agent", "build");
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