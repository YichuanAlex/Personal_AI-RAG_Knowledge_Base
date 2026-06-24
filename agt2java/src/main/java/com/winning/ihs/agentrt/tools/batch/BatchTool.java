package com.winning.ihs.agentrt.tools.batch;

import com.winning.ihs.agentrt.tools.base.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.space.WorkspaceRef;
import com.winning.ihs.agentrt.core.gurad.BatchPathGuard;
import com.winning.ihs.agentrt.core.interact.InteractRequest;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.tool.ToolCallback;
import com.winning.ihs.agentrt.chat.service.ChatService;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.Callable;

/**
 * Batch tool — mirrors TS agent/tools/agent/BatchTool.ts 1:1.
 */
public class BatchTool extends OtherTool {

    private static final String PROMPT_EN =
            "Executes multiple independent tool calls concurrently to reduce latency.\n\n" +
            "Payload Format (JSON array): [{tool, parameters}, ...]\n\n" +
            "Notes: 1-25 tool calls per batch, all in parallel (order NOT guaranteed), partial failures don't stop others, no nested batch.\n\n" +
            "Allowed (if registered): read, write, edit, multiedit, apply_patch, bash, list, glob, grep, websearch, webfetch, mcp_status, etc.\n" +
            "Denied: batch (nested), todo_get/todo_add, task, ask_question, await_surface, display_surface.\n\n" +
            "Important: batch does NOT support task delegation. If you need multiple subagents, emit multiple task calls directly in one turn.\n\n" +
            "File mutations in batch (write, edit, multiedit, apply_patch):\n" +
            "- CRITICAL: each file path may appear in at most ONE mutating tool call per batch (enforced at runtime).\n" +
            "- Same file, multiple edits: use ONE multiedit (edits run sequentially inside that call).\n" +
            "- Never batch write+edit, write+apply_patch, edit+edit, etc. on the same path in parallel.\n" +
            "- apply_patch uses patch text on disk (NOT git); one apply_patch may touch multiple different files.\n" +
            "- read/glob/grep: safe to parallelize freely.\n\n" +
            "MCP (mcp_help / mcp_call): within one batch, all mcp_help run before any mcp_call (input order ignored).\n\n" +
            "When NOT to use batch: ops needing prior tool output, flow/interaction tools.";
    private static final String PROMPT_ZH =
            "并发执行多个独立的工具调用以减少延迟。\n\n" +
            "载荷格式（JSON 数组）：[{tool, parameters}, ...]\n\n" +
            "说明：每批次 1-25 个调用，全部并行启动（不保证顺序），部分失败不影响其他调用，不支持嵌套 batch。\n\n" +
            "默认允许（已注册即可）：read、write、edit、multiedit、apply_patch、bash、list、glob、grep、websearch、webfetch、mcp_status 等。\n" +
            "默认禁止：batch（嵌套）、todo_get/todo_add、task、ask_question、await_surface、display_surface。\n\n" +
            "重要：batch 不支持 task 委派；如需多个子智能体并行，请在同一轮直接发起多个 task 调用。\n\n" +
            "批处理中的文件修改（write、edit、multiedit、apply_patch）：\n" +
            "- 硬性规则：同一文件路径在一个 batch 里只能出现在一个写类工具调用中（运行时会校验）。\n" +
            "- 同一文件多处修改：只用一次 multiedit（工具内部按顺序执行）。\n" +
            "- 禁止对同一路径并行 write+edit、write+apply_patch、edit+edit 等任意组合。\n" +
            "- apply_patch 用补丁文本直写磁盘（不依赖 Git）；一次 apply_patch 可改多个不同文件。\n" +
            "- read/glob/grep：只读，可随意并行。\n\n" +
            "MCP（mcp_help / mcp_call）：同批 batch 会先完成全部 mcp_help，再执行 mcp_call（勿依赖入参顺序）。\n\n" +
            "不适用 batch：依赖上一步输出的操作、流程/交互类工具。";
    /** 遗留别名 — AgentToolRegistry 已按 batchEligibility 收集主 ID */
    private static final Set<String> LEGACY_DENIED_ALIASES = Set.of(
            "todo_read", "todo_write", "askquestion"
    );
    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }

    @Override
    public ToolInfo info() {
        return infoFromPrompts(null, PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public BatchEligibility batchEligibility() {
        return BatchEligibility.DENY;
    }


    public BatchTool() { INSTANCE = this; }
    public static volatile BatchTool INSTANCE; // 单例实例
    private static final Logger log = LoggerFactory.getLogger(BatchTool.class); // 日志器
    private final BatchInputParser parser = new BatchInputParser(); // 输入解析器
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
    public static final String TOOL_ID = "batch"; // 工具 ID

    private record WorkerContext(
            String sessionId,
            String userId,
            String providerId,
            String workspaceScope,
            WorkspaceRef dgSpaceRef,
            Path skillReadRoot,
            String instanceDirectory,
            InteractRequest.ToolContext toolContext,
            String agentName,
            String modelId) {

        static WorkerContext capture() {
            RequestCtx ctx = RequestCtx.getCurrent();
            return new WorkerContext(
                    ctx != null ? ctx.getSessionId() : null,
                    ctx != null ? ctx.getUserId() : null,
                    ctx != null ? ctx.getProviderId() : null,
                    ctx != null ? ctx.getWorkspaceScope() : null,
                    RequestCtx.currentDgSpaceRef(),
                    RequestCtx.currentSkillReadRoot(),
                    InstanceContext.get(),
                    ContextHolder.get(),
                    ContextHolder.getAgentName(),
                    ContextHolder.getModelID());
        }

        void apply() {
            if (sessionId != null) {
                RequestCtx.setCurrent(sessionId, userId, providerId, workspaceScope);
                if (dgSpaceRef != null) {
                    RequestCtx.setDgSpaceRef(dgSpaceRef);
                }
                if (skillReadRoot != null) {
                    RequestCtx.setSkillReadRoot(skillReadRoot);
                }
            }
            if (instanceDirectory != null && !instanceDirectory.isBlank()) {
                InstanceContext.set(instanceDirectory);
                RequestCtx.captureSessionDirectory();
            }
            if (toolContext != null) {
                ContextHolder.set(toolContext);
            }
            if (sessionId != null) {
                ContextHolder.setSessionID(sessionId);
            }
            if (agentName != null) {
                ContextHolder.setAgentName(agentName);
            }
            if (modelId != null) {
                ContextHolder.setModelID(modelId);
            }
        }

        void clear() {
            RequestCtx.clear();
            InstanceContext.clear();
            ContextHolder.clear();
        }
    }

    @Tool(name = "batch", description = "Parallel independent tool calls. Task delegation is NOT supported in batch: emit multiple task calls directly in one turn. Each file path may only be mutated once per batch (write/edit/multiedit/apply_patch); use one multiedit for multiple edits on the same file.")
    public Map<String, Object> batch(
            @ToolParam(description = "Batch calls input. Supports [{tool, parameters}] or {tool_calls:[...]} format") Object tool_calls) {
        log.info("=== Tool call: batch ===");
        try {
            List<BatchInputParser.BatchCall> calls = parser.parseBatchCalls(tool_calls);
            if (calls.isEmpty()) return Map.of("error", "No valid tool calls provided", "resultsProcessed", 0);
            if (calls.size() > 25) return Map.of("error", "Too many tool calls (max 25)", "resultsProcessed", 0);
            String pathConflict = BatchPathGuard.validateUniqueMutationPaths(calls);
            if (pathConflict != null) return Map.of("error", pathConflict, "resultsProcessed", 0);
            WorkerContext workerContext = WorkerContext.capture();
            List<ToolCallback> availableCallbacks = getAvailableToolCallbacks();
            List<Map<String, Object>> results = executeBatchCalls(calls, workerContext, availableCallbacks);
            int successes = 0;
            int failures = 0;
            for (Map<String, Object> result : results) {
                if (isFailedCallResult(result)) {
                    failures++;
                } else {
                    successes++;
                }
            }
            return Map.of("results", results, "totalCalls", calls.size(), "successes", successes, "failures", failures);
        } catch (Exception e) {
            log.error("batch error: {}", e.getMessage());
            return Map.of("error", "Batch execution failed: " + e.getMessage(), "resultsProcessed", 0);
        }
    }

    /**
     * 两阶段并行：先跑非 {@code mcp_call}（含 {@code mcp_help}），再跑 {@code mcp_call}，
     * 保证同批 batch 内 McpHelpGate 已记录 help 后再 call。
     */
    private List<Map<String, Object>> executeBatchCalls(
            List<BatchInputParser.BatchCall> calls,
            WorkerContext workerContext,
            List<ToolCallback> availableCallbacks) {
        int size = calls.size();
        List<Map<String, Object>> results = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            results.add(null);
        }
        List<Integer> prelude = new ArrayList<>();
        List<Integer> mcpCalls = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            if (isMcpCallTool(calls.get(i).tool)) {
                mcpCalls.add(i);
            } else {
                prelude.add(i);
            }
        }
        runBatchPhase(calls, prelude, results, workerContext, availableCallbacks);
        runBatchPhase(calls, mcpCalls, results, workerContext, availableCallbacks);
        return results;
    }

    private static boolean isMcpCallTool(String toolName) {
        return "mcp_call".equals(BatchPathGuard.canonicalToolName(toolName));
    }

    private void runBatchPhase(
            List<BatchInputParser.BatchCall> calls,
            List<Integer> indices,
            List<Map<String, Object>> results,
            WorkerContext workerContext,
            List<ToolCallback> availableCallbacks) {
        if (indices.isEmpty()) {
            return;
        }
        ExecutorService executor = Executors.newFixedThreadPool(Math.min(indices.size(), 10));
        try {
            List<Future<Void>> futures = new ArrayList<>(indices.size());
            for (int index : indices) {
                BatchInputParser.BatchCall call = calls.get(index);
                futures.add(executor.submit(() -> {
                    Map<String, Object> result = runWithWorkerContext(
                            workerContext, () -> executeSingleCall(call, availableCallbacks));
                    synchronized (results) {
                        results.set(index, result);
                    }
                    return null;
                }));
            }
            for (Future<Void> future : futures) {
                try {
                    future.get(60, TimeUnit.SECONDS);
                } catch (Exception e) {
                    future.cancel(true);
                }
            }
        } finally {
            executor.shutdownNow();
        }
        for (int index : indices) {
            if (results.get(index) == null) {
                results.set(index, batchResult(
                        calls.get(index).tool,
                        "error",
                        null,
                        "Call timed out or failed",
                        60_000L));
            }
        }
    }

    private static Map<String, Object> batchResult(
            String tool,
            String status,
            Object result,
            String error,
            long durationMs) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("tool", tool);
        row.put("status", status);
        if (error != null && !error.isBlank()) {
            row.put("error", error);
        } else {
            row.put("result", result != null ? result : "");
        }
        if (durationMs >= 0) {
            row.put("durationMs", durationMs);
        }
        return row;
    }

    private Map<String, Object> runWithWorkerContext(WorkerContext workerContext, Callable<Map<String, Object>> action) {
        workerContext.apply();
        try {
            return action.call();
        } catch (Exception e) {
            return Map.of("error", "Call failed: " + e.getMessage(), "status", "error", "durationMs", 0L);
        } finally {
            workerContext.clear();
        }
    }

    private boolean isFailedCallResult(Map<String, Object> result) {
        if (result.containsKey("error")) {
            return true;
        }
        if (!"success".equals(result.get("status"))) {
            return true;
        }
        Object payload = result.get("result");
        if (!(payload instanceof String json) || json.isBlank()) {
            return false;
        }
        try {
            var node = objectMapper.readTree(json);
            return node.has("error") && !node.get("error").asText("").isBlank();
        } catch (Exception ignored) {
            return false;
        }
    }

    private Map<String, Object> executeSingleCall(BatchInputParser.BatchCall call, List<ToolCallback> callbacks) {
        long startedAt = System.currentTimeMillis();
        try {
            String canonicalTool = BatchPathGuard.canonicalToolName(call.tool);
            String guardError = validateToolAllowed(canonicalTool);
            if (guardError != null) {
                return batchResult(call.tool, "error", null, guardError, elapsedMs(startedAt));
            }
            ToolCallback matching = callbacks.stream()
                    .filter(cb -> cb.getToolDefinition().name().equals(canonicalTool)).findFirst().orElse(null);
            if (matching != null) {
                String argsJson = toJson(call.parameters);
                String result = matching.call(argsJson);
                return batchResult(call.tool, "success", result != null ? result : "", null, elapsedMs(startedAt));
            }
            Object toolResult = invokeToolByName(canonicalTool, toJson(call.parameters));
            if (toolResult != null) {
                return batchResult(call.tool, "success", toolResult.toString(), null, elapsedMs(startedAt));
            }
            return batchResult(call.tool, "error", null, "Tool not found: " + call.tool, elapsedMs(startedAt));
        } catch (Exception e) {
            return batchResult(call.tool, "error", null, e.getMessage(), elapsedMs(startedAt));
        }
    }

    private static long elapsedMs(long startedAt) {
        return Math.max(0L, System.currentTimeMillis() - startedAt);
    }

    private String validateToolAllowed(String toolName) {
        String normalized = BatchPathGuard.canonicalToolName(toolName);
        if (normalized.isEmpty()) return "Tool name is empty";
        if ("task".equals(normalized)) {
            return "batch 不支持 task；请在同一轮直接发起多个 task 调用（每个 task 独立一条）。";
        }
        if (resolveDeniedTools().contains(normalized)) {
            return "Tool is not allowed in batch: " + toolName;
        }
        return null;
    }

    private Set<String> resolveDeniedTools() {
        Set<String> denied = new HashSet<>(AgentToolRegistry.batchDeniedToolIds());
        denied.addAll(LEGACY_DENIED_ALIASES);
        String extra = System.getenv("AGENTRT_BATCH_DENY_TOOLS");
        if (extra != null && !extra.isBlank()) {
            Arrays.stream(extra.split(","))
                    .map(String::trim)
                    .map(String::toLowerCase)
                    .filter(s -> !s.isBlank())
                    .forEach(denied::add);
        }
        return denied;
    }

    private Object invokeToolByName(String toolName, String paramsJson) {
        return null;
    }

    private List<ToolCallback> getAvailableToolCallbacks() {
        if (ChatService.INSTANCE == null) return List.of();
        List<ToolCallback> callbacks = ChatService.INSTANCE.getBuiltinToolCallbacks();
        return callbacks != null ? callbacks : List.of();
    }

    private String toJson(Map<String, Object> params) throws com.fasterxml.jackson.core.JsonProcessingException {
        return objectMapper.writeValueAsString(params != null ? params : Map.of());
    }
}