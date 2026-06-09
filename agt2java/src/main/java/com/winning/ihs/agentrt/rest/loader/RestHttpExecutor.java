package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestEndpoint;
import com.winning.ihs.agentrt.rest.model.RestOperation;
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

/** 经 partition endpoint 执行 HTTP 调用 */
public final class RestHttpExecutor {

    private static final Logger log = LoggerFactory.getLogger(RestHttpExecutor.class);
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
        RestRequestBuilder.RequestParts parts = RestRequestBuilder.build(operation, args);
        String method = operation.method() == null ? "GET" : operation.method().toUpperCase();
        String uriString = RestRequestBuilder.appendQueryString(endpoint.baseUrl() + parts.path(), parts.query());

        Map<String, String> mergedHeaders = resolveHeaders(parts.headers());
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(uriString))
                .timeout(Duration.ofMillis(Math.max(timeoutMs, 1000)))
                .header("Accept", "application/json");
        for (Map.Entry<String, String> header : mergedHeaders.entrySet()) {
            builder.header(header.getKey(), header.getValue());
        }

        HttpRequest request;
        if (parts.hasBody()) {
            builder.header("Content-Type", "application/json");
            request = builder.method(method, HttpRequest.BodyPublishers.ofString(parts.bodyJson())).build();
        } else if ("GET".equals(method) || "DELETE".equals(method) || "HEAD".equals(method)) {
            request = builder.method(method, HttpRequest.BodyPublishers.noBody()).build();
        } else {
            builder.header("Content-Type", "application/json");
            request = builder.method(method, HttpRequest.BodyPublishers.noBody()).build();
        }

        log.info("Rest HTTP {} {} headers={} auth={} bodyBytes={}",
                method, request.uri(), mergedHeaders.keySet(),
                mergedHeaders.containsKey("Authorization"),
                parts.hasBody() ? parts.bodyJson().length() : 0);
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        int code = response.statusCode();
        String body = response.body();
        if (code >= 400) {
            return "HTTP " + code + " error from " + request.uri() + ": "
                    + truncate(body, 2000);
        }
        return truncate(body, 500_000);
    }

    static Map<String, String> resolveHeaders(Map<String, String> requestHeaders) {
        RestAuthProvider provider = RestAuthProvider.INSTANCE;
        if (provider == null) {
            return requestHeaders == null ? Map.of() : Map.copyOf(requestHeaders);
        }
        provider.ensureFresh();
        return RestAuthProvider.mergeHeaders(
                provider.defaultHeaders(),
                provider.authorizationHeader(),
                requestHeaders);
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
