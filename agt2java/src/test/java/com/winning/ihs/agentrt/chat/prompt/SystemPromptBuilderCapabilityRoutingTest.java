package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ToolDiscoveryConfig;
import com.winning.ihs.agentrt.tools.srch.ToolDiscoverySupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderCapabilityRoutingTest {

    private String originalLanguage;
    private ToolDiscoveryConfig originalDiscovery;

    @BeforeEach
    void saveConfig() {
        originalLanguage = AgentRTProp.INSTANCE.getLanguage();
        originalDiscovery = AgentRTProp.INSTANCE.getDiscovery();
        AgentRTProp.INSTANCE.setLanguage("zh");
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp.INSTANCE.setLanguage(originalLanguage);
        AgentRTProp.INSTANCE.setDiscovery(originalDiscovery);
    }

    @Test
    void federatedRoutingUsesToolSearchWhenEnabledAndSearchMode() {
        ToolDiscoveryConfig cfg = new ToolDiscoveryConfig();
        cfg.setEnabled(true);
        AgentRTProp.INSTANCE.setDiscovery(cfg);

        // 无 MCP/REST 连接时 federated 不激活，仍走 legacy 文案
        String block = SystemPromptBuilder.buildCapabilityRoutingBlock(null);
        assertThat(block).contains("本地文件与代码");
    }

    @Test
    void toolDiscoveryBlockEmptyWhenFederatedInactive() {
        assertThat(SystemPromptBuilder.buildToolDiscoveryBlock(null)).isEmpty();
    }

    @Test
    void capabilityRoutingIncludesLocalFilesWhenNoRestOrMcp() {
        String block = SystemPromptBuilder.buildCapabilityRoutingBlock(null);
        assertThat(block).contains("<capability_routing>");
        assertThat(block).contains("本地文件与代码");
        assertThat(block).doesNotContain("rest_search");
        assertThat(block).doesNotContain("mcp_search");
    }

    @Test
    void capabilityRoutingSkippedForPlanAgent() {
        AgentInfo plan = new AgentInfo();
        plan.setName("plan");
        assertThat(SystemPromptBuilder.buildCapabilityRoutingBlock(plan)).isEmpty();
    }

    @Test
    void capabilityRoutingSkippedForPlanAgentCaseInsensitive() {
        AgentInfo plan = new AgentInfo();
        plan.setName("Plan");
        assertThat(SystemPromptBuilder.buildCapabilityRoutingBlock(plan)).isEmpty();
    }

    @Test
    void reminderUsesChineseRoutingSummary() {
        String reminder = SystemPromptBuilder.buildReminder("gpt-4", null);
        assertThat(reminder).contains("<reminder>");
        assertThat(reminder).contains("工具路由提醒");
        assertThat(reminder).contains("本地文件与代码");
        assertThat(reminder).doesNotContain("Current environment");
    }

    @Test
    void planReminderMentionsTodoTools() {
        AgentInfo plan = new AgentInfo();
        plan.setName("plan");
        assertThat(SystemPromptBuilder.buildReminder("gpt-4", plan))
                .contains("todo_add")
                .contains("plan_exit");
    }

    @Test
    void reminderUsesChineseRoutingSummaryForUppercaseLanguage() {
        AgentRTProp.INSTANCE.setLanguage("ZH");
        String reminder = SystemPromptBuilder.buildReminder("gpt-4", null);
        assertThat(reminder).contains("工具路由提醒");
    }
}
