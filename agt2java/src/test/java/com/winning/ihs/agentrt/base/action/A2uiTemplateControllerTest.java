package com.winning.ihs.agentrt.base.action;

import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;

import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.A2uiPolicy;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.A2uiPolicy;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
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

    private static final ObjectMapper TEST_MAPPER = new ObjectMapper();

    @TempDir
    Path tempDir;

    private String originalRepoRoot;
    private String originalSystemUrl;

    @BeforeEach
    void saveConfig() {
        if (AgentService.INSTANCE == null) {
            new AgentService();
        }
        RuntimeAssetsLoader.invalidateAll();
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

    /** getTemplate 返回 ResponseEntity<?>：错误路径 body=Map，成功路径 body=预序列化 String。统一提取为 Map 供断言。 */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> bodyAsMap(ResponseEntity<?> resp) {
        Object body = resp.getBody();
        if (body instanceof Map) {
            return (Map<String, Object>) body;
        }
        if (body instanceof String json) {
            try {
                return TEST_MAPPER.readValue(json, Map.class);
            } catch (JsonProcessingException e) {
                throw new RuntimeException("Failed to parse JSON body: " + json, e);
            }
        }
        return null;
    }

    @Test
    void returns404Not500WhenTemplateMissing() {
        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<?> resp = controller.getTemplate("nonexistent-form-xyz", null, null, null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        Map<String, Object> body = bodyAsMap(resp);
        assertThat(body).containsKey("errors");
        assertThat(body.get("success")).isEqualTo(false);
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

        RuntimeAssetsLoader.loadMergedForCurrentRequest();
        assertThat(A2uiCatalogResolver.findTemplate("4.排班确认")).isNotNull();

        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<?> resp = controller.getTemplate("4.排班确认", null, null, null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> body = bodyAsMap(resp);
        assertThat(body).containsKey("content");
        assertThat(body.get("formId")).isEqualTo("4.排班确认");
        assertThat(body).doesNotContainKey("success");
    }

    @Test
    void loadsTemplateByAgentScopedDgSpaceBundle() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path form = tempDir.resolve("dspace/agents/mdtms/.agent/a2ui/1.资格审核单.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {
                  "surfaceId": "illness_summary",
                  "catalogMeta": { "mode": "blocking", "statusCode": "399825202" },
                  "components": [],
                  "data": {}
                }
                """);

        AgentInfo agent = new AgentInfo();
        agent.setName("mdtms");
        agent.setOptions(Map.of(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, "mdtms"));
        AgentService.INSTANCE.getAgentRegistry().put("mdtms", agent);

        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<?> resp = controller.getTemplate("1.资格审核单", "mdtms", null, null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> body = bodyAsMap(resp);
        assertThat(body).containsKey("content");
        assertThat(body.get("formId")).isEqualTo("1.资格审核单");
    }

    @Test
    void loadsTemplateBySurfaceIdWhenFormIdPlaceholder() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.setRootDir(tempDir.toString());
        props.getDgSpace().setRepoRoot("dspace");

        Path form = tempDir.resolve("dspace/agents/mdtms/.agent/a2ui/1.资格审核单.json");
        Files.createDirectories(form.getParent());
        Files.writeString(form, """
                {
                  "surfaceId": "illness_summary",
                  "catalogMeta": { "mode": "blocking", "statusCode": "399825202" },
                  "components": [],
                  "data": {}
                }
                """);

        AgentInfo agent = new AgentInfo();
        agent.setName("mdtms");
        agent.setOptions(Map.of(MemoryWorkspaceScope.OPTION_DGSPACE_AGENT_ID, "mdtms"));
        AgentService.INSTANCE.getAgentRegistry().put("mdtms", agent);

        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<?> resp = controller.getTemplate("a2ui", "mdtms", "illness_summary", null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<String, Object> body = bodyAsMap(resp);
        assertThat(body).containsKey("content");
        assertThat(body.get("formId")).isEqualTo("1.资格审核单");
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

        RuntimeAssetsLoader.loadMergedForCurrentRequest();

        AgentInfo agent = new AgentInfo();
        agent.setName("deny-agent");
        agent.setA2ui(A2uiPolicy.builder().deny(List.of("denied_form")).build());
        AgentService.INSTANCE.getAgentRegistry().put("deny-agent", agent);

        A2uiTemplateController controller = new A2uiTemplateController();
        ResponseEntity<?> resp = controller.getTemplate("denied_form", "deny-agent", null, null);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        Map<String, Object> body = bodyAsMap(resp);
        assertThat(body.get("success")).isEqualTo(false);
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
}
