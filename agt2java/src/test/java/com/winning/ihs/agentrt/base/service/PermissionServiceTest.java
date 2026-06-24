package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentRegistry;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.builtin.PlanAgent;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.permiss.PermissEvaluate;
import com.winning.ihs.agentrt.core.permiss.PermissRules;
import com.winning.ihs.agentrt.core.permiss.Ruleset;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@Disabled("MemoryToolSupport类路径问题")
class PermissionServiceTest {

    @BeforeEach
    void initAgentRegistry() {
        AgentRegistry.init();
    }

    @AfterEach
    void clearContext() {
        ContextHolder.clear();
    }

    private PermissionService createService() {
        PermissionEvaluationService evaluationService = new PermissionEvaluationService(new AgentRulesetBuilder());
        PermissionRequestManager requestManager = new PermissionRequestManager();
        return new PermissionService(evaluationService, requestManager);
    }

    private AgentService stubAgentService() {
        return new AgentService() {
            @Override
            public Agent getAgent(String name) {
                if ("plan".equals(name)) {
                    return PlanAgent.build();
                }
                return Agent.of(AgentRegistry.get(name));
            }
        };
    }

    @Test
    void shouldAllowAliasToolsMappedToEditPermission() {
        PermissionService service = createService();

        assertThat(service.evaluate("multiedit", "*")).isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
        assertThat(service.evaluate("apply_patch", "*")).isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
    }

    @Test
    void shouldAllowSessionToolsMappedToReadPermission() {
        PermissionService service = createService();

        assertThat(service.evaluate("todo_get", "*")).isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
        assertThat(service.evaluate("todo_add", "*")).isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
        assertThat(service.evaluate("batch", "*")).isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
    }

    @Test
    void planAgentShouldAllowListWhileDenyingTask() {
        AgentService previous = AgentService.INSTANCE;
        PermissionEvaluationService previousEval = PermissionEvaluationService.INSTANCE;
        try {
            AgentService.INSTANCE = stubAgentService();
            PermissionEvaluationService evaluationService = new PermissionEvaluationService(new AgentRulesetBuilder());
            PermissionService service = new PermissionService(
                    evaluationService, new PermissionRequestManager());

            ContextHolder.setAgentName("plan");

            assertThat(service.evaluate("list", "*"))
                    .isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
            assertThat(service.evaluate("read", "*"))
                    .isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
            assertThat(service.evaluate("task", "explore"))
                    .isEqualTo(PermissionEvaluationService.PermissionResult.DENY);
        } finally {
            AgentService.INSTANCE = previous;
            PermissionEvaluationService.INSTANCE = previousEval;
        }
    }

    @Test
    void exploreAgentWhitelistShouldAllowListAfterWildcardDeny() {
        PermissionEvaluationService evaluationService = new PermissionEvaluationService(new AgentRulesetBuilder());
        AgentRulesetBuilder builder = new AgentRulesetBuilder();
        AgentService previous = AgentService.INSTANCE;
        try {
            AgentService.INSTANCE = new AgentService() {
                @Override
                public Agent getAgent(String name) {
                    return Agent.of(AgentRegistry.get(name));
                }
            };
            ContextHolder.setAgentName("explore");
            Ruleset agentRules = builder.buildAgentRuleset();
            Ruleset merged = PermissRules.merge(
                    PermissRules.fromConfig(AgentRTProp.INSTANCE), agentRules);

            assertThat(PermissEvaluate.evaluate("read", "*", merged).getAction()).isEqualTo("allow");
            assertThat(PermissEvaluate.evaluate("bash", "*", merged).getAction()).isEqualTo("allow");
            assertThat(PermissEvaluate.evaluate("edit", "*", merged).getAction()).isEqualTo("deny");
        } finally {
            AgentService.INSTANCE = previous;
            PermissionEvaluationService.INSTANCE = evaluationService;
        }
    }

    @Test
    void toolsWildcardAskShouldNotForceListToAsk() {
        PermissionEvaluationService evaluationService = new PermissionEvaluationService(new AgentRulesetBuilder());
        AgentService previous = AgentService.INSTANCE;
        try {
            AgentService.INSTANCE = new AgentService() {
                @Override
                public Agent getAgent(String name) {
                    return Agent.of(AgentInfo.builder()
                            .name("restricted")
                            .tools(ToolsPolicy.builder()
                                    .allow(List.of("list", "read"))
                                    .deny(List.of("*"))
                                    .ask(List.of("*"))
                                    .build())
                            .options(Map.of())
                            .build());
                }
            };
            ContextHolder.setAgentName("restricted");
            PermissionService service = new PermissionService(
                    evaluationService, new PermissionRequestManager());

            assertThat(service.evaluate("list", "*"))
                    .isEqualTo(PermissionEvaluationService.PermissionResult.ALLOW);
        } finally {
            AgentService.INSTANCE = previous;
            PermissionEvaluationService.INSTANCE = evaluationService;
        }
    }
}
