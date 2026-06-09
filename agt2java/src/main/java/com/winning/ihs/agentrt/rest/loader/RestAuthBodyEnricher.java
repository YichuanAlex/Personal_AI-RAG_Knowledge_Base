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
        if (!bodyMethod) {
            return bodyJson;
        }
        RestAuthConfig auth = AgentRTProp.INSTANCE.getRest().getAuth();
        if (!auth.isEnabled()) {
            return bodyJson;
        }
        Map<String, Object> body = parseBody(bodyJson);
        applyMdtDefaults(body, path);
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

    /** 对齐 MDT CommonTool 的默认请求体字段 */
    private static void applyMdtDefaults(Map<String, Object> body, String path) {
        if (path == null || path.isBlank()) {
            return;
        }
        if (path.contains("dept_list_by_schedule_empl_auth")) {
            putIfAbsent(body, "orgName", "");
            putIfAbsentObject(body, "pageNo", 0);
            putIfAbsentObject(body, "pageSize", 100);
            putIfAbsent(body, "pageTye", "P");
            putIfAbsent(body, "employeeId", "464950954484318209");
            if (!body.containsKey("encounterTypeList")) {
                body.put("encounterTypeList", List.of(138138, 138139, 399624566));
            }
            return;
        }
        if (path.contains("/app_encounter_mdm/employee/query/by_example")) {
            putIfAbsent(body, "keyword", "");
            putIfAbsentObject(body, "pageNo", 0);
            putIfAbsentObject(body, "pageSize", 300);
            putIfAbsent(body, "pageType", "P");
            putIfAbsent(body, "queryFlag", "1");
            putIfAbsent(body, "employeeStatus", "98360");
            if (!body.containsKey("employmentStatusList")) {
                body.put("employmentStatusList", List.of("152437"));
            }
            if (!body.containsKey("employmentTypeCodeList")) {
                body.put("employmentTypeCodeList", List.of(
                        "253530", "253531", "253532", "253533", "253534",
                        "253545", "399786181", "253535", "399695524", "399695525"));
            }
            if (!body.containsKey("bisDeptIdList")) {
                body.put("bisDeptIdList", List.of());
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

    private static void putIfAbsentObject(Map<String, Object> body, String key, Object value) {
        if (value != null && !body.containsKey(key)) {
            body.put(key, value);
        }
    }
}
