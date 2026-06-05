package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.resource.ResourceService;
import com.winning.ihs.agentrt.tools.interact.A2uiCatalogResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiTemplateControllerTest {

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
    void returns404Not500WhenTemplateMissing() {
        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<Map<String, Object>> resp = controller.getTemplate("nonexistent-form-xyz");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resp.getBody()).containsKey("errors");
        assertThat(resp.getBody().get("success")).isEqualTo(false);
    }

    @Test
    void loadsTemplateWithDotInFormId() throws Exception {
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

        new ResourceService().scanAll();
        assertThat(A2uiCatalogResolver.findTemplate("4.排班确认")).isNotNull();

        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<Map<String, Object>> resp = controller.getTemplate("4.排班确认");
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).containsKey("content");
        assertThat(resp.getBody().get("formId")).isEqualTo("4.排班确认");
    }
}
