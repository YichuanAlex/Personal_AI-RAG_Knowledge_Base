package com.winning.ihs.agentrt.core.mcpsdk;

import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpClientServiceToolSchemaTest {

    @Test
    void mcpToolDefinitionShouldExposeOriginalInputSchema() {
        McpSchema.JsonSchema inputSchema = new McpSchema.JsonSchema(
                "object",
                Map.of(
                        "pageNo", Map.of("type", "integer"),
                        "pageSize", Map.of("type", "integer")
                ),
                List.of("pageNo", "pageSize"),
                false,
                null,
                null
        );

        McpSchema.Tool tool = new McpSchema.Tool(
                "query_apply_list",
                null,
                "query apply list",
                inputSchema,
                null,
                null,
                null
        );

        McpToolCallback callback = new McpToolCallback(
                "mdt-clinical",
                null,
                tool,
                "mdt-clinical_query_apply_list",
                new HashMap<>(),
                (name, ex) -> {}
        );

        String schema = callback.getToolDefinition().inputSchema();
        assertThat(schema).isNotEqualTo("{}");
        assertThat(schema).contains("pageNo");
        assertThat(schema).contains("pageSize");
    }
}

