package com.winning.ihs.agentrt.core.mcpsdk;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class McpOperationHelpTest {

    @Test
    void buildHelpExposesSchemaRequiredAndExample() {
        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "page", Map.of("type", "integer", "description", "page number"),
                        "orgName", Map.of("type", "string", "description", "dept keyword")),
                "required", List.of("page"));

        McpToolInfo tool = new McpToolInfo(
                "mdt_clinical_query_dept_list",
                "query_dept_list",
                "mdt_clinical",
                "查询科室列表",
                schema);

        Map<String, Object> help = McpOperationHelp.buildHelp(tool);

        assertThat(help.get("tool_key")).isEqualTo("mdt_clinical_query_dept_list");
        assertThat(help.get("server")).isEqualTo("mdt_clinical");
        assertThat(help.get("required")).isEqualTo(List.of("page"));
        assertThat(String.valueOf(help.get("argumentsHint"))).contains("Required keys");
        assertThat(String.valueOf(help.get("argumentsHint"))).contains("page");
        @SuppressWarnings("unchecked")
        Map<String, Object> example = (Map<String, Object>) help.get("exampleArguments");
        assertThat(example).containsEntry("page", 1);
        assertThat(example).containsKey("orgName");
    }

    @Test
    void buildHelpHandlesEmptySchema() {
        McpToolInfo tool = new McpToolInfo("srv_tool", "tool", "srv", "desc", Map.of());
        Map<String, Object> help = McpOperationHelp.buildHelp(tool);
        assertThat(String.valueOf(help.get("argumentsHint"))).contains("{}");
        assertThat(help).doesNotContainKey("exampleArguments");
    }
}
