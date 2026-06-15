package com.winning.ihs.agentrt.tools.db;

import com.winning.ihs.agentrt.core.config.DatasourceConfig;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 当前 Scope 合并后的数据源视图 */
public record DbScopeResult(
        Map<String, DatasourceConfig> datasources,
        Map<String, String> purposes,
        String defaultName,
        String sessionSelectedName,
        String effectiveName,
        String scopeKey
) {
    public static DbScopeResult empty() {
        return new DbScopeResult(Map.of(), Map.of(), null, null, null, "none");
    }

    public boolean hasAny() {
        return datasources != null && !datasources.isEmpty();
    }

    public String resolveName(String explicitParam) {
        if (explicitParam != null && !explicitParam.isBlank() && datasources.containsKey(explicitParam.trim())) {
            return explicitParam.trim();
        }
        if (effectiveName != null && !effectiveName.isBlank() && datasources.containsKey(effectiveName)) {
            return effectiveName;
        }
        if (defaultName != null && !defaultName.isBlank() && datasources.containsKey(defaultName)) {
            return defaultName;
        }
        return datasources.isEmpty() ? null : datasources.keySet().iterator().next();
    }

    public List<Map<String, String>> toPublicList() {
        return datasources.keySet().stream().map(name -> {
            Map<String, String> item = new LinkedHashMap<>();
            item.put("name", name);
            String purpose = purposes.get(name);
            if (purpose != null && !purpose.isBlank()) {
                item.put("purpose", purpose);
            }
            item.put("selected", String.valueOf(name.equals(effectiveName)));
            return item;
        }).toList();
    }
}
