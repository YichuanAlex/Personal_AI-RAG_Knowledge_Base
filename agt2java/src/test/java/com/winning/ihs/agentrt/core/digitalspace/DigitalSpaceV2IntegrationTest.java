package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.resource.ResourceEntry;
import com.winning.ihs.agentrt.core.resource.ResourceService;
import com.winning.ihs.agentrt.core.resource.ResourceType;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 针对仓库内 {@code dspace/} 快照的 v2 布局冒烟（目录不存在则跳过）。
 */
class DigitalSpaceV2IntegrationTest {

    private static Path workspaceDspace() {
        String env = System.getenv("DSPACE_ROOT");
        if (env != null && !env.isBlank()) {
            return Path.of(env).toAbsolutePath().normalize();
        }
        return Path.of("").toAbsolutePath().resolve("../../dspace").normalize();
    }

    @Test
    void dspaceLayoutHasThreeReposAndAdminEmrwriter() {
        Path dspace = workspaceDspace();
        Assumptions.assumeTrue(Files.isDirectory(dspace), "dspace checkout not present at " + dspace);
        assertThat(Files.isDirectory(dspace.resolve("system"))).isTrue();
        assertThat(Files.isDirectory(dspace.resolve("agents"))).isTrue();
        assertThat(Files.isDirectory(dspace.resolve("doppel/admin"))).isTrue();
        assertThat(Files.isDirectory(dspace.resolve("doppel/admin/emrwriter/.agent"))).isTrue();
        assertThat(Files.isRegularFile(
                dspace.resolve("doppel/admin/emrwriter/.agent/person/manifest.yaml"))).isTrue();
    }

    @Test
    void scanRealDspaceFindsSystemAgentAndDoppelSkills() {
        Path dspace = workspaceDspace();
        Assumptions.assumeTrue(Files.isDirectory(dspace), "dspace checkout not present at " + dspace);
        AgentRTProp props = AgentRTProp.INSTANCE;
        String originalRepo = props.getDigitalSpace().getRepoRoot();
        String originalLocal = props.getDigitalSpace().getDoppel().getLocal();
        try {
            props.getDigitalSpace().setRepoRoot(dspace.toString());
            props.getDigitalSpace().getDoppel().setLocal("doppel");
            props.getDigitalSpace().getSystem().setUrl(null);
            props.getDigitalSpace().getAgents().setUrl(null);
            props.getDigitalSpace().getDoppel().setBaseUrl(null);

            ResourceService service = new ResourceService();
            service.scanAll();

            var names = service.listByType(ResourceType.SKILL).stream()
                    .map(ResourceEntry::getName)
                    .toList();
            assertThat(names).anyMatch(n -> n.contains("consultation") || n.contains("skill_"));
            assertThat(names).contains("medical-record-drafting");
        } finally {
            props.getDigitalSpace().setRepoRoot(originalRepo);
            props.getDigitalSpace().getDoppel().setLocal(originalLocal);
        }
    }
}
