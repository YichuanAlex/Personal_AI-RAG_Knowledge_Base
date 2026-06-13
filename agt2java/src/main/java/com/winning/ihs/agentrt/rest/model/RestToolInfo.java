package com.winning.ihs.agentrt.rest.model;

import com.winning.ihs.agentrt.rest.loader.RestToolKeys;

import java.util.List;

/** Agent 可见的 Rest 工具元数据 */
public record RestToolInfo(
        String toolKey,
        String partitionCode,
        String swaggerGroup,
        String operationId,
        String path,
        String method,
        String description,
        List<String> tags
) {
    public static String buildToolKey(String partitionCode, String swaggerGroup, String operationId) {
        return RestToolKeys.build(partitionCode, swaggerGroup, operationId);
    }
}
