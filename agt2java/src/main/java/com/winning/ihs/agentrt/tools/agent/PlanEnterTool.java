package com.winning.ihs.agentrt.tools.agent;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import com.winning.ihs.agentrt.chat.core.PromptService;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import org.springframework.ai.tool.annotation.Tool;

import java.util.List;
import java.util.Map;

/**
 * Plan enter tool — 自动切换到规划智能体，不阻塞用户确认。
 *
 * 行为:
 * - 返回 {__suspend: true} 结束当前 build 智能体轮次
 * - 异步创建合成用户消息 (agent="plan") 并启动 plan 智能体轮次
 * - 前端无需用户确认，仅看到轻量提示"已切换到规划模式"
 */
public class PlanEnterTool {

    private static final String PROMPT_EN =
            "Use this tool to switch to plan agent when the user's request would benefit from planning before implementation.\n\n" +
            "If they explicitly mention wanting to create a plan ALWAYS call this tool first.\n\n" +
            "Call this tool when:\n" +
            "- The user's request is complex and would benefit from planning first\n" +
            "- You want to research and design before making changes\n" +
            "- The task involves multiple files or significant architectural decisions\n\n" +
            "Do NOT call this tool:\n" +
            "- For simple, straightforward tasks\n" +
            "- When the user explicitly wants immediate implementation";

    private static final String PROMPT_ZH =
            "当用户的请求需要在实施前先进行规划时，使用此工具切换到规划智能体。\n\n" +
            "如果用户明确表示想要创建计划，务必首先调用此工具。\n\n" +
            "何时调用此工具：\n" +
            "- 用户的请求较复杂，需要先规划\n" +
            "- 你想在修改之前先研究和设计\n" +
            "- 任务涉及多个文件或重大架构决策\n\n" +
            "何时不要调用此工具：\n" +
            "- 简单直接的任务\n" +
            "- 用户明确要求立即实施";

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public PlanEnterTool() { INSTANCE = this; }
    public static volatile PlanEnterTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(PlanEnterTool.class);

    public static final String TOOL_ID = "plan_enter";

    @Tool(name = "plan_enter", description = "Use this tool to automatically switch to plan agent when the user's request would benefit from planning before implementation. This tool does NOT require user confirmation — it switches immediately. Call this tool when: the user's request is complex and would benefit from planning first, you want to research and design before making changes, the task involves multiple files or significant architectural decisions. Do NOT call this tool: for simple straightforward tasks, when the user explicitly wants immediate implementation.")
    public Map<String, Object> planEnter() {
        log.info("=== Tool call: plan_enter (auto-switch) ===");
        String sessionID = ContextHolder.getSessionID();
        if (sessionID == null) sessionID = "unknown";
        String currentAgent = ContextHolder.getAgentName();
        String normalizedCurrentAgent = currentAgent != null ? currentAgent.trim().toLowerCase() : "";
        String enterRequest = resolveLatestRealUserRequest(sessionID);
        if (!normalizedCurrentAgent.isEmpty() && !"plan".equals(normalizedCurrentAgent) && !"unknown".equals(sessionID)) {
            PlanTransitionStore.rememberPlanEnter(sessionID, currentAgent.trim(), enterRequest);
        }

        String lang = AgentRTProp.INSTANCE.getLanguage();
        String switchText = buildPlanSwitchText(lang, enterRequest);

        // 异步启动 plan 智能体轮次（当前轮次即将结束，异步任务等 mutex 释放后进入 mainLoop）
        scheduleAutoSwitch(sessionID, "plan", switchText);

        return Map.of(
                "__suspend", true,
                "title", "Plan Mode",
                "output", "zh".equals(lang) ? "已自动切换到规划模式" : "Automatically switching to plan mode",
                "metadata", Map.of(
                        "autoSwitch", true,
                        "agent", "plan",
                        "originAgent", currentAgent != null ? currentAgent : "")
        );
    }

    /** 调度异步智能体切换 — 等当前 mainLoop SUSPEND 释放 mutex 后进入新轮次 */
    private static void scheduleAutoSwitch(String sessionID, String agent, String switchText) {
        String modelId = ChatModelFactory.INSTANCE.getDefaultModelId();
        String shortSession = shortSessionId(sessionID);
        new Thread(() -> {
            try {
                // 等当前 mainLoop 退出释放 mutex（SUSPEND → finally → busy=false → notifyAll）
                Thread.sleep(300);
            } catch (InterruptedException ignored) {}
            try {
                PromptService.INSTANCE.promptSyntheticUser(sessionID, switchText, agent, modelId, null);
            } catch (Exception e) {
                log.error("Auto-switch failed: sessionID={}, agent={}", sessionID, agent, e);
            }
        }, "plan-auto-switch-" + shortSession).start();
    }

    private static String shortSessionId(String sessionID) {
        if (sessionID == null || sessionID.isBlank()) return "unknown";
        int len = Math.min(8, sessionID.length());
        return sessionID.substring(0, len);
    }

    static String buildPlanSwitchText(String lang, String enterRequest) {
        if (enterRequest != null && !enterRequest.isBlank()) {
            if ("zh".equals(lang)) {
                return """
                        用户已通过 plan_enter 进入规划模式。请完成以下规划任务：
                        - 必须用 todo_add 写入 pending 待办（至少 2 条）后收束
                        - 若任务要求退出规划，再调用 plan_exit
                        - 禁止只用文字描述待办而不调用 todo_add

                        用户原始诉求：
                        """ + enterRequest.strip();
            }
            return """
                    User entered plan mode via plan_enter. Complete the planning task below:
                    - You MUST call todo_add with pending items (at least 2) before finishing
                    - Call plan_exit afterward if the task requires it
                    - Do not describe todos in prose without todo_add

                    Original user request:
                    """ + enterRequest.strip();
        }
        return "zh".equals(lang)
                ? "用户已请求进入规划模式。切换到规划智能体并开始规划。"
                : "User has requested to enter plan mode. Switch to plan mode and begin planning.";
    }

    static String resolveLatestRealUserRequest(String sessionID) {
        if (sessionID == null || sessionID.isBlank() || "unknown".equals(sessionID)) {
            return null;
        }
        if (MessageService.INSTANCE == null) {
            return null;
        }
        List<ChatMessage> messages = MessageService.INSTANCE.getMessages(sessionID);
        if (messages == null || messages.isEmpty()) {
            return null;
        }
        for (int i = messages.size() - 1; i >= 0; i--) {
            ChatMessage msg = messages.get(i);
            if (msg == null || msg.getInfo() == null
                    || msg.getInfo().getMessageType() != ChatMsgType.USER
                    || msg.getParts() == null) {
                continue;
            }
            boolean synthetic = false;
            StringBuilder text = new StringBuilder();
            for (MessagePart part : msg.getParts()) {
                if (part == null) continue;
                if (Boolean.TRUE.equals(part.getSynthetic())) {
                    synthetic = true;
                    break;
                }
                if (part.getType() == MsgPartType.TEXT && part.getText() != null && !part.getText().isBlank()) {
                    if (!text.isEmpty()) text.append('\n');
                    text.append(part.getText().strip());
                }
            }
            if (synthetic) continue;
            String merged = text.toString().strip();
            if (!merged.isEmpty()) {
                return merged;
            }
        }
        return null;
    }
}