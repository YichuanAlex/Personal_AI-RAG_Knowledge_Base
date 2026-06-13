package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.model.RestEndpoint;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 经 partition endpoint 或会话 gateway 执行 HTTP 调用 */
public final class RestHttpExecutor {

    private static final Logger log = LoggerFactory.getLogger(RestHttpExecutor.class);
    private static final Pattern PATH_PARAM = Pattern.compile("\\{([^}]+)}");
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private RestHttpExecutor() {}

    public static String execute(RestEndpoint endpoint, RestOperation operation, Map<String, Object> args, int timeoutMs)
            throws Exception {
        return execute(null, endpoint, operation, args, timeoutMs);
    }

    public static String execute(RestPartition partition, RestEndpoint endpoint, RestOperation operation,
                                 Map<String, Object> args, int timeoutMs) throws Exception {
        SessionRestAuthContext sessionAuth = SessionRestAuthGate.currentContext();
        if (sessionAuth == null || !sessionAuth.hasBearerToken()) {
            throw new IllegalStateException("会话未登录，无法调用 REST 接口");
        }

        RestRequestBuilder.RequestParts parts = RestRequestBuilder.build(operation, args);
        String method = operation.method() == null ? "GET" : operation.method().toUpperCase();
        boolean bodyMethod = !("GET".equals(method) || "DELETE".equals(method) || "HEAD".equals(method));
        String bodyJson = RestAuthBodyEnricher.enrich(parts.bodyJson(), bodyMethod, parts.path(), sessionAuth);
        boolean hasBody = bodyJson != null && !bodyJson.isBlank();

        String uriString = resolveUriString(partition, endpoint, sessionAuth, parts);

        HttpRequest request = buildRequest(uriString, method, bodyJson, hasBody,
                resolveHeaders(parts.headers(), sessionAuth), timeoutMs);
        logRequest(method, request, hasBody, bodyJson);
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        int code = response.statusCode();
        if (code == 401 && SessionRestAuthService.INSTANCE != null) {
            String sessionId = com.winning.ihs.agentrt.base.server.RequestCtx.currentSessionId();
            log.warn("Rest HTTP 401 from {}, refreshing session token and retry once", request.uri());
            sessionAuth = SessionRestAuthService.INSTANCE.ensureFresh(sessionId);
            request = buildRequest(uriString, method, bodyJson, hasBody,
                    resolveHeaders(parts.headers(), sessionAuth), timeoutMs);
            logRequest(method, request, hasBody, bodyJson);
            response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            code = response.statusCode();
            if (code == 401) {
                String body = response.body();
                return "HTTP 401 (token refreshed but still rejected) from " + request.uri()
                        + ": " + truncate(body, 2000);
            }
        }
        String body = response.body();
        if (code >= 400) {
            return "HTTP " + code + " error from " + request.uri() + ": "
                    + truncate(body, 2000);
        }
        return truncate(body, 500_000);
    }

    private static String resolveUriString(RestPartition partition, RestEndpoint endpoint,
                                           SessionRestAuthContext sessionAuth,
                                           RestRequestBuilder.RequestParts parts) {
        if (partition != null && partition.hasGatewayPrefix() && sessionAuth != null) {
            String url = RestGatewayUrlBuilder.buildForPartition(
                    sessionAuth.getLoginUrl(), partition, parts.path());
            return RestRequestBuilder.appendQueryString(url, parts.query());
        }
        if (endpoint == null || !endpoint.isValid()) {
            throw new IllegalStateException("Partition endpoint not configured");
        }
        String baseUrl = RestGatewayResolver.resolveBaseUrl(
                        AgentRTProp.INSTANCE.getRest().getGatewayBaseUrl(), parts.path())
                .orElse(endpoint.baseUrl());
        return RestRequestBuilder.appendQueryString(baseUrl + parts.path(), parts.query());
    }

    private static HttpRequest buildRequest(String uriString, String method, String bodyJson, boolean hasBody,
                                            Map<String, String> mergedHeaders, int timeoutMs) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(uriString))
                .timeout(Duration.ofMillis(Math.max(timeoutMs, 1000)))
                .header("Accept", "application/json");
        for (Map.Entry<String, String> header : mergedHeaders.entrySet()) {
            builder.header(header.getKey(), header.getValue());
        }
        if (hasBody) {
            builder.header("Content-Type", "application/json");
            return builder.method(method, HttpRequest.BodyPublishers.ofString(bodyJson)).build();
        }
        if ("GET".equals(method) || "DELETE".equals(method) || "HEAD".equals(method)) {
            return builder.method(method, HttpRequest.BodyPublishers.noBody()).build();
        }
        builder.header("Content-Type", "application/json");
        return builder.method(method, HttpRequest.BodyPublishers.noBody()).build();
    }

    private static void logRequest(String method, HttpRequest request, boolean hasBody, String bodyJson) {
        log.info("Rest HTTP {} {} auth={} bodyBytes={}",
                method, request.uri(), request.headers().firstValue("Authorization").isPresent(),
                hasBody && bodyJson != null ? bodyJson.length() : 0);
    }

    static Map<String, String> resolveHeaders(Map<String, String> requestHeaders) {
        return resolveHeaders(requestHeaders, SessionRestAuthGate.currentContext());
    }

    static Map<String, String> resolveHeaders(Map<String, String> requestHeaders, SessionRestAuthContext sessionAuth) {
        Map<String, String> defaults = defaultHeadersFromConfig();
        String authorization = sessionAuth != null && sessionAuth.hasBearerToken()
                ? sessionAuth.getBearerToken()
                : null;
        if (authorization == null && RestAuthProvider.INSTANCE != null) {
            RestAuthProvider.INSTANCE.ensureFresh();
            authorization = RestAuthProvider.INSTANCE.authorizationHeader();
        }
        return RestAuthProvider.mergeHeaders(defaults, authorization, requestHeaders);
    }

    private static Map<String, String> defaultHeadersFromConfig() {
        RestAuthProvider provider = RestAuthProvider.INSTANCE;
        if (provider == null) {
            return Map.of();
        }
        return provider.defaultHeaders();
    }

    static String substitutePath(String path, Map<String, Object> args) {
        if (path == null || path.isBlank()) {
            return "/";
        }
        Matcher m = PATH_PARAM.matcher(path);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String key = m.group(1);
            Object val = args.get(key);
            m.appendReplacement(sb, val != null ? Matcher.quoteReplacement(String.valueOf(val)) : "");
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "\n...[truncated]";
    }
}
