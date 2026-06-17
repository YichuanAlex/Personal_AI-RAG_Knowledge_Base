package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.McpPolicy;
import com.winning.ihs.agentrt.core.agents.ToolsPolicy;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.ai.tool.ToolCallback;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ToolResolverMcpServerScopeTest {

    private static final Path WORKSPACE_DGSPACE =
            Path.of("/Users/admin/Documents/agentrt/agentrt/dgspace");

    static boolean workspaceDgspacePresent() {
        return Files.isDirectory(WORKSPACE_DGSPACE.resolve("agents/npcx"))
                && Files.isDirectory(WORKSPACE_DGSPACE.resolve("agents/mdtms"));
    }

    private String originalRepoRoot;
    private BundleScopeService bundleScopeService;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        props.getDgSpace().setRepoRoot(WORKSPACE_DGSPACE.toString());
        bundleScopeService = new BundleScopeService();
        bundleScopeService.invalidateAll();
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        if (bundleScopeService != null) {
            bundleScopeService.invalidateAll();
        }
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.chat.tools.ToolResolverMcpServerScopeTest#workspaceDgspacePresent")
    void npcxAllowedServersExcludeClinical() {
        AgentInfo npcx = agent("npcx", Map.of("*", List.of("*")));
        Set<String> servers = ToolResolver.resolveAllowedMcpServersForAgent(npcx);

        assertThat(servers).contains("tdx", "tushare-mcp");
        assertThat(servers).doesNotContain("mdt-clinical");
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.chat.tools.ToolResolverMcpServerScopeTest#workspaceDgspacePresent")
    void mdtmsAllowedServersAreClinicalOnly() {
        AgentInfo mdtms = agent("mdtms", Map.of("mdt-clinical", List.of("*")));
        Set<String> servers = ToolResolver.resolveAllowedMcpServersForAgent(mdtms);

        assertThat(servers).containsExactly("mdt-clinical");
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.chat.tools.ToolResolverMcpServerScopeTest#workspaceDgspacePresent")
    void emrqcAllowedServersAreSystemOnly() {
        AgentInfo emrqc = agent("emrqc", Map.of("*", List.of("*")));
        Set<String> servers = ToolResolver.resolveAllowedMcpServersForAgent(emrqc);

        assertThat(servers).doesNotContain("tdx", "tushare-mcp", "mdt-clinical");
    }

    @Test
    void wildcardAllowSkipsBuiltinPolicyScan() {
        AgentInfo agent = AgentInfo.builder()
                .name("emrqc")
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .mcp(McpPolicy.builder().allow(Map.of("*", List.of("*"))).build())
                .build();
        ChatTemplate template = new ChatTemplate();
        template.setEnabledTools(List.of("*"));
        List<ToolCallback> builtins = new ArrayList<>();
        builtins.addAll(ToolResolverTestSupport.namedTools("read", "write", "bash"));
        builtins.addAll(ToolResolverTestSupport.manyTools("tdx_tool_", 500));

        List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(agent, template, builtins);

        assertThat(names(resolved)).hasSize(503);
    }

    @Test
    void wildcardAllowWithDenyStillFiltersBuiltinTools() {
        AgentInfo agent = AgentInfo.builder()
                .name("emrqc")
                .tools(ToolsPolicy.builder()
                        .allow(List.of("*"))
                        .deny(List.of("bash"))
                        .build())
                .mcp(McpPolicy.builder().allow(Map.of("*", List.of("*"))).build())
                .build();
        ChatTemplate template = new ChatTemplate();
        template.setEnabledTools(List.of("*"));
        List<ToolCallback> builtins = ToolResolverTestSupport.namedTools("read", "bash", "write");

        List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(agent, template, builtins);

        assertThat(names(resolved)).containsExactlyInAnyOrder("read", "write");
    }

    @Test
    void builtinToolsPolicyDoesNotInspectMcpNamedStubsInBuiltinList() {
        AgentInfo agent = AgentInfo.builder()
                .name("mdtms")
                .tools(ToolsPolicy.builder().allow(List.of("read")).build())
                .mcp(McpPolicy.builder().allow(Map.of("mdt-clinical", List.of("*"))).build())
                .build();
        ChatTemplate template = new ChatTemplate();
        template.setEnabledTools(List.of("*"));
        List<ToolCallback> builtins = ToolResolverTestSupport.namedTools(
                "read", "write", "mdt_clinical_save", "grep");

        List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(agent, template, builtins);

        assertThat(names(resolved)).containsExactly("read");
    }

    private static AgentInfo agent(String name, Map<String, List<String>> mcpAllow) {
        return AgentInfo.builder()
                .name(name)
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .mcp(McpPolicy.builder().allow(mcpAllow).build())
                .build();
    }

    private static Set<String> names(List<ToolCallback> callbacks) {
        return callbacks.stream()
                .map(cb -> cb.getToolDefinition().name())
                .collect(Collectors.toSet());
    }
}
