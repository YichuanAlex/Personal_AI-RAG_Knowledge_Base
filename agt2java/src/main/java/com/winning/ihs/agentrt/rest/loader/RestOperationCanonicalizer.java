package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestRequestBody;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;
import com.winning.ihs.agentrt.rest.sync.RestSwaggerSchemaResolver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 同一 partition 内按 path+method+operationId 指纹去重，保留 canonical tool_key */
public final class RestOperationCanonicalizer {

    private RestOperationCanonicalizer() {}

    public static List<RestOperation> dedupe(List<RestOperation> ops) {
        if (ops == null || ops.isEmpty()) {
            return List.of();
        }
        Map<String, List<RestOperation>> groups = new LinkedHashMap<>();
        for (RestOperation op : ops) {
            String fp = RestSwaggerSchemaResolver.operationFingerprint(op.method(), op.path(), op.operationId());
            groups.computeIfAbsent(fp, k -> new ArrayList<>()).add(op);
        }
        List<RestOperation> canonical = new ArrayList<>();
        for (List<RestOperation> group : groups.values()) {
            RestOperation pick = pickCanonical(group);
            String key = RestToolInfo.buildToolKey(pick.partitionCode(), pick.swaggerGroup(), pick.operationId());
            canonical.add(withCanonicalKey(pick, key));
        }
        return List.copyOf(canonical);
    }

    /** alias tool_key → canonical tool_key */
    public static Map<String, String> aliasMap(List<RestOperation> ops) {
        List<RestOperation> canonical = dedupe(ops);
        Map<String, String> canonicalByFp = new LinkedHashMap<>();
        for (RestOperation op : canonical) {
            String fp = RestSwaggerSchemaResolver.operationFingerprint(op.method(), op.path(), op.operationId());
            canonicalByFp.put(fp, op.effectiveToolKey());
        }
        Map<String, String> aliases = new LinkedHashMap<>();
        for (RestOperation op : ops) {
            String fp = RestSwaggerSchemaResolver.operationFingerprint(op.method(), op.path(), op.operationId());
            String canonicalKey = canonicalByFp.get(fp);
            String rawKey = RestToolInfo.buildToolKey(op.partitionCode(), op.swaggerGroup(), op.operationId());
            if (canonicalKey != null && !canonicalKey.equals(rawKey)) {
                aliases.put(rawKey, canonicalKey);
            }
        }
        return Map.copyOf(aliases);
    }

    private static RestOperation pickCanonical(List<RestOperation> group) {
        return group.stream()
                .sorted(Comparator
                        .comparingInt(RestOperationCanonicalizer::groupPriority)
                        .thenComparing(op -> op.operationId() == null ? "" : op.operationId()))
                .findFirst()
                .orElse(group.get(0));
    }

    private static int groupPriority(RestOperation op) {
        String group = op.swaggerGroup() == null ? "" : op.swaggerGroup();
        if ("default".equals(group)) {
            return 0;
        }
        if (group.startsWith("winning-")) {
            return 1;
        }
        return 2;
    }

    private static RestOperation withCanonicalKey(RestOperation op, String canonicalKey) {
        return new RestOperation(
                op.partitionCode(),
                op.swaggerGroup(),
                op.path(),
                op.method(),
                op.operationId(),
                op.summary(),
                op.description(),
                op.tags(),
                op.sourceUrl(),
                op.parameters(),
                op.requestBody(),
                canonicalKey);
    }
}
