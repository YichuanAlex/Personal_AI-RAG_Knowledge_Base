package com.winning.ihs.agentrt.tools.lsp;

import com.winning.ihs.agentrt.tools.base.OtherTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.io.File;
import java.util.Map;

/**
 * LSP tool — mirrors TS agent/tools/agent/LspTool.ts 1:1.
 */
public class LspTool extends OtherTool {

    private static final String PROMPT_EN =
            "Interact with Language Server Protocol (LSP) servers to get code intelligence features.\n\n" +
            "Supported operations:\n" +
            "- goToDefinition: Find where a symbol is defined\n" +
            "- findReferences: Find all references to a symbol\n" +
            "- hover: Get hover information (documentation, type info) for a symbol\n" +
            "- documentSymbol: Get all symbols (functions, classes, variables) in a document\n" +
            "- workspaceSymbol: Search for symbols across the entire workspace\n" +
            "- goToImplementation: Find implementations of an interface or abstract method\n" +
            "- prepareCallHierarchy: Get call hierarchy item at a position\n" +
            "- incomingCalls: Find all functions/methods that call the function at a position\n" +
            "- outgoingCalls: Find all functions/methods called by the function at a position\n\n" +
            "All operations require:\n" +
            "- filePath: The file to operate on\n" +
            "- line: The line number (1-based)\n" +
            "- character: The character offset (1-based)\n\n" +
            "Note: LSP servers must be configured for the file type. If no server is available, an error will be returned.";

    private static final String PROMPT_ZH =
            "与 Language Server Protocol (LSP) 服务器交互，获取代码智能功能。\n\n" +
            "支持的操作：\n" +
            "- goToDefinition: 查找符号定义的位置\n" +
            "- findReferences: 查找符号的所有引用\n" +
            "- hover: 获取符号的悬停信息（文档、类型信息）\n" +
            "- documentSymbol: 获取文档中的所有符号（函数、类、变量）\n" +
            "- workspaceSymbol: 在整个工作区搜索符号\n" +
            "- goToImplementation: 查找接口或抽象方法的实现\n" +
            "- prepareCallHierarchy: 获取某位置的调用层次项\n" +
            "- incomingCalls: 查找调用该位置函数的所有函数/方法\n" +
            "- outgoingCalls: 查找该位置函数调用的所有函数/方法\n\n" +
            "所有操作需要：\n" +
            "- filePath: 要操作的文件\n" +
            "- line: 行号（从1开始）\n" +
            "- character: 字符偏移（从1开始）\n\n" +
            "注意：必须为文件类型配置 LSP 服务器。如果没有可用的服务器，将返回错误。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return define();
    }


    public LspTool() { INSTANCE = this; }
    public static volatile LspTool INSTANCE;
    private static final Logger log =
            LoggerFactory.getLogger(LspTool.class);

    public static final String TOOL_ID = "lsp";

    private final LspClient lspClient = new LspClient();
    @Tool(name = "lsp", description = "Language Server Protocol operations: goToDefinition, findReferences, hover, documentSymbol, workspaceSymbol, goToImplementation, prepareCallHierarchy, incomingCalls, outgoingCalls")
    public Map<String, Object> execute(
            @ToolParam(description = "LSP operation: goToDefinition, findReferences, hover, documentSymbol, workspaceSymbol, goToImplementation, prepareCallHierarchy, incomingCalls, outgoingCalls") String operation,
            @ToolParam(description = "The absolute or relative path to the file") String filePath,
            @ToolParam(description = "The line number (1-based)") Integer line,
            @ToolParam(description = "The character offset (1-based)") Integer character) {
        log.info("=== Tool call: lsp === operation={}, filePath={}, line={}, character={}",
                operation, filePath, line, character);

        // 1. Validate operation
        if (operation == null || !LspClient.OPERATIONS.contains(operation)) {
            return Map.of("error", "Unknown LSP operation: " + operation
                    + ". Valid operations: " + LspClient.OPERATIONS);
        }

        // 2. Validate file exists
        if (filePath == null || filePath.isBlank()) {
            return Map.of("error", "filePath is required");
        }
        File file = new File(filePath);
        if (!file.exists() && !file.isAbsolute()) {
            // Try relative to working directory
            file = new File(System.getProperty("user.dir"), filePath);
        }
        if (!file.exists()) {
            return Map.of("error", "File not found: " + filePath);
        }

        // 3. Validate line/character
        int lineNum = line != null ? line : 1;
        int charNum = character != null ? character : 1;
        LspClient.LspPosition position = new LspClient.LspPosition(
                file.getAbsolutePath(), lineNum, charNum);

        // 4. Dispatch to LspClient
        LspClient.LspResult result = switch (operation) {
            case "goToDefinition" -> lspClient.definition(position);
            case "findReferences" -> lspClient.references(position);
            case "hover" -> lspClient.hover(position);
            case "documentSymbol" -> lspClient.documentSymbol(file.getAbsolutePath());
            case "workspaceSymbol" -> lspClient.workspaceSymbol(file.getAbsolutePath());
            case "goToImplementation" -> lspClient.implementation(position);
            case "prepareCallHierarchy" -> lspClient.prepareCallHierarchy(position);
            case "incomingCalls" -> lspClient.incomingCalls(position);
            case "outgoingCalls" -> lspClient.outgoingCalls(position);
            default -> new LspClient.LspResult(operation, "Unknown operation: " + operation);
        };

        return Map.of(
                "title", "LSP: " + result.operation(),
                "output", result.output()
        );
    }

    /** Tool.define() — returns Tool.Info with JSON Schema for parameters. */
    public static ToolInfo define() {
        return ToolDefintion.define(TOOL_ID,
                "Language Server Protocol operations",
                """
                {
                  "type": "object",
                  "properties": {
                    "operation": {
                      "type": "string",
                      "enum": ["goToDefinition", "findReferences", "hover", "documentSymbol",
                               "workspaceSymbol", "goToImplementation", "prepareCallHierarchy",
                               "incomingCalls", "outgoingCalls"],
                      "description": "The LSP operation to perform"
                    },
                    "filePath": {
                      "type": "string",
                      "description": "The absolute or relative path to the file"
                    },
                    "line": {
                      "type": "integer",
                      "minimum": 1,
                      "description": "The line number (1-based, as shown in editors)"
                    },
                    "character": {
                      "type": "integer",
                      "minimum": 1,
                      "description": "The character offset (1-based, as shown in editors)"
                    }
                  },
                  "required": ["operation", "filePath", "line", "character"]
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }
}