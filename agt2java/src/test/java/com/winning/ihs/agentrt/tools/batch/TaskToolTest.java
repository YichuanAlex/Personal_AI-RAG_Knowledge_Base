package com.winning.ihs.agentrt.tools.batch;

import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.tools.base.TaskTool;
import org.junit.jupiter.api.*;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class TaskToolTest {

    private TaskTool tool;

    @BeforeEach
    void setUp() {
        new GlobalBus();
        tool = new TaskTool();
    }

    @AfterEach
    void tearDown() {
        TaskTool.resetSubtaskRunnerForTest();
        ContextHolder.clear();
    }

    @Test
    void completionMetadataForChildIncludesSessionId() {
        Map<String, Object> meta = TaskTool.completionMetadataForChild("task_123_child", "done text");
        assertThat(meta).containsEntry("sessionId", "task_123_child");
        assertThat(meta).containsEntry("finalText", "done text");
        assertThat(meta).containsKey("summary");
        assertThat(meta).containsEntry("runInBackground", true);
    }

    @Nested
    class TaskCreation {

        @Test
        void createsNewTask() {
            Map<String, Object> result = tool.task(
                    "Test task", "Do something", "general-purpose", null, null, null, null);

            assertThat(result).doesNotContainKey("error");
            assertThat(result).containsKey("taskId");
            assertThat(result).containsEntry("description", "Test task");
            assertThat(result).containsEntry("status", "created");
            assertThat(result).containsEntry("subagentType", "general-purpose");
        }

        @Test
        void createsTaskWithDescriptionOnly() {
            Map<String, Object> result = tool.task("Quick task", "Do quick work", "general-purpose", null, null, null, null);

            assertThat(result).doesNotContainKey("error");
            assertThat(result).containsKey("taskId");
        }

        @Test
        void bashSubagentExecutesCommand() {
            Map<String, Object> result = tool.task("Run command", "execute echo TASK_OK", "bash", null, null, null, null);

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
            Map<String, Object> created = tool.task("Original", "Work", "explorer", null, null, null, null);
            String taskId = (String) created.get("taskId");

            Map<String, Object> result = tool.task("Continued", "More work", "explorer", taskId, null, null, null);

            assertThat(result).doesNotContainKey("error");
            assertThat(result).containsEntry("taskId", taskId);
        }

        @Test
        void continueNonexistentTaskFallsBackToNewTask() {
            Map<String, Object> result = tool.task("Bad", "Work", "general-purpose", "nonexistent_task_id", null, null, null);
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
            Map<String, Object> created = tool.task("Get me", "Details", "general-purpose", null, null, null, null);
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
            Map<String, Object> created = tool.task("Update me", "Work", "general-purpose", null, null, null, null);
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

    @Nested
    class ParallelSimulation {
        @Test
        void parallelExecutionModeRunsSubtasksConcurrentlyInBackground() throws Exception {
            ContextHolder.setSessionID("ses_parent_parallel");
            ContextHolder.setModelID("glm-5.1");

            CountDownLatch entered = new CountDownLatch(2);
            CountDownLatch release = new CountDownLatch(1);
            AtomicInteger running = new AtomicInteger(0);
            AtomicInteger maxRunning = new AtomicInteger(0);

            TaskTool.setSubtaskRunnerForTest(input -> {
                int now = running.incrementAndGet();
                maxRunning.updateAndGet(prev -> Math.max(prev, now));
                entered.countDown();
                try {
                    // 让两个子任务在后台重叠一段时间，便于断言并行。
                    release.await(2, TimeUnit.SECONDS);
                } finally {
                    running.decrementAndGet();
                }
            });

            Map<String, Object> first = tool.task(
                    "P1", "do first", "general-purpose", null,
                    "parallel", "grp-A", null);
            Map<String, Object> second = tool.task(
                    "P2", "do second", "general-purpose", null,
                    "parallel", "grp-A", null);

            assertThat(first).containsEntry("status", "running");
            assertThat(second).containsEntry("status", "running");
            assertThat(entered.await(1, TimeUnit.SECONDS)).isTrue();
            assertThat(maxRunning.get()).isGreaterThanOrEqualTo(2);

            String firstTaskId = String.valueOf(first.get("taskId"));
            String secondTaskId = String.valueOf(second.get("taskId"));

            release.countDown();

            assertThat(waitForStatus(firstTaskId, "completed", 1500)).isTrue();
            assertThat(waitForStatus(secondTaskId, "completed", 1500)).isTrue();
        }
    }

    private boolean waitForStatus(String taskId, String expected, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            TaskTool.TaskInfo info = tool.getTask(taskId);
            if (info != null && expected.equals(info.getStatus())) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }
}