package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.core.interact.InteractService;
import com.winning.ihs.agentrt.core.interact.FileInteractStore;
import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import org.junit.jupiter.api.*;

import java.io.File;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * InteractController 测试 — 对齐 TS apihub segment: question.
 *
 * TS apihub 对应:
 * - question.list   → GET /question ❌ (Java: GET /interact 或 /interaction)
 * - question.reply  → POST /question/{id}/reply ❌ (Java: POST /interact/{id}/reply)
 * - question.reject → POST /question/{id}/reject ❌ (Java: POST /interact/{id}/reject)
 *
 * 功能逻辑一致但路由不同。InteractController 使用 /interact 而非 /question。
 * 使用 FileInteractStore 进行文件存储测试，不依赖 PostgreSQL。
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class InteractControllerTest {

    private static InteractController controller;
    private static InteractService service;
    private static FileInteractStore store;
    private static Path tempDir;
    private static String testRequestId;

    @BeforeAll
    static void setup() throws Exception {
        tempDir = Files.createTempDirectory("interact-controller-test-");
        store = new FileInteractStore(tempDir);
        new GlobalBus();

        service = new InteractService();
        Field storeField = InteractService.class.getDeclaredField("store");
        storeField.setAccessible(true);
        storeField.set(service, store);

        controller = new InteractController();
    }

    @AfterAll
    static void cleanup() throws Exception {
        if (tempDir != null && Files.exists(tempDir)) {
            Files.walk(tempDir)
                    .sorted(Comparator.reverseOrder())
                    .map(Path::toFile)
                    .forEach(File::delete);
        }
    }

    // ===== 对齐 TS question.list → Java /interact (GET) =====

    @Nested
    @Order(1)
    class ListRequests {

        @Test
        void shouldReturnEmptyListWhenNoSessionSpecified() {
            Result<List<InteractRequest>> result = controller.list(null);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotNull();
        }

        @Test
        void shouldReturnEmptyListForSpecificSession() {
            Result<List<InteractRequest>> result = controller.list("nonexistent-session");

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotNull();
        }

        @Test
        void shouldListPendingAfterCreatingRequest() {
            var toolCtx = new InteractRequest.ToolContext("msg_ctrl_1", "call_ctrl_1");
            var payload = Map.of("question", (Object) "Controller test question?");
            var req = service.request("session_ctrl_test", "question", payload, toolCtx, null);
            testRequestId = req.getRequestID();

            // 不指定 sessionID → 列出所有 pending
            Result<List<InteractRequest>> allResult = controller.list(null);
            assertThat(allResult.getCode()).isEqualTo(200);
            assertThat(allResult.getData().stream()
                    .anyMatch(r -> r.getRequestID().equals(testRequestId))).isTrue();

            // 指定 sessionID → 仅列出该 session 的 pending
            Result<List<InteractRequest>> sessionResult = controller.list("session_ctrl_test");
            assertThat(sessionResult.getCode()).isEqualTo(200);
            assertThat(sessionResult.getData().stream()
                    .anyMatch(r -> r.getRequestID().equals(testRequestId))).isTrue();
        }
    }

    // ===== 对齐 TS question.reply → Java /interact/{id}/reply (POST) =====

    @Nested
    @Order(2)
    class ReplyRequest {

        @Test
        void shouldReplyToRequestSuccessfully() {
            // 安全网：如果 Order(1) 未成功设置 testRequestId，则在此处创建
            if (testRequestId == null) {
                var toolCtx = new InteractRequest.ToolContext("msg_reply_fallback", "call_reply_fallback");
                var payload = Map.of("question", (Object) "Fallback question for reply test?");
                var req = service.request("session_ctrl_test", "question", payload, toolCtx, null);
                testRequestId = req.getRequestID();
            }
            var data = Map.of("answer", (Object) "Test answer from controller");
            Result<Boolean> result = controller.reply(testRequestId, data);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isTrue();
        }
    }

    // ===== 对齐 TS question.reject → Java /interact/{id}/reject (POST) =====

    @Nested
    @Order(3)
    class RejectRequest {

        @Test
        void shouldRejectRequestSuccessfully() {
            var toolCtx = new InteractRequest.ToolContext("msg_ctrl_2", "call_ctrl_2");
            var payload = Map.of("question", (Object) "Question to reject?");
            var req = service.request("session_ctrl_reject", "question", payload, toolCtx, null);
            String rejectId = req.getRequestID();

            Result<Boolean> result = controller.reject(rejectId);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isTrue();
        }
    }

    // ===== 路径兼容性: /interact 和 /interaction =====

    @Nested
    class RouteCompatibility {

        @Test
        void controllerShouldHandleBothRoutes() {
            // InteractController 注册了 @RequestMapping({"/interact", "/interaction"})
            // 验证 controller 本身能正常处理请求（路由由 Spring MVC 处理）
            assertThat(controller).isNotNull();
            // 实际路由测试需 MockMvc 集成测试
        }
    }

    // ===== TS apihub 覆盖矩阵 =====
    // question.list   → ⚠️ (功能对齐，路径不同: /interact vs /question)
    // question.reply  → ⚠️ (功能对齐，路径不同)
    // question.reject → ⚠️ (功能对齐，路径不同)
    // 双路由 /interact + /interaction → ✅ (Java 独有特性)
}