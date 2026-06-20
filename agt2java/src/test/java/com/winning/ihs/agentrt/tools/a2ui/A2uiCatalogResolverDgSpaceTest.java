package com.winning.ihs.agentrt.tools.a2ui;

import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiCatalogResolverDgSpaceTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private String originalSystemUrl;

    @BeforeEach
    void saveConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDgSpace().getRepoRoot();
        originalSystemUrl = props.getDgSpace().getSystem().getUrl();
        props.getDgSpace().getSystem().setUrl(null);
        props.getDgSpace().getAgents().setUrl(null);
        props.getDgSpace().getDoppel().setBaseUrl(null);
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDgSpace().setRepoRoot(originalRepoRoot);
        props.getDgSpace().getSystem().setUrl(originalSystemUrl);
    }

    @Test
    void findsTemplateByChineseFormIdUnderSystemA2ui() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path form = tempDir.resolve("dspace/system/a2ui/4.排班确认.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {
                  "formId": "4.排班确认",
                  "surfaceId": "schedule_confirm",
                  "catalogMeta": { "mode": "blocking" },
                  "components": [],
                  "data": {}
                }
                """);

        RuntimeAssetsLoader.loadMergedForCurrentRequest();

        A2uiCatalogResolver.TemplateHit hit = A2uiCatalogResolver.findTemplate("4.排班确认");
        assertThat(hit).isNotNull();
        assertThat(hit.meta.formId).isEqualTo("4.排班确认");
        assertThat(hit.meta.surfaceId).isEqualTo("schedule_confirm");
    }

    @Test
    void findsTemplateByFormIdWhenFileNamedBySurfaceId() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path form = tempDir.resolve("dspace/system/a2ui/schedule_confirm.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {
                  "formId": "4.排班确认",
                  "surfaceId": "schedule_confirm",
                  "catalogMeta": { "mode": "blocking" },
                  "components": [],
                  "data": {}
                }
                """);

        RuntimeAssetsLoader.loadMergedForCurrentRequest();

        assertThat(A2uiCatalogResolver.findTemplate("4.排班确认")).isNotNull();
        assertThat(A2uiCatalogResolver.findTemplate("schedule_confirm")).isNotNull();
        assertThat(A2uiCatalogResolver.resolve("4.排班确认").surfaceId).isEqualTo("schedule_confirm");
    }

    @Test
    void usesFileNameAsFormIdWhenJsonOmitsFormIdUnderA2uiDir() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path form = tempDir.resolve("dspace/system/a2ui/1.资格审核单.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {
                  "surfaceId": "illness_summary",
                  "catalogMeta": { "mode": "blocking" },
                  "components": [],
                  "data": {}
                }
                """);

        RuntimeAssetsLoader.invalidateAll();
        RuntimeAssetsLoader.loadMergedForCurrentRequest();

        A2uiCatalogResolver.FormMeta meta = A2uiCatalogResolver.resolve("illness_summary");
        assertThat(meta).isNotNull();
        assertThat(meta.formId).isEqualTo("1.资格审核单");
        assertThat(meta.surfaceId).isEqualTo("illness_summary");
    }
}
