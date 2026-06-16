package com.winning.ihs.agentrt.rest.model;

import java.util.List;

/** 从 swager groups/*.catalog.json 解析的单条 REST 操作 */
public record RestOperation(
        String partitionCode,
        String swaggerGroup,
        String path,
        String method,
        String operationId,
        String summary,
        String description,
        List<String> tags,
        String sourceUrl,
        List<RestParameter> parameters,
        RestRequestBody requestBody,
        String canonicalKey
) {
    public RestOperation(String partitionCode, String swaggerGroup, String path, String method,
                         String operationId, String summary, String description,
                         List<String> tags, String sourceUrl) {
        this(partitionCode, swaggerGroup, path, method, operationId, summary, description,
                tags, sourceUrl, List.of(), null, null);
    }

    public RestOperation(String partitionCode, String swaggerGroup, String path, String method,
                         String operationId, String summary, String description,
                         List<String> tags, String sourceUrl, List<RestParameter> parameters) {
        this(partitionCode, swaggerGroup, path, method, operationId, summary, description,
                tags, sourceUrl, parameters, null, null);
    }

    public String effectiveToolKey() {
        if (canonicalKey != null && !canonicalKey.isBlank()) {
            return canonicalKey;
        }
        return com.winning.ihs.agentrt.rest.model.RestToolInfo.buildToolKey(
                partitionCode, swaggerGroup, operationId);
    }
}
