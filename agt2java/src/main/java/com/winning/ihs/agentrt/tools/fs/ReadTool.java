package com.winning.ihs.agentrt.tools.fs;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.digitalspace.DigitalSpacePathGuard;
import com.winning.ihs.agentrt.tools.fs.DigitalSpaceFsPathHelper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Read file content tool — reads file with Files.readString.
 */
public class ReadTool {

    private static final String PROMPT_EN =
            "Reads a file from the local filesystem. You can access any file directly by using this tool.\n" +
            "Assume this tool is able to read all files on the machine. If the User provides a path to a file assume that path is valid. It is okay to read a file that does not exist; an error will be returned.\n\n" +
            "Usage:\n" +
            "- The filePath parameter must be an absolute path, not a relative path\n" +
            "- By default, it reads up to 2000 lines starting from the beginning of the file\n" +
            "- You can optionally specify a line offset and limit (especially handy for long files), but it's recommended to read the whole file by not providing these parameters\n" +
            "- Any lines longer than 2000 characters will be truncated\n" +
            "- Results are returned using cat -n format, with line numbers starting at 1\n" +
            "- You have the capability to call multiple tools in a single response. It is always better to speculatively read multiple files as a batch that are potentially useful.\n" +
            "- If you read a file that exists but has empty contents you will receive a system reminder warning in place of file contents.\n" +
            "- You can read image files using this tool.";

    private static final String PROMPT_ZH =
            "从本地文件系统读取文件。你可以使用此工具直接访问任何文件。\n" +
            "假定此工具能够读取机器上的所有文件。如果用户提供了文件路径，请假定该路径有效。读取不存在的文件时将返回错误信息。\n\n" +
            "使用说明：\n" +
            "- filePath 参数必须是绝对路径，不能是相对路径\n" +
            "- 默认从文件开头读取最多 2000 行\n" +
            "- 可以指定行偏移量和限制（尤其适合大文件），但建议不提供这些参数以读取整个文件\n" +
            "- 超过 2000 字符的行将被截断\n" +
            "- 结果使用 cat -n 格式返回，行号从 1 开始\n" +
            "- 你可以在单次响应中调用多个工具。批量读取可能有用的多个文件始终是更好的选择。\n" +
            "- 如果读取的文件存在但内容为空，你将收到系统提醒警告而非文件内容。\n" +
            "- 你可以使用此工具读取图片文件。";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public ReadTool() { INSTANCE = this; }
    public static volatile ReadTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(ReadTool.class);
    @Tool(name = "read", description = "Read file content from the filesystem")
    public Map<String, Object> read(
            @ToolParam(description = "Absolute file path to read") String path,
            @ToolParam(description = "Maximum number of characters to read, defaults to 10000", required = false) Integer maxChars) {
        log.info("=== Tool call: read === path={}", path);
        try {
            Path target = DigitalSpaceFsPathHelper.resolveReadRoot(path);
            String content = Files.readString(target);
            int max = maxChars != null ? maxChars : 10000;
            boolean truncated = content.length() > max;
            String result = truncated ? content.substring(0, max) + "\n...(truncated)" : content;
            return Map.of("content", result, "path", target.toString(), "chars_read", result.length(), "truncated", truncated);
        } catch (DigitalSpacePathGuard.ForbiddenPathException e) {
            return Map.of("error", DigitalSpaceFsPathHelper.readPathError(e), "path", path);
        } catch (IOException e) {
            log.error("read error: {}", e.getMessage());
            return Map.of("error", "Failed to read file: " + e.getMessage(), "path", path);
        }
    }

    /**
     * ToolDef.define() — returns ToolDef.Info with JSON Schema for parameters.
     */
    public static ToolInfo define() {
        return ToolDefintion.define(
                "read",
                "Read file content from the filesystem",
                """
                {
                  "type": "object",
                  "properties": {
                    "path": { "type": "string", "description": "Absolute file path to read" },
                    "max_chars": { "type": "number", "description": "Maximum number of characters to read, defaults to 10000", "default": 10000 }
                  },
                  "required": ["path"]
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }

}
