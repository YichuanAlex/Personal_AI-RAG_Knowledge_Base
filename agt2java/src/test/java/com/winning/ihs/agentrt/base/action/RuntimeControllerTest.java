package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.tools.base.AgentToolRegistry;
import org.junit.jupiter.api.*;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RuntimeController 测试 — 对齐 TS apihub segment: runtime.
 *
 * TS apihub 对应:
 * - tool.ids        → GET /runtime/tool/ids ✅
 * - tool.list       → GET /runtime/tool ✅
 * - worktree.list   → GET /runtime/worktree ❌ Java 缺失
 * - worktree.create → POST /runtime/worktree ❌ Java 缺失
 * - worktree.remove → DELETE /runtime/worktree ❌ Java 缺失
 * - worktree.reset  → POST /runtime/worktree/reset ❌ Java 缺失
 * - resource.list   → GET /runtime/resource ❌ Java 缺失
 */
@Disabled("需完整 Spring 上下文加载内置工具")
class RuntimeControllerTest {

    private RuntimeController runtimeController;

    @BeforeEach
    void setUp() {
        AgentToolRegistry.resetForTests();
        // 注册桩工具到 AgentToolRegistry，供纯单元测试使用
        AgentToolRegistry.registerCustom("bash", stubCallback("bash"));
        AgentToolRegistry.registerCustom("read", stubCallback("read"));
        AgentToolRegistry.registerCustom("write", stubCallback("write"));
        runtimeController = new RuntimeController();
    }

    @AfterEach
    void tearDown() {
        AgentToolRegistry.resetForTests();
    }

    private static ToolCallback stubCallback(String name) {
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return ToolDefinition.builder().name(name).description(name).inputSchema("{}").build();
            }
            @Override
            public String call(String toolInput) {
                return "{}";
            }
        };
    }

    // ===== 对齐 TS tool.ids =====

    @Nested
    class ToolIds {

        @Test
        void shouldReturnToolIdList() {
            Result<List<String>> result = runtimeController.toolIds();

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotNull();
            assertThat(result.getData()).isInstanceOf(List.class);

            // 验证返回的是字符串列表
            for (String id : result.getData()) {
                assertThat(id).isNotEmpty();
            }
        }

        @Test
        void shouldContainKnownBuiltinToolIds() {
            Result<List<String>> result = runtimeController.toolIds();

            // 对齐 TS apihub runtime.json: 应包含已知工具 ID
            List<String> ids = result.getData();
            assertThat(ids).isNotEmpty();
            // 核心内置工具应存在
            assertThat(ids).contains("bash");
        }
    }

    // ===== 对齐 TS tool.list =====

    @Nested
    class ToolList {

        @Test
        void shouldReturnToolDetailList() {
            Result<List<Map<String, Object>>> result = runtimeController.toolList(null, null);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotNull();
            assertThat(result.getData()).isNotEmpty();

            // 对齐 TS apihub runtime.json: 每个工具应含 id + description + parameters
            for (Map<String, Object> tool : result.getData()) {
                assertThat(tool).containsKey("id");
                assertThat(tool).containsKey("description");
                assertThat(tool).containsKey("parameters");
                assertThat(tool.get("id")).isInstanceOf(String.class);
                assertThat(tool.get("description")).isInstanceOf(String.class);
            }
        }

        @Test
        void shouldAcceptOptionalProviderFilter() {
            // TS apihub runtime.json: tool.list 支持 provider + model 查询参数
            // Java 当前实现接受参数但未使用
            Result<List<Map<String, Object>>> result = runtimeController.toolList("test-provider", "test-model");

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotNull();
        }
    }

    // ===== TS apihub 覆盖矩阵 =====
    // tool.ids        → ✅
    // tool.list       → ✅ (provider/model 参数未生效)
    // worktree.list   → ❌ Java 缺失
    // worktree.create → ❌ Java 缺失
    // worktree.remove → ❌ Java 缺失
    // worktree.reset  → ❌ Java 缺失
    // resource.list   → ❌ Java 缺失
}