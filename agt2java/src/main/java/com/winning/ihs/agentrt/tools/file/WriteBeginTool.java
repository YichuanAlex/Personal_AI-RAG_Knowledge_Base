package com.winning.ihs.agentrt.tools.file;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.handler.WriteSessionState;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Path;
import java.util.Map;

/**
 * 两阶段写入第 1 步：仅声明目标路径，创建空文件并登记会话状态，供后续 {@link WriteContentTool} 流式写入。
 */
public class WriteBeginTool extends FileTool {

    private static final String PROMPT_EN =
            "Step 1 of two-phase file write. Declares the target file path ONLY.\n\n" +
            "Usage:\n" +
            "- ALWAYS call write_begin alone first, then call write_content to stream the body.\n" +
            "- Use this for all new files and file writes (short or long).\n" +
            "- Do not pass content in this tool — only path.\n" +
            "- The UI and workspace need the path before content streams.";

    private static final String PROMPT_ZH =
            "两阶段写文件第 1 步：仅声明目标路径。\n\n" +
            "使用说明：\n" +
            "- 所有新建/写入（无论长短）均先单独调用 write_begin，再 write_content。\n" +
            "- 本工具只传 path，不要传 content。\n" +
            "- 界面与工作区需要在正文流式输出前就知道文件名。";

    public WriteBeginTool() {
        INSTANCE = this;
    }

    public static volatile WriteBeginTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(WriteBeginTool.class);

    @Override
    public ToolInfo info() {
        return define();
    }

    @Tool(name = "write_begin", description = "Step 1: declare file path before streaming content. Call before write_content.")
    public Map<String, Object> writeBegin(
            @ToolParam(description = "File path (absolute or relative under workspace)") String path) {
        log.info("=== Tool call: write_begin === path={}", path);
        if (path == null || path.isBlank()) {
            String sessionId = RequestCtx.currentSessionId();
            if (sessionId != null && !sessionId.isBlank()) {
                String sessionPath = WriteSessionState.pathFor(sessionId);
                if (!sessionPath.isBlank()) {
                    path = sessionPath;
                    log.info("write_begin using session path fallback: {}", path);
                }
            }
        }
        if (path == null || path.isBlank()) {
            return Map.of("error", "Path is required");
        }
        String sessionId = RequestCtx.currentSessionId();
        if (sessionId != null && !sessionId.isBlank()) {
            String existing = WriteSessionState.pathFor(sessionId);
            if (!existing.isBlank() && existing.equals(path)) {
                try {
                    Path target = WriteFileSupport.resolveTarget(path);
                    if (java.nio.file.Files.exists(target)) {
                        return Map.of(
                                "path", target.toString(),
                                "ready", true,
                                "chars_written", 0
                        );
                    }
                } catch (Exception e) {
                    log.debug("write_begin idempotent check skipped: {}", e.getMessage());
                }
            }
        }
        Map<String, Object> result = WriteFileSupport.prepareEmptyFile(path);
        if (result.containsKey("error")) {
            return result;
        }
        if (sessionId != null && !sessionId.isBlank()) {
            Path target = WriteFileSupport.resolveTarget(path);
            WriteSessionState.set(sessionId, path, target.toString());
        }
        return Map.of(
                "path", result.get("path"),
                "ready", true,
                "chars_written", 0
        );
    }

    public static ToolInfo define() {
        return ToolDefintion.define(
                "write_begin",
                "Declare target file path before streaming content (step 1 of 2)",
                """
                {
                  "type": "object",
                  "properties": {
                    "path": { "type": "string", "description": "File path (absolute or relative under workspace)" }
                  },
                  "required": ["path"]
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }
}
