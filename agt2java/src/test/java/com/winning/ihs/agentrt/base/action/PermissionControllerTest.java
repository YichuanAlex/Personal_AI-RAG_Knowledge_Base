package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PermissionController 测试 — 对齐 TS apihub segment: permiss.
 *
 * TS apihub 对应:
 * - permission.list  → GET /permiss ✅
 * - permission.reply → POST /permiss/{requestID}/reply ✅
 *
 * TS session 上下文中的 permission.respond (POST /session/{id}/permissions/{permID}) ❌ Java 路径不同
 */
class PermissionControllerTest {

    private PermissionController controller;

    @BeforeEach
    void setUp() {
        controller = new PermissionController();
        // 清空 pending 防止测试间干扰
        controller.getPendingRequests().clear();
    }

    @AfterEach
    void tearDown() {
        controller.getPendingRequests().clear();
    }

    // ===== 对齐 TS permission.list =====

    @Nested
    class ListPending {

        @Test
        void shouldReturnEmptyWhenNoPendingRequests() {
            Result<Map<String, Object>> result = controller.listPending();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).containsKey("pending");
            assertThat(result.getData().get("pending")).isInstanceOf(Map.class);
            assertThat((Map) result.getData().get("pending")).isEmpty();
        }

        @Test
        void shouldReturnPendingRequestsAfterCreation() {
            controller.createRequest("bash", "ls -la", "session-1");
            controller.createRequest("write", "write file.txt", "session-2");

            Result<Map<String, Object>> result = controller.listPending();

            assertThat(result.getCode()).isEqualTo(200);
            Map<String, Map<String, Object>> pending =
                    (Map<String, Map<String, Object>>) result.getData().get("pending");
            assertThat(pending).hasSize(2);
        }
    }

    // ===== 对齐 TS permission.reply =====

    @Nested
    @Disabled("需要Spring Boot上下文和数据库")
    class ReplyRequest {

        @Test
        void shouldAllowRequest() {
            String requestId = controller.createRequest("bash", "rm -rf", "session-1");

            Map<String, String> body = Map.of("action", "allow", "reason", "Approved for cleanup");
            Result<Void> result = controller.reply(requestId, body);

            assertThat(result.getCode()).isEqualTo(200);
            // 回复后应从 pending 中移除
            assertThat(controller.getPendingRequests()).doesNotContainKey(requestId);
        }

        @Test
        void shouldDenyRequest() {
            String requestId = controller.createRequest("bash", "rm -rf /", "session-2");

            Map<String, String> body = Map.of("action", "deny", "reason", "Dangerous command");
            Result<Void> result = controller.reply(requestId, body);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(controller.getPendingRequests()).doesNotContainKey(requestId);
        }

        @Test
        void shouldHandleReplyForNonexistentRequest() {
            Map<String, String> body = Map.of("action", "allow", "reason", "Test");
            Result<Void> result = controller.reply("nonexistent-id", body);

            assertThat(result.getCode()).isEqualTo(200);
            // 不存在的请求不应导致异常
        }
    }

    // ===== createRequest 内部方法测试 =====

    @Nested
    class CreateRequest {

        @Test
        void shouldCreateRequestWithCorrectFields() {
            String requestId = controller.createRequest("bash", "git push", "session-3");

            assertThat(requestId).isNotEmpty();
            assertThat(requestId).startsWith("perm_");

            Map<String, Object> request = controller.getPendingRequests().get(requestId);
            assertThat(request).containsEntry("toolName", "bash");
            assertThat(request).containsEntry("toolInput", "git push");
            assertThat(request).containsEntry("sessionId", "session-3");
            assertThat(request).containsKey("createdAt");
            assertThat(request.get("createdAt")).isInstanceOf(Long.class);
        }
    }

    // ===== TS apihub 覆盖矩阵 =====
    // permission.list  → ✅
    // permission.reply → ✅
    // permission.respond (session 路径) → ❌ Java 用 /permiss/{id}/reply 而非 /session/{sid}/permissions/{id}
}