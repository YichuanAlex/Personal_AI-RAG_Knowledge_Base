package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestAuthConfig;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 为 REST 请求体自动注入租户上下文 — 对齐 MDT CommonTool 的 hospitalSOID/soid */
public final class RestAuthBodyEnricher {

    private static final ObjectMapper JSON = new ObjectMapper();

    private RestAuthBodyEnricher() {}

    public static String enrich(String bodyJson, boolean bodyMethod, String path) throws Exception {
        return enrich(bodyJson, bodyMethod, path, null);
    }

    public static String enrich(String bodyJson, boolean bodyMethod, String path,
                                SessionRestAuthContext sessionAuth) throws Exception {
        if (!bodyMethod) {
            return bodyJson;
        }
        RestAuthConfig auth;
        if (sessionAuth != null && sessionAuth.hasBearerToken()) {
            auth = sessionAuth.toRestAuthConfig();
        } else {
            auth = AgentRTProp.INSTANCE.getRest().getAuth();
            if (!auth.isEnabled()) {
                return bodyJson;
            }
        }
        Map<String, Object> body = parseBody(bodyJson);
        putIfAbsent(body, "hospitalSOID", auth.getHospitalSoid());
        putIfAbsent(body, "hospitalAreaId", auth.getHospitalAreaId());
        putIfAbsent(body, "currentOrgId", auth.getCurrentOrgId());
        if (auth.getHospitalSoid() != null && !auth.getHospitalSoid().isBlank() && !body.containsKey("soid")) {
            body.put("soid", List.of(auth.getHospitalSoid()));
        }
        if (body.containsKey("inputDTO") && body.get("inputDTO") instanceof Map<?, ?> input) {
            @SuppressWarnings("unchecked")
            Map<String, Object> dto = new LinkedHashMap<>((Map<String, Object>) input);
            putIfAbsent(dto, "hospitalSOID", auth.getHospitalSoid());
            putIfAbsent(dto, "hospitalAreaId", auth.getHospitalAreaId());
            body.put("inputDTO", dto);
        }
        return JSON.writeValueAsString(body);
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
}