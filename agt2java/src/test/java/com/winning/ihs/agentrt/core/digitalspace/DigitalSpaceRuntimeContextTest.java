package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class DigitalSpaceRuntimeContextTest {

    @TempDir
    Path repoRoot;

    private String originalRootDir;
    private String originalRepoRoot;
    private String originalMode;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalMode = props.getDeployment().getMode();
        props.setRootDir(repoRoot.toString());
        props.getDigitalSpace().setRepoRoot("dspace");
        props.getDeployment().setMode("standalone");
        props.getDigitalSpace().getAgents().setEnabled(true);
        props.getDigitalSpace().getAgents().setLocal("agents");
    }

    @AfterEach
    void tearDown() {
        InstanceContext.clear();
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDeployment().setMode(originalMode);
    }

    @Test
    void resolvesAgentSpaceFromWorkspaceRootOption() throws Exception {
        Path agentDir = repoRoot.resolve("dspace/agents/coordinator");
        Files.createDirectories(agentDir.resolve(".agent"));
        Files.writeString(agentDir.resolve("资料.pdf"), "pdf");

        Map<String, Object> opts = new LinkedHashMap<>();
        opts.put("workspace_root", agentDir.toString());
        opts.put(MemoryWorkspaceScope.OPTION_DIGITAL_SPACE_AGENT_ID, "coordinator");
        AgentInfo agent = AgentInfo.builder().name("coordinator").options(opts).build();

        Optional<DigitalSpaceSpaceRef> ref = DigitalSpaceRuntimeContext.resolve(agent, null);
        assertThat(ref).isPresent();
        assertThat(ref.get().type()).isEqualTo(DigitalSpaceSpaceRef.SpaceType.AGENT);
        assertThat(ref.get().materialsRoot()).isEqualTo(agentDir.toAbsolutePath().normalize());
        assertThat(ref.get().agentDirId()).isEqualTo("coordinator");
    }

    @Test
    void resolvesAgentSpaceFromAgentDirIdWhenNoWorkspaceRoot() throws Exception {
        Path agentDir = repoRoot.resolve("dspace/agents/coordinator");
        Files.createDirectories(agentDir);

        Map<String, Object> opts = Map.of(
                MemoryWorkspaceScope.OPTION_DIGITAL_SPACE_AGENT_ID, "coordinator");
        AgentInfo agent = AgentInfo.builder().name("coordinator").options(opts).build();

        Optional<DigitalSpaceSpaceRef> ref = DigitalSpaceRuntimeContext.resolve(agent, null);
        assertThat(ref).isPresent();
        assertThat(ref.get().materialsRoot()).isEqualTo(agentDir.toAbsolutePath().normalize());
    }

    @Test
    void nativeAgentWithoutAgentsDirUsesSessionDirectoryAsMaterialsRoot() throws Exception {
        Path wspace = repoRoot.resolve("dspace/wspace");
        Files.createDirectories(wspace);
        InstanceContext.set(wspace.toString());

        AgentInfo build = AgentInfo.builder().name("build").native_(true).options(Map.of()).build();

        Optional<DigitalSpaceSpaceRef> ref = DigitalSpaceRuntimeContext.resolve(build, null);
        assertThat(ref).isPresent();
        assertThat(ref.get().materialsRoot()).isEqualTo(wspace.toAbsolutePath().normalize());
        assertThat(ref.get().agentDirId()).isEqualTo("build");
    }

    @Test
    void resolvesAvatarSpaceFromAvatarMeta() throws Exception {
        Path userRepo = repoRoot.resolve("dspace/users/UC001");
        Path avatarDir = userRepo.resolve("avatar-a-repo");
        Files.createDirectories(avatarDir.resolve(".agent"));
        Files.writeString(avatarDir.resolve("宣教.pdf"), "x");

        Map<String, Object> avatarMeta = new LinkedHashMap<>();
        avatarMeta.put("userId", "user-1");
        avatarMeta.put("instanceId", "nutrition_bot");
        avatarMeta.put("avatarDir", "avatar-a-repo");
        avatarMeta.put("workspace_root", avatarDir.toString());
        Map<String, Object> opts = Map.of("__avatar", avatarMeta);
        AgentInfo agent = AgentInfo.builder().name("nutrition_bot").options(opts).build();

        Optional<DigitalSpaceSpaceRef> ref = DigitalSpaceRuntimeContext.resolve(agent, "user-1");
        assertThat(ref).isPresent();
        assertThat(ref.get().type()).isEqualTo(DigitalSpaceSpaceRef.SpaceType.AVATAR);
        assertThat(ref.get().materialsRoot()).isEqualTo(avatarDir.toAbsolutePath().normalize());
        assertThat(ref.get().avatarDir()).isEqualTo("avatar-a-repo");
        assertThat(ref.get().ownerUserId()).isEqualTo("user-1");
    }

    @Test
    void avatarRequiresMatchingUserId() {
        Map<String, Object> avatarMeta = Map.of(
                "userId", "user-1",
                "instanceId", "bot",
                "avatarDir", "avatar-a-repo",
                "workspace_root", "/tmp/x");
        AgentInfo agent = AgentInfo.builder().name("bot").options(Map.of("__avatar", avatarMeta)).build();

        assertThat(DigitalSpaceRuntimeContext.resolve(agent, null)).isEmpty();
        assertThat(DigitalSpaceRuntimeContext.resolve(agent, "user-2")).isEmpty();
    }

    @Test
    void returnsEmptyWhenDigitalSpaceNotConfigured() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        boolean agentsEnabled = props.getDigitalSpace().getAgents().isEnabled();
        boolean usersEnabled = props.getDigitalSpace().getDoppel().isEnabled();
        boolean systemEnabled = props.getDigitalSpace().getSystem().isEnabled();
        props.getDigitalSpace().getAgents().setEnabled(false);
        props.getDigitalSpace().getDoppel().setEnabled(false);
        props.getDigitalSpace().getSystem().setEnabled(false);

        AgentInfo agent = AgentInfo.builder().name("x").build();
        assertThat(DigitalSpaceRuntimeContext.resolve(agent, null)).isEmpty();

        props.getDigitalSpace().getAgents().setEnabled(agentsEnabled);
        props.getDigitalSpace().getDoppel().setEnabled(usersEnabled);
        props.getDigitalSpace().getSystem().setEnabled(systemEnabled);
    }
}
