package com.winning.ihs.agentrt.rest.model;

/** REST 连接器配置 — 对应 dgspace/system/rest/connectors.json 单条 */
public record RestConnectorProfile(
        String id,
        String name,
        String loginUrl,
        String username,
        String password,
        int loginTimeoutMs,
        String currentOrgId,
        String orgName,
        String hospitalSoid,
        String hospitalAreaId
) {
    public String normalizedLoginUrl() {
        if (loginUrl == null) {
            return "";
        }
        String trimmed = loginUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }
}
