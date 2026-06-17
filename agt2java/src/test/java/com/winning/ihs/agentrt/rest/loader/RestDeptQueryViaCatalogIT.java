package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.core.config.RestConfig;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.sync.RestCatalogSyncRunner;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 科室查询集成测试：载入 partition/catalog → 登录 → 经 gatewayPrefix 调科室接口。
 * 依赖 winex-base 可达（默认 172.16.7.105:80）及 dgspace/system/rest catalog。
 */
@Disabled("REST集成测试，依赖dgspace和内网winex-base可达")
class RestDeptQueryViaCatalogIT {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String WINEX_HOST = "172.16.7.105";
    private static final int WINEX_PORT = 80;
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private String savedLoginUrl;
    private String savedUsername;
    private String savedPassword;
    private Boolean savedAutoLogin;
    private Boolean savedPlaintext;

    @BeforeEach
    void setUp() throws Exception {
        RestCatalogSyncRunner.bootstrapConfig(new String[]{"--spring.profiles.active=local"});
        RestAuthConfig auth = auth();
        savedLoginUrl = auth.getLoginUrl();
        savedUsername = auth.getUsername();
        savedPassword = auth.getPassword();
        savedAutoLogin = auth.isAutoLogin();
        savedPlaintext = auth.isPlaintextCredentials();

        RestConfig rest = AgentRTProp.INSTANCE.getRest();
        rest.setEnabled(true);
        auth.setEnabled(true);
        auth.setAutoLogin(true);
        auth.setPlaintextCredentials(true);
        auth.setLoginUrl("http://" + WINEX_HOST);
        auth.setUsername("cs004");
        auth.setPassword("1");
        auth.setCurrentOrgId("993798");
        auth.setOrgName("湖滨测试");
        auth.setHospitalSoid("991827");
        auth.setHospitalAreaId("993798");
        auth.setLoginTimeoutMs(15_000);
        auth.setToken("");
    }

    @AfterEach
    void restore() {
        RestAuthConfig auth = auth();
        if (savedLoginUrl != null) auth.setLoginUrl(savedLoginUrl);
        if (savedUsername != null) auth.setUsername(savedUsername);
        if (savedPassword != null) auth.setPassword(savedPassword);
        if (savedAutoLogin != null) auth.setAutoLogin(savedAutoLogin);
        if (savedPlaintext != null) auth.setPlaintextCredentials(savedPlaintext);
    }

    @Test
    void queryAllDepartmentsViaCatalogAndGateway() throws Exception {
        Assumptions.assumeTrue(isReachable(WINEX_HOST, WINEX_PORT),
                "winex-base not reachable at " + WINEX_HOST + ":" + WINEX_PORT);

        AgentRTProp props = AgentRTProp.INSTANCE;
        Optional<RestDeptCatalogFinder.DeptQueryMatch> match = RestDeptCatalogFinder.findFirstDeptQuery(props);
        assertThat(match).as("catalog 中应存在科室查询接口").isPresent();

        RestDeptCatalogFinder.DeptQueryMatch found = match.get();
        RestOperation op = found.operation();
        System.out.println("=== catalog 命中 ===");
        System.out.println("partition: " + found.partition().code());
        System.out.println("summary:   " + op.summary());
        System.out.println("path:      " + op.path());
        System.out.println("gateway:   " + found.partition().gatewayPrefix());

        RestAuthProvider provider = new RestAuthProvider();
        provider.refresh(true);
        assertThat(provider.hasBearerToken()).isTrue();
        String authorization = provider.authorizationHeader();

        String url = RestGatewayUrlBuilder.buildForPartition(
                auth().getLoginUrl(), found.partition(), op.path());
        String bodyJson = RestAuthBodyEnricher.enrich(
                JSON.writeValueAsString(buildRequestBody(op, authorization)),
                true,
                op.path());

        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("Authorization", authorization)
                .POST(HttpRequest.BodyPublishers.ofString(bodyJson))
                .build();

        System.out.println("=== 科室查询请求 ===");
        System.out.println("URL: " + url);
        System.out.println("Body: " + bodyJson);

        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        System.out.println("=== 科室查询响应 ===");
        System.out.println("Status: " + response.statusCode());
        String responseBody = response.body();
        if (responseBody.length() > 2000) {
            System.out.println("Body (truncated): " + responseBody.substring(0, 2000) + "...");
        } else {
            System.out.println("Body: " + responseBody);
        }

        assertThat(response.statusCode()).isEqualTo(200);
        Map<String, Object> result = JSON.readValue(responseBody, new TypeReference<>() {});
        assertThat(result.get("success")).isEqualTo(true);
        assertThat(result.get("data")).isNotNull();

        List<Map<String, Object>> depts = extractDeptList(result.get("data"));
        assertThat(depts).as("科室列表不应为空").isNotEmpty();

        Path outFile = Path.of("target/rest-dept-query-result.json");
        Files.createDirectories(outFile.getParent());
        Files.writeString(outFile, JSON.writerWithDefaultPrettyPrinter().writeValueAsString(result));

        System.out.println("=== 科室查询结果摘要 ===");
        System.out.println("科室数量: " + depts.size());
        System.out.println("完整 JSON 已写入: " + outFile.toAbsolutePath());
        int preview = Math.min(depts.size(), 15);
        for (int i = 0; i < preview; i++) {
            Map<String, Object> row = depts.get(i);
            System.out.printf("  [%d] %s (%s)%n", i + 1, row.get("orgName"), row.get("orgNo"));
        }
        if (depts.size() > preview) {
            System.out.println("  ... 还有 " + (depts.size() - preview) + " 条，见 JSON 文件");
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> extractDeptList(Object data) {
        if (data instanceof List<?> list) {
            return (List<Map<String, Object>>) (List<?>) list;
        }
        if (data instanceof Map<?, ?> map) {
            Object nested = map.get("data");
            if (nested instanceof List<?> list) {
                return (List<Map<String, Object>>) (List<?>) list;
            }
            Object records = map.get("records");
            if (records instanceof List<?> list) {
                return (List<Map<String, Object>>) (List<?>) list;
            }
        }
        return List.of();
    }

    private Map<String, Object> buildRequestBody(RestOperation op, String authorization) throws Exception {
        String path = op.path() == null ? "" : op.path().toLowerCase();
        Map<String, Object> body = new LinkedHashMap<>();
        if (path.contains("dept_list_by_schedule_empl_auth")) {
            String employeeId = RestPortalUserClient.fetchEmployeeId(auth().getLoginUrl(), authorization);
            Assumptions.assumeTrue(employeeId != null && !employeeId.isBlank(),
                    "无法从 Portal get_information 获取 employeeId");
            body.put("orgName", "");
            body.put("employeeId", employeeId);
            body.put("encounterTypeList", List.of(138138, 138139, 399624566));
            body.put("pageNo", 0);
            body.put("pageSize", 100);
            body.put("pageTye", "P");
            return body;
        }
        if (path.contains("all_dept/query/by_example")) {
            body.put("pageNo", 0);
            body.put("pageSize", 100);
            body.put("pageType", "P");
            return body;
        }
        body.put("pageNo", 0);
        body.put("pageSize", 100);
        return body;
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
