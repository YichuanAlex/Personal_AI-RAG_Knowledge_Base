package com.winning.ihs.agentrt.chat.loop;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TodoCreationIntentTest {

    @Test
    @DisplayName("用户明确要求生成 N 个待办")
    void explicitGenerationCount() {
        assertTrue(TodoCreationIntent.isUserExplicitTodoCreationRequest("帮我生成三个待办"));
    }

    @Test
    @DisplayName("用户仅描述任务、未提待办 → 助手自发")
    void agentInitiatedForTaskOnly() {
        assertFalse(TodoCreationIntent.isUserExplicitTodoCreationRequest("主线预测"));
        assertTrue(TodoCreationIntent.isAgentInitiatedTodoCreation("主线预测"));
    }

    @Test
    @DisplayName("用户要求创建待办并自动执行")
    void explicitWithAutoExecute() {
        assertTrue(TodoCreationIntent.isUserExplicitTodoCreationWithAutoExecute(
                "创建 3 个待办并自动执行"));
    }

    @Test
    @DisplayName("用户要求列出待办")
    void explicitListTodos() {
        assertTrue(TodoCreationIntent.isUserExplicitTodoCreationRequest("列出待办"));
    }

    @Test
    @DisplayName("仅有执行词、无待办创建词 → 非用户显式创建")
    void executeOnlyNotExplicitCreation() {
        assertFalse(TodoCreationIntent.isUserExplicitTodoCreationRequest("开始执行待办"));
    }
}
