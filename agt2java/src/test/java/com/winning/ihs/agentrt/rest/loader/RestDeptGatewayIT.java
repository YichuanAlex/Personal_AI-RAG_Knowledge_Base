package com.winning.ihs.agentrt.rest.loader;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** 科室列表经 winex-base 网关调用 — 对齐 MDT query_dept_list */
@SpringBootTest(classes = com.winning.ihs.agentrt.app.main.AgentRTApplication.class)
@ActiveProfiles("local")
class RestDeptGatewayIT {

    private static final int TUNNEL_PORT = 8094;
    private static final String TOOL_KEY = RestIntentRouter.GATEWAY_DEPT_TOOL_KEY;
    private static final String WRONG_DEPT_TOOL_KEY =
            "winning-winex-ipt-pbc__default__41120-1012-01_1";

    @Autowired
    private RestToolService restToolService;

    @Test
    void deptListViaGatewayReturns200() {
        Assumptions.assumeTrue(isReachable("127.0.0.1", TUNNEL_PORT),
                "winex-base tunnel not reachable on :" + TUNNEL_PORT);
        Assumptions.assumeTrue(restToolService.isActive());

        String result = restToolService.callTool(TOOL_KEY, Map.of());
        assertThat(result).doesNotContain("HTTP 401");
        assertThat(result).doesNotContain("HTTP 403");
        assertThat(result).doesNotStartWith("Error:");
        assertThat(result).containsAnyOf("\"success\":true", "\"success\": true");
    }

    @Test
    void directPartitionDeptCallRedirectsToGateway() {
        Assumptions.assumeTrue(isReachable("127.0.0.1", TUNNEL_PORT),
                "winex-base tunnel not reachable on :" + TUNNEL_PORT);
        Assumptions.assumeTrue(restToolService.isActive());
        Assumptions.assumeTrue(restToolService.findOperation(WRONG_DEPT_TOOL_KEY).isPresent(),
                "ipt-pbc dept tool not in catalog");

        String resolved = RestIntentRouter.resolveCallToolKey(WRONG_DEPT_TOOL_KEY);
        assertThat(resolved).isEqualTo(TOOL_KEY);

        String result = restToolService.callTool(resolved, Map.of());
        assertThat(result).doesNotContain("HTTP 401");
        assertThat(result).doesNotStartWith("Error:");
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
