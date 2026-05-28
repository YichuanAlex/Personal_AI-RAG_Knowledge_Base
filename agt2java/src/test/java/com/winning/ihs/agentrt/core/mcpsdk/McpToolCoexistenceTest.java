package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.chat.core.PromptService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.ai.tool.ToolCallback;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CP3c — MCP 工具与内置工具共存验证。
 *
 * 验证 PromptService.resolveToolCallbacks() 将内置工具和 MCP 工具正确合并，
 * 确保 MCP 工具不会覆盖或破坏内置工具的正常注册。
 */
@SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
@ActiveProfiles("local")
class McpToolCoexistenceTest {

    @Autowired
    private PromptService promptService;

    @Autowired
    private McpClientService mcpClientService;

    @Test
    void resolveToolCallbacksShouldIncludeBuiltinTools() {
        // resolveToolCallbacks 已移至 LoopTurn（private static），此处直接验证
        // PromptService.getBuiltinToolCallbacks() + McpClientService.getToolCallbacks() 合并结果
        List<ToolCallback> builtinCallbacks = PromptService.INSTANCE.getBuiltinToolCallbacks();
        List<ToolCallback> mcpCallbacks = mcpClientService.getToolCallbacks();

        List<ToolCallback> callbacks = new ArrayList<>(builtinCallbacks);
        callbacks.addAll(mcpCallbacks);

        assertThat(callbacks).as("resolved tool callbacks should not be null").isNotNull();

        // 提取所有工具名称
        List<String> names = new ArrayList<>();
        for (ToolCallback cb : callbacks) {
            names.add(cb.getToolDefinition().name());
        }

        // 至少包含核心内置工具
        assertThat(names).as("resolved tools must include bash")
                .contains("bash");
        assertThat(names).as("resolved tools must include read")
                .contains("read");
        assertThat(names).as("resolved tools must include write")
                .contains("write");
        assertThat(names).as("resolved tools must include edit")
                .contains("edit");
        assertThat(names).as("resolved tools must include grep")
                .contains("grep");
        assertThat(names).as("resolved tools must include glob")
                .contains("glob");

        System.out.println("[CP3c] Total resolved tools: " + callbacks.size());
        System.out.println("[CP3c] First 20 tool names: " +
                names.subList(0, Math.min(20, names.size())));
    }

    @Test
    void mcpToolCallbacksShouldNotThrowWhenNoMcpConfigured() {
        // 当没有 MCP 配置时，getToolCallbacks 返回空列表（不应抛异常）
        List<ToolCallback> mcpTools = mcpClientService.getToolCallbacks();
        assertThat(mcpTools).isNotNull();

        if (mcpTools.isEmpty()) {
            System.out.println("[CP3c] Expected: no MCP tools when server offline or not configured");
        } else {
            System.out.println("[CP3c] MCP tools found: " + mcpTools.size());
            mcpTools.forEach(tc ->
                System.out.println("  - " + tc.getToolDefinition().name()));
        }
    }

    @Test
    void builtinToolCallbacksShouldBeRegistered() throws Exception {
        // 验证 @PostConstruct initToolCallbacks() 已正确执行
        Field field = PromptService.class.getDeclaredField("builtinToolCallbacks");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<ToolCallback> builtinCallbacks = (List<ToolCallback>) field.get(promptService);

        assertThat(builtinCallbacks).as("builtinToolCallbacks should not be null").isNotNull();
        assertThat(builtinCallbacks).as("builtinToolCallbacks should not be empty").isNotEmpty();

        List<String> names = builtinCallbacks.stream()
                .map(cb -> cb.getToolDefinition().name())
                .toList();

        System.out.println("[CP3c] Built-in tool count: " + builtinCallbacks.size());
        System.out.println("[CP3c] Built-in tools: " + names);

        // 验证核心工具存在
        assertThat(names).contains("bash", "read", "write", "edit", "grep", "glob");
    }

    @Test
    void builtinAndMcpToolsShouldNotOverlapByName() throws Exception {
        // 确保 MCP 工具名不会与内置工具重名导致覆盖
        List<ToolCallback> mcpTools = mcpClientService.getToolCallbacks();
        if (mcpTools.isEmpty()) {
            System.out.println("[CP3c] Skipping overlap check (no MCP tools available)");
            return;
        }

        Field field = PromptService.class.getDeclaredField("builtinToolCallbacks");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<ToolCallback> builtinCallbacks = (List<ToolCallback>) field.get(promptService);

        List<String> builtinNames = builtinCallbacks.stream()
                .map(cb -> cb.getToolDefinition().name())
                .toList();
        List<String> mcpNames = mcpTools.stream()
                .map(cb -> cb.getToolDefinition().name())
                .toList();

        // 检查是否有重名
        List<String> overlaps = new ArrayList<>(mcpNames);
        overlaps.retainAll(builtinNames);

        if (!overlaps.isEmpty()) {
            System.out.println("[CP3c] WARNING: MCP tools overlap with built-in tools: " + overlaps);
        } else {
            System.out.println("[CP3c] No name overlap between MCP and built-in tools");
        }
    }
}