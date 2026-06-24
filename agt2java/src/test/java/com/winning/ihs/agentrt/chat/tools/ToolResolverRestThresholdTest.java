package com.winning.ihs.agentrt.chat.tools;

import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.chat.service.ChatTemplate;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.tools.srch.ToolDiscoverySupport;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
@ActiveProfiles("local")
@Disabled("需要 Spring Boot 上下文 + 数据库 + REST 服务连接，CI 环境不可用时跳过")
class ToolResolverRestThresholdTest {

    @Autowired
    private ChatService promptService;

    @Test
    void restSearchModeUsesBridgeToolsOnlyWhenCatalogLarge() {
        if (RestToolService.INSTANCE == null || !RestToolService.INSTANCE.isActive()) {
            return;
        }
        int estimated = RestToolService.INSTANCE.getEstimatedToolCount();
        int threshold = com.winning.ihs.agentrt.core.config.AgentRTProp.INSTANCE.getRestSearchThreshold();
        if (estimated < threshold) {
            return;
        }

        List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                null,
                ChatTemplate.fromContent("ask", "test"),
                promptService.getBuiltinToolCallbacks());

        Set<String> names = resolved.stream()
                .map(cb -> cb.getToolDefinition().name())
                .collect(Collectors.toSet());

        if (ToolDiscoverySupport.isAnyFamilySearchMode(null)) {
            assertThat(names).contains("tool_search", "rest_call", "rest_help");
            assertThat(names).doesNotContain("rest_search", "rest_list_services", "mcp_search", "cli_search");
        } else {
            assertThat(names).contains("rest_status", "rest_call", "rest_help");
            assertThat(names).doesNotContain("rest_search", "rest_list_services");
        }
        long restToolKeys = names.stream().filter(n -> n.contains("__")).count();
        assertThat(restToolKeys).isZero();
    }
}
