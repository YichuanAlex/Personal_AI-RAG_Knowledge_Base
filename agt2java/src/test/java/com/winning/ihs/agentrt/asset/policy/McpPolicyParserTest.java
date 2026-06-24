package com.winning.ihs.agentrt.asset.policy;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpPolicyParserTest {

    @Test
    void parsesServerListFormat() {
        McpPolicy policy = McpPolicyParser.parse(Map.of(
                "allow", List.of("*"),
                "deny", List.of("tushare-mcp"),
                "ask", List.of()));

        assertThat(policy.getAllow()).containsExactly("*");
        assertThat(policy.getDeny()).containsExactly("tushare-mcp");
        assertThat(policy.getAsk()).isEmpty();
    }

    @Test
    void parsesLegacyServerToToolsMapAsServerNamesOnly() {
        Map<String, Object> allowLegacy = new LinkedHashMap<>();
        allowLegacy.put("*", List.of("*"));
        allowLegacy.put("mdt-clinical", List.of("tool_a"));
        Map<String, Object> denyLegacy = new LinkedHashMap<>();
        denyLegacy.put("tfs", List.of("*"));

        Map<String, Object> legacy = new LinkedHashMap<>();
        legacy.put("allow", allowLegacy);
        legacy.put("deny", denyLegacy);
        legacy.put("ask", Map.of());

        McpPolicy policy = McpPolicyParser.parse(legacy);

        assertThat(policy.getAllow()).containsExactly("*", "mdt-clinical");
        assertThat(policy.getDeny()).containsExactly("tfs");
        assertThat(policy.getAsk()).isEmpty();
    }
}
