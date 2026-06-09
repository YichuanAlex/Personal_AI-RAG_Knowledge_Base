package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestParameter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 按 Swagger parameters[].in 将 LLM arguments 分流到 path / query / header / body */
public final class RestRequestBuilder {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern PATH_PARAM = Pattern.compile("\\{([^}]+)}");

    private RestRequestBuilder() {}

    public record RequestParts(
            String path,
            Map<String, String> headers,
            Map<String, Object> query,
            String bodyJson,
            boolean hasBody) {}

    public static RequestParts build(RestOperation operation, Map<String, Object> args) throws Exception {
        Map<String, Object> safeArgs = args != null ? new LinkedHashMap<>(args) : new LinkedHashMap<>();
        String rawPath = operation.path() == null || operation.path().isBlank() ? "/" : operation.path();
        String method = operation.method() == null ? "GET" : operation.method().toUpperCase();
        boolean bodyMethod = !("GET".equals(method) || "DELETE".equals(method) || "HEAD".equals(method));

        Set<String> headerNames = new LinkedHashSet<>();
        Set<String> queryNames = new LinkedHashSet<>();
        List<String> bodyParamNames = new ArrayList<>();
        if (operation.parameters() != null) {
            for (RestParameter p : operation.parameters()) {
                if (p.name() == null || p.name().isBlank()) {
                    continue;
                }
                switch (p.in() == null ? "" : p.in()) {
                    case "header" -> headerNames.add(p.name());
                    case "query" -> queryNames.add(p.name());
                    case "body" -> bodyParamNames.add(p.name());
                    default -> { }
                }
            }
        }

        Set<String> pathNames = new LinkedHashSet<>(extractPathParams(rawPath));
        Map<String, String> headers = new LinkedHashMap<>();
        Map<String, Object> query = new LinkedHashMap<>();
        Map<String, Object> unclassified = new LinkedHashMap<>();
        Object bodyContent = null;

        for (Map.Entry<String, Object> entry : safeArgs.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (pathNames.contains(key)) {
                continue;
            }
            if (headerNames.contains(key)) {
                headers.put(key, stringifyHeader(value));
            } else if (queryNames.contains(key)) {
                query.put(key, value);
            } else if (bodyParamNames.contains(key)) {
                bodyContent = value;
            } else if ("body".equals(key) && bodyMethod && !bodyParamNames.isEmpty()) {
                bodyContent = value;
            } else {
                unclassified.put(key, value);
            }
        }

        if (bodyMethod) {
            bodyContent = resolveBody(bodyContent, bodyParamNames, unclassified);
        } else {
            query.putAll(unclassified);
        }

        String path = RestHttpExecutor.substitutePath(rawPath, safeArgs);
        String bodyJson = serializeBody(bodyContent, bodyMethod);
        return new RequestParts(path, Map.copyOf(headers), Map.copyOf(query), bodyJson, bodyJson != null);
    }

    private static Object resolveBody(Object bodyContent, List<String> bodyParamNames,
                                      Map<String, Object> unclassified) {
        if (bodyContent != null) {
            return bodyContent;
        }
        if (bodyParamNames.isEmpty()) {
            return unclassified.isEmpty() ? null : unclassified;
        }
        if (bodyParamNames.size() == 1) {
            String bodyName = bodyParamNames.get(0);
            if (unclassified.size() == 1 && unclassified.containsKey(bodyName)) {
                return unclassified.get(bodyName);
            }
            if (!unclassified.isEmpty()) {
                return unclassified;
            }
            return null;
        }
        Map<String, Object> multi = new LinkedHashMap<>();
        for (String name : bodyParamNames) {
            if (unclassified.containsKey(name)) {
                multi.put(name, unclassified.remove(name));
            }
        }
        if (!unclassified.isEmpty()) {
            multi.putAll(unclassified);
        }
        return multi.isEmpty() ? null : multi;
    }

    private static String serializeBody(Object bodyContent, boolean bodyMethod) throws Exception {
        if (!bodyMethod || bodyContent == null) {
            return null;
        }
        if (bodyContent instanceof String s) {
            return s;
        }
        return JSON.writeValueAsString(bodyContent);
    }

    private static String stringifyHeader(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    static List<String> extractPathParams(String path) {
        if (path == null || path.isBlank()) {
            return List.of();
        }
        List<String> params = new ArrayList<>();
        Matcher matcher = PATH_PARAM.matcher(path);
        while (matcher.find()) {
            params.add(matcher.group(1));
        }
        return List.copyOf(params);
    }

    static String appendQueryString(String baseUri, Map<String, Object> query) {
        if (query == null || query.isEmpty()) {
            return baseUri;
        }
        StringBuilder qs = new StringBuilder();
        for (Map.Entry<String, Object> entry : query.entrySet()) {
            if (qs.length() > 0) {
                qs.append('&');
            }
            qs.append(encode(entry.getKey())).append('=').append(encode(String.valueOf(entry.getValue())));
        }
        return baseUri + (baseUri.contains("?") ? "&" : "?") + qs;
    }

    private static String encode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }
}
