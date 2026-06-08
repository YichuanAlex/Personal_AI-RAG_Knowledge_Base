package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rest.model.RestEndpoint;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 经 partition endpoint 执行 HTTP 调用 */
public final class RestHttpExecutor {

    private static final Logger log = LoggerFactory.getLogger(RestHttpExecutor.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern PATH_PARAM = Pattern.compile("\\{([^}]+)}");
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private RestHttpExecutor() {}

    public static String execute(RestEndpoint endpoint, RestOperation operation, Map<String, Object> args, int timeoutMs)
            throws Exception {
        if (endpoint == null || !endpoint.isValid()) {
            throw new IllegalStateException("Partition endpoint not configured");
        }
        Map<String, Object> safeArgs = args != null ? args : Map.of();
        String path = substitutePath(operation.path(), safeArgs);
        URI uri = URI.create(endpoint.baseUrl() + path);
        String method = operation.method() == null ? "GET" : operation.method().toUpperCase();

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(Math.max(timeoutMs, 1000)))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json");

        HttpRequest request;
        if ("GET".equals(method) || "DELETE".equals(method)) {
            URI withQuery = appendQuery(uri, safeArgs, operation.path());
            builder.uri(withQuery);
            request = builder.method(method, HttpRequest.BodyPublishers.noBody()).build();
        } else {
            String body = JSON.writeValueAsString(safeArgs);
            request = builder.method(method, HttpRequest.BodyPublishers.ofString(body)).build();
        }

        log.info("Rest HTTP {} {}", method, request.uri());
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        int code = response.statusCode();
        String body = response.body();
        if (code >= 400) {
            return "HTTP " + code + " error from " + request.uri() + ": "
                    + truncate(body, 2000);
        }
        return truncate(body, 500_000);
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

    private static URI appendQuery(URI base, Map<String, Object> args, String rawPath) {
        Map<String, Object> queryArgs = new LinkedHashMap<>(args);
        Matcher m = PATH_PARAM.matcher(rawPath == null ? "" : rawPath);
        while (m.find()) {
            queryArgs.remove(m.group(1));
        }
        if (queryArgs.isEmpty()) {
            return base;
        }
        StringBuilder qs = new StringBuilder();
        for (Map.Entry<String, Object> e : queryArgs.entrySet()) {
            if (qs.length() > 0) {
                qs.append('&');
            }
            qs.append(encode(e.getKey())).append('=').append(encode(String.valueOf(e.getValue())));
        }
        String uri = base.toString();
        return URI.create(uri + (uri.contains("?") ? "&" : "?") + qs);
    }

    private static String encode(String s) {
        return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "\n...[truncated]";
    }
}
