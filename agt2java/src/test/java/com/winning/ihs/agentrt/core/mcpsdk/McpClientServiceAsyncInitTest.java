package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.McpConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class McpClientServiceAsyncInitTest {

    private static final Field MCP_FIELD;

    static {
        try {
            MCP_FIELD = AgentRTProp.class.getDeclaredField("mcp");
            MCP_FIELD.setAccessible(true);
        } catch (NoSuchFieldException e) {
            throw new RuntimeException(e);
        }
    }

    private Map<String, McpConfig> originalMcpConfigs;
    private McpClientService service;

    @AfterEach
    void tearDown() throws IllegalAccessException {
        if (service != null) {
            service.destroy();
        }
        McpClientService.INSTANCE = null;
        if (originalMcpConfigs != null) {
            MCP_FIELD.set(AgentRTProp.INSTANCE, originalMcpConfigs);
        }
    }

    @Test
    void initRegistersOnlyConnectDeferredUntilInitAll() throws Exception {
        originalMcpConfigs = getCurrentMcpConfigs();

        McpConfig config = new McpConfig();
        config.setEnabled(true);
        config.setType("remote");
        config.setUrl("http://127.0.0.1:1/mcp");
        McpConfig.McpRetryConfig retry = new McpConfig.McpRetryConfig();
        retry.setEnabled(false);
        config.setRetry(retry);

        Map<String, McpConfig> testConfigs = new LinkedHashMap<>();
        testConfigs.put("slow-fail", config);
        MCP_FIELD.set(AgentRTProp.INSTANCE, testConfigs);

        CountDownLatch backgroundStarted = new CountDownLatch(1);
        service = new McpClientService() {
            @Override
            public McpClientInfo connect(String name) {
                backgroundStarted.countDown();
                throw new RuntimeException("simulated connect failure");
            }
        };

        service.init();
        assertThat(backgroundStarted.await(200, TimeUnit.MILLISECONDS)).isFalse();

        service.initAll();
        assertThat(backgroundStarted.await(1, TimeUnit.SECONDS)).isTrue();
        assertThat(waitForStatus("slow-fail", "failed", 3000)).isTrue();
    }

    @Test
    void initAllShouldNotBlockOrThrowWhenConnectFailsInBackground() throws Exception {
        originalMcpConfigs = getCurrentMcpConfigs();

        McpConfig config = new McpConfig();
        config.setEnabled(true);
        config.setType("remote");
        config.setUrl("http://127.0.0.1:1/mcp");
        McpConfig.McpRetryConfig retry = new McpConfig.McpRetryConfig();
        retry.setEnabled(false);
        config.setRetry(retry);

        Map<String, McpConfig> testConfigs = new LinkedHashMap<>();
        testConfigs.put("slow-fail", config);
        MCP_FIELD.set(AgentRTProp.INSTANCE, testConfigs);

        CountDownLatch backgroundStarted = new CountDownLatch(1);
        service = new McpClientService() {
            @Override
            public McpClientInfo connect(String name) {
                backgroundStarted.countDown();
                try {
                    Thread.sleep(800);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                throw new RuntimeException("simulated connect failure");
            }
        };

        long startNs = System.nanoTime();
        assertThatCode(() -> service.initAll()).doesNotThrowAnyException();
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);

        assertThat(elapsedMs).isLessThan(300);
        assertThat(backgroundStarted.await(1, TimeUnit.SECONDS)).isTrue();
        assertThat(waitForStatus("slow-fail", "failed", 3000)).isTrue();
    }

    @SuppressWarnings("unchecked")
    private Map<String, McpConfig> getCurrentMcpConfigs() throws IllegalAccessException {
        return (Map<String, McpConfig>) MCP_FIELD.get(AgentRTProp.INSTANCE);
    }

    private boolean waitForStatus(String name, String expectedStatus, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            String status = service.getStatusMap().get(name);
            if (expectedStatus.equals(status)) {
                return true;
            }
            Thread.sleep(50);
        }
        return expectedStatus.equals(service.getStatusMap().get(name));
    }
}
