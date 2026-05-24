package com.winning.ihs.agentrt.tools.todo;

import com.winning.ihs.agentrt.sess.content.SessionTodo;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.tools.agent.TodoGetTool;
import com.winning.ihs.agentrt.tools.agent.TodoAddTool;
import org.junit.jupiter.api.*;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TodoAddToolTest {

    private TodoAddTool tool;
    private TodoGetTool readTool;

    @BeforeEach
    void setUp() {
        tool = new TodoAddTool();
        readTool = new TodoGetTool();
    }

    @AfterEach
    void tearDown() {
        SessionTodo.getTodoStore().clear();
        ContextHolder.clear();
    }

    @Test
    void writeTodosAndVerifyPersistence() {
        String json = """
                [
                  {"content": "First task", "status": "in_progress", "priority": "high"},
                  {"content": "Second task", "status": "pending", "priority": "medium"}
                ]""";
        ContextHolder.setSessionID("session-123");
        Map<String, Object> result = tool.todoAdd(json);
        // TS 基线: status != "completed" 即计数 — in_progress + pending = 2
        assertThat(result).containsEntry("title", "2 todos");
        @SuppressWarnings("unchecked")
        List<SessionTodo.Info> todos = (List<SessionTodo.Info>) ((Map<String, Object>) result.get("metadata")).get("todos");
        assertThat(todos).hasSize(2);
    }

    @Test
    void writeTodosThenReadThemBack() {
        String json = """
                [{"content": "Write code", "status": "pending", "priority": "high"}]""";
        ContextHolder.setSessionID("session-abc");
        tool.todoAdd(json);
        Map<String, Object> result = readTool.todoAdd_read();
        @SuppressWarnings("unchecked")
        List<SessionTodo.Info> todos = (List<SessionTodo.Info>) ((Map<String, Object>) result.get("metadata")).get("todos");
        assertThat(todos).hasSize(1);
        assertThat(todos.get(0).getContent()).isEqualTo("Write code");
    }

    @Test
    void noSessionContextReturnsError() {
        Map<String, Object> result = tool.todoAdd("[{\"content\":\"test\"}]");
        assertThat(result).containsKey("error");
    }

    @Test
    void nullTodosReturnsError() {
        ContextHolder.setSessionID("session-err");
        Map<String, Object> result = tool.todoAdd(null);
        assertThat(result).containsKey("error");
    }

    @Test
    void acceptsStructuredTodosObject() {
        ContextHolder.setSessionID("session-obj");
        Map<String, Object> result = tool.todoAdd(
                List.of(Map.of(
                        "content", "Object todo",
                        "status", "pending",
                        "priority", "high"
                ))
        );
        assertThat(result).doesNotContainKey("error");
    }

    @Test
    void planModeRejectsInProgressOrCompletedStatuses() {
        ContextHolder.setSessionID("session-plan-status");
        ContextHolder.setAgentName("plan");
        Map<String, Object> result = tool.todoAdd(
                List.of(Map.of("content", "Done in plan", "status", "completed", "priority", "high"))
        );
        assertThat(result).containsKey("error");
        assertThat(String.valueOf(result.get("error"))).contains("pending/cancelled");
    }

    @Test
    void planModeRequiresClarificationAndWorkspaceInspectionBeforeTodoList() {
        ContextHolder.setSessionID("session-plan-guard");
        ContextHolder.setAgentName("plan");
        Map<String, Object> result = tool.todoAdd(
                List.of(Map.of("content", "Plan todo", "status", "pending", "priority", "high"))
        );
        assertThat(result).containsKey("error");
        assertThat(String.valueOf(result.get("error"))).contains("Plan 模式");
    }

    @Test
    void overwriteExistingTodos() {
        ContextHolder.setSessionID("session-ow");
        String first = "[{\"content\": \"Old\", \"status\": \"pending\"}]";
        String second = "[{\"content\": \"New\", \"status\": \"completed\"}]";
        tool.todoAdd(first);
        tool.todoAdd(second);
        Map<String, Object> result = readTool.todoAdd_read();
        @SuppressWarnings("unchecked")
        List<SessionTodo.Info> todos = (List<SessionTodo.Info>) ((Map<String, Object>) result.get("metadata")).get("todos");
        assertThat(todos).hasSize(1);
        assertThat(todos.get(0).getContent()).isEqualTo("New");
    }

    @Test
    void metadataTodosReflectsInputNotReRead() {
        ContextHolder.setSessionID("session-input");
        String json = """
                [{"content": "Input task", "status": "in_progress", "priority": "high"}]""";
        Map<String, Object> result = tool.todoAdd(json);
        @SuppressWarnings("unchecked")
        List<SessionTodo.Info> metadataTodos = (List<SessionTodo.Info>) ((Map<String, Object>) result.get("metadata")).get("todos");
        assertThat(metadataTodos).hasSize(1);

        // TS 基线: title 计数 = status != "completed" 的项
        assertThat(result).containsEntry("title", "1 todos");
    }

    @Test
    void executionModeMergesAbbreviatedContentIntoExistingList() {
        ContextHolder.setSessionID("session-exec-merge");
        List<SessionTodo.Info> planTodos = List.of(
                planTodo("撰写投资分析报告第1章：公司概况与业务模式——涵盖卫宁健康基本信息", "pending"),
                planTodo("撰写投资分析报告第2章：行业分析与竞争格局——医疗信息化行业", "pending")
        );
        SessionTodo.update("session-exec-merge", new java.util.ArrayList<>(planTodos));
        SessionTodo.setExecutingTodos("session-exec-merge", true);

        Map<String, Object> result = tool.todoAdd(
                List.of(
                        Map.of("content", "撰写投资分析报告第1章：公司概况与业务模式",
                                "status", "in_progress", "priority", "high"),
                        Map.of("content", "撰写投资分析报告第2章：行业分析与竞争格局",
                                "status", "pending", "priority", "medium")
                )
        );

        assertThat(result).doesNotContainKey("error");
        List<SessionTodo.Info> stored = SessionTodo.get("session-exec-merge");
        assertThat(stored).hasSize(2);
        assertThat(stored.get(0).getStatus()).isEqualTo("in_progress");
        assertThat(stored.get(0).getContent()).contains("——涵盖卫宁健康基本信息");
        assertThat(stored.get(1).getStatus()).isEqualTo("pending");
    }

    @Test
    void executionModeDoesNotShrinkListWhenPartialUpdate() {
        ContextHolder.setSessionID("session-exec-partial");
        java.util.ArrayList<SessionTodo.Info> planTodos = new java.util.ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            planTodos.add(planTodo("Plan task " + i + "——详细说明", "pending"));
        }
        SessionTodo.update("session-exec-partial", planTodos);
        SessionTodo.setExecutingTodos("session-exec-partial", true);

        Map<String, Object> start = tool.todoAdd(
                List.of(Map.of("content", "Plan task 1", "status", "in_progress", "priority", "high"))
        );
        assertThat(start).doesNotContainKey("error");

        Map<String, Object> result = tool.todoAdd(
                List.of(Map.of("content", "Plan task 1", "status", "completed", "priority", "high"))
        );

        assertThat(result).doesNotContainKey("error");
        List<SessionTodo.Info> stored = SessionTodo.get("session-exec-partial");
        assertThat(stored).hasSize(8);
        assertThat(stored.get(0).getStatus()).isEqualTo("completed");
        assertThat(stored.get(1).getStatus()).isEqualTo("pending");
    }

    @Test
    void executionModeRejectsPendingToCompletedSkip() {
        ContextHolder.setSessionID("session-exec-skip");
        SessionTodo.update("session-exec-skip", new java.util.ArrayList<>(List.of(
                planTodo("Task one——详细", "pending"),
                planTodo("Task two——详细", "pending")
        )));
        SessionTodo.setExecutingTodos("session-exec-skip", true);

        Map<String, Object> result = tool.todoAdd(
                List.of(Map.of("content", "Task one", "status", "completed", "priority", "high"))
        );

        assertThat(result).containsKey("error");
        assertThat(String.valueOf(result.get("error"))).contains("单步推进");
        assertThat(SessionTodo.get("session-exec-skip").get(0).getStatus()).isEqualTo("pending");
    }

    @Test
    void executionModeClampsBulkCompletedToSingleStep() {
        ContextHolder.setSessionID("session-exec-bulk");
        java.util.ArrayList<SessionTodo.Info> planTodos = new java.util.ArrayList<>();
        planTodos.add(planTodo("Chapter 1——详细", "completed"));
        for (int i = 2; i <= 8; i++) {
            planTodos.add(planTodo("Chapter " + i + "——详细", "pending"));
        }
        planTodos.get(1).setStatus("in_progress");
        SessionTodo.update("session-exec-bulk", planTodos);
        SessionTodo.setExecutingTodos("session-exec-bulk", true);

        Map<String, Object> result = tool.todoAdd(
                List.of(
                        Map.of("content", "Chapter 2", "status", "completed", "priority", "high"),
                        Map.of("content", "Chapter 3", "status", "completed", "priority", "high"),
                        Map.of("content", "Chapter 4", "status", "completed", "priority", "high"),
                        Map.of("content", "Chapter 5", "status", "completed", "priority", "high"),
                        Map.of("content", "Chapter 6", "status", "completed", "priority", "high"),
                        Map.of("content", "Chapter 7", "status", "completed", "priority", "high"),
                        Map.of("content", "Chapter 8", "status", "completed", "priority", "high")
                )
        );

        assertThat(result).doesNotContainKey("error");
        List<SessionTodo.Info> stored = SessionTodo.get("session-exec-bulk");
        assertThat(stored.get(1).getStatus()).isEqualTo("completed");
        assertThat(stored.get(2).getStatus()).isEqualTo("pending");
    }

    @Test
    void executionModeMatchesByIndexWhenPrefixIsDuplicated() {
        ContextHolder.setSessionID("session-exec-duplicate-prefix");
        List<SessionTodo.Info> planTodos = List.of(
                planTodo("章节一：公司概况——版本A", "pending"),
                planTodo("章节一：公司概况——版本B", "pending")
        );
        SessionTodo.update("session-exec-duplicate-prefix", new java.util.ArrayList<>(planTodos));
        SessionTodo.setExecutingTodos("session-exec-duplicate-prefix", true);

        Map<String, Object> result = tool.todoAdd(
                List.of(
                        Map.of("content", "章节一：公司概况", "status", "pending", "priority", "high"),
                        Map.of("content", "章节一：公司概况", "status", "in_progress", "priority", "high")
                )
        );

        assertThat(result).doesNotContainKey("error");
        List<SessionTodo.Info> stored = SessionTodo.get("session-exec-duplicate-prefix");
        assertThat(stored).hasSize(2);
        assertThat(stored.get(0).getStatus()).isEqualTo("pending");
        assertThat(stored.get(1).getStatus()).isEqualTo("in_progress");
    }

    private static SessionTodo.Info planTodo(String content, String status) {
        SessionTodo.Info info = new SessionTodo.Info(content);
        info.setStatus(status);
        info.setPriority("high");
        info.setSource("plan");
        return info;
    }
}