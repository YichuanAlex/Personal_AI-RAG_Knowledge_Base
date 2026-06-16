package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestParameter;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 从 RestOperation 生成 rest_help 文本 */
public final class RestOperationHelp {

    private RestOperationHelp() {}

    public static Map<String, Object> buildHelp(RestOperation op, RestPartition partition) {
        Map<String, Object> help = new LinkedHashMap<>();
        help.put("tool_key", op.effectiveToolKey());
        help.put("partition", op.partitionCode());
        help.put("group", op.swaggerGroup());
        help.put("operationId", op.operationId());
        help.put("method", op.method());
        help.put("path", op.path());
        if (partition != null && partition.hasEndpoint()) {
            help.put("baseUrl", partition.endpoint().baseUrl());
            help.put("fullUrl", partition.endpoint().baseUrl() + op.path());
        }
        help.put("summary", op.summary());
        help.put("description", op.description());
        help.put("tags", op.tags());

        List<String> pathParams = extractPathParams(op.path());
        if (!pathParams.isEmpty()) {
            help.put("pathParams", pathParams);
        }

        ParamGroups groups = groupParameters(op);
        if (!groups.headerParams().isEmpty()) {
            help.put("headerParams", groups.headerParams());
        }
        if (!groups.queryParams().isEmpty()) {
            help.put("queryParams", groups.queryParams());
        }
        if (groups.bodyParam() != null) {
            help.put("bodyParam", groups.bodyParam());
        }
        if (op.parameters() != null && !op.parameters().isEmpty()) {
            help.put("parameters", op.parameters());
        }
        help.put("inputSchema", RestSchemaBuilder.buildInputSchema(op));
        help.put("argumentsHint", argumentsHint(op, groups));
        help.put("exampleArguments", exampleArguments(op, groups));
        help.put("sourceUrl", op.sourceUrl());
        return help;
    }

    public static String formatText(RestOperation op, RestPartition partition) {
        Map<String, Object> help = buildHelp(op, partition);
        StringBuilder sb = new StringBuilder();
        sb.append("tool_key: ").append(help.get("tool_key")).append('\n');
        sb.append("method: ").append(help.get("method")).append('\n');
        sb.append("path: ").append(help.get("path")).append('\n');
        if (help.containsKey("fullUrl")) {
            sb.append("fullUrl: ").append(help.get("fullUrl")).append('\n');
        }
        if (help.get("summary") != null && !String.valueOf(help.get("summary")).isBlank()) {
            sb.append("summary: ").append(help.get("summary")).append('\n');
        }
        if (help.get("description") != null && !String.valueOf(help.get("description")).isBlank()) {
            sb.append("description: ").append(help.get("description")).append('\n');
        }
        if (help.containsKey("pathParams")) {
            sb.append("pathParams: ").append(help.get("pathParams")).append('\n');
        }
        if (help.containsKey("headerParams")) {
            sb.append("headerParams: ").append(help.get("headerParams")).append('\n');
        }
        if (help.containsKey("bodyParam")) {
            sb.append("bodyParam: ").append(help.get("bodyParam")).append('\n');
        }
        sb.append("argumentsHint: ").append(help.get("argumentsHint")).append('\n');
        if (help.containsKey("exampleArguments")) {
            sb.append("exampleArguments: ").append(help.get("exampleArguments")).append('\n');
        }
        return sb.toString();
    }

    private record ParamGroups(List<String> headerParams, List<String> queryParams, String bodyParam) {}

    private static ParamGroups groupParameters(RestOperation op) {
        List<String> headers = new ArrayList<>();
        List<String> queries = new ArrayList<>();
        String body = null;
        if (op.parameters() != null) {
            for (RestParameter p : op.parameters()) {
                if (p.name() == null || p.name().isBlank()) {
                    continue;
                }
                switch (p.in() == null ? "" : p.in()) {
                    case "header" -> headers.add(p.name());
                    case "query" -> queries.add(p.name());
                    case "body" -> body = p.name();
                    default -> { }
                }
            }
        }
        return new ParamGroups(List.copyOf(headers), List.copyOf(queries), body);
    }

    private static List<String> extractPathParams(String path) {
        return RestRequestBuilder.extractPathParams(path);
    }

    private static String argumentsHint(RestOperation op, ParamGroups groups) {
        String method = op.method() == null ? "GET" : op.method().toUpperCase();
        List<String> pathParams = extractPathParams(op.path());
        StringBuilder sb = new StringBuilder("JSON object. ");
        if (!pathParams.isEmpty()) {
            sb.append("Path keys ").append(pathParams).append(" replace {name} in URL. ");
        }
        if (!groups.headerParams().isEmpty()) {
            sb.append("Header keys ").append(groups.headerParams())
                    .append(" become HTTP headers (optional). ");
        }
        if (!groups.queryParams().isEmpty()) {
            sb.append("Query keys ").append(groups.queryParams()).append(" go to URL query string. ");
        }
        if (groups.bodyParam() != null) {
            sb.append("Body key \"").append(groups.bodyParam())
                    .append("\" (or \"body\") is sent as JSON request body. ");
            if (op.requestBody() != null && !op.requestBody().tenancyFields().isEmpty()) {
                sb.append("Auto-injected tenancy fields (session rest-context): ")
                        .append(op.requestBody().tenancyFields()).append(". ");
            }
        } else if ("GET".equals(method) || "DELETE".equals(method) || "HEAD".equals(method)) {
            sb.append("Unclassified keys become query string parameters. ");
        } else {
            sb.append("Remaining keys are sent as JSON request body. ");
        }
        return sb.toString().trim();
    }

    private static Map<String, Object> exampleArguments(RestOperation op, ParamGroups groups) {
        Map<String, Object> example = new LinkedHashMap<>();
        for (String pathParam : extractPathParams(op.path())) {
            example.put(pathParam, "value");
        }
        if (!groups.headerParams().isEmpty()) {
            example.put(groups.headerParams().get(0), "default");
        }
        for (String queryParam : groups.queryParams()) {
            example.put(queryParam, "value");
        }
        Map<String, Object> bodyExample = RestSchemaSupport.exampleBody(op);
        if (!bodyExample.isEmpty()) {
            example.putAll(bodyExample);
        } else if (groups.bodyParam() != null) {
            example.put(groups.bodyParam(), Map.of());
        } else if (!"GET".equalsIgnoreCase(op.method()) && !"DELETE".equalsIgnoreCase(op.method())) {
            example.put("body", Map.of());
        }
        return example;
    }
}
