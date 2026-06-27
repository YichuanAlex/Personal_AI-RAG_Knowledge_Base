package com.winning.ihs.agentrt.chat.handler;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.tools.batch.BatchTool;
import com.winning.ihs.agentrt.tools.todo.TodoAddTool;
import com.winning.ihs.agentrt.tools.todo.TodoDelTool;
import com.winning.ihs.agentrt.tools.todo.TodoGetTool;
import com.winning.ihs.agentrt.tools.file.WriteBeginTool;
import com.winning.ihs.agentrt.tools.file.WriteContentTool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.core.storage.ToolResultStorage;
import com.winning.ihs.agentrt.core.gurad.ToolGuardrail;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.core.mcpsdk.McpToolInfo;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import com.winning.ihs.agentrt.rest.loader.SessionRestAuthGate;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.winning.ihs.agentrt.base.model.MessagePart;


/**
 * 工具调用执行器 — 负责工具的实际调用和结果构建。
 *
 * 从 ToolCallHandler.java 提取：工具执行逻辑、normalizeInputForTool()。
 */
public class ToolInvoker {

    private static final Logger log = LoggerFactory.getLogger(ToolInvoker.class);

    /**
     * 执行工具调用并构建最终 ToolPart。
     *
     * @param toolPart   ToolPart（处于 pending 或 running 状态）
     * @param callbacks  可用的 ToolCallback 列表
     * @param ctx        ProcessorContext
     * @return 工具结果字符串
     */
    public static String invoke(MessagePart toolPart, List<ToolCallback> callbacks,
                                ProcessorContext ctx) {
        String callId = toolPart.getCallID();
        String frontendToolName = toolPart.getTool();
        String toolName = frontendToolName;
        ToolState currentState = toolPart.getState();
        Map<String, Object> input = currentState != null ? currentState.getInput() : Map.of();

        ToolCallback matchingCallback = callbacks.stream()
                .filter(cb -> cb.getToolDefinition().name().equals(toolName))
                .findFirst()
                .orElse(null);

        // MCP 动态回退：搜索模式下 MCP 工具未注入到静态 callbacks，
        // 但 LLM 通过 mcp_search 发现工具后会直接按名称调用，此处回退到 McpClientService 动态调度
        if (matchingCallback == null) {
            matchingCallback = resolveMcpCallback(toolName);
        }
        if (matchingCallback == null) {
            matchingCallback = resolveRestCallback(toolName);
        }

        // 循环护栏：检测相同工具+相同参数的重复失败
        String sessionId = ctx.getSessionID();
        String argsJson = currentState != null && currentState.getRaw() != null && !currentState.getRaw().isEmpty()
                ? currentState.getRaw()
                : toJsonString(input);
        ToolGuardrail.GuardResult guard = ToolGuardrail.INSTANCE.check(sessionId, toolName, argsJson);
        String guardrailWarning = null;

        if (guard.blocked()) {
            // 硬拦截：工具不执行，直接返回错误
            ToolResultHandler.handleError(callId, guard.message(), ctx);
            return guard.message();
        }
        if (guard.message() != null) {
            guardrailWarning = guard.message();
        }

        String result;
        if (matchingCallback != null) {
            try {
                Map<String, Object> normalizedInput = normalizeInputForTool(toolName, input, ctx);
                emitFileToolRunningProgress(callId, toolName, normalizedInput, ctx);
                if ("multiedit".equals(toolName) && com.winning.ihs.agentrt.tools.file.MultiEditTool.INSTANCE != null) {
                    Object toolArg = normalizedInput.containsKey("edits")
                            ? normalizedInput.get("edits")
                            : normalizedInput;
                    result = toJsonString(com.winning.ihs.agentrt.tools.file.MultiEditTool.INSTANCE.multiEdit(toolArg));
                } else if ("batch".equals(toolName) && BatchTool.INSTANCE != null) {
                    Object toolArg = normalizedInput.containsKey("tool_calls")
                            ? normalizedInput
                            : normalizedInput.getOrDefault("calls", normalizedInput);
                    result = toJsonString(BatchTool.INSTANCE.batch(toolArg));
                } else if ("todo_add".equals(toolName) && TodoAddTool.INSTANCE != null) {
                    // todo_add: Spring AI @Tool(Object) 参数映射失败时 todos=null，
                    // 手动从 normalizedInput 提取 todos 并直接调用
                    Object todosArg = normalizedInput.containsKey("todos")
                            ? normalizedInput.get("todos")
                            : normalizedInput;
                    log.info("todo_add manual call: todosArg type={}, keys={}", todosArg != null ? todosArg.getClass().getSimpleName() : "null", normalizedInput.keySet());
                    result = toJsonString(TodoAddTool.INSTANCE.todoAdd(todosArg));
                } else if ("todo_get".equals(toolName) && TodoGetTool.INSTANCE != null) {
                    result = toJsonString(TodoGetTool.INSTANCE.todoGet());
                } else if ("todo_del".equals(toolName) && TodoDelTool.INSTANCE != null) {
                    Object idsArg = normalizedInput.containsKey("ids")
                            ? normalizedInput.get("ids")
                            : normalizedInput;
                    log.info("todo_del manual call: idsArg type={}, keys={}",
                            idsArg != null ? idsArg.getClass().getSimpleName() : "null", normalizedInput.keySet());
                    result = toJsonString(TodoDelTool.INSTANCE.todoDel(idsArg));
                } else if ("write_begin".equals(toolName) && WriteBeginTool.INSTANCE != null) {
                    String path = resolveWritePath(normalizedInput, currentState);
                    result = toJsonString(WriteBeginTool.INSTANCE.writeBegin(path));
                } else if ("write_content".equals(toolName) && WriteContentTool.INSTANCE != null) {
                    String content = asString(normalizedInput.get("content"));
                    Map<String, Object> pathError = validateWriteContentPath(ctx.getSessionID(), normalizedInput);
                    if (pathError != null) {
                        result = toJsonString(pathError);
                    } else {
                        // 在 writeContentAt 清空 WriteSessionState 前，把 path 固化进 part input，
                        // 确保 completed part 始终带文件名供前端展示
                        String resolvedPath = WriteSessionState.pathFor(ctx.getSessionID());
                        if (!resolvedPath.isBlank()) {
                            Map<String, Object> inputWithPath = new LinkedHashMap<>(normalizedInput);
                            inputWithPath.put("path", resolvedPath);
                            inputWithPath.put("filePath", resolvedPath);
                            MessagePart current = ctx.getToolcalls().get(callId);
                            if (current != null && current.getState() != null) {
                                MessagePart withPath = MessagePart.builder()
                                        .type(current.getType())
                                        .id(current.getId())
                                        .sessionID(current.getSessionID())
                                        .messageID(current.getMessageID())
                                        .callID(current.getCallID())
                                        .tool(current.getTool())
                                        .metadata(current.getMetadata())
                                        .state(ToolState.builder()
                                                .status(current.getState().getStatus())
                                                .input(inputWithPath)
                                                .raw(current.getState().getRaw())
                                                .startTime(current.getState().getStartTime())
                                                .build())
                                        .build();
                                ctx.updateToolCall(callId, withPath);
                                persistPart(withPath);
                            }
                        }
                        result = toJsonString(WriteContentTool.INSTANCE.writeContentAt(
                                ctx.getSessionID(), content, null));
                    }
                } else {
                    String callbackArgsJson = currentState != null && currentState.getRaw() != null && !currentState.getRaw().isEmpty()
                            ? currentState.getRaw()
                            : toJsonString(normalizedInput);
                    String safeArgsJson = callbackArgsJson == null ? "{}" : callbackArgsJson;
                    result = matchingCallback.call(safeArgsJson);
                }
                log.info("Tool {} returned result length={}", toolName, result != null ? result.length() : 0);

                // 持久化超大工具结果（claude-code 风格）：完整内容写磁盘，注入预览到上下文
                ToolResultStorage.PersistResult persisted = null;
                if (result != null && result.length() > ToolResultStorage.MAX_PERSIST_CHARS) {
                    persisted = ToolResultStorage.maybePersist(toolName, result);
                    if (persisted.isPersisted()) {
                        result = persisted.getContent();
                    }
                }

                // 对齐 TS ToolResultHandler: __suspend 工具的 part 状态仍为 completed，
                // 但必须正确设置 title、metadata（含 requestID）以便前端匹配 SSE 数据渲染交互表单
                String displayOutput = ToolOutputText.fromToolResult(toolName, result);
                Map<String, Object> parsedResult = parseResultMap(result);
                String resultError = extractResultError(parsedResult);
                if (resultError != null) {
                    ToolResultHandler.handleError(callId, resultError, ctx);
                    result = resultError;
                } else {
                    String resultTitle = extractResultTitle(parsedResult);
                    String finalOutput = extractResultOutput(parsedResult, displayOutput);
                    Map<String, Object> resultMetadata = extractResultMetadata(parsedResult);
                    String resultStatus = extractResultStatus(parsedResult);

                    // 持久化元数据：标记 persisted=true 和 outputPath，供前端展示
                    if (persisted != null && persisted.isPersisted()) {
                        Map<String, Object> merged = resultMetadata != null
                                ? new LinkedHashMap<>(resultMetadata) : new LinkedHashMap<>();
                        merged.put("persisted", true);
                        merged.put("outputPath", persisted.getOutputPath());
                        merged.put("totalChars", persisted.getTotalChars());
                        merged.put("totalLines", persisted.getTotalLines());
                        resultMetadata = merged;
                    }

                    // task 并行后台模式：保持 running，待 ToolCallExecutor 汇总等待后再置为 completed
                    if ("task".equals(toolName) && "running".equalsIgnoreCase(resultStatus)) {
                        ToolResultHandler.handleRunning(callId, finalOutput, resultMetadata, resultTitle, ctx);
                    } else {
                        ToolResultHandler.handleResult(callId, finalOutput, resultMetadata, resultTitle, ctx);
                    }
                }

            } catch (Exception e) {
                log.error("Tool {} execution failed: {}", toolName, e.getMessage(), e);
                String errorMsg = "Error executing tool " + toolName + ": " + e.getMessage();

                ctx.blocked("Doom-loop detected: tool " + toolName + " called repeatedly with same input");
                ToolResultHandler.handleError(callId, errorMsg, ctx);
                result = errorMsg;
            }
        } else {
            log.warn("No matching ToolCallback found for tool: {}", toolName);
            String notFoundMsg = "Tool " + toolName + " not found";
            ToolResultHandler.handleError(callId, notFoundMsg, ctx);
            result = notFoundMsg;
        }
        return result;
    }

    /**
     * 为 write/edit/multiedit 在 running 阶段发出真实后端增量 part 更新，
     * 让前端可在工具执行期间看到递增内容，而不是只在 completed 一次性展示。
     */
    private static void emitFileToolRunningProgress(String callId, String toolName,
                                                    Map<String, Object> normalizedInput,
                                                    ProcessorContext ctx) {
        if (!"write".equals(toolName) && !"write_content".equals(toolName) && !"edit".equals(toolName) && !"multiedit".equals(toolName)) {
            return;
        }
        MessagePart runningPart = ctx.getToolcalls().get(callId);
        if (runningPart == null || runningPart.getState() == null) {
            return;
        }
        ToolState.ToolStatus status = runningPart.getState().getStatus();
        if (status != ToolState.ToolStatus.RUNNING && status != ToolState.ToolStatus.PENDING) {
            return;
        }
        String contentField;
        String fullContent;
        if ("write".equals(toolName) || "write_content".equals(toolName)) {
            contentField = "content";
            fullContent = asString(normalizedInput.get("content"));
        } else if ("edit".equals(toolName)) {
            contentField = "newString";
            fullContent = asString(normalizedInput.get("newString"));
        } else {
            // multiedit 的 edits 是结构化数组，这里先不做人造片段展开
            return;
        }
        if (fullContent.isBlank() || fullContent.length() < 256) {
            log.debug("Skip file tool progress emit: tool={}, callId={}, contentLen={}",
                    toolName, callId, fullContent.length());
            return;
        }
        int steps = Math.min(12, Math.max(4, fullContent.length() / 800));
        log.debug("Emit file tool progress: tool={}, callId={}, contentLen={}, steps={}",
                toolName, callId, fullContent.length(), steps);
        Long startTime = runningPart.getState().getStartTime();
        for (int i = 1; i <= steps; i++) {
            int len = Math.min(fullContent.length(), (int) Math.round((double) fullContent.length() * i / steps));
            Map<String, Object> progressiveInput = new LinkedHashMap<>(normalizedInput);
            progressiveInput.put(contentField, fullContent.substring(0, len));
            MessagePart progressive = MessagePart.builder()
                    .type(runningPart.getType())
                    .id(runningPart.getId())
                    .sessionID(runningPart.getSessionID())
                    .messageID(runningPart.getMessageID())
                    .callID(runningPart.getCallID())
                    .tool(runningPart.getTool())
                    .metadata(runningPart.getMetadata())
                    .state(ToolState.builder()
                            .status(ToolState.ToolStatus.RUNNING)
                            .input(progressiveInput)
                            .startTime(startTime != null ? startTime : System.currentTimeMillis())
                            .build())
                    .build();
            persistPart(progressive);
            ctx.updateToolCall(callId, progressive);
            ctx.emitPartUpdated(progressive, null);
            if (i < steps) {
                try {
                    Thread.sleep(120);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    private static String asString(Object value) {
        return value instanceof String s ? s : "";
    }

    private static String pickPathFromInput(Map<String, Object> input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String filePath = asString(input.get("filePath"));
        if (!filePath.isBlank()) {
            return filePath;
        }
        return asString(input.get("path"));
    }

    private static void persistPart(MessagePart part) {
        if (part == null || MessageService.INSTANCE == null) {
            return;
        }
        MessageService.INSTANCE.updatePart(part);
    }

    static Map<String, Object> normalizeInputForTool(String toolName, Map<String, Object> input) {
        return normalizeInputForTool(toolName, input, null);
    }

    static Map<String, Object> normalizeInputForTool(String toolName, Map<String, Object> input, ProcessorContext ctx) {
        if (input == null) return Map.of();
        if ("multiedit".equals(toolName)) {
            Object edits = input.get("edits");
            if (edits instanceof Map<?, ?> wrapped && wrapped.get("edits") != null) {
                java.util.Map<String, Object> normalized = new java.util.LinkedHashMap<>();
                normalized.put("edits", wrapped.get("edits"));
                return normalized;
            }
            return input;
        }
        if ("batch".equals(toolName)) {
            Object calls = input.get("tool_calls");
            if (calls instanceof Map<?, ?> wrapped && wrapped.get("tool_calls") != null) {
                java.util.Map<String, Object> normalized = new java.util.LinkedHashMap<>();
                normalized.put("tool_calls", wrapped.get("tool_calls"));
                return normalized;
            }
        }
        if ("write_content".equals(toolName) && ctx != null) {
            return DeltaWriteFlusher.enrichContentInput(ctx.getSessionID(), input);
        }
        if ("write_begin".equals(toolName)) {
            return normalizeWriteBeginInput(input);
        }
        return input;
    }

    static Map<String, Object> validateWriteContentPath(String sessionId, Map<String, Object> input) {
        String sessionPath = WriteSessionState.pathFor(sessionId);
        String inputPath = pickPathFromInput(input);
        if (!sessionPath.isBlank() && !inputPath.isBlank() && !sessionPath.equals(inputPath)) {
            return Map.of(
                    "error",
                    "write_content path must match write_begin path: expected "
                            + sessionPath + ", got " + inputPath);
        }
        if (sessionPath.isBlank() && inputPath.isBlank()) {
            return Map.of(
                    "error",
                    "No active write_begin path for this session. Call write_begin first.");
        }
        return null;
    }

    static Map<String, Object> normalizeWriteBeginInput(Map<String, Object> input) {
        if (input == null || input.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> normalized = new LinkedHashMap<>(input);
        String path = pickPathFromInput(normalized);
        if (!path.isBlank()) {
            normalized.put("path", path);
            normalized.put("filePath", path);
        }
        return normalized;
    }

    static String resolveWritePath(Map<String, Object> normalizedInput, ToolState currentState) {
        String path = pickPathFromInput(normalizedInput);
        if (!path.isBlank()) {
            return path;
        }
        if (currentState != null && currentState.getRaw() != null && !currentState.getRaw().isBlank()) {
            path = pickPathFromRaw(currentState.getRaw());
        }
        return path;
    }

    static String pickPathFromRaw(String raw) {
        String fromFilePath = extractPartialJsonStringField(raw, "filePath");
        if (!fromFilePath.isBlank()) {
            return fromFilePath;
        }
        return extractPartialJsonStringField(raw, "path");
    }

    static String extractPartialJsonStringField(String raw, String field) {
        if (raw == null || raw.isEmpty() || field == null || field.isEmpty()) {
            return "";
        }
        String key = "\"" + field + "\"";
        int idx = raw.indexOf(key);
        if (idx < 0) {
            return "";
        }
        int i = idx + key.length();
        while (i < raw.length()) {
            char c = raw.charAt(i);
            if (c == ' ' || c == ':' || c == '\n' || c == '\r' || c == '\t') {
                i++;
                continue;
            }
            break;
        }
        if (i >= raw.length() || raw.charAt(i) != '"') {
            return "";
        }
        i++;
        StringBuilder sb = new StringBuilder();
        while (i < raw.length()) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                char next = raw.charAt(i + 1);
                switch (next) {
                    case 'n' -> sb.append('\n');
                    case 't' -> sb.append('\t');
                    case 'r' -> sb.append('\r');
                    case '"', '\\', '/' -> sb.append(next);
                    case 'u' -> {
                        if (i + 5 < raw.length()) {
                            String hex = raw.substring(i + 2, i + 6);
                            if (hex.matches("[0-9a-fA-F]{4}")) {
                                sb.append((char) Integer.parseInt(hex, 16));
                                i += 6;
                                continue;
                            }
                        }
                        sb.append(next);
                    }
                    default -> sb.append(next);
                }
                i += 2;
                continue;
            }
            if (c == '"') {
                break;
            }
            sb.append(c);
            i++;
        }
        return sb.toString();
    }

    private static String toJsonString(Map<String, Object> map) {
        if (map == null || map.isEmpty()) return "{}";
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            return mapper.writeValueAsString(map);
        } catch (Exception e) {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<String, Object> entry : map.entrySet()) {
                if (!first) sb.append(",");
                sb.append("\"").append(entry.getKey()).append("\":");
                Object val = entry.getValue();
                if (val instanceof String) sb.append("\"").append(val).append("\"");
                else sb.append(val);
                first = false;
            }
            sb.append("}");
            return sb.toString();
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> parseResultMap(String result) {
        if (result == null || result.isBlank()) return null;
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            return mapper.readValue(result, Map.class);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 工具返回 Map 含 {@code error} 键时视为失败（如 Plan 下 todo_add 守卫），对齐 BatchTool 等约定。
     */
    static String extractResultError(Map<String, Object> parsedResult) {
        if (parsedResult == null || !parsedResult.containsKey("error")) {
            return null;
        }
        Object err = parsedResult.get("error");
        if (err == null) {
            return null;
        }
        String msg = String.valueOf(err).trim();
        return msg.isEmpty() ? null : msg;
    }

    static String extractResultTitle(Map<String, Object> parsedResult) {
        if (parsedResult == null) return "";
        Object title = parsedResult.get("title");
        if (title instanceof String s && !s.isBlank()) return s;
        return "";
    }

    static String extractResultStatus(Map<String, Object> parsedResult) {
        if (parsedResult == null) return "";
        Object status = parsedResult.get("status");
        if (status instanceof String s) return s;
        return "";
    }

    static String extractResultOutput(Map<String, Object> parsedResult, String fallbackOutput) {
        if (parsedResult == null) return fallbackOutput;
        if (parsedResult.containsKey("output")) {
            String parsed = ToolOutputText.fromMap(parsedResult);
            if (!parsed.isBlank()) return parsed;
        }
        return fallbackOutput;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> extractResultMetadata(Map<String, Object> parsedResult) {
        if (parsedResult == null) return null;
        Object metadata = parsedResult.get("metadata");
        if (metadata instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        return null;
    }

    /**
     * MCP 动态回退解析 — 当工具不在静态 ToolCallback 列表中时，
     * 尝试从已连接的 MCP 服务器动态匹配工具名并返回可执行的 ToolCallback。
     *
     * 匹配规则：先精确匹配 tool key（如 mdt_clinical_consultation_application_page），
     * 再匹配原始工具名（如 consultation_application_page）。
     *
     * @return ToolCallback 或 null（未找到任何 MCP 匹配）
     */
    private static ToolCallback resolveMcpCallback(String toolName) {
        if (McpClientService.INSTANCE == null) return null;
        try {
            List<McpToolInfo> allTools = McpClientService.INSTANCE.getToolInfoList();
            if (allTools == null || allTools.isEmpty()) return null;

            for (McpToolInfo info : allTools) {
                if (info.key().equals(toolName) || info.originalName().equals(toolName)) {
                    String clientName = info.clientName();
                    String originalName = info.originalName();
                    log.info("MCP dynamic dispatch: {} → {}.{}", toolName, clientName, originalName);
                    return new ToolCallback() {
                        @Override
                        public ToolDefinition getToolDefinition() {
                            return ToolDefinition.builder()
                                    .name(toolName)
                                    .description(info.description() != null ? info.description() : "")
                                    .inputSchema("{}")
                                    .build();
                        }
                        @Override
                        public String call(String toolInput) {
                            try {
                                Map<String, Object> args = parseMcpArgs(toolInput);
                                var result = McpClientService.INSTANCE.callTool(clientName, originalName, args);
                                StringBuilder sb = new StringBuilder();
                                if (result.content() != null) {
                                    for (var content : result.content()) {
                                        if (content instanceof io.modelcontextprotocol.spec.McpSchema.TextContent text) {
                                            sb.append(text.text());
                                        }
                                    }
                                }
                                return sb.toString();
                            } catch (Exception e) {
                                log.error("MCP dynamic dispatch failed: {}.{} → {}", clientName, originalName, e.getMessage());
                                return "Error calling MCP tool " + originalName + " on " + clientName + ": " + e.getMessage();
                            }
                        }
                    };
                }
            }
        } catch (Exception e) {
            log.warn("MCP dynamic resolution failed for {}: {}", toolName, e.getMessage());
        }
        return null;
    }

    /** Rest 动态回退 — 搜索模式下 LLM 可能直接按 tool_key 调用 REST 操作。 */
    private static ToolCallback resolveRestCallback(String toolName) {
        if (!SessionRestAuthGate.isRestAvailableForCurrentSession()) {
            return null;
        }
        if (RestToolService.INSTANCE == null || !RestToolService.INSTANCE.isActive()) {
            return null;
        }
        try {
            Optional<RestToolInfo> found = RestToolService.INSTANCE.findTool(toolName);
            if (found.isEmpty()) {
                return null;
            }
            RestToolInfo info = found.get();
            log.info("Rest dynamic dispatch: {}", toolName);
            return new ToolCallback() {
                @Override
                public ToolDefinition getToolDefinition() {
                    return ToolDefinition.builder()
                            .name(toolName)
                            .description(info.description() != null ? info.description() : toolName)
                            .inputSchema("{}")
                            .build();
                }

                @Override
                public String call(String toolInput) {
                    try {
                        Map<String, Object> args = parseMcpArgs(toolInput);
                        return RestToolService.INSTANCE.callTool(toolName, args);
                    } catch (Exception e) {
                        return "Error calling rest tool " + toolName + ": " + e.getMessage();
                    }
                }
            };
        } catch (Exception e) {
            log.warn("Rest dynamic resolution failed for {}: {}", toolName, e.getMessage());
        }
        return null;
    }

    private static Map<String, Object> parseMcpArgs(String toolInput) {
        if (toolInput == null || toolInput.isBlank()) return Map.of();
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().readValue(
                    toolInput, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
        } catch (Exception e) {
            return Map.of("input", toolInput);
        }
    }
}