package com.winning.ihs.agentrt.core.mcpsdk;

import com.winning.ihs.agentrt.core.config.McpConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 用与生产相同的 McpConnectionManager 路径压测 Tushare 远程 MCP 稳定性。
 * 设置 -Dtushare.stability.test=true 启用（默认跳过，避免 CI 依赖外网）。
 */
class TushareMcpStabilityTest {

    private static final String URL =
            "https://api.tushare.pro/mcp/?token=c26d90b2d1184f689f69b64d322fda032566c9c6220e333f3f5fdc8c";

    static boolean enabled() {
        return "true".equalsIgnoreCase(System.getProperty("tushare.stability.test"));
    }

    private final Map<String, io.modelcontextprotocol.client.McpSyncClient> clients = new java.util.concurrent.ConcurrentHashMap<>();
    private final McpConnectionManager manager = new McpConnectionManager(clients);

    @AfterEach
    void tearDown() {
        for (var entry : clients.entrySet()) {
            try {
                if (entry.getValue() != null) {
                    entry.getValue().closeGracefully();
                }
            } catch (Exception ignored) {
                // ignore
            }
        }
        clients.clear();
    }

    @Test
    @EnabledIf("com.winning.ihs.agentrt.core.mcpsdk.TushareMcpStabilityTest#enabled")
    void javaClientConnectsRepeatedly() {
        McpConfig config = remoteConfig(URL, 60_000);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger fail = new AtomicInteger();
        StringBuilder errors = new StringBuilder();
        int total = 30;

        for (int i = 1; i <= total; i++) {
            String name = "tushare-" + i;
            try {
                var client = manager.tryConnectRemote(name, URL, config, config.getTimeout());
                client.closeGracefully();
                ok.incrementAndGet();
            } catch (Exception e) {
                fail.incrementAndGet();
                errors.append("attempt ").append(i).append(": ")
                        .append(e.getMessage()).append('\n');
            }
            if (i < total) {
                try {
                    Thread.sleep(800);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }

        System.out.printf("JAVA_MCP_RESULT ok=%d fail=%d total=%d%n", ok.get(), fail.get(), total);
        if (!errors.isEmpty()) {
            System.out.println(errors);
        }
        assertThat(fail.get())
                .as("Java MCP client stability failures: %s", errors)
                .isLessThanOrEqualTo(2);
        assertThat(ok.get()).isGreaterThanOrEqualTo(total - 2);
    }

    private static McpConfig remoteConfig(String url, int timeoutMs) {
        McpConfig config = new McpConfig();
        config.setType("remote");
        config.setUrl(url);
        config.setEnabled(true);
        config.setTimeout(timeoutMs);
        return config;
    }
}
