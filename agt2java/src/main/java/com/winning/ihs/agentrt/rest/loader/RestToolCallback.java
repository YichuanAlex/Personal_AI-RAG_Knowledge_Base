package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.Map;

/** 将 RestToolInfo 暴露为 Spring AI ToolCallback（全量注入模式） */
public class RestToolCallback implements ToolCallback {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final RestToolInfo info;
    private final ToolDefinition definition;

    public RestToolCallback(RestToolInfo info) {
        this.info = info;
        String desc = info.description() != null ? info.description() : info.toolKey();
        this.definition = ToolDefinition.builder()
                .name(info.toolKey())
                .description(desc)
                .inputSchema(schemaJson(info))
                .build();
    }

    private static String schemaJson(RestToolInfo info) {
        if (RestToolService.INSTANCE == null) {
            return "{\"type\":\"object\",\"properties\":{}}";
        }
        return RestToolService.INSTANCE.findOperation(info.toolKey())
                .map(RestSchemaBuilder::buildInputSchemaJson)
                .orElse("{\"type\":\"object\",\"properties\":{}}");
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return definition;
    }

    @Override
    public String call(String toolInput) {
        try {
            Map<String, Object> args = JSON.readValue(
                    toolInput == null || toolInput.isBlank() ? "{}" : toolInput,
                    new TypeReference<>() {});
            return RestToolService.INSTANCE.callTool(info.toolKey(), args);
        } catch (Exception e) {
            return "Error: Invalid rest tool arguments: " + e.getMessage();
        }
    }
}
