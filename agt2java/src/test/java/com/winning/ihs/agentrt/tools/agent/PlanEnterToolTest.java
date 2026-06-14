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
            assertThat(result).containsEntry("title", "Plan Mode");
            // auto-switch 模式：输出提示自动切换，不再等待用户确认
            assertThat(((String) result.get("output")).toLowerCase()).contains("plan mode");
        }

        @Test
        void metadataContainsAutoSwitchAndAgentPlan() {
            Map<String, Object> result = tool.planEnter();
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            assertThat(metadata).containsEntry("autoSwitch", true);
            assertThat(metadata).containsEntry("agent", "plan");
        }

        @Test
        void metadataDoesNotContainSurfaceId() {
            // auto-switch 模式不再创建 interact surface
            Map<String, Object> result = tool.planEnter();
            @SuppressWarnings("unchecked")
            Map<String, Object> metadata = (Map<String, Object>) result.get("metadata");
            assertThat(metadata).doesNotContainKey("surfaceId");
        }

        @Test
        void switchTextIncludesOriginalRequest() {
            String request = "请调用 plan_enter 进入规划模式。生成三个待办，输出 Ok1，OK2，OK3，然后执行plan_exit;";
            String text = PlanEnterTool.buildPlanSwitchText("zh", request);
            assertThat(text).contains("用户原始诉求");
            assertThat(text).contains("Ok1");
            assertThat(text).contains("todo_add");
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