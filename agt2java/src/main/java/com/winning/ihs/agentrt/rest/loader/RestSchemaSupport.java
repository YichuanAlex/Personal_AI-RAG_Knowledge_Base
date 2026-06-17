package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestRequestBody;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** REST 请求体 schema 辅助 — help 示例生成与 tenancy 注入 */
public final class RestSchemaSupport {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> DEFAULT_TENANCY = List.of(
            "hospitalSOID", "hospitalAreaId", "currentOrgId", "soid");

    private RestSchemaSupport() {}

    public static List<String> tenancyFields(RestOperation op) {
        RestRequestBody body = op.requestBody();
        if (body != null && !body.tenancyFields().isEmpty()) {
            return body.tenancyFields();
        }
        return DEFAULT_TENANCY;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> exampleBody(RestOperation op) {
        RestRequestBody body = op.requestBody();
        if (body == null) {
            return Map.of();
        }
        if (!body.example().isEmpty()) {
            return new LinkedHashMap<>(body.example());
        }
        Map<String, Object> dto = new LinkedHashMap<>();
        if (body.hasProperties()) {
            for (Map.Entry<String, Object> e : body.properties().entrySet()) {
                dto.put(e.getKey(), exampleForProperty(e.getKey(), e.getValue(), body.required()));
            }
        }
        if (dto.isEmpty()) {
            return Map.of();
        }
        if (body.name() != null && !body.name().isBlank()) {
            return Map.of(body.name(), dto);
        }
        return dto;
    }

    @SuppressWarnings("unchecked")
    private static Object exampleForProperty(String name, Object schemaRaw, List<String> required) {
        if (!(schemaRaw instanceof Map<?, ?> schema)) {
            return "value";
        }
        String type = schema.get("type") != null ? String.valueOf(schema.get("type")) : "string";
        if (isTenancyField(name)) {
            return "<auto-from-rest-context>";
        }
        return switch (type) {
            case "integer", "int", "long" -> name.toLowerCase().contains("page") && name.toLowerCase().contains("size")
                    ? 10
                    : name.toLowerCase().contains("page") ? 1 : 0;
            case "number", "float", "double" -> 0;
            case "boolean" -> false;
            case "array" -> List.of();
            case "object" -> {
                if (schema.get("properties") instanceof Map<?, ?> nested) {
                    Map<String, Object> child = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> e : nested.entrySet()) {
                        child.put(String.valueOf(e.getKey()),
                                exampleForProperty(String.valueOf(e.getKey()), e.getValue(), required));
                    }
                    yield child;
                }
                yield Map.of();
            }
            default -> required != null && required.contains(name) ? "value" : "";
        };
    }

    public static boolean isTenancyField(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase();
        return lower.contains("soid") || lower.contains("orgid") || lower.contains("tenant");
    }

    public static String enrichBodyJson(String bodyJson, boolean bodyMethod,
                                        RestOperation operation, SessionRestAuthContext sessionAuth) throws Exception {
        if (!bodyMethod) {
            return bodyJson;
        }
        RestAuthConfig auth;
        if (sessionAuth != null && sessionAuth.hasBearerToken()) {
            auth = sessionAuth.toRestAuthConfig();
        } else {
            auth = com.winning.ihs.agentrt.core.config.AgentRTProp.INSTANCE.getRest().getAuth();
            if (!auth.isEnabled()) {
                return bodyJson;
            }
        }
        List<String> tenancy = operation != null ? tenancyFields(operation) : DEFAULT_TENANCY;
        Map<String, Object> body = parseBody(bodyJson);
        injectTenancy(body, auth, tenancy);
        return JSON.writeValueAsString(body);
    }

    @SuppressWarnings("unchecked")
    private static void injectTenancy(Map<String, Object> body, RestAuthConfig auth, List<String> tenancyFields) {
        injectTenancyValues(body, auth, tenancyFields);
        for (Map.Entry<String, Object> entry : new ArrayList<>(body.entrySet())) {
            if (entry.getValue() instanceof Map<?, ?> nested) {
                Map<String, Object> mutable = new LinkedHashMap<>((Map<String, Object>) nested);
                injectTenancy(mutable, auth, tenancyFields);
                body.put(entry.getKey(), mutable);
            }
        }
    }

    private static void injectTenancyValues(Map<String, Object> target, RestAuthConfig auth, List<String> tenancyFields) {
        putIfAbsent(target, "hospitalSOID", auth.getHospitalSoid());
        putIfAbsent(target, "hospitalAreaId", auth.getHospitalAreaId());
        putIfAbsent(target, "currentOrgId", auth.getCurrentOrgId());
        if (auth.getHospitalSoid() != null && !auth.getHospitalSoid().isBlank() && !target.containsKey("soid")) {
            target.put("soid", List.of(auth.getHospitalSoid()));
        }
        for (String field : tenancyFields) {
            if ("hospitalSOID".equalsIgnoreCase(field)) {
                putIfAbsent(target, field, auth.getHospitalSoid());
            } else if ("hospitalAreaId".equalsIgnoreCase(field)) {
                putIfAbsent(target, field, auth.getHospitalAreaId());
            } else if ("currentOrgId".equalsIgnoreCase(field)) {
                putIfAbsent(target, field, auth.getCurrentOrgId());
            }
        }
    }

    private static Map<String, Object> parseBody(String bodyJson) throws Exception {
        if (bodyJson == null || bodyJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        return JSON.readValue(bodyJson, new TypeReference<LinkedHashMap<String, Object>>() {});
    }

    private static void putIfAbsent(Map<String, Object> body, String key, String value) {
        if (value != null && !value.isBlank() && !body.containsKey(key)) {
            body.put(key, value);
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> mergeBodySchemaIntoProperties(Map<String, Object> properties,
                                                                    RestRequestBody body) {
        if (body == null || !body.hasProperties()) {
            return properties;
        }
        Map<String, Object> merged = new LinkedHashMap<>(properties);
        Map<String, Object> bodyProp = new LinkedHashMap<>();
        bodyProp.put("type", "object");
        bodyProp.put("in", "body");
        bodyProp.put("description", body.name());
        bodyProp.put("properties", body.properties());
        if (!body.required().isEmpty()) {
            bodyProp.put("required", body.required());
        }
        if (!body.tenancyFields().isEmpty()) {
            bodyProp.put("tenancyFields", body.tenancyFields());
            bodyProp.put("autoInject", body.tenancyFields());
        }
        merged.put(body.name(), bodyProp);
        return merged;
    }

    public static boolean looksLikeEmptySuccess(String jsonBody) {
        if (jsonBody == null || jsonBody.isBlank()) {
            return false;
        }
        try {
            JsonNode root = JSON.readTree(jsonBody);
            if (!root.path("success").asBoolean(false)) {
                return false;
            }
            JsonNode data = root.get("data");
            return data != null && data.isArray() && data.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }
}
