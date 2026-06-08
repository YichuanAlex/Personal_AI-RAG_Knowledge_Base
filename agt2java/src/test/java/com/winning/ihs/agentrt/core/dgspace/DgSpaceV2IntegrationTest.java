package com.winning.ihs.agentrt.core.dgspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeContext;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.bundle.ScopedBundle;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * 针对仓库内 {@code dspace/} 快照的 v2 布局冒烟（目录不存在则跳过）
 */
class DgSpaceV2IntegrationTest {

    private static Path workspaceDspace() {
        String env = System.getenv("DSPACE_ROOT");
        if (env != null && !env.isBlank()) {
            return Path.of(env).toAbsolutePath().normalize();
        }
        return Path.of("").toAbsolutePath().resolve("../../dspace").normalize();
    }

    @Test
    void dspaceLayoutHasThreeReposAndAdminEmrwrt() {
        Path dspace = workspaceDspace();
        Assumptions.assumeTrue(Files.isDirectory(dspace), "dspace checkout not present at " + dspace);
        assertThat(Files.isDirectory(dspace.resolve("system"))).isTrue();
        assertThat(Files.isDirectory(dspace.resolve("agents"))).isTrue();
        assertThat(Files.isDirectory(dspace.resolve("doppel/admin"))).isTrue();
        assertThat(Files.isDirectory(dspace.resolve("doppel/admin/emrwrt/.agent"))).isTrue();
        assertThat(Files.isRegularFile(
                dspace.resolve("doppel/admin/emrwrt/.agent/person/manifest.yaml"))).isTrue();
    }

    @Test
    void scanRealDspaceFindsSystemAgentAndDoppelSkills() throws Exception {
        Path dspace = workspaceDspace();
        Assumptions.assumeTrue(Files.isDirectory(dspace), "dspace checkout not present at " + dspace);
        AgentRTProp props = AgentRTProp.INSTANCE;
        String originalRepo = props.getDgSpace().getRepoRoot();
        String originalLocal = props.getDgSpace().getDoppel().getLocal();
        try {
            props.getDgSpace().setRepoRoot(dspace.toString());
            props.getDgSpace().getDoppel().setLocal("doppel");
            props.getDgSpace().getSystem().setUrl(null);
            props.getDgSpace().getAgents().setUrl(null);
            props.getDgSpace().getDoppel().setBaseUrl(null);

            BundleScopeService scopeService = new BundleScopeService();
            ScopedBundle bundle = scopeService.getBundle(DgSpaceRuntimeContext.resolveAllBundleRefs());

            var names = bundle.skillEntries().stream()
                    .map(e -> e.getName())
                    .toList();
            assertThat(names).anyMatch(n -> n.contains("consultation") || n.contains("skill_"));
            assertThat(names).contains("medical-record-drafting");
        } finally {
            props.getDgSpace().setRepoRoot(originalRepo);
            props.getDgSpace().getDoppel().setLocal(originalLocal);
        }
    }
}
