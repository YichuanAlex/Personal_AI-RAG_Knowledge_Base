package com.winning.ihs.agentrt.rest.loader;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 将 Swagger path 映射到 winex-base 网关上下文前缀（对齐 MDT CommonApiConfig） */
public final class RestGatewayResolver {

    private static final List<Map.Entry<String, String>> RULES = List.of(
            Map.entry("/api/v1/app_encounter_schedule", "/schedule-outpatient"),
            Map.entry("/api/v1/app_encounter_mdm", "/encounter-mdm"),
            Map.entry("/api/v1/app_encounter_", "/encounter-mdm"),
            Map.entry("/api/v1/app_clinical_", "/clinical-mdm"),
            Map.entry("/api/v1/report_", "/report"),
            Map.entry("/api/v1/emr_", "/emr-biz-gateway")
    );

    private RestGatewayResolver() {}

    public static Optional<String> resolveBaseUrl(String gatewayBaseUrl, String path) {
        if (gatewayBaseUrl == null || gatewayBaseUrl.isBlank() || path == null || path.isBlank()) {
            return Optional.empty();
        }
        String normalizedPath = path.startsWith("/") ? path : "/" + path;
        for (Map.Entry<String, String> rule : RULES) {
            if (normalizedPath.startsWith(rule.getKey())) {
                return Optional.of(trimTrailingSlash(gatewayBaseUrl) + rule.getValue());
            }
        }
        return Optional.empty();
    }

    private static String trimTrailingSlash(String url) {
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
