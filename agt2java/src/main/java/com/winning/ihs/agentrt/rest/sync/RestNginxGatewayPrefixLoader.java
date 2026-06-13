package com.winning.ihs.agentrt.rest.sync;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.core.config.RestSyncConfig;
import com.winning.ihs.agentrt.rest.loader.RestAuthProvider;
import com.winning.ihs.agentrt.rest.loader.RestConsulEndpointPicker;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 经各分区 Consul 实例直连 {@code /framework/service/nginx/queryAll}，解析 gatewayPrefix。
 * Akso 框架中该接口按当前实例 regFrom（AppName）返回 classpath 内 *-nginx.json 渲染结果，
 * 无法通过 winex-base 统一入口一次拿全部分区配置。
 */
public final class RestNginxGatewayPrefixLoader {

    private static final Logger log = LoggerFactory.getLogger(RestNginxGatewayPrefixLoader.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String NGINX_QUERY_PATH = "/framework/service/nginx/queryAll";

    private RestNginxGatewayPrefixLoader() {}

    /** 对单个分区经 Consul endpoint 拉 nginx location 索引；失败返回 empty */
    @SuppressWarnings("unchecked")
    public static Optional<Map<String, List<RestNginxLocationParser.LocationMapping>>> loadLocationIndexForPartition(
            AgentRTProp props,
            RestPartition part,
            RestAuthProvider authProvider,
            HttpClient client,
            RestConsulClient consulClient) throws Exception {
        if (part == null || part.code() == null || part.code().isBlank()) {
            return Optional.empty();
        }
        RestAuthConfig auth = props.getRest().getAuth();
        if (!auth.isEnabled() || !authProvider.hasBearerToken()) {
            return Optional.empty();
        }
        String lookup = !part.consulServices().isEmpty() ? part.consulServices().get(0) : part.code();
        List<RestConsulClient.ConsulServiceInstance> instances = consulClient.getServiceInstances(lookup);
        RestConsulClient.ConsulServiceInstance endpoint = RestConsulEndpointPicker.pick(instances);
        if (endpoint == null) {
            log.debug("Gateway prefix sync: no Consul endpoint for {} (lookup={})", part.code(), lookup);
            return Optional.empty();
        }
        RestSyncConfig sync = props.getRest().getSync();
        String serviceBase = "http://" + endpoint.address() + ":" + endpoint.port();
        Map<String, Object> body = postJson(
                client, serviceBase + NGINX_QUERY_PATH, authProvider.authorizationHeader(), sync);
        if (body == null) {
            return Optional.empty();
        }
        Object data = body.get("data");
        if (!(data instanceof Map<?, ?> raw) || raw.isEmpty()) {
            log.debug("Gateway prefix sync: empty nginx data for {} via {}", part.code(), serviceBase);
            return Optional.empty();
        }
        Map<String, List<RestNginxLocationParser.LocationMapping>> index =
                RestNginxLocationParser.indexByRegFrom((Map<String, Object>) raw);
        if (index.isEmpty()) {
            return Optional.empty();
        }
        log.info("Gateway prefix sync: {} loaded {} regFrom key(s) from {}", part.code(), index.size(), serviceBase);
        return Optional.of(index);
    }

    static HttpClient newHttpClient(RestSyncConfig sync) {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(sync.getConnectTimeoutMs(), 1000)))
                .build();
    }

    static RestAuthProvider newAuthProvider(AgentRTProp props) throws Exception {
        RestAuthConfig auth = props.getRest().getAuth();
        if (!auth.isEnabled() || auth.getLoginUrl() == null || auth.getLoginUrl().isBlank()) {
            return null;
        }
        RestAuthProvider authProvider = new RestAuthProvider();
        authProvider.refresh(true);
        if (!authProvider.hasBearerToken()) {
            log.warn("Gateway prefix sync skipped: login failed");
            return null;
        }
        return authProvider;
    }

    private static Map<String, Object> postJson(HttpClient client, String url, String authorization,
                                                RestSyncConfig sync) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(Math.max(sync.getReadTimeoutMs(), 1000)))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"));
        if (authorization != null && !authorization.isBlank()) {
            builder.header("Authorization", authorization);
        }
        log.debug("Gateway prefix sync: POST {}", url);
        HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            log.warn("Gateway prefix sync failed: HTTP {} {}", response.statusCode(), url);
            return null;
        }
        Map<String, Object> parsed = JSON.readValue(response.body(), new TypeReference<>() {});
        if (!Boolean.TRUE.equals(parsed.get("success"))) {
            log.warn("Gateway prefix sync API returned success=false for {}", url);
            return null;
        }
        return parsed;
    }
}
