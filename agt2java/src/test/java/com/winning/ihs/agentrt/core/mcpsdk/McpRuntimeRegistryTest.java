package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.asset.bundle.BundleMcpLoader;
import com.winning.ihs.agentrt.asset.bundle.McpResource;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;

import static org.assertj.core.api.Assertions.assertThat;

class McpRuntimeRegistryTest {

    private HashMap<String, McpConfig> originalMcp;

    @BeforeEach
    void setUp() {
        originalMcp = new HashMap<>(AgentRTProp.INSTANCE.getMcp());
        AgentRTProp.INSTANCE.getMcp().clear();
        McpRuntimeRegistry.clearFingerprintsForTest();
    }

    @AfterEach
    void tearDown() {
        AgentRTProp.INSTANCE.getMcp().clear();
        AgentRTProp.INSTANCE.getMcp().putAll(originalMcp);
        McpRuntimeRegistry.clearFingerprintsForTest();
    }

    @Test
    void dgSpaceOverridesApplicationConfig() {
        McpConfig app = remoteConfig("http://127.0.0.1:9000/mcp");
        AgentRTProp.INSTANCE.getMcp().put("mdt-clinical", app);

        McpConfig dg = remoteConfig("http://127.0.0.1:8091/mcp");
        McpRuntimeRegistry.applyScopedMcp(
                new McpResource("mdt-clinical", dg, "agent-mdtms", 0));

        assertThat(AgentRTProp.INSTANCE.getMcp().get("mdt-clinical").getUrl())
                .isEqualTo("http://127.0.0.1:8091/mcp");
    }

    @Test
    void platformConfigDoesNotOverrideExisting() {
        McpConfig existing = remoteConfig("http://127.0.0.1:8091/mcp");
        AgentRTProp.INSTANCE.getMcp().put("mdt-clinical", existing);

        McpConfig platform = remoteConfig("http://127.0.0.1:9000/mcp");
        McpRuntimeRegistry.applyScopedMcp(
                new McpResource("mdt-clinical", platform, McpRuntimeRegistry.PLATFORM_BUNDLE_ID, 0));

        assertThat(AgentRTProp.INSTANCE.getMcp().get("mdt-clinical").getUrl())
                .isEqualTo("http://127.0.0.1:8091/mcp");
    }

    @Test
    void platformFillsMissingApplicationEntry() {
        McpConfig platform = remoteConfig("http://127.0.0.1:9000/mcp");
        McpRuntimeRegistry.applyScopedMcp(
                new McpResource("tushareMcp", platform, McpRuntimeRegistry.PLATFORM_BUNDLE_ID, 0));

        assertThat(AgentRTProp.INSTANCE.getMcp()).containsKey("tushareMcp");
        assertThat(AgentRTProp.INSTANCE.getMcp().get("tushareMcp").getUrl())
                .isEqualTo("http://127.0.0.1:9000/mcp");
    }

    private static McpConfig remoteConfig(String url) {
        McpConfig config = new McpConfig();
        config.setType("remote");
        config.setUrl(url);
        config.setEnabled(true);
        return config;
    }
}
