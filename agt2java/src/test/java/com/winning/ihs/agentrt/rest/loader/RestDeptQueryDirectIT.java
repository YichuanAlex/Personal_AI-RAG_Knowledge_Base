package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.core.config.RestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 科室查询直接 HTTP 集成测试 — 不依赖 Spring 上下文，直接用 token 调 winex-base 网关。
 * 隧道端口 127.0.0.1:8094 → 172.16.7.105:80。
 */
@Disabled("REST集成测试，依赖内网winex-base可达")
class RestDeptQueryDirectIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TUNNEL_LOGIN_URL = "http://127.0.0.1:8094";
    private static final int TUNNEL_PORT = 8094;
    private static final String DEPT_PATH = "/schedule-outpatient/api/v1/app_encounter_schedule/dept_list_by_schedule_empl_auth/query/by_example";
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private String savedLoginUrl;
    private String savedToken;
    private Boolean savedAutoLogin;

    @BeforeEach
    void setUpAuthConfig() {
        RestAuthConfig auth = auth();
        savedLoginUrl = auth.getLoginUrl();
        savedToken = auth.getToken();
        savedAutoLogin = auth.isAutoLogin();

        RestConfig rest = AgentRTProp.INSTANCE.getRest();
        rest.setEnabled(true);
        auth.setEnabled(true);
        auth.setAutoLogin(true);
        auth.setLoginUrl(TUNNEL_LOGIN_URL);
        auth.setUsername("cs004");
        auth.setPassword("1");
        auth.setPlaintextCredentials(true);
        auth.setCurrentOrgId("993798");
        auth.setOrgName("湖滨测试");
        auth.setHospitalSoid("991827");
        auth.setLoginTimeoutMs(15_000);
        auth.setToken("");
    }

    @AfterEach
    void restoreAuthConfig() {
        RestAuthConfig auth = auth();
        if (savedLoginUrl != null) auth.setLoginUrl(savedLoginUrl);
        if (savedToken != null) auth.setToken(savedToken);
        if (savedAutoLogin != null) auth.setAutoLogin(savedAutoLogin);
    }

    @Test
    void queryDeptListWithTokenReturnsSuccess() throws Exception {
        Assumptions.assumeTrue(isReachable("127.0.0.1", TUNNEL_PORT),
                "winex-base tunnel not reachable on :" + TUNNEL_PORT);

        // 1. 获取 token
        RestAuthProvider provider = new RestAuthProvider();
        provider.refresh(true);
        assertThat(provider.hasBearerToken()).isTrue();
        String authorization = provider.authorizationHeader();

        // 2. 构造科室查询请求体
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("orgName", "");
        body.put("employeeId", "464950954484318209");
        body.put("encounterTypeList", List.of(138138, 138139, 399624566));
        body.put("pageNo", 0);
        body.put("pageSize", 100);
        body.put("pageTye", "P");
        body.put("hospitalSOID", "991827");

        String url = "http://127.0.0.1:" + TUNNEL_PORT + DEPT_PATH;
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("Authorization", authorization)
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body)))
                .build();

        System.out.println("=== 科室查询请求 ===");
        System.out.println("URL: " + url);
        System.out.println("Authorization: " + authorization.substring(0, Math.min(30, authorization.length())) + "...");
        System.out.println("Body: " + JSON.writeValueAsString(body));

        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());

        System.out.println("=== 科室查询响应 ===");
        System.out.println("Status: " + response.statusCode());
        String responseBody = response.body();
        // 截断太长响应
        if (responseBody.length() > 2000) {
            System.out.println("Body (truncated): " + responseBody.substring(0, 2000) + "...");
        } else {
            System.out.println("Body: " + responseBody);
        }

        // 3. 验证
        assertThat(response.statusCode()).isEqualTo(200);
        Map<String, Object> result = JSON.readValue(responseBody, Map.class);
        assertThat(result).containsKey("success");
        assertThat(result.get("success")).isEqualTo(true);
        assertThat(result).containsKey("data");
        System.out.println("=== 科室查询成功，data 存在 ===");
    }

    private static RestAuthConfig auth() {
        return AgentRTProp.INSTANCE.getRest().getAuth();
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