package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.agents.McpPolicy;
import com.winning.ihs.agentrt.core.agents.PlanAgent;
import com.winning.ihs.agentrt.core.agents.ToolsPolicy;
import com.winning.ihs.agentrt.core.connector.SessionConnectorPreference;
import com.winning.ihs.agentrt.tools.mem.MemoryToolSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ToolResolverResolveTest {

    @AfterEach
    void resetMemoryOverride() {
        MemoryToolSupport.setForceEnabled(null);
        RequestCtx.clear();
    }

    @Nested
    class MemoryTools {

        @Test
        void stripsMemoryToolsWhenDisabled() {
            MemoryToolSupport.setForceEnabled(false);
            AgentInfo agent = wildcardAgent("test");
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools(
                    "read", "memory_search", "memory_write");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                    agent, ChatTemplate.defaultAsk(), builtins);

            assertThat(names(resolved)).containsExactly("read");
        }

        @Test
        void keepsMemoryToolsWhenEnabled() {
            MemoryToolSupport.setForceEnabled(true);
            AgentInfo agent = wildcardAgent("test");
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools(
                    "read", "memory_search", "memory_write");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                    agent, ChatTemplate.defaultAsk(), builtins);

            assertThat(names(resolved)).containsExactlyInAnyOrder("read", "memory_search", "memory_write");
        }
    }

    @Nested
    class McpDiscoveryBridge {

        @Test
        void removesMcpBridgeWhenMcpClientUnavailable() {
            AgentInfo agent = wildcardAgent("test");
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools(
                    "read", "mcp_search", "mcp_call", "mcp_status", "mcp_help");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                    agent, ChatTemplate.defaultAsk(), builtins);

            assertThat(names(resolved)).containsExactly("read");
        }
    }

    @Nested
    class EnabledToolsTemplate {

        @Test
        void respectsExplicitEnabledToolsList() {
            AgentInfo agent = wildcardAgent("test");
            ChatTemplate template = new ChatTemplate();
            template.setEnabledTools(List.of("read", "write"));
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools(
                    "read", "write", "edit", "bash");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(agent, template, builtins);

            assertThat(names(resolved)).containsExactlyInAnyOrder("read", "write");
        }

        @Test
        void wildcardEnabledToolsKeepsAllBuiltins() {
            AgentInfo agent = wildcardAgent("test");
            ChatTemplate template = new ChatTemplate();
            template.setEnabledTools(List.of("*"));
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools("read", "write", "edit");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(agent, template, builtins);

            assertThat(names(resolved)).containsExactlyInAnyOrder("read", "write", "edit");
        }

        @Test
        void emptyEnabledToolsKeepsAllBuiltins() {
            AgentInfo agent = wildcardAgent("test");
            ChatTemplate template = new ChatTemplate();
            template.setEnabledTools(List.of());
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools("read", "grep");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(agent, template, builtins);

            assertThat(names(resolved)).containsExactlyInAnyOrder("read", "grep");
        }
    }

    @Nested
    class AgentResourcePolicy {

        @Test
        void mdtClinicalOnlyAgentAllowsClinicalMcpToolsAndBuiltinRead() {
            AgentInfo agent = AgentInfo.builder()
                    .name("mdtms")
                    .tools(ToolsPolicy.builder().allow(List.of("*")).deny(List.of()).build())
                    .mcp(McpPolicy.builder().allow(Map.of("mdt-clinical", List.of("*"))).build())
                    .build();
            ChatTemplate template = new ChatTemplate();
            template.setEnabledTools(List.of("*"));
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools(
                    "read", "mdt_clinical_save", "grep");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(agent, template, builtins);

            assertThat(names(resolved)).containsExactlyInAnyOrder("read", "mdt_clinical_save", "grep");
        }

        @Test
        void planAgentKeepsExplicitAllowListOnly() {
            var agent = PlanAgent.build();
            ChatTemplate template = new ChatTemplate();
            template.setAgentName("plan");
            template.setEnabledTools(agent.getTools().getAllow());
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools(
                    "websearch", "todo_add", "read", "ask_question", "bash");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(agent, template, builtins);

            assertThat(names(resolved)).containsExactlyInAnyOrder(
                    "websearch", "todo_add", "read", "ask_question");
        }
    }

    @Nested
    class SessionConnectorFilter {

        @BeforeEach
        void bindSession() {
            RequestCtx.setCurrent("ses_tool_resolver", "usr_default", null);
        }

        @Test
        void disabledMcpServerStripsMcpToolsAndBridge() {
            SessionConnectorPreference.setEnabled("ses_tool_resolver", "mcp", "tdx", false);
            AgentInfo agent = wildcardAgent("npcx");
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools(
                    "read", "mcp_search", "tdx_quotes", "img_recognize");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                    agent, ChatTemplate.defaultAsk(), builtins);

            assertThat(names(resolved)).contains("read");
            assertThat(names(resolved)).doesNotContain("mcp_search", "tdx_quotes");
        }

        @Test
        void noSessionSkipsConnectorFilterForNonMcpTools() {
            RequestCtx.clear();
            AgentInfo agent = wildcardAgent("test");
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools("read", "write");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                    agent, ChatTemplate.defaultAsk(), builtins);

            assertThat(names(resolved)).containsExactlyInAnyOrder("read", "write");
        }
    }

    @Nested
    class ExplicitAllowListFlag {

        @Test
        void detectsPlanExplicitAllowList() {
            assertThat(ToolResolver.usesExplicitToolAllowList(PlanAgent.build())).isTrue();
        }

        @Test
        void wildcardAgentIsNotExplicitAllowList() {
            assertThat(ToolResolver.usesExplicitToolAllowList(wildcardAgent("ask"))).isFalse();
        }
    }

    @Nested
    class CliAndRestDiscoveryBridge {

        @Test
        void removesCliBridgeWhenCliServiceUnavailable() {
            AgentInfo agent = wildcardAgent("test");
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools(
                    "read", "cli_search", "cli_tool");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                    agent, ChatTemplate.defaultAsk(), builtins);

            assertThat(names(resolved)).containsExactly("read");
        }

        @Test
        void removesRestBridgeWhenSessionNotReady() {
            AgentInfo agent = wildcardAgent("test");
            List<ToolCallback> builtins = ToolResolverTestSupport.namedTools(
                    "read", "rest_status", "rest_call", "rest_search");

            List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                    agent, ChatTemplate.defaultAsk(), builtins);

            assertThat(names(resolved)).containsExactly("read");
        }
    }

    private static AgentInfo wildcardAgent(String name) {
        return AgentInfo.builder()
                .name(name)
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .mcp(McpPolicy.builder().allow(Map.of("*", List.of("*"))).build())
                .build();
    }

    private static Set<String> names(List<ToolCallback> callbacks) {
        return callbacks.stream()
                .map(cb -> cb.getToolDefinition().name())
                .collect(Collectors.toSet());
    }
}
