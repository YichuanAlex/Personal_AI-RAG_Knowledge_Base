package com.winning.ihs.agentrt.tools.interact;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.testsupport.A2uiTestFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiCatalogResolverTest {

    @TempDir
    Path tempDir;

    private String originalRootDir;
    private String originalRepoRoot;
    private String originalSystemUrl;

    @BeforeEach
    void setUp() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalSystemUrl = props.getDgSpace().getSystem().getUrl();
        A2uiTestFixtures.installStandardCatalog(tempDir);
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getDgSpace().getSystem().setUrl(originalSystemUrl);
    }

    @Test
    void shouldReadA2uiDirsFromBundlesConfig() {
        List<Path> dirs = A2uiCatalogResolver.configuredBundleA2uiDirs();
        assertThat(dirs).isNotEmpty();
        String configured = Paths.get(tempDir.toString(), "dspace", "system", "a2ui")
                .toAbsolutePath().normalize().toString();
        assertThat(dirs.stream().map(Path::toString)).contains(configured);
    }

    @Test
    void shouldResolveDisplayModeByFormId() {
        A2uiCatalogResolver.FormMeta meta = A2uiCatalogResolver.resolve("8.门诊记录");
        assertThat(meta).isNotNull();
        assertThat(meta.mode).isEqualTo("display");
        assertThat(meta.surfaceId).isEqualTo("outpatient_records");
    }

    @Test
    void shouldResolveBlockingModeBySurfaceId() {
        A2uiCatalogResolver.FormMeta meta = A2uiCatalogResolver.resolve("illness_summary");
        assertThat(meta).isNotNull();
        assertThat(meta.mode).isEqualTo("blocking");
        assertThat(meta.formId).isEqualTo("1.资格审核单");
    }

    @Test
    void shouldFindTemplateByFormId() {
        A2uiCatalogResolver.TemplateHit hit = A2uiCatalogResolver.findTemplate("1.资格审核单");
        assertThat(hit).isNotNull();
        assertThat(hit.filePath.getFileName().toString()).isEqualTo("1.资格审核单.json");
    }
}
