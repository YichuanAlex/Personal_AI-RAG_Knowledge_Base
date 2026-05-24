package com.winning.ihs.agentrt.tools.net;

import org.junit.jupiter.api.*;
import com.winning.ihs.agentrt.tools.base.ToolInfo;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CodeSearchToolTest {

    private CodeSearchTool tool;

    @BeforeEach
    void setUp() {
        tool = new CodeSearchTool();
    }

    @Nested
    class Execution {

        @Test
        void nullQueryReturnsError() {
            Map<String, Object> result = tool.codeSearch(null, null);
            assertThat(result).containsEntry("code", 400);
            assertThat(result).containsKey("error");
        }

        @Test
        void emptyQueryReturnsError() {
            Map<String, Object> result = tool.codeSearch("", null);
            assertThat(result).containsEntry("code", 400);
        }

        @Test
        void blankQueryReturnsError() {
            Map<String, Object> result = tool.codeSearch("   ", null);
            assertThat(result).containsEntry("code", 400);
        }

        @Test
        void searchesProjectFilesForCode() {
            // Search for a known string in the project's own source
            Map<String, Object> result = tool.codeSearch("CodeSearchTool", null);
            assertThat(result).containsEntry("code", 200);
            assertThat(result).containsKey("results");
            assertThat(result).containsKey("output");
        }

        @Test
        void noMatchReturnsEmptyOutput() {
            Map<String, Object> result = tool.codeSearch("xyznonexistentpattern12345", null);
            assertThat(result).containsEntry("code", 200);
            assertThat((int) result.get("results")).isEqualTo(0);
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void toolIdIsCorrect() {
            assertThat(CodeSearchTool.TOOL_ID).isEqualTo("code_search");
        }

        @Test
        void toolReturnsInfo() {
            com.winning.ihs.agentrt.tools.base.ToolInfo info = tool.tool();
            assertThat(info.getId()).isEqualTo("code_search");
            assertThat(info.getDescription()).contains("Search code");
        }

        @Test
        void parametersContainQueryAndTokensNum() {
            com.winning.ihs.agentrt.tools.base.ToolInfo info = tool.tool();
            assertThat(info.getParameters()).contains("query");
            assertThat(info.getParameters()).contains("tokensNum");
        }
    }
}