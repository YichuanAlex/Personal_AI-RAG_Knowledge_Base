package com.winning.ihs.agentrt.asset.policy;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AgentResourceAllowPoolPolicyTest {

    @Test
    void hasToolPolicyWhenAllowStarWithDeny() {
        AgentInfo agent = AgentInfo.builder()
                .name("emrqc")
                .tools(ToolsPolicy.builder()
                        .allow(List.of("*"))
                        .deny(List.of("bash", "medical_xml_parse"))
                        .build())
                .options(Map.of())
                .build();

        assertThat(AgentResourceAllow.hasToolPolicy(agent)).isTrue();
        assertThat(AgentResourceAllow.hasExplicitPolicy(agent)).isTrue();
        assertThat(AgentResourceAllow.isCallableTool(agent, "read")).isTrue();
        assertThat(AgentResourceAllow.isCallableTool(agent, "bash")).isFalse();
        assertThat(AgentResourceAllow.isCallableTool(agent, "medical_xml_parse")).isFalse();
    }

    @Test
    void hasSkillPolicyWhenAllowStarWithDeny() {
        AgentInfo agent = AgentInfo.builder()
                .name("bot")
                .skills(SkillsPolicy.builder()
                        .allow(List.of("*"))
                        .deny(List.of("blocked-skill"))
                        .build())
                .options(Map.of())
                .build();

        assertThat(AgentResourceAllow.hasSkillPolicy(agent)).isTrue();
        assertThat(AgentResourceAllow.isVisibleSkill(agent, "qc-skill")).isTrue();
        assertThat(AgentResourceAllow.isVisibleSkill(agent, "blocked-skill")).isFalse();
    }

    @Test
    void hasA2uiPolicyFiltersDeniedTemplates() {
        AgentInfo agent = AgentInfo.builder()
                .name("bot")
                .a2ui(A2uiPolicy.builder()
                        .allow(List.of("*"))
                        .deny(List.of("schedule_confirm"))
                        .build())
                .options(Map.of())
                .build();

        assertThat(AgentResourceAllow.hasA2uiPolicy(agent)).isTrue();
        assertThat(AgentResourceAllow.isVisibleA2ui(agent, "4.排班确认")).isTrue();
        assertThat(AgentResourceAllow.isVisibleA2ui(agent, "schedule_confirm")).isFalse();
    }

    @Test
    void noPolicyMeansAllVisibleInPool() {
        AgentInfo agent = AgentInfo.builder().name("bare").options(Map.of()).build();

        assertThat(AgentResourceAllow.hasToolPolicy(agent)).isFalse();
        assertThat(AgentResourceAllow.hasSkillPolicy(agent)).isFalse();
        assertThat(AgentResourceAllow.hasA2uiPolicy(agent)).isFalse();
        assertThat(AgentResourceAllow.isVisibleSkill(agent, "any-skill")).isTrue();
        assertThat(AgentResourceAllow.isVisibleA2ui(agent, "any-form")).isTrue();
    }
}
