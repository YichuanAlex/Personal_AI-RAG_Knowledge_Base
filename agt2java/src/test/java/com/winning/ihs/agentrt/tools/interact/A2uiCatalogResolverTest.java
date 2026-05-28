package com.winning.ihs.agentrt.tools.interact;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiCatalogResolverTest {

    @Test
    void shouldReadA2uiDirsFromBundlesConfig() {
        List<Path> dirs = A2uiCatalogResolver.configuredBundleA2uiDirs();
        assertThat(dirs).isNotEmpty();
        String configured = AgentRTProp.INSTANCE.getBundles().stream()
                .filter(b -> b != null && b.isEnabled() && b.getPath() != null)
                .map(b -> Paths.get(b.getPath(), "a2ui").toAbsolutePath().normalize().toString())
                .findFirst()
                .orElse(null);
        Assumptions.assumeTrue(configured != null);
        assertThat(dirs.stream().map(Path::toString)).contains(configured);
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

