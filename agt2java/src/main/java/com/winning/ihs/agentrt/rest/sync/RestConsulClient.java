package com.winning.ihs.agentrt.rest.sync;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestConsulConfig;
import com.winning.ihs.agentrt.core.config.RestSyncConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Consul Catalog HTTP 客户端 */
public final class RestConsulClient {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final RestConsulConfig consul;
    private final RestSyncConfig sync;
    private final HttpClient client;

    public RestConsulClient(AgentRTProp props) {
        this.consul = props.getRest().getConsul();
        this.sync = props.getRest().getSync();
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(sync.getConnectTimeoutMs(), 1000)))
                .build();
    }

    public List<String> listServiceNames() throws Exception {
        String url = consul.baseUrl() + "/v1/catalog/services?dc=" + encode(consul.getDatacenter());
        JsonNode root = getJson(url);
        List<String> names = new ArrayList<>();
        if (root != null && root.isObject()) {
            root.fieldNames().forEachRemaining(name -> {
                if (!"consul".equals(name)) {
                    names.add(name);
                }
            });
        }
        names.sort(String::compareTo);
        return names;
    }

    public List<ConsulServiceInstance> getServiceInstances(String serviceName) throws Exception {
        String url = consul.baseUrl() + "/v1/catalog/service/" + encode(serviceName)
                + "?dc=" + encode(consul.getDatacenter());
        JsonNode root = getJson(url);
        List<ConsulServiceInstance> out = new ArrayList<>();
        if (root == null || !root.isArray()) {
            return out;
        }
        for (JsonNode node : root) {
            String address = text(node, "ServiceAddress");
            if (address == null || address.isBlank()) {
                address = text(node, "Address");
            }
            int port = node.path("ServicePort").asInt(0);
            List<String> tags = new ArrayList<>();
            JsonNode tagNode = node.get("ServiceTags");
            if (tagNode != null && tagNode.isArray()) {
                tagNode.forEach(t -> tags.add(t.asText()));
            }
            out.add(new ConsulServiceInstance(
                    serviceName,
                    text(node, "ServiceID"),
                    address,
                    port,
                    tags));
        }
        return out;
    }

    public HttpJsonResponse httpGetJson(String hostPort, String path) {
        String url = "http://" + hostPort + path;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofMillis(Math.max(sync.getReadTimeoutMs(), 1000)))
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                JsonNode body = JSON.readTree(response.body());
                return new HttpJsonResponse(response.statusCode(), body, null);
            }
            return new HttpJsonResponse(response.statusCode(), null, response.body());
        } catch (Exception e) {
            return new HttpJsonResponse(-1, null, e.getMessage());
        }
    }

    private JsonNode getJson(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(Math.max(sync.getReadTimeoutMs(), 1000)))
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 200 && response.statusCode() < 300) {
            return JSON.readTree(response.body());
        }
        throw new IllegalStateException("Consul HTTP " + response.statusCode() + " for " + url);
    }

    public static String parseTag(List<String> tags, String key) {
        if (tags == null) {
            return null;
        }
        String prefix = key + "=";
        for (String tag : tags) {
            if (tag != null && tag.startsWith(prefix)) {
                return tag.substring(prefix.length());
            }
        }
        return null;
    }

    public static Integer parseSerial(List<String> tags) {
        String raw = parseTag(tags, "X-INSTANCE-SERIAL");
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }

    private static String encode(String s) {
        return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8);
    }

    public record ConsulServiceInstance(
            String serviceName,
            String serviceId,
            String address,
            int port,
            List<String> tags
    ) {
        public boolean hasEndpoint() {
            return address != null && !address.isBlank() && port > 0;
        }

        public String regFrom() {
            String v = RestConsulClient.parseTag(tags, "regFrom");
            return v == null || v.isBlank() ? "unknown" : v;
        }
    }

    public record HttpJsonResponse(int status, JsonNode body, String error) {
        public boolean isOk() {
            return status >= 200 && status < 300 && body != null;
        }

        @SuppressWarnings("unchecked")
        public List<Map<String, Object>> asResourceList() {
            if (body == null || !body.isArray()) {
                return List.of();
            }
            return JSON.convertValue(body, new TypeReference<List<Map<String, Object>>>() {});
        }

        public Map<String, Object> asObjectMap() {
            if (body == null || !body.isObject()) {
                return Map.of();
            }
            return JSON.convertValue(body, new TypeReference<Map<String, Object>>() {});
        }
    }
}
