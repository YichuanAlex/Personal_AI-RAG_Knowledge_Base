package com.winning.ihs.agentrt.asset.dgspace;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.bundle.BundleRef;
import com.winning.ihs.agentrt.asset.bundle.BundleRootResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DgSpaceBundleRefsTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;

    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.getDgSpace().getDoppel().setLocal("doppel");
    }

    @AfterEach
    void tearDown() {
        AgentRTProp.INSTANCE.getDgSpace().setRepoRoot(originalRepoRoot);
    }

    @Test
    void resolveBundleRefsForRequestUsesRequestContext() throws Exception {
        Files.createDirectories(tempDir.resolve("dspace/system/skills"));
        Path agentSkills = tempDir.resolve("dspace/agents/emrqc/.agent/skills");
        Files.createDirectories(agentSkills);
        Path userRepo = tempDir.resolve("dspace/doppel/admin");
        Files.createDirectories(userRepo.resolve("shared/mcp"));
        Path avatarAgent = userRepo.resolve("emrwrt/.agent/skills/s1");
        Files.createDirectories(avatarAgent);
        Files.writeString(avatarAgent.resolve("SKILL.md"), "---\nname: s1\n---\n");

        List<BundleRef> roots = BundleRootResolver.resolveBundleRefs(
                "emrqc", "admin", "emrwrt");

        assertThat(roots).extracting(BundleRef::bundleId)
                .contains("system", "agent-emrqc", "doppel-shared-admin", "doppel-avatar-emrwrt");
    }

    @Test
    void resolveBundleRefsForRequestReadsBoundSpaceRef() throws Exception {
        Files.createDirectories(tempDir.resolve("dspace/system/skills"));
        Files.createDirectories(tempDir.resolve("dspace/agents/emrqc/.agent/skills"));
        Files.createDirectories(tempDir.resolve("dspace/agents/mdtms/.agent/skills"));

        Path emrqcDir = tempDir.resolve("dspace/agents/emrqc");
        RequestCtx.setCurrent("s1", "admin", null);
        RequestCtx.setDgSpaceRef(new WorkspaceRef(
                WorkspaceRef.SpaceType.AGENT,
                "emrqc",
                emrqcDir.toAbsolutePath().normalize(),
                "emrqc",
                null,
                null));

        assertThat(BundleRootResolver.resolveBundleRefsForRequest())
                .extracting(BundleRef::bundleId)
                .containsExactly("system", "agent-emrqc");
    }
}
