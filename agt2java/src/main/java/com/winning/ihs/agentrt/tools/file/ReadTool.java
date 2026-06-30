package com.winning.ihs.agentrt.tools.file;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import com.winning.ihs.agentrt.core.gurad.DgSpacePathGuard;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.springframework.ai.tool.annotation.ToolParam;

/**
 * Read file content tool — reads file with Files.readString.
 */
public class ReadTool extends FileTool {

    private static final String PROMPT_EN =
            "Reads a file from the local filesystem within the current session's allowed roots.\n\n" +
            "Usage:\n" +
            "- Parameter `path`: absolute path, or relative path under the session workspace / materials root\n" +
            "- Parameter `maxChars` (optional): maximum characters to return; default 10000. Longer files are truncated with `...(truncated)`\n" +
            "- Files larger than 10MB cannot be read whole; use Grep or search with a smaller scope\n" +
            "- Do NOT pass line offset/limit — this tool does not support them; use `maxChars` or Grep instead\n" +
            "- Prefer batch read (via batch tool) when multiple files may be useful\n" +
            "- Returns `{content, path, chars_read, truncated}` on success, or `{error}` on failure";

    private static final String PROMPT_ZH =
            "从当前会话允许的路径范围内读取文件。\n\n" +
            "使用说明：\n" +
            "- 参数 `path`：绝对路径，或相对于会话工作区 / materials 根目录的相对路径\n" +
            "- 参数 `maxChars`（可选）：最多返回的字符数，默认 10000；超出部分以 `...(truncated)` 截断\n" +
            "- 超过 10MB 的文件无法整文件读取；请用 Grep 或缩小范围\n" +
            "- 不要传行偏移/行数限制 — 本工具不支持；请用 `maxChars` 或 Grep\n" +
            "- 可能需要多个文件时，优先用 batch 批量 read\n" +
            "- 成功返回 `{content, path, chars_read, truncated}`，失败返回 `{error}`";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return define();
    }


    public ReadTool() { INSTANCE = this; }
    public static volatile ReadTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(ReadTool.class);

    @Tool(name = "read", description = "Read file content from the filesystem")
    public Map<String, Object> read(
            @ToolParam(description = "File path (absolute or relative under workspace) to read") String path,
            @ToolParam(description = "Maximum number of characters to read, defaults to 10000", required = false) Integer maxChars) {
        log.info("=== Tool call: read === path={}", path);
        if (path == null || path.isBlank()) {
            return Map.of("error", "Path is required");
        }
        long t0 = System.currentTimeMillis();
        try {
            Path target = FsPathHelper.resolveExistingReadFile(path);
            long t1 = System.currentTimeMillis();
            if (t1 - t0 > 100) {
                log.warn("read resolve slow: {}ms, path={}, target={}", t1 - t0, path, target);
            }
            if (!Files.isRegularFile(target)) {
                return Map.of("error", "Not a file: " + path, "path", path);
            }
            long fileBytes = Files.size(target);
            if (fileBytes > FsToolLimits.MAX_READ_FILE_BYTES) {
                return Map.of(
                        "error",
                        "File too large to read (max " + (FsToolLimits.MAX_READ_FILE_BYTES / 1024 / 1024) + "MB); use Grep or a narrower read",
                        "path", target.toString(),
                        "size_bytes", fileBytes);
            }
            long t2 = System.currentTimeMillis();
            String content = Files.readString(target);
            long t3 = System.currentTimeMillis();
            if (t3 - t2 > 100) {
                log.warn("read readString slow: {}ms, target={}, bytes={}", t3 - t2, target, fileBytes);
            }
            int max = maxChars != null ? maxChars : 10000;
            if (max < 0) max = 0;
            boolean truncated = content.length() > max;
            String result = truncated ? content.substring(0, max) + "\n...(truncated)" : content;
            return Map.of("content", result, "path", target.toString(), "chars_read", result.length(), "truncated", truncated);
        } catch (DgSpacePathGuard.ForbiddenPathException e) {
            return Map.of("error", FsPathHelper.readPathError(e));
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
                    "path": { "type": "string", "description": "File path (absolute or relative under workspace)" },
                    "maxChars": { "type": "number", "description": "Maximum characters to return, defaults to 10000", "default": 10000 }
                  },
                  "required": ["path"]
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }

}
