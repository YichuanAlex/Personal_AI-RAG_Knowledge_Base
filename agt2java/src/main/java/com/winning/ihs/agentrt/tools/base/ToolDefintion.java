package com.winning.ihs.agentrt.tools.base;

/**
    * Tool definition factory
    * Define tools with id, description, and JSON schema parameters
    * Concrete data types are now top-level classes in this package:
    * - {@link ToolInfo}, {@link ToolMetadata}, {@link ToolContext}, {@link ToolResult}
 */
/** 工具定义工厂 */
public class ToolDefintion {

    public static ToolInfo define(String id, String description, String parameters) {
        return ToolInfo.builder()
                .id(id)
                .description(description)
                .parameters(parameters)
                .build();
    }

    public static ToolInfo define(String id, String description, String parameters, String promptEn, String promptZh) {
        return ToolInfo.builder()
                .id(id)
                .description(description)
                .parameters(parameters)
                .promptEn(promptEn)
                .promptZh(promptZh)
                .build();
    }
}