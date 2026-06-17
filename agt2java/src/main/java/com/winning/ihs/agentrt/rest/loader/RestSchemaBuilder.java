package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestParameter;
import com.winning.ihs.agentrt.rest.model.RestRequestBody;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 从 RestOperation 参数构建 JSON Schema（供 rest_help / ToolCallback） */
public final class RestSchemaBuilder {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern PATH_PARAM = Pattern.compile("\\{([^}]+)}");

    private RestSchemaBuilder() {}

    public static Map<String, Object> buildInputSchema(RestOperation op) {
        Map<String, Object> properties = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();

        Matcher m = PATH_PARAM.matcher(op.path() == null ? "" : op.path());
        while (m.find()) {
            String name = m.group(1);
            properties.put(name, Map.of(
                    "type", "string",
                    "in", "path",
                    "description", "path parameter"));
            required.add(name);
        }

        if (op.parameters() != null) {
            for (RestParameter p : op.parameters()) {
                if (p.name() == null || p.name().isBlank()) {
                    continue;
                }
                if ("body".equals(p.in())) {
                    Map<String, Object> bodyProp = buildBodyProperty(op.requestBody(), p);
                    properties.put(p.name(), bodyProp);
                    if (p.required()) {
                        required.add(p.name());
                    }
                    continue;
                }
                if ("path".equals(p.in()) && properties.containsKey(p.name())) {
                    if (p.required()) {
                        required.add(p.name());
                    }
                    continue;
                }
                Map<String, Object> prop = new LinkedHashMap<>();
                prop.put("type", p.type() != null && !p.type().isBlank() ? p.type() : "string");
                if (p.in() != null) {
                    prop.put("in", p.in());
                }
                if (p.description() != null && !p.description().isBlank()) {
                    prop.put("description", p.description());
                } else if ("header".equals(p.in())) {
                    prop.put("description", "HTTP header " + p.name() + " (optional)");
                }
                properties.put(p.name(), prop);
                if (p.required()) {
                    required.add(p.name());
                }
            }
        }

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        if (!required.isEmpty()) {
            schema.put("required", List.copyOf(required));
        }
        return schema;
    }

    private static Map<String, Object> buildBodyProperty(RestRequestBody requestBody, RestParameter p) {
        Map<String, Object> bodyProp = new LinkedHashMap<>();
        bodyProp.put("type", p.type() != null && !p.type().isBlank() ? p.type() : "object");
        bodyProp.put("in", "body");
        bodyProp.put("description", bodyDescription(p));
        if (requestBody != null) {
            if (requestBody.schemaRef() != null) {
                bodyProp.put("schemaRef", requestBody.schemaRef());
            }
            if (requestBody.hasProperties()) {
                bodyProp.put("properties", requestBody.properties());
            }
            if (!requestBody.required().isEmpty()) {
                bodyProp.put("required", requestBody.required());
            }
            if (!requestBody.tenancyFields().isEmpty()) {
                bodyProp.put("autoInject", requestBody.tenancyFields());
            }
        }
        return bodyProp;
    }

    private static String bodyDescription(RestParameter p) {
        if (p.description() != null && !p.description().isBlank()) {
            return p.description() + " (request body; key may also be \"body\")";
        }
        return p.name() + " request body (key may also be \"body\")";
    }

    public static String buildInputSchemaJson(RestOperation op) {
        try {
            return JSON.writeValueAsString(buildInputSchema(op));
        } catch (Exception e) {
            return "{\"type\":\"object\",\"properties\":{}}";
        }
    }
}
