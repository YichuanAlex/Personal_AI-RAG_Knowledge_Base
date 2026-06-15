package com.winning.ihs.agentrt.core.skills;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceSpaceRef;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class SkillServiceDgSpaceScopedLoadTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private SkillService skillService;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.getDgSpace().getDoppel().setLocal("doppel");
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl(null);
        props.getDgSpace().getDoppel().setBaseUrl(null);

        skillService = new SkillService(new SkillFileParser(), new BundleScopeService());
        skillService.invalidateCache();
        RequestCtx.clear();
    }

    @AfterEach
    void tearDown() {
        AgentRTProp.INSTANCE.getDgSpace().setRepoRoot(originalRepoRoot);
        InstanceContext.clear();
        RequestCtx.clear();
        if (skillService != null) {
            skillService.invalidateCache();
        }
    }

    @Test
    void loadsOnlySystemSkillsWithoutSessionContext() throws Exception {
        writeSkill(tempDir.resolve("dspace/system/skills/shared-skill"), "shared-skill");
        writeSkill(tempDir.resolve("dspace/agents/emrqc/.agent/skills/emrqc-only"), "emrqc-only");
        writeSkill(tempDir.resolve("dspace/agents/mdtms/.agent/skills/mdtms-only"), "mdtms-only");
        writeSkill(tempDir.resolve(".claude/skills/external-only"), "external-only");

        Set<String> names = skillService.listSkills().stream()
                .map(SkillInfo::getName)
                .collect(Collectors.toSet());

        assertThat(names).contains("shared-skill");
        assertThat(names).doesNotContain("emrqc-only", "mdtms-only", "external-only");
    }

    @Test
    void loadsSystemPlusCurrentAgentSkills() throws Exception {
        Path agentDir = tempDir.resolve("dspace/agents/emrqc");
        writeSkill(tempDir.resolve("dspace/system/skills/shared-skill"), "shared-skill");
        writeSkill(agentDir.resolve(".agent/skills/emrqc-only"), "emrqc-only");
        writeSkill(tempDir.resolve("dspace/agents/mdtms/.agent/skills/mdtms-only"), "mdtms-only");

        RequestCtx.setCurrent("s1", "admin", null);
        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AGENT,
                "emrqc",
                agentDir.toAbsolutePath().normalize(),
                "emrqc",
                null,
                null));

        Set<String> names = skillService.listSkills().stream()
                .map(SkillInfo::getName)
                .collect(Collectors.toSet());

        assertThat(names).containsExactlyInAnyOrder("shared-skill", "emrqc-only");
        assertThat(names).doesNotContain("mdtms-only");
    }

    @Test
    void loadsSystemPlusDoppelAvatarSkills() throws Exception {
        Path userRepo = tempDir.resolve("dspace/doppel/admin");
        Path avatarDir = userRepo.resolve("emrwrt");
        writeSkill(tempDir.resolve("dspace/system/skills/shared-skill"), "shared-skill");
        writeSkill(userRepo.resolve("shared/skills/user-skill"), "user-skill");
        writeSkill(avatarDir.resolve(".agent/skills/avatar-skill"), "avatar-skill");
        writeSkill(tempDir.resolve("dspace/agents/emrqc/.agent/skills/emrqc-only"), "emrqc-only");

        RequestCtx.setCurrent("s1", "admin", null);
        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AVATAR,
                "emrwrt",
                avatarDir.toAbsolutePath().normalize(),
                null,
                "emrwrt",
                "admin"));

        Set<String> names = skillService.listSkills().stream()
                .map(SkillInfo::getName)
                .collect(Collectors.toSet());

        assertThat(names).containsExactlyInAnyOrder("shared-skill", "user-skill", "avatar-skill");
        assertThat(names).doesNotContain("emrqc-only");
    }

    @Test
    void doesNotLoadExternalClaudeSkillsWhenDgSpaceEnabled() throws Exception {
        InstanceContext.set(tempDir.toString());
        writeSkill(tempDir.resolve("dspace/system/skills/shared-skill"), "shared-skill");
        writeSkill(tempDir.resolve(".claude/skills/external-only"), "external-only");

        assertThat(BundleRuntime.isDgSpaceEnabled()).isTrue();

        Set<String> names = skillService.listSkills().stream()
                .map(SkillInfo::getName)
                .collect(Collectors.toSet());

        assertThat(names).contains("shared-skill");
        assertThat(names).doesNotContain("external-only");
    }

    @Test
    void cacheRefreshesWhenSessionContextChanges() throws Exception {
        Path emrqcDir = tempDir.resolve("dspace/agents/emrqc");
        Path mdtmsDir = tempDir.resolve("dspace/agents/mdtms");
        writeSkill(tempDir.resolve("dspace/system/skills/shared-skill"), "shared-skill");
        writeSkill(emrqcDir.resolve(".agent/skills/emrqc-only"), "emrqc-only");
        writeSkill(mdtmsDir.resolve(".agent/skills/mdtms-only"), "mdtms-only");

        RequestCtx.setCurrent("s1", "admin", null);
        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AGENT,
                "emrqc",
                emrqcDir.toAbsolutePath().normalize(),
                "emrqc",
                null,
                null));
        assertThat(skillService.listSkills()).extracting(SkillInfo::getName)
                .contains("emrqc-only")
                .doesNotContain("mdtms-only");

        RequestCtx.setDgSpaceRef(new DgSpaceSpaceRef(
                DgSpaceSpaceRef.SpaceType.AGENT,
                "mdtms",
                mdtmsDir.toAbsolutePath().normalize(),
                "mdtms",
                null,
                null));
        assertThat(skillService.listSkills()).extracting(SkillInfo::getName)
                .contains("mdtms-only")
                .doesNotContain("emrqc-only");
    }

    @Test
    void listSkillsForAgentLoadsAgentBundleWithoutSessionContext() throws Exception {
        Path mdtmsDir = tempDir.resolve("dspace/agents/mdtms");
        writeSkill(tempDir.resolve("dspace/system/skills/shared-skill"), "shared-skill");
        writeSkill(mdtmsDir.resolve(".agent/skills/mdtms-only"), "mdtms-only");
        writeSkill(tempDir.resolve("dspace/agents/emrqc/.agent/skills/emrqc-only"), "emrqc-only");

        AgentInfo mdtms = AgentInfo.builder()
                .name("mdtms")
                .options(Map.of(
                        com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID,
                        "mdtms"))
                .build();

        Set<String> names = skillService.listSkillsForAgent(mdtms).stream()
                .map(SkillInfo::getName)
                .collect(Collectors.toSet());

        assertThat(names).containsExactlyInAnyOrder("shared-skill", "mdtms-only");
        assertThat(names).doesNotContain("emrqc-only");
    }

    private static void writeSkill(Path skillDir, String name) throws Exception {
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("SKILL.md"), """
                ---
                name: %s
                description: test skill %s
                ---
                body
                """.formatted(name, name));
    }
}
