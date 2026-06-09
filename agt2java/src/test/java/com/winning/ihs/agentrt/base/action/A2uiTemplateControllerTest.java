package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.A2uiPolicy;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.tools.a2ui.A2uiCatalogResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class A2uiTemplateControllerTest {

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private String originalSystemUrl;

    @BeforeEach
    void saveConfig() {
        if (AgentService.INSTANCE == null) {
            new AgentService();
        }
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
    void returns400WhenAgentParamMissing() {
        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<Map<String, Object>> resp = controller.getTemplate("1.资格审核单", null, null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(resp.getBody().get("success")).isEqualTo(false);
    }

    @Test
    void returns404Not500WhenTemplateMissing() {
        registerLookupAgent("lookup-agent");
        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<Map<String, Object>> resp = controller.getTemplate("nonexistent-form-xyz", "lookup-agent", null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(resp.getBody()).containsKey("errors");
        assertThat(resp.getBody().get("success")).isEqualTo(false);
    }

    @Test
    void loadsTemplateWithDotInFormId() throws Exception {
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

        registerLookupAgent("lookup-agent");
        if (BundleScopeService.INSTANCE == null) {
            new BundleScopeService();
        }
        BundleScopeService.INSTANCE.invalidateAll();

        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<Map<String, Object>> resp = controller.getTemplate("4.排班确认", "lookup-agent", null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).containsKey("content");
        assertThat(resp.getBody().get("formId")).isEqualTo("4.排班确认");
        assertThat(resp.getBody()).doesNotContainKey("success");
    }

    @Test
    void loadsTemplateFromAgentBundleWhenAgentParamProvided() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path form = tempDir.resolve("dspace/agents/mdtms/.agent/a2ui/admission.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {
                  "formId": "admission_form",
                  "surfaceId": "admission_surface",
                  "catalogMeta": { "mode": "blocking" },
                  "components": [],
                  "data": {}
                }
                """);

        AgentInfo agent = new AgentInfo();
        agent.setName("mdtms");
        java.util.Map<String, Object> opts = new java.util.LinkedHashMap<>();
        opts.put("workspace_root", tempDir.resolve("dspace/agents/mdtms").toString());
        opts.put(com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, "mdtms");
        agent.setOptions(opts);
        AgentService.INSTANCE.getAgentRegistry().put("mdtms", agent);

        if (BundleScopeService.INSTANCE == null) {
            new BundleScopeService();
        }
        BundleScopeService.INSTANCE.invalidateAll();

        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<Map<String, Object>> resp = controller.getTemplate("admission_form", "mdtms", null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody().get("formId")).isEqualTo("admission_form");
    }

    @Test
    void deniesTemplateWhenAgentPolicyBlocksForm() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path form = tempDir.resolve("dspace/system/a2ui/denied_form.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {
                  "formId": "denied_form",
                  "surfaceId": "denied_form",
                  "catalogMeta": { "mode": "blocking" },
                  "components": [],
                  "data": {}
                }
                """);

        new BundleScopeService().getCurrentBundle();

        AgentInfo agent = new AgentInfo();
        agent.setName("deny-agent");
        agent.setA2ui(A2uiPolicy.builder().deny(List.of("denied_form")).build());
        AgentService.INSTANCE.getAgentRegistry().put("deny-agent", agent);

        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<Map<String, Object>> resp = controller.getTemplate("denied_form", "deny-agent", null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(resp.getBody().get("success")).isEqualTo(false);
    }

    @Test
    void reasoningReturnsValuesForValidRequest() {
        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<Map<String, Object>> resp = controller.reasoning(Map.of(
                "formId", "test-form",
                "inputParams", List.of()
        ));
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(resp.getBody()).containsKeys("values", "errors");
    }

    private static void registerLookupAgent(String name) {
        AgentInfo agent = new AgentInfo();
        agent.setName(name);
        AgentService.INSTANCE.getAgentRegistry().put(name, agent);
    }
}
