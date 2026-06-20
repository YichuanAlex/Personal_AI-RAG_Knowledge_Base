package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.agent.AgentRegistry;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.asset.avatar.AvatarRegistry;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DgSpaceTest {

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        AgentRegistry.init();
    }

    @AfterEach
    void tearDown() {
        AvatarRegistry.clear();
    }

    @Test
    void viewExposesFourRepoRootsAndSystemBundle() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot(tempDir.resolve("dgspace").toString());
        props.getDgSpace().getSystem().setLocal("system");
        props.getDgSpace().getAgents().setLocal("agents");
        props.getDgSpace().getDoppel().setLocal("doppel");
        props.getDgSpace().getGroups().setLocal("groups");

        Path repo = tempDir.resolve("dgspace");
        Files.createDirectories(repo.resolve("system/skills"));

        DgspaceService svc = DgspaceService.view(props);

        assertThat(svc).isNotNull();
        assertThat(svc.repoRoot()).isEqualTo(repo.normalize());
        assertThat(svc.contentRoot(ContentKind.SYSTEM)).isEqualTo(repo.resolve("system").normalize());
        assertThat(svc.contentRoot(ContentKind.AGENTS)).isEqualTo(repo.resolve("agents").normalize());
        assertThat(svc.contentRoot(ContentKind.DOPPEL)).isEqualTo(repo.resolve("doppel").normalize());
        assertThat(svc.contentRoot(ContentKind.GROUP)).isEqualTo(repo.resolve("groups").normalize());
        assertThat(svc.system()).isNotNull();
        assertThat(svc.system()).isInstanceOf(BundleAssets.class);
    }

    @Test
    void delegatesAgentAvatarAndGroupCatalog() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(tempDir.toString());

        AvatarInfo avatar = AvatarInfo.avatarBuilder()
                .name("coach")
                .instanceId("coach")
                .userId("admin")
                .build();
        AvatarRegistry.register("admin", avatar);

        GroupInfo group = new GroupInfo();
        group.setId("demo-team");
        GroupMember member = new GroupMember();
        member.setId("qc");
        group.setMembers(List.of(member));

        try (MockedStatic<GroupRegistry> registry = Mockito.mockStatic(GroupRegistry.class)) {
            registry.when(() -> GroupRegistry.get("demo-team")).thenReturn(group);

            DgspaceService svc = DgspaceService.view(props);

            assertThat(svc.getAgent("build")).isNotNull();
            assertThat(svc.listAvatars("admin")).containsExactly(avatar);
            assertThat(svc.getGroup("demo-team")).isSameAs(group);
            assertThat(svc.getGroupSeat("demo-team", "qc")).isSameAs(member);
            assertThat(svc.getAvatar("admin", "coach")).isSameAs(avatar);
        }
    }

    @Test
    void resolveAgentReturnsRuntimeView() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(tempDir.toString());

        DgspaceService svc = DgspaceService.view(props);
        AgentInfo build = svc.getAgent("build");

        assertThat(build).isNotNull();
        assertThat(svc.resolveAgent("build")).isNotNull();
        assertThat(svc.resolveAgent("build").info()).isSameAs(build);
    }

    @Test
    void scanSummaryCountsDirsAndSystemBundle() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot(tempDir.resolve("dgspace").toString());
        props.getDgSpace().getSystem().setLocal("system");
        props.getDgSpace().getAgents().setLocal("agents");
        props.getDgSpace().getDoppel().setLocal("doppel");
        props.getDgSpace().getGroups().setLocal("groups");

        Path repo = tempDir.resolve("dgspace");
        Path skillFile = repo.resolve("system/skills/demo/SKILL.md");
        Files.createDirectories(skillFile.getParent());
        Files.writeString(skillFile, "---\nname: demo\n---\n");
        Files.createDirectories(repo.resolve("agents/emrqc"));
        Files.createDirectories(repo.resolve("groups/stock-team"));
        Files.createDirectories(repo.resolve("doppel/admin"));

        DgspaceService svc = DgspaceService.view(props);
        DgspaceService.ScanSummary summary = svc.scanSummary();

        assertThat(summary.repoPresent()).isTrue();
        assertThat(svc.listAgentDirIds()).containsExactly("emrqc");
        assertThat(svc.listGroupDirIds()).containsExactly("stock-team");
        assertThat(svc.listDoppelUserIds()).containsExactly("admin");
        assertThat(summary.agentDirCount()).isEqualTo(1);
        assertThat(summary.groupDirCount()).isEqualTo(1);
        assertThat(summary.doppelUserCount()).isEqualTo(1);
    }

    @Test
    void scanSummaryToleratesMissingSystemDir() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot(tempDir.resolve("dgspace").toString());

        DgspaceService.ScanSummary summary = DgspaceService.view(props).scanSummary();

        assertThat(summary.repoPresent()).isFalse();
        assertThat(summary.systemSkills()).isZero();
        assertThat(summary.systemMcps()).isZero();
    }
}
