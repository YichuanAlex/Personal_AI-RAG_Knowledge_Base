package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.tools.base.ToolRegistry;
import org.junit.jupiter.api.*;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * RuntimeController 测试
 */
class RuntimeControllerTest {

    private RuntimeController runtimeController;

    @BeforeEach
    void setUp() {
        // 注册桩工具到静态 ToolRegistry，供纯单元测试使用
        ToolRegistry.register("bash", stubCallback("bash"));
        ToolRegistry.register("read", stubCallback("read"));
        ToolRegistry.register("write", stubCallback("write"));
        runtimeController = new RuntimeController();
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

            List<String> ids = result.getData();
            assertThat(ids).isNotEmpty();
            // 核心内置工具应存在
            assertThat(ids).contains("bash");
        }
    }

    @Nested
    class ToolList {

        @Test
        void shouldReturnToolDetailList() {
            Result<List<Map<String, Object>>> result = runtimeController.toolList(null, null);

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotNull();
            assertThat(result.getData()).isNotEmpty();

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
            // Java 当前实现接受参数但未使用
            Result<List<Map<String, Object>>> result = runtimeController.toolList("test-provider", "test-model");

            assertThat(result.getCode()).isEqualTo(200);
            assertThat(result.getData()).isNotNull();
        }
    }

    // worktree.list   → ❌ Java 缺失
    // worktree.create → ❌ Java 缺失
    // worktree.remove → ❌ Java 缺失
    // worktree.reset  → ❌ Java 缺失
    // resource.list   → ❌ Java 缺失
}