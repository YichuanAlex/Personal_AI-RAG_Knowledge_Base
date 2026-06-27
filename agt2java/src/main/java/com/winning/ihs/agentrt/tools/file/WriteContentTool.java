package com.winning.ihs.agentrt.tools.file;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.handler.WriteSessionState;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.Map;

/**
 * 两阶段写入第 2 步：仅流式正文，目标路径来自同会话最近一次 {@link WriteBeginTool}。
 */
public class WriteContentTool extends FileTool {

    private static final String PROMPT_EN =
            "Step 2 of two-phase file write. Streams file body ONLY.\n\n" +
            "Usage:\n" +
            "- Call only after write_begin in the same turn.\n" +
            "- Pass content only — path comes from the preceding write_begin.";

    private static final String PROMPT_ZH =
            "两阶段写文件第 2 步：仅写入正文。\n\n" +
            "使用说明：\n" +
            "- 必须在同一轮中先调用 write_begin，再调用本工具。\n" +
            "- 只传 content，路径取自前面的 write_begin。";

    public WriteContentTool() {
        INSTANCE = this;
    }

    public static volatile WriteContentTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(WriteContentTool.class);

    @Override
    public ToolInfo info() {
        return define();
    }

    @Tool(name = "write_content", description = "Step 2: stream file content after write_begin.")
    public Map<String, Object> writeContent(
            @ToolParam(description = "Content to write to the path from write_begin") String content) {
        String sessionId = RequestCtx.currentSessionId();
        return writeContentAt(sessionId, content, null);
    }

    /**
     * @param pathOverride 来自 part.input 的兜底路径（session 状态被提前清空时）
     */
    public Map<String, Object> writeContentAt(String sessionId, String content, String pathOverride) {
        String path = WriteSessionState.pathFor(sessionId);
        if (path.isBlank() && pathOverride != null && !pathOverride.isBlank()) {
            path = pathOverride;
        }
        log.info("=== Tool call: write_content === session={}, path={}", sessionId, path);
        if (path == null || path.isBlank()) {
            return Map.of("error", "No active write_begin path for this session. Call write_begin first.");
        }
        Map<String, Object> result = WriteFileSupport.writeStringToPath(path, content);
        if (!result.containsKey("error") && sessionId != null && !sessionId.isBlank()) {
            WriteSessionState.clear(sessionId);
        }
        return result;
    }

    public static ToolInfo define() {
        return ToolDefintion.define(
                "write_content",
                "Stream file body to path declared by write_begin (step 2 of 2)",
                """
                {
                  "type": "object",
                  "properties": {
                    "content": { "type": "string", "description": "File content to write" }
                  },
                  "required": ["content"]
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }
}
