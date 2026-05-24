package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.junit.jupiter.api.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class InvalidToolTest {

    private InvalidTool tool;

    @BeforeEach
    void setUp() {
        tool = new InvalidTool();
    }

    @Nested
    class Execution {

        @Test
        void executeWithoutErrorUsesErrorMessage() {
            Map<String, Object> result = tool.execute("nonexistent_tool", null);
            assertThat(result).containsEntry("title", "Invalid Tool");
            assertThat((String) result.get("output")).contains("nonexistent_tool");
            assertThat((String) result.get("output")).contains("not available");
        }

        @Test
        void executeWithErrorReturnsErrorDetails() {
            Map<String, Object> result = tool.execute("bad_tool", "Missing required parameter");
            assertThat(result).containsEntry("title", "Invalid Tool");
            assertThat((String) result.get("output")).contains("invalid");
            assertThat((String) result.get("output")).contains("Missing required parameter");
        }

        @Test
        void executeWithEmptyErrorUsesErrorMessage() {
            Map<String, Object> result = tool.execute("bad_tool", "");
            assertThat(result).containsEntry("title", "Invalid Tool");
            assertThat((String) result.get("output")).contains("bad_tool");
            assertThat((String) result.get("output")).contains("not available");
        }

        @Test
        void executeWithBlankErrorUsesErrorMessage() {
            Map<String, Object> result = tool.execute("bad_tool", "   ");
            assertThat(result).containsEntry("title", "Invalid Tool");
            assertThat((String) result.get("output")).contains("bad_tool");
        }
    }

    @Nested
    class ErrorMessage {

        @Test
        void formatsToolNameInMessage() {
            String msg = InvalidTool.errorMessage("my_tool");
            assertThat(msg).contains("my_tool");
            assertThat(msg).contains("not available");
            assertThat(msg).contains("registered tools");
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void toolIdIsCorrect() {
            assertThat(InvalidTool.TOOL_ID).isEqualTo("invalid");
        }

        @Test
        void toolReturnsInfo() {
            ToolInfo info = InvalidTool.tool();
            assertThat(info.getId()).isEqualTo("invalid");
            assertThat(info.getDescription()).isEqualTo("Do not use");
        }

        @Test
        void parametersContainToolAndErrorFields() {
            ToolInfo info = InvalidTool.tool();
            assertThat(info.getParameters()).contains("tool");
            assertThat(info.getParameters()).contains("error");
        }
    }
}