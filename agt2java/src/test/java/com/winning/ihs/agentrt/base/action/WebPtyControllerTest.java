package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WebPtyController 测试 — 对齐 TS apihub segment: webpty.
 *
 * TS apihub 对应:
 * - webpty.list   → GET /webpty ✅
 * - webpty.create → POST /webpty ✅
 * - webpty.get    → GET /webpty/{id} ✅
 * - webpty.update → PUT /webpty/{id} ❌ Java 缺失 (title, size 更新)
 * - webpty.remove → DELETE /webpty/{id} ✅ (Java: DELETE)
 * - webpty.connect → GET /webpty/{id}/connect ❌ Java 缺失 (WebSocket)
 */
@Disabled("需要Spring Boot上下文和数据库")
class WebPtyControllerTest {

    private WebPtyController controller;
    private String createdSessionId;

    @BeforeEach
    void setUp() {
        controller = new WebPtyController();
    }

    // ===== 对齐 TS webpty.list =====

    @Nested
    class ListSessions {

        @Test
        void shouldReturnSessionList() {
            Result<List<Map<String, Object>>> result = controller.listSessions();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotNull();
            assertThat(result.getData()).isInstanceOf(List.class);
        }
    }

    // ===== 对齐 TS webpty.create =====

    @Nested
    class CreateSession {

        @Test
        void shouldCreateSessionWithDefaultConfig() {
            Result<Map<String, Object>> result = controller.createSession(null);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("id");
            assertThat(result.getData()).containsKey("shell");
            assertThat(result.getData()).containsKey("cwd");
            assertThat(result.getData()).containsKey("status");
            assertThat(result.getData().get("id")).isInstanceOf(String.class);

            createdSessionId = (String) result.getData().get("id");
        }

        @Test
        void shouldCreateSessionWithCustomConfig() {
            Map<String, Object> config = Map.of(
                    "shell", "/bin/zsh",
                    "cwd", System.getProperty("user.home")
            );
            Result<Map<String, Object>> result = controller.createSession(config);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("id");

            // 清理创建的会话
            String sessionId = (String) result.getData().get("id");
            controller.deleteSession(sessionId);
        }
    }

    // ===== 对齐 TS webpty.get =====

    @Nested
    class GetSession {

        @Test
        void shouldReturnSessionDetails() {
            // 先创建一个会话
            Result<Map<String, Object>> createResult = controller.createSession(Map.of());
            String sessionId = (String) createResult.getData().get("id");

            Result<Map<String, Object>> result = controller.getSession(sessionId);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("id");
            assertThat(result.getData()).containsKey("shell");
            assertThat(result.getData()).containsKey("cwd");
            assertThat(result.getData()).containsKey("status");
            assertThat(result.getData()).containsKey("createdAt");
            assertThat(result.getData().get("id")).isEqualTo(sessionId);

            // 清理
            controller.deleteSession(sessionId);
        }

        @Test
        void shouldReturnErrorForNonexistentSession() {
            Result<Map<String, Object>> result = controller.getSession("nonexistent-id-12345");

            assertThat(result.getCode()).isEqualTo(500);
            assertThat(result.getMessage()).contains("not found");
        }
    }

    // ===== 对齐 TS webpty.remove =====

    @Nested
    class DeleteSession {

        @Test
        void shouldDeleteExistingSession() {
            Result<Map<String, Object>> createResult = controller.createSession(Map.of());
            String sessionId = (String) createResult.getData().get("id");

            Result<Void> result = controller.deleteSession(sessionId);

            assertThat(result.getCode()).isEqualTo(200);

            // 验证会话已被删除
            Result<Map<String, Object>> getResult = controller.getSession(sessionId);
            assertThat(getResult.getCode()).isEqualTo(500);
        }
    }

    // ===== TS apihub 覆盖矩阵 =====
    // webpty.list    → ✅
    // webpty.create  → ✅
    // webpty.get     → ✅
    // webpty.update  → ❌ Java 缺失 (PUT /webpty/{id} 路由不存在)
    // webpty.remove  → ✅ (Java: DELETE)
    // webpty.connect → ❌ Java 缺失 (WebSocket 连接路由不存在)
}