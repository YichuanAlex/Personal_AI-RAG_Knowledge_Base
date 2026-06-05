package com.winning.ihs.agentrt.tools.interact;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.resource.ResourceService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiCatalogResolverDigitalSpaceTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private String originalSystemUrl;

    @BeforeEach
    void saveConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        originalSystemUrl = props.getDigitalSpace().getSystem().getUrl();
        props.getDigitalSpace().getSystem().setUrl(null);
        props.getDigitalSpace().getAgents().setUrl(null);
        props.getDigitalSpace().getDoppel().setBaseUrl(null);
    }

    @AfterEach
    void restoreConfig() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDigitalSpace().setRepoRoot(originalRepoRoot);
        props.getDigitalSpace().getSystem().setUrl(originalSystemUrl);
    }

    @Test
    void findsTemplateByChineseFormIdUnderSystemA2ui() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDigitalSpace().setRepoRoot("dspace");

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

        ResourceService service = new ResourceService();
        service.scanAll();

        A2uiCatalogResolver.TemplateHit hit = A2uiCatalogResolver.findTemplate("4.排班确认");
        assertThat(hit).isNotNull();
        assertThat(hit.meta.formId).isEqualTo("4.排班确认");
        assertThat(hit.meta.surfaceId).isEqualTo("schedule_confirm");
    }

    @Test
    void findsTemplateByFormIdWhenFileNamedBySurfaceId() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDigitalSpace().setRepoRoot("dspace");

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

        ResourceService service = new ResourceService();
        service.scanAll();

        assertThat(A2uiCatalogResolver.findTemplate("4.排班确认")).isNotNull();
        assertThat(A2uiCatalogResolver.findTemplate("schedule_confirm")).isNotNull();
        assertThat(A2uiCatalogResolver.resolve("4.排班确认").surfaceId).isEqualTo("schedule_confirm");
    }
}
