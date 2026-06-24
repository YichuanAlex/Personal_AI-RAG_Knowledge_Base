package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.asset.bundle.McpResource;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class McpRuntimeRegistryEnsureConnectedTest {

    private HashMap<String, McpConfig> originalMcp;
    private final AtomicInteger connectCalls = new AtomicInteger();
    private McpClientService service;

    @BeforeEach
    void setUp() {
        originalMcp = new HashMap<>(AgentRTProp.INSTANCE.getMcp());
        AgentRTProp.INSTANCE.getMcp().clear();
        McpRuntimeRegistry.clearFingerprintsForTest();
        connectCalls.set(0);
        service = new McpClientService() {
            @Override
            public McpClientInfo connect(String name) {
                connectCalls.incrementAndGet();
                try {
                    Thread.sleep(500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                service.getStatusMap().put(name, "failed");
                throw new RuntimeException("simulated unreachable MCP");
            }
        };
        service.clearConnectStateForTest();
    }

    @AfterEach
    void tearDown() {
        if (service != null) {
            service.destroy();
        }
        McpClientService.INSTANCE = null;
        AgentRTProp.INSTANCE.getMcp().clear();
        AgentRTProp.INSTANCE.getMcp().putAll(originalMcp);
        McpRuntimeRegistry.clearFingerprintsForTest();
    }

    @Test
    void ensureConnectedDoesNotBlockRequestThread() throws Exception {
        McpConfig config = remoteConfig("http://127.0.0.1:1/mcp");
        McpConfig.McpRetryConfig retry = new McpConfig.McpRetryConfig();
        retry.setEnabled(false);
        config.setRetry(retry);
        AgentRTProp.INSTANCE.getMcp().put("slow-fail", config);

        McpResource resource =
                new McpResource("slow-fail", config, "agent-mdtms", 0);

        long startNs = System.nanoTime();
        McpRuntimeRegistry.ensureConnected(resource);
        McpRuntimeRegistry.ensureConnected(resource);
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);

        assertThat(elapsedMs).isLessThan(200);
        Thread.sleep(700);
        assertThat(connectCalls.get()).isEqualTo(1);
        assertThat(service.getStatusMap().get("slow-fail")).isEqualTo("failed");
    }

    @Test
    void ensureConnectedSkipsWhenAlreadyFailed() throws Exception {
        McpConfig config = remoteConfig("http://127.0.0.1:1/mcp");
        AgentRTProp.INSTANCE.getMcp().put("dead", config);
        service.getStatusMap().put("dead", "failed");

        McpResource resource =
                new McpResource("dead", config, "agent-mdtms", 0);

        McpRuntimeRegistry.ensureConnected(resource);
        Thread.sleep(300);

        assertThat(connectCalls.get()).isZero();
    }

    @Test
    void ensureConnectedReconnectsWhenFingerprintMissingButConnected() throws Exception {
        McpConfig config = remoteConfig("https://api.tushare.pro/mcp/?token=abc");
        AgentRTProp.INSTANCE.getMcp().put("tushare", config);
        service.getStatusMap().put("tushare", "connected");

        McpResource resource =
                new McpResource("tushare", config, "agent-npcx", 0);

        McpRuntimeRegistry.ensureConnected(resource);
        Thread.sleep(300);

        assertThat(connectCalls.get()).isEqualTo(1);
    }

    private static McpConfig remoteConfig(String url) {
        McpConfig config = new McpConfig();
        config.setType("remote");
        config.setUrl(url);
        config.setEnabled(true);
        return config;
    }
}
