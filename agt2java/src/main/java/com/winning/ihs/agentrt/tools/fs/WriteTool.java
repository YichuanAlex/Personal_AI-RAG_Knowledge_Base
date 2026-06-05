package com.winning.ihs.agentrt.tools.fs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.core.config.AgentRTProp;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathGuard;

import org.springframework.ai.tool.annotation.ToolParam;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * Write file content tool — writes file with Files.writeString.
 */
public class WriteTool {

    private static final String PROMPT_EN =
            "Writes a file to the local filesystem.\n\n" +
            "Usage:\n" +
            "- This tool will overwrite the existing file if there is one at the provided path.\n" +
            "- If this is an existing file, you MUST use the Read tool first to read the file's contents. This tool will fail if you did not read the file first.\n" +
            "- ALWAYS prefer editing existing files in the codebase. NEVER write new files unless explicitly required.\n" +
            "- NEVER proactively create documentation files (*.md) or README files. Only create documentation files if explicitly requested by the User.\n" +
            "- Only use emojis if the user explicitly requests it. Avoid writing emojis to files unless asked.";

    private static final String PROMPT_ZH =
            "将文件写入本地文件系统。\n\n" +
            "使用说明：\n" +
            "- 此工具将覆盖指定路径上的现有文件。\n" +
            "- 如果是现有文件，你必须先使用 Read 工具读取文件内容。如果未先读取文件，此工具将报错。\n" +
            "- 始终优先编辑代码库中的现有文件。除非明确要求，不要创建新文件。\n" +
            "- 不要主动创建文档文件（*.md）或 README 文件。仅在用户明确要求时才创建文档文件。\n" +
            "- 仅在用户明确要求时使用表情符号。除非被要求，避免在文件中写入表情符号。";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public WriteTool() { INSTANCE = this; }
    public static volatile WriteTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(WriteTool.class);
    @Tool(name = "write", description = "Write content to a file on the filesystem")
    public Map<String, Object> write(
            @ToolParam(description = "Absolute file path to write") String path,
            @ToolParam(description = "Content to write to the file") String content) {
        log.info("=== Tool call: write === path={}", path);
        try {
            Path target = DigitalSpaceFsPathHelper.resolveWritePath(path);
            Path parent = target.getParent();
            if (parent != null && !Files.isDirectory(parent)) {
                Files.createDirectories(parent);
            }
            Files.writeString(target, content);
            return Map.of("path", target.toString(), "chars_written", content.length());
        } catch (DigitalSpacePathGuard.ForbiddenPathException e) {
            return Map.of("error", DigitalSpaceFsPathHelper.readPathError(e), "path", path);
        } catch (IOException e) {
            log.error("write error: {}", e.getMessage());
            return Map.of("error", "Failed to write file: " + e.getMessage(), "path", path);
        }
    }

    /**
     * ToolDef.define() — returns ToolDef.Info with JSON Schema for parameters.
     */
    public static ToolInfo define() {
        return ToolDefintion.define(
                "write",
                "Write content to a file on the filesystem",
                """
                {
                  "type": "object",
                  "properties": {
                    "path": { "type": "string", "description": "Absolute file path to write" },
                    "content": { "type": "string", "description": "Content to write to the file" }
                  },
                  "required": ["path", "content"]
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }

}
