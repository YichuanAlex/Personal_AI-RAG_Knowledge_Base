package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderRestTest {

    private RestToolService originalService;
    private String originalLanguage;
    private int originalRestThreshold;

    @BeforeEach
    void setUp() {
        originalService = RestToolService.INSTANCE;
        originalLanguage = AgentRTProp.INSTANCE.getLanguage();
        originalRestThreshold = AgentRTProp.INSTANCE.getRest().getSearchThreshold();
        AgentRTProp.INSTANCE.setLanguage("zh");
        SessionRestAuthGate.setRestAvailableOverrideForTest(true);
    }

    @AfterEach
    void tearDown() {
        RestToolService.INSTANCE = originalService;
        AgentRTProp.INSTANCE.setLanguage(originalLanguage);
        AgentRTProp.INSTANCE.getRest().setSearchThreshold(originalRestThreshold);
        SessionRestAuthGate.clearRestAvailableOverrideForTest();
    }

    @Test
    void restInventoryEmptyWhenNoRestService() {
        RestToolService.INSTANCE = null;
        assertThat(RestPromptBuilder.buildRestInventoryBlock(agent())).isEmpty();
    }

    @Test
    void restInventoryEmptyWhenSessionRestUnavailable() {
        installMockService(100);
        SessionRestAuthGate.setRestAvailableOverrideForTest(false);
        assertThat(RestPromptBuilder.buildRestInventoryBlock(agent())).isEmpty();
    }

    @Test
    void restInventoryListsPartitionsWithSummaryAndListToolsHint() {
        AgentRTProp.INSTANCE.getRest().setSearchThreshold(30);
        installMockService(100);

        String block = RestPromptBuilder.buildRestInventoryBlock(agent());

        assertThat(block).contains("<rest_inventory>");
        assertThat(block).contains("rest_list_tools");
        assertThat(block).contains("汇总：");
        assertThat(block).contains("**winex-his**");
        assertThat(block).doesNotContain("<available_rest>");
    }

    @Test
    void restUsageBlockSearchModeUsesToolSearch() {
        AgentRTProp.INSTANCE.getRest().setSearchThreshold(30);
        installMockService(100);

        String block = RestPromptBuilder.buildRestUsageBlock();

        assertThat(block).contains("<rest_usage>");
        assertThat(block).contains("tool_search");
        assertThat(block).doesNotContain("rest_list_services");
    }

    @Test
    void deferredCatalogUsesRestUsageNotPartitions() {
        AgentRTProp.INSTANCE.getRest().setSearchThreshold(30);
        installMockService(100);

        String block = ToolSearchPromptBuilder.buildDeferredCatalogSummaries(agent());

        assertThat(block).contains("<rest_usage>");
        assertThat(block).doesNotContain("<rest_partitions>");
        assertThat(block).doesNotContain("winex-his");
    }

    @Test
    void capabilityRoutingMentionsRestInventoryAndListTools() {
        AgentRTProp.INSTANCE.getRest().setSearchThreshold(30);
        installMockService(100);

        String block = ToolSearchRouteBuilder.buildCapabilityRoutingBlock(agent());

        assertThat(block).contains("<rest_inventory>");
        assertThat(block).contains("rest_list_tools");
    }

    private static void installMockService(int toolCount) {
        RestToolService mock = new RestToolService() {
            @Override
            public boolean isActive() {
                return true;
            }

            @Override
            public int getEstimatedToolCount() {
                return toolCount;
            }

            @Override
            public java.util.List<RestPartition> listCallablePartitions() {
                return java.util.List.of(new RestPartition(
                        "winex-his", "test", "住院 HIS", null, null, null, true, null, null));
            }

            @Override
            public String formatPartitionBriefList() {
                return "- **winex-his**（约 50 个操作，endpoint http://localhost — 住院 HIS）\n";
            }

            @Override
            public String buildRestUsagePromptBlock() {
                return "<rest_usage>\n1. tool_search(query, family=rest)\n</rest_usage>";
            }
        };
        RestToolService.INSTANCE = mock;
    }

    private static AgentInfo agent() {
        return AgentInfo.builder()
                .name("build")
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .build();
    }
}
