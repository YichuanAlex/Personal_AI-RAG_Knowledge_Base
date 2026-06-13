package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/** 登录后从 Portal 拉取当前用户 employeeId */
public final class RestPortalUserClient {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private RestPortalUserClient() {}

    @SuppressWarnings("unchecked")
    public static String fetchEmployeeId(String loginUrl, String authorization) throws Exception {
        if (loginUrl == null || loginUrl.isBlank() || authorization == null || authorization.isBlank()) {
            return "";
        }
        String base = loginUrl.endsWith("/") ? loginUrl.substring(0, loginUrl.length() - 1) : loginUrl;
        String url = base + "/api/v1/base/user/get_information";
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("Authorization", authorization)
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            return "";
        }
        Map<String, Object> body = JSON.readValue(response.body(), new TypeReference<>() {});
        Object data = body.get("data");
        if (!(data instanceof Map<?, ?> map)) {
            return "";
        }
        Object employeeId = map.get("employeeId");
        return employeeId == null ? "" : String.valueOf(employeeId);
    }
}
