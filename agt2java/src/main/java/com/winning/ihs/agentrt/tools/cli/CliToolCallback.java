package com.winning.ihs.agentrt.tools.cli;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.Map;

/** 将单个 {@link CliToolEntry} 暴露为 Spring AI ToolCallback。 */
public class CliToolCallback implements ToolCallback {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final CliToolEntry entry;
    private final ToolDefinition definition;

    public CliToolCallback(CliToolEntry entry) {
        this.entry = entry;
        String desc = entry.description();
        if (desc == null || desc.isBlank()) {
            desc = entry.displayName();
        }
        if (desc == null || desc.isBlank()) {
            desc = "CLI tool " + entry.exposeAs();
        }
        this.definition = ToolDefinition.builder()
                .name(entry.exposeAs())
                .description(desc)
                .inputSchema(entry.inputSchemaJson() != null ? entry.inputSchemaJson()
                        : "{\"type\":\"object\",\"properties\":{}}")
                .build();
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
                    new TypeReference<Map<String, Object>>() {});
            return CliToolService.INSTANCE.execute(entry.exposeAs(), args);
        } catch (Exception e) {
            return "{\"success\":false,\"error\":\"Invalid tool arguments: " + e.getMessage() + "\"}";
        }
    }
}
