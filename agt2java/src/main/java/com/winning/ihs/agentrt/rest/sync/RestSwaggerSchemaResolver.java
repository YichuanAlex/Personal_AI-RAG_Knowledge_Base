package com.winning.ihs.agentrt.rest.sync;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Swagger/OpenAPI schema 解析 — 展开 $ref、提取 body properties 与 tenancy 字段 */
public final class RestSwaggerSchemaResolver {

    private static final int MAX_REF_DEPTH = 6;
    private static final Pattern TENANCY_FIELD = Pattern.compile(
            "(?i)(hospitalSOID|hospitalAreaId|currentOrgId|soid|orgId|tenantId|hospital_soid)");

    private RestSwaggerSchemaResolver() {}

    @SuppressWarnings("unchecked")
    public static Map<String, Object> resolveBodyParam(Map<String, Object> param, Map<String, Object> swaggerDoc) {
        if (param == null || !"body".equals(param.get("in"))) {
            return Map.of();
        }
        Map<String, Object> schema = schemaOf(param);
        if (schema.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> resolved = resolveSchema(schema, definitions(swaggerDoc), 0);
        Map<String, Object> properties = propertiesOf(resolved);
        List<String> required = requiredOf(resolved);
        List<String> tenancy = detectTenancyFields(properties);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", param.get("name"));
        Object ref = schema.get("$ref");
        if (ref != null) {
            out.put("schemaRef", String.valueOf(ref));
        }
        if (!properties.isEmpty()) {
            out.put("properties", compactProperties(properties));
        }
        if (!required.isEmpty()) {
            out.put("required", required);
        }
        if (!tenancy.isEmpty()) {
            out.put("tenancyFields", tenancy);
        }
        Object example = resolved.get("example");
        if (example == null) {
            example = param.get("example");
        }
        if (example instanceof Map<?, ?> exMap) {
            out.put("example", new LinkedHashMap<>((Map<String, Object>) exMap));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> definitions(Map<String, Object> doc) {
        Object defs = doc.get("definitions");
        if (defs instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        Object components = doc.get("components");
        if (components instanceof Map<?, ?> comp && comp.get("schemas") instanceof Map<?, ?> schemas) {
            return (Map<String, Object>) schemas;
        }
        return Map.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> schemaOf(Map<String, Object> param) {
        if (param.get("schema") instanceof Map<?, ?> schema) {
            return (Map<String, Object>) schema;
        }
        return Map.of();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> resolveSchema(Map<String, Object> schema,
                                               Map<String, Object> definitions,
                                               int depth) {
        if (schema == null || schema.isEmpty()) {
            return Map.of();
        }
        Object ref = schema.get("$ref");
        if (ref != null && depth < MAX_REF_DEPTH) {
            String refName = refName(String.valueOf(ref));
            if (refName != null && definitions.get(refName) instanceof Map<?, ?> target) {
                Map<String, Object> merged = new LinkedHashMap<>((Map<String, Object>) target);
                if (schema.get("description") != null) {
                    merged.putIfAbsent("description", schema.get("description"));
                }
                return resolveSchema(merged, definitions, depth + 1);
            }
        }
        return schema;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> propertiesOf(Map<String, Object> schema) {
        if (!(schema.get("properties") instanceof Map<?, ?> props)) {
            return Map.of();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : props.entrySet()) {
            String name = String.valueOf(e.getKey());
            if (!(e.getValue() instanceof Map<?, ?> raw)) {
                continue;
            }
            Map<String, Object> prop = compactProperty(name, (Map<String, Object>) raw, definitionsOf(schema));
            out.put(name, prop);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> definitionsOf(Map<String, Object> schema) {
        Object defs = schema.get("_definitions");
        if (defs instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        return Map.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> compactProperty(String name,
                                                       Map<String, Object> raw,
                                                       Map<String, Object> definitions) {
        Map<String, Object> resolved = resolveSchema(raw, definitions, 0);
        Map<String, Object> out = new LinkedHashMap<>();
        Object type = resolved.get("type");
        if (type == null && resolved.get("$ref") != null) {
            type = "object";
        }
        if (type != null) {
            out.put("type", String.valueOf(type));
        }
        if (resolved.get("format") != null) {
            out.put("format", resolved.get("format"));
        }
        if (resolved.get("description") != null) {
            String desc = String.valueOf(resolved.get("description"));
            out.put("description", desc.length() > 160 ? desc.substring(0, 160) : desc);
        }
        if ("array".equals(type) && resolved.get("items") instanceof Map<?, ?> items) {
            Map<String, Object> itemSchema = resolveSchema((Map<String, Object>) items, definitions, 0);
            if (itemSchema.get("type") != null) {
                out.put("items", Map.of("type", itemSchema.get("type")));
            }
        }
        if ("object".equals(type) && resolved.get("properties") instanceof Map<?, ?> nested) {
            Map<String, Object> nestedProps = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : nested.entrySet()) {
                if (e.getValue() instanceof Map<?, ?> child) {
                    nestedProps.put(String.valueOf(e.getKey()),
                            compactProperty(String.valueOf(e.getKey()), (Map<String, Object>) child, definitions));
                }
            }
            if (!nestedProps.isEmpty()) {
                out.put("properties", nestedProps);
            }
        }
        if (out.isEmpty()) {
            out.put("type", "string");
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> compactProperties(Map<String, Object> properties) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : properties.entrySet()) {
            if (e.getValue() instanceof Map<?, ?> m) {
                out.put(e.getKey(), m);
            }
        }
        return out;
    }

    private static List<String> requiredOf(Map<String, Object> schema) {
        Object req = schema.get("required");
        if (!(req instanceof List<?> list)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object o : list) {
            if (o != null) {
                out.add(String.valueOf(o));
            }
        }
        return List.copyOf(out);
    }

    static List<String> detectTenancyFields(Map<String, Object> properties) {
        List<String> out = new ArrayList<>();
        for (String name : properties.keySet()) {
            if (TENANCY_FIELD.matcher(name).find()) {
                out.add(name);
            }
        }
        return List.copyOf(out);
    }

    static String refName(String ref) {
        if (ref == null || ref.isBlank()) {
            return null;
        }
        int idx = ref.lastIndexOf('/');
        return idx >= 0 ? ref.substring(idx + 1) : ref;
    }

    /** operation 指纹 — 用于 canonical key 去重 */
    public static String operationFingerprint(String method, String path, String operationId) {
        String baseId = normalizeOperationId(operationId);
        return (method == null ? "GET" : method.toUpperCase(Locale.ROOT)) + "|"
                + (path == null ? "/" : path) + "|"
                + baseId;
    }

    public static String normalizeOperationId(String operationId) {
        if (operationId == null || operationId.isBlank()) {
            return "";
        }
        String id = operationId.trim();
        if (id.endsWith("_1") || id.endsWith("_2") || id.endsWith("_3") || id.endsWith("_4") || id.endsWith("_5")) {
            int last = id.lastIndexOf('_');
            if (last > 0 && id.substring(last + 1).chars().allMatch(Character::isDigit)) {
                return id.substring(0, last);
            }
        }
        return id;
    }
}
