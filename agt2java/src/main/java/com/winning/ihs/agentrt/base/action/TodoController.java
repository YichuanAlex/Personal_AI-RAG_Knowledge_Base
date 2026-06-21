package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.winning.ihs.agentrt.base.agtdto.PromptRequest;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchState;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.core.gurad.TodoTurnGuard;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.sess.content.ExecutionIntent;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;


/**
 * 待办（Todo）执行与编排 — 从 ChatController 拆分，职责独立。
 */
@RestController
@RequestMapping("/session/{sessionID}")
public class TodoController {
    private static final Logger log = LoggerFactory.getLogger(TodoController.class);

    // ── 待办执行 ──

    /**
     * POST /todo/execute_async — 后台执行单条待办 prompt（合成 user 消息，不在会话区展示输入文本）。
     * 待办队列推进与状态变更由前端编排器负责（PUT /todo/{id}）；本端点只跑一轮 Agent 主循环。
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
            String enrichedContent = TodoTurnGuard.enrichExecutionPrompt(sessionID, content);
            log.info("Async todo execute received for session {}: {}", sessionID, enrichedContent);
            String resolvedModelId = PromptRequestResolver.resolveModelId(request);
            final String workspaceDir = ChatController.resolveWorkspaceDirectory(directory, sessionID);
            final String capturedUserId = RequestCtx.currentUserId();
            final String capturedProviderId = RequestCtx.currentProviderId();
            ChatController.SHARED_EXECUTOR.submit(new Runnable() {
                @Override
                public void run() {
                    runExecuteTodoAsyncInContext(sessionID, capturedUserId, capturedProviderId, workspaceDir, enrichedContent, request, resolvedModelId);
                }
            });
            return ResponseEntity.noContent().build();
        } catch (Throwable t) {
            log.error("Todo execute async endpoint failed for session {}: {}", sessionID, t.toString(), t);
            return ResponseEntity.internalServerError().build();
        }
    }

    // ── 待办编排器 API ──

    /**
     * POST /todo/orchestrate — 手动启动/恢复/暂停待办编排器。
     */
    @PostMapping("/todo/orchestrate")
    public ResponseEntity<Map<String, Object>> orchestrate(@PathVariable String sessionID,
                                                           @RequestBody Map<String, Object> body) {
        try {
            String action = (String) body.getOrDefault("action", "start");
            String scope = (String) body.getOrDefault("scope", "ALL");
            Integer count = body.get("count") instanceof Number ? ((Number) body.get("count")).intValue() : null;
            String agent = (String) body.getOrDefault("agent", "build");

            TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sessionID);

            switch (action.trim().toLowerCase()) {
                case "start":
                    ExecutionIntent.Info intent = new ExecutionIntent.Info();
                    intent.setSessionId(sessionID);
                    intent.setAutoExecute(true);
                    String triggerStr = (String) body.getOrDefault("trigger", "MANUAL");
                    ExecutionIntent.Trigger trigger = parseTrigger(triggerStr);
                    intent.setTrigger(trigger);
                    intent.setScope(parseScope(scope));
                    intent.setCount(count);
                    intent.setAgent(agent);

                    boolean started = orchestrator.start(intent);
                    if (!started && orchestrator.getState() == TodoOrchState.RUNNING) {
                        started = true;
                    }
                    return ResponseEntity.ok(Map.of(
                            "started", started,
                            "state", orchestrator.getState().name(),
                            "progress", orchestrator.getProgress().toMap()
                    ));
                case "resume":
                    boolean resumed = orchestrator.resume();
                    return ResponseEntity.ok(Map.of(
                            "resumed", resumed,
                            "state", orchestrator.getState().name(),
                            "progress", orchestrator.getProgress().toMap()
                    ));
                case "pause":
                    orchestrator.pause();
                    return ResponseEntity.ok(Map.of(
                            "paused", true,
                            "state", orchestrator.getState().name()
                    ));
                default:
                    return ResponseEntity.badRequest().body(Map.of("error", "Invalid action: " + action));
            }
        } catch (Exception e) {
            log.error("Orchestrate endpoint failed for session {}: {}", sessionID, e.getMessage());
            return ResponseEntity.internalServerError().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * GET /todo/orchestrate/status — 查询编排器当前状态与进度。
     */
    @GetMapping("/todo/orchestrate/status")
    public ResponseEntity<Map<String, Object>> orchestrateStatus(@PathVariable String sessionID) {
        TodoOrchestrator orchestrator = TodoOrchestrator.forSession(sessionID);
        return ResponseEntity.ok(Map.of(
                "state", orchestrator.getState().name(),
                "progress", orchestrator.getProgress().toMap()
        ));
    }

    // ── 提取方法体（替代箭头函数，方便调试断点） ──

    private void runExecuteTodoAsyncInContext(String sessionID, String userId, String providerId,
                                               String workspaceDir, String enrichedContent,
                                               PromptRequest request, String resolvedModelId) {
        RequestCtx.runWithContext(sessionID, userId, providerId, new Runnable() {
            @Override
            public void run() {
                InstanceContext.run(workspaceDir, new Runnable() {
                    @Override
                    public void run() {
                        doExecuteTodoAsync(sessionID, enrichedContent, request, resolvedModelId);
                    }
                });
            }
        });
    }

    private void doExecuteTodoAsync(String sessionID, String enrichedContent,
                                     PromptRequest request, String resolvedModelId) {
        try {
            ChatService.INSTANCE.promptSyntheticUser(
                    sessionID, enrichedContent, request.getAgent(), resolvedModelId, request.getSystem());
        } catch (Exception e) {
            String stackTrace = e.toString();
            if (e.getCause() != null) stackTrace += " | Cause: " + e.getCause().toString();
            GlobalBus.INSTANCE.broadcast("prompt_error", Map.of(
                    "type", "prompt_error",
                    "properties", Map.of("sessionID", sessionID, "error", e.getMessage(), "stackTrace", stackTrace)));
            log.error("Todo execute async error (outside MainLoopRunner): {}", stackTrace);
            SessionStateTracker.INSTANCE.finish(sessionID);
        }
    }

    // ── 工具方法 ──

    private static ExecutionIntent.Scope parseScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return ExecutionIntent.Scope.ALL;
        }
        try {
            return ExecutionIntent.Scope.valueOf(scope.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ExecutionIntent.Scope.ALL;
        }
    }

    private static ExecutionIntent.Trigger parseTrigger(String trigger) {
        if (trigger == null || trigger.isBlank()) {
            return ExecutionIntent.Trigger.MANUAL;
        }
        try {
            return ExecutionIntent.Trigger.valueOf(trigger.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ExecutionIntent.Trigger.MANUAL;
        }
    }
}
