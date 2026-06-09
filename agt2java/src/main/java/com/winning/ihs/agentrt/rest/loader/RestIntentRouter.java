package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 将科室/医生等常见查询路由到 gateway-winex-base（避免直连分区 401） */
public final class RestIntentRouter {

    public static final String GATEWAY_PARTITION = "gateway-winex-base";
    public static final String GATEWAY_DEPT_TOOL_KEY =
            "gateway-winex-base__mdt-common__queryDeptListByScheduleEmplAuthUsingPOST";

    private RestIntentRouter() {}

    public static boolean isDeptListQuery(String query) {
        if (query == null || query.isBlank()) {
            return false;
        }
        String q = query.toLowerCase(Locale.ROOT);
        return q.contains("科室") || q.contains("部门")
                || q.contains("dept") || q.contains("department");
    }

    public static List<RestToolInfo> applySearchIntent(String query, List<RestToolInfo> hits) {
        if (hits == null || hits.isEmpty() || !isDeptListQuery(query)) {
            return hits == null ? List.of() : hits;
        }
        RestToolService svc = RestToolService.INSTANCE;
        if (svc == null) {
            return hits;
        }
        RestToolInfo gatewayDept = svc.findTool(GATEWAY_DEPT_TOOL_KEY).orElse(null);
        if (gatewayDept == null) {
            return hits;
        }
        Set<String> seen = new LinkedHashSet<>();
        List<RestToolInfo> out = new ArrayList<>();
        out.add(gatewayDept);
        seen.add(gatewayDept.toolKey());
        for (RestToolInfo hit : hits) {
            if (seen.add(hit.toolKey())) {
                out.add(hit);
            }
        }
        return out;
    }

    /** 直连分区科室类接口自动改走 MDT 网关科室 API */
    public static String resolveCallToolKey(String toolKey) {
        if (toolKey == null || toolKey.isBlank() || GATEWAY_DEPT_TOOL_KEY.equals(toolKey)) {
            return toolKey;
        }
        if (!hasGatewayBaseUrl()) {
            return toolKey;
        }
        RestToolService svc = RestToolService.INSTANCE;
        if (svc == null) {
            return toolKey;
        }
        RestOperation op = svc.findOperation(toolKey).orElse(null);
        if (op == null || !looksLikeDirectDeptListCall(op)) {
            return toolKey;
        }
        if (svc.findOperation(GATEWAY_DEPT_TOOL_KEY).isEmpty()) {
            return toolKey;
        }
        return GATEWAY_DEPT_TOOL_KEY;
    }

    static boolean looksLikeDirectDeptListCall(RestOperation op) {
        if (GATEWAY_PARTITION.equals(op.partitionCode())) {
            return false;
        }
        String path = op.path() == null ? "" : op.path().toLowerCase(Locale.ROOT);
        String summary = op.summary() == null ? "" : op.summary();
        String desc = op.description() == null ? "" : op.description();
        boolean pathHit = path.contains("/dept") || path.contains("department");
        boolean textHit = summary.contains("科室") || desc.contains("科室")
                || summary.toLowerCase(Locale.ROOT).contains("dept list")
                || summary.toLowerCase(Locale.ROOT).contains("department");
        if (!pathHit && !textHit) {
            return false;
        }
        String gatewayBase = AgentRTProp.INSTANCE.getRest().getGatewayBaseUrl();
        return gatewayBase == null || gatewayBase.isBlank()
                || RestGatewayResolver.resolveBaseUrl(gatewayBase, op.path()).isEmpty();
    }

    private static boolean hasGatewayBaseUrl() {
        String gatewayBase = AgentRTProp.INSTANCE.getRest().getGatewayBaseUrl();
        return gatewayBase != null && !gatewayBase.isBlank();
    }
}
