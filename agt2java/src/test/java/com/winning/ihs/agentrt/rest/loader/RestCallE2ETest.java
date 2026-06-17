package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * REST 调用 E2E — 依赖内网微服务可达（172.16.9.105:9690 bmts 框架接口）。
 * 网络不可达时自动跳过。
 */
@SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
@ActiveProfiles("embedded-test")
@Disabled("REST集成测试，依赖内网微服务可达")
class RestCallE2ETest {

    @Autowired
    private RestToolService restToolService;

    @Test
    void searchAndCallBmtsFrameworkEndpoint() {
        Assumptions.assumeTrue(isReachable("172.16.9.105", 9690), "bmts endpoint not reachable");
        Assumptions.assumeTrue(restToolService.isActive(), "RestToolService not active");

        List<com.winning.ihs.agentrt.rest.model.RestToolInfo> hits =
                restToolService.search("xxljob info", "winning-winex-bmts-integration-aaio", 5);
        assertThat(hits).isNotEmpty();

        String toolKey = hits.get(0).toolKey();
        String help = restToolService.help(toolKey);
        assertThat(help).contains("tool_key");

        String result = restToolService.callTool(toolKey, Map.of());
        assertThat(result).doesNotStartWith("Error:");
        assertThat(result).doesNotContain("HTTP 5");
    }

    private static boolean isReachable(String host, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
