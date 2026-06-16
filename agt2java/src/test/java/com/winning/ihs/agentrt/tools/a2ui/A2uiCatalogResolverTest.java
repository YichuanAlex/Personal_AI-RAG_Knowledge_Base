package com.winning.ihs.agentrt.tools.a2ui;

import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiCatalogResolverTest {

    @TempDir
    Path tempDir;

    private String originalRootDir;
    private String originalRepoRoot;
    private BundleScopeService scopeService;
    private BundleRuntime runtime;

    @BeforeEach
    void setUp() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRootDir = props.getRootDir();
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl(null);
        props.getDgSpace().getDoppel().setBaseUrl(null);

        // 创建 a2ui 目录和模板文件
        Path a2uiDir = tempDir.resolve("dspace/system/a2ui");
        Files.createDirectories(a2uiDir);

        // 1.资格审核单 — mode=blocking, surfaceId=illness_summary
        Files.writeString(a2uiDir.resolve("1.资格审核单.json"),
                "{\"formId\":\"1.资格审核单\",\"surfaceId\":\"illness_summary\",\"catalogMeta\":{\"mode\":\"blocking\"}}");

        // 8.门诊记录 — mode=display, surfaceId=outpatient_records
        Files.writeString(a2uiDir.resolve("8.门诊记录.json"),
                "{\"formId\":\"8.门诊记录\",\"surfaceId\":\"outpatient_records\",\"catalogMeta\":{\"mode\":\"display\"}}");

        runtime = new BundleRuntime();
        scopeService = new BundleScopeService();

        ContextHolder.set(new com.winning.ihs.agentrt.core.interact.InteractRequest.ToolContext());
    }

    @AfterEach
    void tearDown() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(originalRootDir);
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        scopeService.invalidateAll();
        ContextHolder.set(null);
    }

    @Test
    void shouldReadA2uiDirsFromBundlesConfig() {
        List<Path> dirs = A2uiCatalogResolver.configuredBundleA2uiDirs();
        assertThat(dirs).isNotEmpty();
    }

    @Test
    void shouldResolveDisplayModeByFormId() {
        // "8.门诊记录" 是唯一 mode=display 的模板（surfaceId: outpatient_records）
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
