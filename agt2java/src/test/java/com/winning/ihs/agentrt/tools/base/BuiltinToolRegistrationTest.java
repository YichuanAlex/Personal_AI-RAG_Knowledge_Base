package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.tools.db.DbQueryTool;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.ai.tool.ToolCallback;

import java.lang.reflect.Field;
import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CP3b — 验证内置工具在 PromptService 中注册正确。
 *
 * PromptService.initToolCallbacks() 通过 @PostConstruct 注册所有内置工具。
 * 本测试验证:
 * 1. 注册的 ToolCallback 数量 >= 26（22 类 × 多方法）
 * 2. 核心工具名称全部存在
 * 3. 新增工具（db_query, lsp, skill, invalid）已注册
 */
@SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
@ActiveProfiles("local")
class BuiltinToolRegistrationTest {

    @Autowired
    private PromptService promptService;

    private List<ToolCallback> getCallbacks() throws Exception {
        Field field = PromptService.class.getDeclaredField("builtinToolCallbacks");
        field.setAccessible(true);
        return (List<ToolCallback>) field.get(promptService);
    }

    private List<String> getToolNames() throws Exception {
        return getCallbacks().stream()
                .map(cb -> cb.getToolDefinition().name())
                .collect(Collectors.toList());
    }

    @Test
    void allBuiltinToolsShouldBeRegistered() throws Exception {
        List<ToolCallback> callbacks = getCallbacks();
        assertThat(callbacks).isNotNull();
        assertThat(callbacks).hasSizeGreaterThanOrEqualTo(26);

        List<String> toolNames = getToolNames();

        // 核心文件系统工具
        assertThat(toolNames).contains(
                "bash", "read", "write", "edit", "multiedit", "glob", "grep", "list"
        );

        // 网络/搜索
        assertThat(toolNames).contains("webfetch", "websearch", "code_search");

        // 内存工具 (MemoryTool)
        assertThat(toolNames).contains("memory_get", "memory_append", "memory_search", "memory_write", "memory_list");

        // Todo 工具 (独立工具，1:1 对齐 TS)
        assertThat(toolNames).contains("todo_get", "todo_add");

        // Web 搜索工具
        assertThat(toolNames).contains("websearch");

        // 其他工具
        assertThat(toolNames).contains("mcp_status", "apply_patch", "batch", "task");

        // 计划工具 — 始终注册
        assertThat(toolNames).contains("plan_enter", "plan_exit");

        // Interact 工具
        assertThat(toolNames).contains("ask_question", "await_surface", "display_surface");

        // FsTool (MCP 文件操作) — 当前未注册，仅预留

        // 新增工具
        assertThat(toolNames).contains("lsp", "skill", "invalid");
        if (DbQueryTool.hasConfig()) {
            assertThat(toolNames).contains("db_query");
        } else {
            assertThat(toolNames).doesNotContain("db_query");
        }
    }

    @Test
    void noDuplicateToolNames() throws Exception {
        List<String> toolNames = getToolNames();
        assertThat(toolNames).doesNotHaveDuplicates();
    }

    @Test
    void totalToolCallbackCount() throws Exception {
        List<ToolCallback> callbacks = getCallbacks();

        // AgentTool 已删除（拆分为 TaskTool + BatchTool + SkillTool + TodoGetTool + TodoAddTool），
        // 新增 WebSearchTool。
        // BashTool(1) + ReadTool(1) + WriteTool(1) + EditTool(1) + MultiEditTool(1) +
        // GlobTool(1) + GrepTool(1) + ListTool(1) + NetTool(2) + MemoryTool(5) +
        // McpStatusTool(1) + ApplyPatchTool(1) + BatchTool(1) + TaskTool(1) +
        // PlanEnterTool(1) + PlanExitTool(1) + CodeSearchTool(1) + TodoGetTool(1) +
        // TodoAddTool(1) + WebSearchTool(1) + AskQuestionTool(1) +
        // AwaitSurfaceTool(1) + DisplaySurfaceTool(1) + DbQueryTool(1) +
        // LspTool(1) + SkillTool(1) + InvalidTool(1) = 30
        assertThat(callbacks).hasSizeGreaterThanOrEqualTo(28);
    }

    @Test
    void allToolsHaveNonEmptyDescription() throws Exception {
        List<ToolCallback> callbacks = getCallbacks();
        for (ToolCallback cb : callbacks) {
            String desc = cb.getToolDefinition().description();
            assertThat(desc).as("Tool %s should have non-empty description",
                    cb.getToolDefinition().name()).isNotEmpty();
        }
    }
}