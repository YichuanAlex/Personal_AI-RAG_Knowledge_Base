package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;

import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.asset.bundle.BundleRootResolver;
import com.winning.ihs.agentrt.asset.dgspace.DgspaceService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RuntimeAssetsLoaderTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private String originalSystemUrl;
    private HashMap<String, McpConfig> originalMcp;
    
    @BeforeEach
    void setUp() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalSystemUrl = props.getDgSpace().getSystem().getUrl();
        originalMcp = new HashMap<>(props.getMcp());
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl(null);
        props.getDgSpace().getDoppel().setBaseUrl(null);
        RuntimeAssetsLoader.invalidateAll();
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getDgSpace().getSystem().setUrl(originalSystemUrl);
        props.getMcp().clear();
        props.getMcp().putAll(originalMcp);
        RuntimeAssetsLoader.invalidateAll();
    }

    @Test
    void isDgSpaceEnabledWhenLocalRepoRootExists() throws Exception {
        configureRepo("dspace");
        Files.createDirectories(tempDir.resolve("dspace/system"));
        assertThat(DgspaceService.isEnabled()).isTrue();
    }

    @Test
    void systemScopeFindsSkillsUnderSystemRoot() throws Exception {
        configureRepo("dspace");
        Path skillDir = tempDir.resolve("dspace/system/skills/mdt-admission");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("SKILL.md"), """
                ---
                name: mdt-admission
                description: MDT admission
                ---
                body
                """);

        BundleAssets bundle = RuntimeAssetsLoader.loadMerged(systemOnlyRoots());
        assertThat(bundle.skills()).extracting(SkillInfo::getName).contains("mdt-admission");
    }

    @Test
    void agentScopeFindsSkillsUnderAgentDotAgent() throws Exception {
        configureRepo("dspace");
        Path skillDir = tempDir.resolve("dspace/agents/coordinator/.agent/skills/medical-record-drafting");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("SKILL.md"), """
                ---
                name: medical-record-drafting
                description: draft
                ---
                body
                """);

        List<BundleRef> roots = BundleRootResolver.resolveBundleRefs("coordinator", null, null);
        assertThat(RuntimeAssetsLoader.loadMerged(roots).skills())
                .extracting(SkillInfo::getName)
                .contains("medical-record-drafting");
    }

    @Test
    void doppelScopeFindsSkillsUnderAvatarDotAgent() throws Exception {
        configureRepo("dspace");
        Path skillDir = tempDir.resolve("dspace/doppel/admin/emrwrt/.agent/skills/medical-record-drafting");
        Files.createDirectories(skillDir);
        Files.writeString(skillDir.resolve("SKILL.md"), """
                ---
                name: medical-record-drafting
                description: draft
                ---
                body
                """);

        List<BundleRef> roots = BundleRootResolver.resolveBundleRefs(null, "admin", "emrwrt");
        assertThat(RuntimeAssetsLoader.loadMerged(roots).skills())
                .extracting(SkillInfo::getName)
                .contains("medical-record-drafting");
    }

    @Test
    void systemScopeFindsMcpUnderRepoRoot() throws Exception {
        configureRepo("dspace");
        Path mcpDir = tempDir.resolve("dspace/system/mcp/mdt-clinical");
        Files.createDirectories(mcpDir);
        Files.writeString(mcpDir.resolve("connection.yaml"), """
                type: remote
                url: http://127.0.0.1:8091/mcp
                enabled: true
                """);

        BundleAssets bundle = RuntimeAssetsLoader.loadMerged(systemOnlyRoots());
        assertThat(bundle.mcps()).extracting(McpResource::name).contains("mdt-clinical");
        assertThat(bundle.mcps().stream()
                .filter(m -> "mdt-clinical".equals(m.name()))
                .findFirst().orElseThrow()
                .config().getUrl()).isEqualTo("http://127.0.0.1:8091/mcp");
    }

    @Test
    void systemScopeFindsMcpCatalogUnderResourceMcp() throws Exception {
        configureRepo("dspace");
        Path mcpRoot = tempDir.resolve("dspace/system/mcp");
        Files.createDirectories(mcpRoot);
        Files.writeString(mcpRoot.resolve("mcp.yaml"), """
                mcp:
                  consultation:
                    type: remote
                    url: http://127.0.0.1:9000/mcp
                    enabled: true
                """);

        BundleAssets bundle = RuntimeAssetsLoader.loadMerged(systemOnlyRoots());
        assertThat(bundle.mcps()).extracting(McpResource::name).contains("consultation");
        assertThat(bundle.mcps().stream()
                .filter(m -> "consultation".equals(m.name()))
                .findFirst().orElseThrow()
                .config().getUrl()).isEqualTo("http://127.0.0.1:9000/mcp");
    }

    @Test
    void systemScopeFindsA2uiUnderRepoRoot() throws Exception {
        configureRepo("dspace");
        Path form = tempDir.resolve("dspace/system/a2ui/4.排班确认.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {"surfaceId":"schedule_confirm","catalogMeta":{"mode":"blocking"}}
                """);

        BundleAssets bundle = RuntimeAssetsLoader.loadMerged(systemOnlyRoots());
        assertThat(bundle.a2ui().forms()).isNotEmpty();
        assertThat(bundle.a2ui().forms())
                .extracting(A2uiForm::formId)
                .anyMatch(name -> name.contains("排班确认") || "4.排班确认".equals(name));
    }

    @Test
    void cachesBundleByScopeKey() throws Exception {
        configureRepo("dspace");
        Files.createDirectories(tempDir.resolve("dspace/system/skills/a"));
        Files.createDirectories(tempDir.resolve("dspace/agents/emrqc/.agent/skills/b"));

        List<BundleRef> systemRoots = systemOnlyRoots();
        List<BundleRef> agentRoots = BundleRootResolver.resolveBundleRefs("emrqc", null, null);

        BundleAssets first = RuntimeAssetsLoader.loadMerged(systemRoots);
        BundleAssets second = RuntimeAssetsLoader.loadMerged(systemRoots);
        assertThat(first).isSameAs(second);
        assertThat(RuntimeAssetsLoader.loadMerged(agentRoots)).isNotSameAs(first);
    }

    @Test
    void agentScopeFindsMcpCatalogUnderDotAgent() throws Exception {
        configureRepo("dspace");
        Path dotAgent = tempDir.resolve("dspace/agents/mdtms/.agent");
        Path mcpRoot = dotAgent.resolve("mcp");
        Files.createDirectories(mcpRoot);
        Files.writeString(mcpRoot.resolve("mcp.yaml"), """
                mcp:
                  mdt-clinical:
                    type: remote
                    url: http://127.0.0.1:8091/mcp
                    enabled: true
                """);

        com.winning.ihs.agentrt.asset.agent.AgentInfo agent =
                com.winning.ihs.agentrt.asset.agent.AgentInfo.builder()
                        .name("mdtms")
                        .options(java.util.Map.of(
                                com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, "mdtms"))
                        .build();

        BundleAssets bundle = RuntimeAssetsLoader.loadMergedFor(agent);
        assertThat(bundle.mcps()).extracting(McpResource::name).contains("mdt-clinical");
    }

    private void configureRepo(String repoRoot) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot(repoRoot);
        props.getDgSpace().getDoppel().setLocal("doppel");
    }

    private List<BundleRef> systemOnlyRoots() {
        return BundleRootResolver.resolveBundleRefs(null, null, null);
    }
}
