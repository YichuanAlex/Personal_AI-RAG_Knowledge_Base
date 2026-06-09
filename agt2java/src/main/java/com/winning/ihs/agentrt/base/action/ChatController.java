package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.winning.ihs.agentrt.base.agtdto.PromptRequest;
import com.winning.ihs.agentrt.base.agtdto.SessionDatasourceRequest;
import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.chat.dispatch.CommandResult;
import com.winning.ihs.agentrt.chat.dispatch.PromptCommand;
import com.winning.ihs.agentrt.chat.dispatch.PromptShell;
import com.winning.ihs.agentrt.chat.dispatch.ShellResult;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.chat.loop.ToolCallExecutor;
import com.winning.ihs.agentrt.chat.input.CommandInput;
import com.winning.ihs.agentrt.chat.input.ShellInput;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.ProviderConfig;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeBinder;
import com.winning.ihs.agentrt.tools.db.DbScopeResolver;
import com.winning.ihs.agentrt.tools.db.DbScopeResult;
import com.winning.ihs.agentrt.tools.db.DbSessionPreference;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

/**
    * 会话对话与执行路由 — 消息 / 命令 / Shell / 初始化 / 中止
 */
@RestController
@RequestMapping("/session/{sessionID}")
public class ChatController {
    private static final Logger log = LoggerFactory.getLogger(ChatController.class);
    private final ExecutorService executor = Executors.newCachedThreadPool();

    // ── 消息 ──

    /**
        * POST /message
     */
    @PostMapping("/message")
    public Result<Map<String, Object>> prompt(@PathVariable String sessionID,
                                               @RequestBody PromptRequest request) {
        log.info("Prompt received for session {}: {}", sessionID, request.getContent());
        try {
            applyPromptPreferences(sessionID, request);
            String agent = request.getAgent();
            String resolvedModelId = PromptRequestResolver.resolveModelId(request);
            ChatMessage response = PromptService.INSTANCE.prompt(sessionID, request.getContent(), agent, resolvedModelId);
            if (response == null) {
                return Result.error("No response generated");
            }
            String content = response.getParts().stream()
                    .filter(p -> p.getType() == MsgPartType.TEXT)
                    .map(p -> p.getText())
                    .findFirst()
                    .orElse("");
            boolean suspended = response.getParts().stream()
                    .anyMatch(p -> p.getType() == MsgPartType.TOOL
                            && p.getState() != null
                            && p.getState().getOutput() != null
                            && ToolCallExecutor.isSuspendResult(
                                    p.getState().getOutput(), p.getTool()));
            return Result.success(Map.of("content", content,
                    "messageId", response.getInfo().getId(),
                    "finishReason", response.getInfo().getFinish() != null ? response.getInfo().getFinish() : "unknown",
                    "suspended", suspended));
        } catch (IllegalStateException e) {
            log.error("Session busy for {}: {}", sessionID, e.getMessage());
            return Result.error(409, e.getMessage());
        } catch (Exception e) {
            log.error("Prompt error for session {}: {}", sessionID, e.getMessage(), e);
            return Result.error("Prompt failed: " + e.getMessage());
        }
    }

    /**
        * POST /prompt_stream
     */
    @PostMapping("/prompt_stream")
    public SseEmitter promptStream(@PathVariable String sessionID,
                                    @RequestBody PromptRequest request) {
        log.info("Stream prompt received for session {}: {}", sessionID, request.getContent());
        SseEmitter emitter = GlobalBus.INSTANCE.createEmitter("stream-" + sessionID);
        final String capturedUserId = RequestCtx.currentUserId();
        final String capturedProviderId = RequestCtx.currentProviderId();
        executor.submit(() -> runWithRequestContext(sessionID, capturedUserId, capturedProviderId, () -> {
            try {
                String agent = request.getAgent();
                String resolvedModelId = PromptRequestResolver.resolveModelId(request);
                ChatMessage response = PromptService.INSTANCE.prompt(sessionID, request.getContent(), agent, resolvedModelId);
                String content = response != null ? response.getParts().stream()
                        .filter(p -> p.getType() == MsgPartType.TEXT)
                        .map(p -> p.getText())
                        .findFirst()
                        .orElse("") : "";
                emitter.send(SseEmitter.event().name("start").data(Map.of("sessionID", sessionID)));
                emitter.send(SseEmitter.event().name("assistant").data(Map.of("content", content)));
                emitter.send(SseEmitter.event().name("done").data(Map.of("sessionID", sessionID)));
                emitter.complete();
            } catch (Exception e) {
                try {
                    emitter.send(SseEmitter.event().name("error").data(Map.of("message", e.getMessage())));
                    emitter.completeWithError(e);
                } catch (Exception ignored) {}
            }
        }));
        return emitter;
    }

    /**
        * POST /prompt_async
     */
    @PostMapping("/prompt_async")
    public ResponseEntity<Void> promptAsync(@PathVariable String sessionID,
                                            @RequestBody PromptRequest request,
                                            @RequestParam(required = false) String directory) {
        log.info("Async prompt received for session {}: {}", sessionID, request.getContent());
        applyPromptPreferences(sessionID, request);
        String resolvedModelId = PromptRequestResolver.resolveModelId(request);
        final String workspaceDir = resolveWorkspaceDirectory(directory, sessionID);
        final String capturedUserId = RequestCtx.currentUserId();
        final String capturedProviderId = RequestCtx.currentProviderId();
        executor.submit(() -> runWithRequestContext(sessionID, capturedUserId, capturedProviderId, () ->
                InstanceContext.run(workspaceDir, () -> {
            try {
                PromptService.INSTANCE.prompt(sessionID, request.getContent(), request.getAgent(), resolvedModelId, request.getSystem());
                // prompt.complete / prompt.error are already broadcast by MainLoopRunner's finally block;
                // no need to broadcast a duplicate prompt_complete here
            } catch (Exception e) {
                // Fallback for errors that occur outside MainLoopRunner (e.g., in promptInternal before mainLoop)
                // MainLoopRunner errors are caught inside its while loop and broadcast prompt_error via SSE
                String stackTrace = e.toString();
                if (e.getCause() != null) stackTrace += " | Cause: " + e.getCause().toString();
                GlobalBus.INSTANCE.broadcast("prompt_error", Map.of(
                        "type", "prompt_error",
                        "properties", Map.of("sessionID", sessionID, "error", e.getMessage(), "stackTrace", stackTrace)));
                log.error("Prompt async error (outside MainLoopRunner): {}", stackTrace);
                SessionStateTracker.INSTANCE.finish(sessionID);
            }
        })));
        return ResponseEntity.noContent().build();
    }

    /**
        * POST /todo/execute_async — 后台执行单条待办 prompt（合成 user 消息，不在会话区展示输入文本）
        * 待办队列推进与状态变更由前端编排器负责（PUT /todo/{id}）；本端点只跑一轮 Agent 主循环
     */
    @PostMapping("/todo/execute_async")
    public ResponseEntity<Void> executeTodoAsync(@PathVariable String sessionID,
                                                 @RequestBody PromptRequest request,
                                                 @RequestParam(required = false) String directory) {
        try {
            String content = request.getContent() != null ? request.getContent().trim() : "";
            if (content.isEmpty()) {
                return ResponseEntity.badRequest().build();
            }
            String enrichedContent = com.winning.ihs.agentrt.chat.loop.TodoTurnGuard.enrichExecutionPrompt(sessionID, content);
            log.info("Async todo execute received for session {}: {}", sessionID, enrichedContent);
            applyPromptPreferences(sessionID, request);
            String resolvedModelId = PromptRequestResolver.resolveModelId(request);
            final String workspaceDir = resolveWorkspaceDirectory(directory, sessionID);
            final String capturedUserId = RequestCtx.currentUserId();
            final String capturedProviderId = RequestCtx.currentProviderId();
            executor.submit(() -> runWithRequestContext(sessionID, capturedUserId, capturedProviderId, () ->
                    InstanceContext.run(workspaceDir, () -> {
                try {
                    PromptService.INSTANCE.promptSyntheticUser(
                            sessionID, enrichedContent, request.getAgent(), resolvedModelId, request.getSystem());
                    // prompt.complete / prompt.error are already broadcast by MainLoopRunner's finally block
                } catch (Exception e) {
                    String stackTrace = e.toString();
                    if (e.getCause() != null) stackTrace += " | Cause: " + e.getCause().toString();
                    GlobalBus.INSTANCE.broadcast("prompt_error", Map.of(
                            "type", "prompt_error",
                            "properties", Map.of("sessionID", sessionID, "error", e.getMessage(), "stackTrace", stackTrace)));
                    log.error("Todo execute async error (outside MainLoopRunner): {}", stackTrace);
                    SessionStateTracker.INSTANCE.finish(sessionID);
                }
            })));
            return ResponseEntity.noContent().build();
        } catch (Throwable t) {
            log.error("Todo execute async endpoint failed for session {}: {}", sessionID, t.toString(), t);
            return ResponseEntity.internalServerError().build();
        }
    }

    private static String resolveWorkspaceDirectory(String queryDirectory, String sessionId) {
        if (queryDirectory != null && !queryDirectory.isBlank()) {
            return queryDirectory.trim();
        }
        String fromCtx = InstanceContext.get();
        if (fromCtx != null && !fromCtx.isBlank()) {
            return fromCtx;
        }
        Session session = SessionService.INSTANCE.getById(sessionId);
        if (session != null && session.getDirectory() != null && !session.getDirectory().isBlank()) {
            return session.getDirectory().trim();
        }
        return Instance.directory();
    }

    // ── 命令与 Shell ──

    /**
        * POST /command — 执行命名命令（如 init、review、/commit）
     */
    @PostMapping("/command")
    public Result<Map<String, Object>> command(@PathVariable String sessionID,
                                                @RequestBody Map<String, Object> body) {
        String commandName = (String) body.get("command");
        String arguments = (String) body.get("arguments");
        String agent = (String) body.get("agent");
        String model = (String) body.get("model");
        log.info("Command received for session {}: command={}, arguments={}", sessionID, commandName, arguments);
        try {
            CommandInput input = new CommandInput();
            input.sessionID = sessionID;
            input.command = commandName;
            input.arguments = arguments;
            input.agent = agent;
            String[] resolved = resolveModel(model);
            if (resolved != null) {
                input.providerID = resolved[0];
                input.modelID = resolved[1];
            }
            CommandResult result = PromptCommand.promptCommand(input, null);
            if (result == null) {
                return Result.error("Command execution returned no result");
            }
            String content = result.getParts() != null ? result.getParts().stream()
                    .filter(p -> p.getType() == MsgPartType.TEXT)
                    .map(p -> p.getText())
                    .findFirst()
                    .orElse("") : "";
            return Result.success(Map.of(
                    "content", content,
                    "messageId", result.getInfo() != null ? result.getInfo().getId() : "",
                    "finishReason", result.getInfo() != null && result.getInfo().getFinish() != null
                            ? result.getInfo().getFinish() : "unknown",
                    "partsCount", result.getParts() != null ? result.getParts().size() : 0
            ));
        } catch (IllegalArgumentException e) {
            log.error("Command error for session {}: {}", sessionID, e.getMessage());
            return Result.error(400, e.getMessage());
        } catch (IllegalStateException e) {
            log.error("Session busy for command {}: {}", sessionID, e.getMessage());
            return Result.error(409, e.getMessage());
        } catch (Exception e) {
            log.error("Command execution error for session {}: {}", sessionID, e.getMessage(), e);
            return Result.error("Command execution failed: " + e.getMessage());
        }
    }

    /**
        * POST /shell — 执行 shell 命令
     */
    @PostMapping("/shell")
    public Result<Map<String, Object>> shell(@PathVariable String sessionID,
                                              @RequestBody Map<String, String> body) {
        String command = body.get("command");
        String agent = body.getOrDefault("agent", "build");
        String model = body.get("model");
        log.info("Shell command for session {}: command={}", sessionID, command);
        try {
            ShellInput input = new ShellInput(sessionID);
            input.command = command;
            input.agent = agent;
            String[] resolved = resolveModel(model);
            if (resolved != null) {
                input.providerID = resolved[0];
                input.modelID = resolved[1];
            }
            ShellResult result = PromptShell.promptShell(input);
            if (result == null) {
                return Result.error("Shell execution returned no result");
            }
            String output = result.getParts() != null ? result.getParts().stream()
                    .filter(p -> p.getType() == MsgPartType.TOOL)
                    .map(p -> p.getState() != null && p.getState().getOutput() != null
                            ? p.getState().getOutput() : "")
                    .findFirst()
                    .orElse("") : "";
            return Result.success(Map.of(
                    "output", output,
                    "messageId", result.getInfo() != null ? result.getInfo().getId() : "",
                    "finishReason", result.getInfo() != null && result.getInfo().getFinish() != null
                            ? result.getInfo().getFinish() : "completed"
            ));
        } catch (IllegalStateException e) {
            log.error("Session busy for shell {}: {}", sessionID, e.getMessage());
            return Result.error(409, e.getMessage());
        } catch (Exception e) {
            log.error("Shell execution error for session {}: {}", sessionID, e.getMessage(), e);
            return Result.error("Shell execution failed: " + e.getMessage());
        }
    }

    // ── 数据源 ──

    /**
     * GET /datasources — 当前 Scope 可用数据源（需 agent 绑定 Scope）
     */
    @GetMapping("/datasources")
    public Result<Map<String, Object>> listDatasources(@PathVariable String sessionID,
                                                       @RequestParam(required = false) String agent) {
        bindAgentForDatasourceScope(agent);
        DbScopeResult scope = DbScopeResolver.resolveForRequest();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("count", scope.datasources().size());
        body.put("default", scope.defaultName());
        body.put("selected", scope.effectiveName());
        body.put("scope", scope.scopeKey());
        body.put("items", scope.toPublicList());
        return Result.success(body);
    }

    /**
     * PATCH /datasources — 切换会话默认数据源
     */
    @PatchMapping("/datasources")
    public Result<Map<String, Object>> updateDatasource(@PathVariable String sessionID,
                                                        @RequestBody SessionDatasourceRequest request,
                                                        @RequestParam(required = false) String agent) {
        bindAgentForDatasourceScope(agent);
        DbScopeResult scope = DbScopeResolver.resolveForRequest();
        if (!scope.hasAny()) {
            return Result.error(404, "No datasource configured in current scope");
        }
        String selected = request != null ? request.getSelected() : null;
        if (selected == null || selected.isBlank()) {
            return Result.error(400, "selected datasource is required");
        }
        if (!scope.datasources().containsKey(selected.trim())) {
            return Result.error(400, "Unknown datasource: " + selected + ". Available: "
                    + scope.datasources().keySet());
        }
        DbSessionPreference.setSelected(sessionID, selected.trim());
        DbScopeResult updated = DbScopeResolver.resolveForRequest();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("selected", updated.effectiveName());
        body.put("items", updated.toPublicList());
        return Result.success(body);
    }

    private static void applyPromptPreferences(String sessionID, PromptRequest request) {
        if (request == null) {
            return;
        }
        DbSessionPreference.applyFromPrompt(sessionID, request.getDatasource());
    }

    private static void bindAgentForDatasourceScope(String agentName) {
        if (agentName != null && !agentName.isBlank()) {
            DgSpaceRuntimeBinder.bindForAgentName(agentName.trim());
        }
    }

    // ── 会话控制 ──

    /**
        * POST /init — 初始化会话（如生成 AGENTS.md）
     */
    @PostMapping("/init")
    public Result<Boolean> initSession(@PathVariable String sessionID,
                                        @RequestBody(required = false) Map<String, Object> body) {
        log.info("Initializing session: {}", sessionID);
        return Result.success(true);
    }

    /**
        * POST /abort — 中止当前推理循环
     */
    @PostMapping("/abort")
    public Result<Boolean> abortSession(@PathVariable String sessionID) {
        if (PromptService.INSTANCE != null) {
            PromptService.INSTANCE.requestAbort(sessionID);
        } else {
            SessionStateTracker.INSTANCE.finish(sessionID);
        }
        log.info("Session aborted: {}", sessionID);
        return Result.success(true);
    }

    // ── 工具方法 ──

    /**
        * 解析 model 字符串（providerID/modelKey 格式），查找 provider 配置中的实际模型 ID
        * 与 PromptRequestResolver 逻辑一致，适用于 command/shell 的 Map 请求体
        * 返回 [providerID, resolvedModelID]，model 为 null 时返回 null
     */
    private static String[] resolveModel(String model) {
        if (model == null) return null;
        int slashIndex = model.indexOf('/');
        if (slashIndex > 0) {
            String providerId = model.substring(0, slashIndex);
            String modelKey = model.substring(slashIndex + 1);
            ProviderConfig config = AgentRTProp.INSTANCE.getProvider().get(providerId);
            if (config != null && config.getModels() != null) {
                ProviderConfig.ModelConfig modelConfig = config.getModels().get(modelKey);
                if (modelConfig != null && modelConfig.getId() != null) {
                    return new String[]{providerId, modelConfig.getId()};
                }
            }
            return new String[]{providerId, modelKey};
        }
        return new String[]{null, model};
    }

    private static void runWithRequestContext(String sessionId, String userId, String providerId, Runnable action) {
        RequestCtx.setCurrent(sessionId, userId, providerId);
        try {
            action.run();
        } finally {
            RequestCtx.clear();
        }
    }
}