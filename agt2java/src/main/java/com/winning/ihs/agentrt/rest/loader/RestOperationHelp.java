package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从 RestOperation 生成 rest_help 文本（Catalog 暂无完整 parameters 时的轻量 schema） */
public final class RestOperationHelp {

    private static final Pattern PATH_PARAM = Pattern.compile("\\{([^}]+)}");

    private RestOperationHelp() {}

    public static Map<String, Object> buildHelp(RestOperation op, RestPartition partition) {
        Map<String, Object> help = new LinkedHashMap<>();
        help.put("tool_key", RestToolInfo.buildToolKey(op.partitionCode(), op.swaggerGroup(), op.operationId()));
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
        if (op.parameters() != null && !op.parameters().isEmpty()) {
            help.put("parameters", op.parameters());
        }
        help.put("inputSchema", RestSchemaBuilder.buildInputSchema(op));
        help.put("argumentsHint", argumentsHint(op));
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
        sb.append("argumentsHint: ").append(help.get("argumentsHint")).append('\n');
        return sb.toString();
    }

    private static List<String> extractPathParams(String path) {
        if (path == null || path.isBlank()) {
            return List.of();
        }
        List<String> params = new ArrayList<>();
        Matcher m = PATH_PARAM.matcher(path);
        while (m.find()) {
            params.add(m.group(1));
        }
        return List.copyOf(params);
    }

    private static String argumentsHint(RestOperation op) {
        String m = op.method() == null ? "GET" : op.method().toUpperCase();
        List<String> pathParams = extractPathParams(op.path());
        boolean hasBody = op.parameters() != null && op.parameters().stream().anyMatch(p -> "body".equals(p.in()));
        if ("GET".equals(m) || "DELETE".equals(m)) {
            if (pathParams.isEmpty()) {
                return "JSON object with query parameters as key-value pairs, e.g. {\"page\":1,\"size\":10}";
            }
            return "JSON object: path params " + pathParams + " substitute {name} in path; "
                    + "remaining keys become query string";
        }
        if (hasBody) {
            return "JSON object; use \"body\" key for request body if schema defines body param; "
                    + "path params " + pathParams + " substitute {name} in path";
        }
        return "JSON object sent as request body; path params " + pathParams + " substitute {name} in path";
    }
}
