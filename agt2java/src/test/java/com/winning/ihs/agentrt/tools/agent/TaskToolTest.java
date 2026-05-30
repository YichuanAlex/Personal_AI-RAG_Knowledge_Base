package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.base.utils.GlobalBus;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TaskToolTest {

    private TaskTool tool;

    @BeforeEach
    void setUp() {
        new GlobalBus();
        tool = new TaskTool();
    }

    @Nested
    class TaskCreation {

        @Test
        void createsNewTask() {
            Map<String, Object> result = tool.task(
                    "Test task", "Do something", "general-purpose", null);

            assertThat(result).doesNotContainKey("error");
            assertThat(result).containsKey("taskId");
            assertThat(result).containsEntry("description", "Test task");
            assertThat(result).containsEntry("status", "created");
            assertThat(result).containsEntry("subagentType", "general-purpose");
        }

        @Test
        void createsTaskWithDescriptionOnly() {
            Map<String, Object> result = tool.task("Quick task", "Do quick work", "general-purpose", null);

            assertThat(result).doesNotContainKey("error");
            assertThat(result).containsKey("taskId");
        }

        @Test
        void bashSubagentExecutesCommand() {
            Map<String, Object> result = tool.task("Run command", "execute echo TASK_OK", "bash", null);

            assertThat(result).doesNotContainKey("error");
            assertThat(result).containsEntry("status", "completed");
            assertThat(result).containsKey("result");
            @SuppressWarnings("unchecked")
            Map<String, Object> shellResult = (Map<String, Object>) result.get("result");
            assertThat(shellResult).containsEntry("exitCode", 0);
            assertThat(String.valueOf(shellResult.get("stdout"))).contains("TASK_OK");
        }

        @Test
        void continuesExistingTask() {
            Map<String, Object> created = tool.task("Original", "Work", "explorer", null);
            String taskId = (String) created.get("taskId");

            Map<String, Object> result = tool.task("Continued", "More work", "explorer", taskId);

            assertThat(result).doesNotContainKey("error");
            assertThat(result).containsEntry("taskId", taskId);
        }

        @Test
        void continueNonexistentTaskFallsBackToNewTask() {
            Map<String, Object> result = tool.task("Bad", "Work", "general-purpose", "nonexistent_task_id");
            assertThat(result).containsKey("taskId");
            assertThat(result.get("taskId")).isNotEqualTo("nonexistent_task_id");
            if (result.get("error") instanceof String error) {
                assertThat(error).doesNotContain("Task session not found");
            }
        }
    }

    @Nested
    class TaskLifecycle {

        @Test
        void getTaskReturnsCreatedTask() {
            Map<String, Object> created = tool.task("Get me", "Details", "general-purpose", null);
            String taskId = (String) created.get("taskId");

            TaskTool.TaskInfo info = tool.getTask(taskId);
            assertThat(info).isNotNull();
            assertThat(info.getDescription()).isEqualTo("Get me");
            assertThat(info.getStatus()).isEqualTo("created");
        }

        @Test
        void getTaskReturnsNullForUnknownId() {
            TaskTool.TaskInfo info = tool.getTask("nonexistent");
            assertThat(info).isNull();
        }

        @Test
        void updateTaskStatusChangesState() {
            Map<String, Object> created = tool.task("Update me", "Work", "general-purpose", null);
            String taskId = (String) created.get("taskId");

            tool.updateTaskStatus(taskId, "running");
            TaskTool.TaskInfo info = tool.getTask(taskId);
            assertThat(info.getStatus()).isEqualTo("running");

            tool.updateTaskStatus(taskId, "completed");
            info = tool.getTask(taskId);
            assertThat(info.getStatus()).isEqualTo("completed");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void toolIdIsCorrect() {
            assertThat(TaskTool.TOOL_ID).isEqualTo("task");
        }
    }
}