package com.winning.ihs.agentrt.chat.handler;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.base.service.PermissionEvaluationService;
import com.winning.ihs.agentrt.base.service.PermissionService;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.tools.base.ContextHolder;


/**
 * 权限门控 — 处理工具调用的权限检查和 human-in-the-loop 等待逻辑。
 *
 * 从 ToolCallHandler.java 提取：权限检查逻辑、waitForPermissionReply()。
 */
public class PermissionGate {

    private static final Logger log = LoggerFactory.getLogger(PermissionGate.class);

    /**
     * 对工具调用执行权限评估。
     *
     * @param toolName    工具名称
     * @param currentState 当前 ToolState（含 input 和 raw）
     * @param ctx          ProcessorContext
     * @return 权限结果（ALLOW/DENY/ASK_TIMEOUT），null 表示 ASK 且已批准
     */
    public static PermissionResult check(String toolName, ToolState currentState,
                                          ProcessorContext ctx) {
        Map<String, Object> input = currentState != null ? currentState.getInput() : Map.of();
        Long startTime = currentState != null ? currentState.getStartTime() : null;
        if (startTime == null) {
            startTime = System.currentTimeMillis();
        }
        PermissionResult agentPolicyResult = checkAgentToolPolicy(toolName, input, startTime);
        if (agentPolicyResult != null) {
            return agentPolicyResult;
        }
        if (isAgentToolExplicitlyAllowed(toolName)) {
            return null;
        }

        PermissionEvaluationService.PermissionResult permResult =
                evaluatePermission(toolName, currentState, ctx);

        if (permResult == PermissionEvaluationService.PermissionResult.DENY) {
            log.warn("Tool {} DENIED by permission rules", toolName);
            return buildDeniedResult(toolName, input, startTime);
        }

        if (permResult == PermissionEvaluationService.PermissionResult.ASK) {
            String action = actionForPermissionEval(toolName, currentState, ctx);
            if (isGloballyAllowed(toolName, action)) {
                log.debug("Auto-allowing tool {} — global permission allow (chatmsg has no approval UI)", toolName);
                return null;
            }
            log.info("Tool {} requires human approval (ASK)", toolName);
            String requestId = "perm_" + System.nanoTime();
            PermissionService.INSTANCE.createRequest(
                    requestId, toolName,
                    currentState != null ? currentState.getRaw() : "",
                    ctx.getSessionID()
            );
            ctx.emit("session.permission.request", Map.of(
                    "requestId", requestId,
                    "toolName", toolName,
                    "sessionID", ctx.getSessionID()
            ));

            String reply = waitForPermissionReply(requestId, 30000);
            if (reply != null && "allow".equals(reply)) {
                log.info("Human approved tool {}", toolName);
                return null; // ALLOW
            } else {
                log.warn("Human denied/no response for tool {}", toolName);
                return buildDeniedWithMessage("Permission request denied or timed out for tool " + toolName,
                        toolName, input, startTime);
            }
        }

        return null; // ALLOW
    }

    /**
     * 流式增量落盘权限：不阻塞等待人工审批。
     * 仅明确 ALLOW（含全局放行 ASK）时返回 null；DENY 或待审批时返回 DENY，跳过增量落盘留到 invoke。
     */
    public static PermissionResult checkIncrementalFlush(String toolName, ToolState currentState,
                                                         ProcessorContext ctx) {
        Map<String, Object> input = currentState != null ? currentState.getInput() : Map.of();
        Long startTime = currentState != null ? currentState.getStartTime() : null;
        if (startTime == null) {
            startTime = System.currentTimeMillis();
        }
        PermissionResult agentPolicyResult = checkAgentToolPolicy(toolName, input, startTime);
        if (agentPolicyResult != null) {
            return agentPolicyResult;
        }
        if (isAgentToolExplicitlyAllowed(toolName)) {
            return null;
        }

        PermissionEvaluationService.PermissionResult permResult =
                evaluatePermission(toolName, currentState, ctx);

        if (permResult == PermissionEvaluationService.PermissionResult.DENY) {
            return buildDeniedResult(toolName, input, startTime);
        }
        if (permResult == PermissionEvaluationService.PermissionResult.ASK) {
            String action = actionForPermissionEval(toolName, currentState, ctx);
            if (isGloballyAllowed(toolName, action)) {
                return null;
            }
            log.debug("Incremental flush deferred for tool {} (await invoke-time approval)", toolName);
            return buildDeniedWithMessage(
                    "Incremental flush deferred until tool invoke approval",
                    toolName, input, startTime);
        }
        return null;
    }

    private static PermissionEvaluationService.PermissionResult evaluatePermission(
            String toolName, ToolState currentState, ProcessorContext ctx) {
        if ("bash".equals(toolName) || "shell".equals(toolName)) {
            String command = currentState != null && currentState.getInput() != null
                    ? (String) currentState.getInput().getOrDefault("command", "")
                    : "";
            if (command.isEmpty() && currentState != null && currentState.getRaw() != null) {
                command = currentState.getRaw();
            }
            return PermissionService.INSTANCE.evaluateBash(command);
        }
        String action = actionForPermissionEval(toolName, currentState, ctx);
        if (action.isEmpty()) {
            action = "*";
        }
        return PermissionService.INSTANCE.evaluate(toolName, action);
    }

    private static String actionForPermissionEval(String toolName, ToolState currentState, ProcessorContext ctx) {
        String sessionId = ctx != null ? ctx.getSessionID() : null;
        Map<String, Object> input = currentState != null ? currentState.getInput() : Map.of();
        String action = WriteSessionState.resolveActionPath(toolName, sessionId, input);
        return action.isEmpty() ? "*" : action;
    }

    private static boolean isAgentToolExplicitlyAllowed(String toolName) {
        AgentInfo agent = resolveAgentForPermission(null);
        if (agent == null || !(AgentResourceAllow.hasToolPolicy(agent) || AgentResourceAllow.hasMcpPolicy(agent))) {
            return false;
        }
        return AgentResourceAllow.isCallableTool(agent, toolName);
    }

    private static boolean isGloballyAllowed(String toolName, String action) {
        if (PermissionService.INSTANCE == null) {
            return false;
        }
        return PermissionService.INSTANCE.evaluateGlobalOnly(toolName, action)
                == PermissionEvaluationService.PermissionResult.ALLOW;
    }

    private static PermissionResult checkAgentToolPolicy(String toolName, Map<String, Object> input,
                                                          Long startTime) {
        AgentInfo agent = resolveAgentForPermission(null);
        if (agent == null || !(AgentResourceAllow.hasToolPolicy(agent) || AgentResourceAllow.hasMcpPolicy(agent))) {
            return null;
        }
        AgentResourceAllow.Action action = AgentResourceAllow.actionForResource(agent, toolName);
        if (action == AgentResourceAllow.Action.ALLOW || action == AgentResourceAllow.Action.ASK) {
            return null;
        }
        String agentName = ContextHolder.getAgentName();
        String msg = "智能体「" + agentName + "」不允许调用工具 " + toolName
                + "；请使用该智能体白名单内的工具，或切换到 build。";
        log.warn("Agent {} blocked tool {} (policy action={})", agentName, toolName, action);
        return buildDeniedWithMessage(msg, toolName, input, startTime);
    }

    /** 与 prompt/工具注入一致：合并 seat 策略的有效 agent。 */
    private static AgentInfo resolveAgentForPermission(String sessionIdOverride) {
        String agentName = ContextHolder.getAgentName();
        if (agentName == null || agentName.isBlank()) {
            return null;
        }
        String sessionId = sessionIdOverride != null && !sessionIdOverride.isBlank()
                ? sessionIdOverride
                : ContextHolder.getSessionID();
        return EffectiveAgentResolver.resolveEffectiveAgent(sessionId, agentName);
    }

    private static PermissionResult buildDeniedResult(String toolName, Map<String, Object> input, Long startTime) {
        String msg = "Permission denied: tool " + toolName + " is not allowed for this action";
        return new PermissionResult(PermissionResultType.DENY, msg, toolName, input, startTime);
    }

    private static PermissionResult buildDeniedWithMessage(String msg, String toolName,
                                                            Map<String, Object> input, Long startTime) {
        return new PermissionResult(PermissionResultType.DENY, msg, toolName, input, startTime);
    }

    private static String waitForPermissionReply(String requestId, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            String reply = PermissionService.INSTANCE.getReply(requestId);
            if (reply != null) return reply;
            try { Thread.sleep(100); } catch (InterruptedException e) { return null; }
        }
        return null;
    }

    /**
     * 应用拒绝结果到 ctx — 添加 error ToolPart、发送事件、设置 blocked。
     */
    public static void applyDenied(PermissionResult result, MessagePart toolPart, ProcessorContext ctx) {
        MessagePart deniedPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id(toolPart.getId())
                .sessionID(toolPart.getSessionID())
                .messageID(toolPart.getMessageID())
                .callID(toolPart.getCallID())
                .tool(toolPart.getTool())
                .state(ToolState.error(result.input, result.message, result.startTime))
                .build();
        ctx.updateToolCall(toolPart.getCallID(), deniedPart);
        ctx.emitPartUpdated(deniedPart, null);
        ctx.setBlocked(true);
    }
}
