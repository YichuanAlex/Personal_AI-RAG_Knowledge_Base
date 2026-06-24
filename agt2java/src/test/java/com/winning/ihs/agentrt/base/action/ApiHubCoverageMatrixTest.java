package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.tools.base.AgentToolRegistry;
import org.junit.jupiter.api.*;

import java.io.File;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Action 层 API 全覆盖矩阵 — 对齐 TS apihub 全部 segment 的可测试性汇总。
 *
 * 每个 @Nested 类对应一个 TS apihub segment，
 * 每个测试方法对应一个 TS apihub operationId 的功能验证。
 *
 * 此文件作为 "索引/总入口"，引用各专项测试类。
 * 实际功能测试在各 Controller 对应的独立测试类中。
 *
 * ═══════════════════════════════════════════════════════════════
 * TS apihub → Java action 覆盖矩阵（按 segment）
 * ═══════════════════════════════════════════════════════════════
 *
 * ┌──────────────┬─────────────────────────┬──────────┬──────────────────────────────────────────────┐
 * │ TS 段        │ Java Controller         │ 覆盖率   │ 缺少的操作                                    │
 * ├──────────────┼─────────────────────────┼──────────┼──────────────────────────────────────────────┤
 * │ agent        │ RootController          │ 1/1 ✅  │ 无                                           │
 * │ command      │ RootController          │ 1/1 ✅  │ 无                                           │
 * │ config       │ ConfigController        │ 2/3 ⚠️  │ config.providers                             │
 * │ event        │ RootController          │ 1/1 ✅  │ 无 (路径 /event 而非 /system/event)          │
 * │ file         │ —                       │ 0/3 ❌  │ file.list, file.read, file.status            │
 * │ find         │ —                       │ 0/3 ❌  │ find.text, find.files, find.symbols          │
 * │ formatter    │ RootController          │ 1/1 ✅  │ 无                                           │
 * │ instance     │ RootController          │ 1/1 ✅  │ 无                                           │
 * │ log          │ RootController          │ 1/1 ✅  │ 无                                           │
 * │ lsp          │ RootController          │ 1/1 ✅  │ 无 (当前空数组)                               │
 * │ mcpsvr       │ McpController           │ 8/8 ✅  │ 无                                           │
 * │ memory       │ MemoryController        │ 7/7 ✅  │ 无                                           │
 * │ path         │ RootController          │ 1/1 ✅  │ 无                                           │
 * │ permiss      │ PermissionController    │ 2/2 ✅  │ 无 (路径不同)                                 │
 * │ project      │ —                       │ 0/3 ❌  │ project.list, project.current, project.update│
 * │ provider     │ ProviderController +    │ 6/6 ⚠️  │ auth.set/remove 在 RootController (路径不同) │
 * │              │ RootController          │          │                                              │
 * │ question     │ InteractController      │ 3/3 ⚠️  │ 功能一致，路径: /interact vs /question       │
 * │ runtime      │ RuntimeController       │ 2/7 ⚠️  │ worktree.*, resource.list                    │
 * │ session      │ Session+Prompt+Message  │ ~25/29⚠️│ permission.respond 路径不同                   │
 * │ share        │ SessionController(部分) │ 0/8 ❌  │ 独立分享管理路由                              │
 * │ skill        │ RootController          │ 1/1 ✅  │ 无                                           │
 * │ system       │ RootRoutes+RootCtrl(部分│ 0/4 ❌  │ system.* 前缀路由                            │
 * │ vcs          │ RootController          │ 1/1 ✅  │ 无                                           │
 * │ webpty       │ WebPtyController        │ 4/6 ⚠️  │ webpty.update, webpty.connect                │
 * │ apihub       │ —                       │ 0/2 ❌  │ OpenAPI JSON, Console Defaults               │
 * ├──────────────┼─────────────────────────┼──────────┼──────────────────────────────────────────────┤
 * │ 总计         │                         │ 53/80+  │ 约 27+ 个 TS 操作在 Java 中缺失或路径不同     │
 * └──────────────┴─────────────────────────┴──────────┴──────────────────────────────────────────────┘
 *
 * ═══════════════════════════════════════════════════════════════
 * 测试类索引
 * ═══════════════════════════════════════════════════════════════
 *
 * - RootRoutesTest      → system (health, version, ping)
 * - RootControllerTest  → auth, instance, path, vcs, command, log, formatter, lsp
 * - ConfigControllerTest → config.get, config.update
 * - PermissionControllerTest → permiss.list, permiss.reply
 * - RuntimeControllerTest → runtime.tool.ids, runtime.tool.list
 * - InteractControllerTest → question.* (路径 /interact)
 * - ProviderControllerTest → provider.list, provider.auth, oauth.*
 * - McpControllerTest   → mcpsvr.*
 * - MemoryControllerTest → memory.*
 * - WebPtyControllerTest → webpty.*
 *
 * ═══════════════════════════════════════════════════════════════
 * 需 MockMvc 集成测试的功能（当前无 MockMvc 测试基础设施）
 * ═══════════════════════════════════════════════════════════════
 *
 * - SessionController 全路由 (需要 DB)
 * - PromptController (需要 ChatService + 模型)
 * - MessageController (需要 MessageService + DB)
 * - SSE eventStream (需要 GlobalBus + SseEmitter)
 * - agent/skill 列表 (需要 AgentService/SkillService 初始化)
 * - a2ui 资源索引 (需要 A2ui 扫描)
 */
class ApiHubCoverageMatrixTest {

    // ===== 结构验证: Result 对象格式一致性 =====

    @Nested
    class ResultFormatConsistency {

        @Test
        void successResultShouldHaveCode200AndMessageOK() {
            Result<String> result = Result.success("test");

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getMessage()).isEqualTo("OK");
            assertThat(result.getData()).isEqualTo("test");
        }

        @Test
        void successResultWithoutDataShouldHaveNullData() {
            Result<Void> result = Result.success();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getMessage()).isEqualTo("OK");
            assertThat(result.getData()).isNull();
        }

        @Test
        void errorResultShouldHaveCode500AndErrorMessage() {
            Result<String> result = Result.error("Something went wrong");

            assertThat(result.getCode()).isEqualTo(500);
            assertThat(result.getMessage()).isEqualTo("Something went wrong");
            assertThat(result.getData()).isNull();
        }

        @Test
        void errorResultWithCustomCodeShouldPreserveCode() {
            Result<String> result = Result.error(404, "Not found");

            assertThat(result.getCode()).isEqualTo(404);
            assertThat(result.getMessage()).isEqualTo("Not found");
            assertThat(result.getData()).isNull();
        }

        @Test
        void errorResultWithConflictCode() {
            Result<String> result = Result.error(409, "Session busy");

            assertThat(result.getCode()).isEqualTo(409);
            assertThat(result.getMessage()).isEqualTo("Session busy");
        }
    }

    // ===== 完全缺失的段验证（确认不存在对应的 Controller） =====

    @Nested
    class MissingSegmentsVerification {

        @Test
        void shouldNowHaveFileController() {
            // After gap-fix: FileController exists
            assertThat(
                java.util.Arrays.stream(new File("/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/base/action").list())
                    .anyMatch(f -> f.toLowerCase().contains("file"))
            ).isTrue();
        }

        @Test
        void shouldNowHaveFindController() {
            assertThat(
                java.util.Arrays.stream(new File("/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/base/action").list())
                    .anyMatch(f -> f.toLowerCase().contains("find"))
            ).isTrue();
        }

        @Test
        void shouldNowHaveProjectController() {
            assertThat(
                java.util.Arrays.stream(new File("/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/base/action").list())
                    .anyMatch(f -> f.toLowerCase().contains("project"))
            ).isTrue();
        }

        @Test
        void shouldNowHaveShareController() {
            assertThat(
                java.util.Arrays.stream(new File("/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/base/action").list())
                    .anyMatch(f -> f.toLowerCase().contains("share"))
            ).isTrue();
        }

        @Test
        void shouldNowHaveSystemController() {
            assertThat(
                java.util.Arrays.stream(new File("/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/base/action").list())
                    .anyMatch(f -> f.toLowerCase().contains("system"))
            ).isTrue();
        }

        @Test
        void shouldNowHaveApiHubController() {
            assertThat(
                java.util.Arrays.stream(new File("/Users/admin/Documents/agentrt/agentrt/agt2java/src/main/java/com/winning/ihs/agentrt/base/action").list())
                    .anyMatch(f -> f.toLowerCase().contains("apihub"))
            ).isTrue();
        }
    }

    // ===== 工具注册验证 (runtime 段) =====

    @Nested
    class ToolRegistryConsistency {

        @BeforeEach
        void resetRegistry() {
            AgentToolRegistry.resetForTests();
        }

        @AfterEach
        void clearRegistry() {
            AgentToolRegistry.resetForTests();
        }

        @Test
        void toolIdsShouldMatchToolListCount() {
            List<String> ids = AgentToolRegistry.allToolIds();
            List<?> tools = AgentToolRegistry.allCallbacks();

            assertThat(ids.size()).isEqualTo(tools.size());
        }

        @Test
        void toolIdsShouldBeUnique() {
            List<String> ids = AgentToolRegistry.allToolIds();
            Set<String> uniqueIds = new HashSet<>(ids);

            assertThat(uniqueIds.size()).isEqualTo(ids.size());
        }
    }
}