package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.SkillsPolicy;
import com.winning.ihs.agentrt.asset.policy.ToolsPolicy;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillMetadata;
import com.winning.ihs.agentrt.core.skills.SkillService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderSkillsTest {

    private SkillService originalSkillService;
    private String originalLanguage;

    @BeforeEach
    void setUp() {
        originalSkillService = SkillService.INSTANCE;
        originalLanguage = AgentRTProp.INSTANCE.getLanguage();
        AgentRTProp.INSTANCE.setLanguage("zh");
    }

    @AfterEach
    void tearDown() {
        SkillService.INSTANCE = originalSkillService;
        AgentRTProp.INSTANCE.setLanguage(originalLanguage);
    }

    @Test
    void skillsBlockEmptyWhenNoSkillService() {
        SkillService.INSTANCE = null;
        assertThat(SkillsPromptBuilder.buildAvailableSkillsBlock(agent(List.of("*"), List.of()))).isEmpty();
    }

    @Test
    void skillsBlockListsAllowedSkillsForAgent() {
        installStubSkills(
                skill("tushare", "A股数据研究"),
                skill("smart-search", "智能搜索路由"),
                hiddenSkill("hidden-skill", "不应出现"));

        AgentInfo agent = agent(List.of("*"), List.of());

        String block = SkillsPromptBuilder.buildAvailableSkillsBlock(agent);

        assertThat(block).contains("<available_skills>");
        assertThat(block).contains("**tushare**");
        assertThat(block).contains("**smart-search**");
        assertThat(block).doesNotContain("hidden-skill");
    }

    @Test
    void skillsBlockExcludesDeniedSkills() {
        installStubSkills(
                skill("tushare", "A股数据研究"),
                skill("smart-search", "智能搜索路由"));

        AgentInfo agent = agent(List.of("*"), List.of("smart-search"));

        String block = SkillsPromptBuilder.buildAvailableSkillsBlock(agent);

        assertThat(block).contains("**tushare**");
        assertThat(block).doesNotContain("smart-search");
    }

    private static void installStubSkills(SkillInfo... skills) {
        new SkillService() {
            @Override
            public List<SkillInfo> listSkills() {
                return List.of(skills);
            }
        };
    }

    private static SkillInfo skill(String name, String description) {
        return SkillInfo.builder()
                .name(name)
                .description(description)
                .build();
    }

    private static SkillInfo hiddenSkill(String name, String description) {
        return SkillInfo.builder()
                .name(name)
                .description(description)
                .metadata(SkillMetadata.builder().hidden(true).build())
                .build();
    }

    private static AgentInfo agent(List<String> allow, List<String> deny) {
        return AgentInfo.builder()
                .name("build")
                .tools(ToolsPolicy.builder().allow(List.of("*")).build())
                .skills(SkillsPolicy.builder().allow(allow).deny(deny).build())
                .build();
    }
}
