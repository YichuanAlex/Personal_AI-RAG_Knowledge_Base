package com.winning.ihs.agentrt.tools.mcp;

import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpArgumentValidatorTest {

    private static final McpToolInfo LOOKUP = new McpToolInfo(
            "tdx_tdx_lookup_stock",
            "tdx_lookup_stock",
            "tdx",
            "lookup",
            Map.of(
                    "type", "object",
                    "properties", Map.of(
                            "query", Map.of("type", "string", "description", "查询关键词"),
                            "market_range", Map.of("type", "string")),
                    "required", List.of("query")));

    @Test
    void rejectsUnknownKeys() {
        String err = McpArgumentValidator.validate(
                LOOKUP, Map.of("keyword", "卫宁健康", "market_range", "AG"));
        assertThat(err).contains("keyword").contains("query");
    }

    @Test
    void rejectsMissingRequired() {
        String err = McpArgumentValidator.validate(LOOKUP, Map.of("market_range", "AG"));
        assertThat(err).contains("query");
    }

    @Test
    void acceptsValidArguments() {
        assertThat(McpArgumentValidator.validate(
                LOOKUP, Map.of("query", "卫宁健康", "market_range", "AG"))).isNull();
    }
}
