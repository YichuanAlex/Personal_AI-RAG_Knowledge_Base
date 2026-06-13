package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.chat.core.PromptTemplate;
import com.winning.ihs.agentrt.chat.core.ToolResolver;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class SessionRestAuthGateTest {

    @BeforeEach
    void setUp() {
        RequestCtx.setCurrent("ses_test_gate", "usr_default", null);
    }

    @AfterEach
    void tearDown() {
        RequestCtx.clear();
    }

    @Test
    void restToolsHiddenWhenSessionNotLoggedIn() {
        if (RestToolService.INSTANCE == null || !RestToolService.INSTANCE.isCatalogPresent()) {
            return;
        }
        PromptService promptService = PromptService.INSTANCE;
        if (promptService == null) {
            return;
        }

        List<ToolCallback> resolved = ToolResolver.resolveToolCallbacks(
                null,
                PromptTemplate.fromContent("ask", "test"),
                promptService.getBuiltinToolCallbacks());

        Set<String> names = resolved.stream()
                .map(cb -> cb.getToolDefinition().name())
                .collect(Collectors.toSet());

        for (String restTool : AgentResourceAllow.REST_BUILTIN_BRIDGE_TOOLS) {
            assertThat(names).doesNotContain(restTool);
        }
    }
}
