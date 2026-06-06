package com.winning.ihs.agentrt.tools.cli;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpaceRuntimeContext;
import com.winning.ihs.agentrt.core.resource.ResourceRoot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 使用真实 dspace/system/tools 下的 system_* 工具跑通扫描 → 执行链路。
 */
class CliToolDspaceIntegrationTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private CliToolService service;
    private String originalRepoRoot;

    @BeforeEach
    void setUp() throws Exception {
        service = new CliToolService();
        AgentRTProp props = AgentRTProp.INSTANCE;
        originalRepoRoot = props.getDigitalSpace().getRepoRoot();
        Path dspace = Path.of("/Users/admin/Documents/agentrt/agentrt/dgspace").toAbsolutePath().normalize();
        props.getDigitalSpace().setRepoRoot(dspace.toString());
        props.getDigitalSpace().getSystem().setUrl(null);
        props.getDigitalSpace().getAgents().setUrl(null);
        props.getDigitalSpace().getDoppel().setBaseUrl(null);

        List<ResourceRoot> roots = DigitalSpaceRuntimeContext.resolveAllResourceRoots();
        service.refresh(roots);
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        AgentRTProp.INSTANCE.getDigitalSpace().setRepoRoot(originalRepoRoot);
    }

    @Test
    void discoversDemoToolsFromSystemTools() {
        List<String> names = service.getEntries().stream().map(CliToolEntry::exposeAs).sorted().toList();
        assertThat(names).contains("system_ping", "system_echo", "system_calc");
    }

    @Test
    void executesDemoPing() throws Exception {
        String raw = service.execute("system_ping", Map.of());
        JsonNode node = JSON.readTree(raw);
        assertThat(node.get("success").asBoolean()).isTrue();
        assertThat(node.get("data").get("pong").asBoolean()).isTrue();
    }

    @Test
    void executesDemoEcho() throws Exception {
        String raw = service.execute("system_echo", Map.of("message", "hello cli", "prefix", "Test"));
        JsonNode node = JSON.readTree(raw);
        assertThat(node.get("success").asBoolean()).isTrue();
        assertThat(node.get("data").get("text").asText()).isEqualTo("Test: hello cli");
    }

    @Test
    void executesDemoCalc() throws Exception {
        String raw = service.execute("system_calc", Map.of("a", 7, "b", 3, "op", "*"));
        JsonNode node = JSON.readTree(raw);
        assertThat(node.get("success").asBoolean()).isTrue();
        assertThat(node.get("data").get("result").asDouble()).isEqualTo(21.0);
    }
}
