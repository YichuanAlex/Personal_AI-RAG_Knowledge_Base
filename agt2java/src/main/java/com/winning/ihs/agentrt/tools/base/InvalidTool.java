package com.winning.ihs.agentrt.tools.base;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/**
    * Invalid tool fallback
    * is a single fallback tool definition for when the model
    * calls a nonexistent or unmapped tool name. It prevents empty/broken responses
 */
/** 无效工具回退 */
public class InvalidTool {

    public InvalidTool() { INSTANCE = this; }
    public static volatile InvalidTool INSTANCE;
    private static final Logger log =
            LoggerFactory.getLogger(InvalidTool.class);

    /** Invalid tool ID */
    public static final String TOOL_ID = "invalid";
    @Tool(name = "invalid", description = "Do not use")
    public Map<String, Object> execute(
            @ToolParam(description = "The unrecognized tool name") String tool,
            @ToolParam(description = "Error details") String error) {
        log.info("=== Tool call: invalid === tool={}", tool);
        String errorMsg = (error != null && !error.isBlank())
                ? "The arguments provided to the tool are invalid: " + error
                : errorMessage(tool);
        return Map.of("title", "Invalid Tool", "output", errorMsg);
    }

    /**
        * Get the invalid tool info
     */
    public static ToolInfo tool() {
        return ToolDefintion.define(TOOL_ID,
                "Do not use",
                "{\"type\":\"object\",\"properties\":{\"tool\":{\"type\":\"string\"}," +
                        "\"error\":{\"type\":\"string\"}},\"required\":[]}");
    }

    /**
        * Create error message for invalid tool call
     */
    public static String errorMessage(String toolName) {
        return "Error: Tool '" + toolName + "' is not available. Please use one of the registered tools.";
    }
}