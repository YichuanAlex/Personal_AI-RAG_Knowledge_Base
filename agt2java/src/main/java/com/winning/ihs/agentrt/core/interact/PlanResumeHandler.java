package com.winning.ihs.agentrt.core.interact;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.service.SessionService;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.sess.content.PlanTransitionStore;


/**
 * Plan Resume 处理器 — Plan-enter / plan-exit 确认后的合成消息注入。
 * 从 ResumeWorker 提取。
 */
class PlanResumeHandler {

    private static final Logger log = LoggerFactory.getLogger(PlanResumeHandler.class);

    /**
     * Plan-enter / plan-exit 确认后的合成消息注入 — 对应 TS ResumeWorker.handlePlanResume。
     *
     * 用户确认后：创建一条 role=user, agent="plan"/originAgent 的合成消息，
     * 切换代理模式。用户选 "No" 时不创建合成消息。
     */
    static void handlePlanResume(InteractRequest req) {
        String surfaceId = req.getSurfaceId() != null ? req.getSurfaceId() : "";
        boolean isPlanEnter = surfaceId.startsWith("plan-enter-");
        boolean isPlanExit = surfaceId.startsWith("plan-exit-");
        if (!isPlanEnter && !isPlanExit) return;

        // 检查用户是否选了 "No"（拒绝切换）
        Map<String, Object> replyData = req.getReplyData() != null ? req.getReplyData() : Map.of();
        Object answersObj = replyData.get("answers");
        String answer = null;
        if (answersObj instanceof java.util.Map<?, ?> answersMap) {
            Object inner = answersMap.get("/answer");
            if (inner instanceof java.util.List<?> list && !list.isEmpty()) {
                answer = String.valueOf(list.get(0));
            }
        }
        if (answer == null) {
            Object directAnswer = replyData.get("/answer");
            if (directAnswer instanceof java.util.List<?> list && !list.isEmpty()) {
                answer = String.valueOf(list.get(0));
            }
        }
        if ("No".equals(answer)) {
            log.info("plan resume: user rejected", Map.of("surfaceId", surfaceId));
            return;
        }

        String sessionID = req.getSessionID();
        String agent = resolveTargetAgent(isPlanEnter, sessionID);
        if (isPlanExit && (agent == null || agent.isBlank())) {
            log.info("plan resume: no origin agent, keep manual exit flow", Map.of("surfaceId", surfaceId, "sessionID", sessionID));
            return;
        }

        // 获取会话对应的计划文件路径
        Session session = SessionService.INSTANCE.getById(sessionID);
        String planFile = "plan.md";
        if (session != null) {
            planFile = session.planFile(session.getTitle() != null ? session.getTitle() : sessionID);
            try {
                planFile = Path.of(Instance.worktree()).relativize(Path.of(planFile)).toString();
            } catch (Exception ignored) {}
        }

        // 创建合成用户消息 — 对应 TS Session.updateMessage + updatePart
        long now = System.currentTimeMillis();
        String msgId = Identifier.ascending("message");
        String partId = Identifier.ascending("part");

        String text = isPlanEnter
                ? "User has requested to enter plan mode. Switch to plan mode and begin planning."
                : "The plan at " + planFile + " has been approved, switch back to " + agent + " and execute the plan";

        MessageInfo info = MessageInfo.infoBuilder()
                .type(ChatMsgType.USER)
                .id(msgId)
                .sessionId(sessionID)
                .agent(agent)
                .model("glm-5.1")  // 对应 TS：getLastModel 或 defaultModel 降级
                .createdAt(now)
                .updatedAt(now)
                .build();

        MessagePart textPart = MessagePart.builder()
                .type(MsgPartType.TEXT)
                .id(partId)
                .messageID(msgId)
                .sessionID(sessionID)
                .text(text)
                .synthetic(true)
                .build();

        ChatMessage userMsg = ChatMessage.builder()
                .info(info)
                .parts(new ArrayList<>(List.of(textPart)))
                .build();

        // 持久化到数据库和缓存
        MessageService.INSTANCE.addMessage(sessionID, userMsg);

        log.info("plan resume: synthetic message created", Map.of("agent", agent, "surfaceId", surfaceId));
    }

    private static String resolveTargetAgent(boolean isPlanEnter, String sessionID) {
        if (isPlanEnter) return "plan";
        String origin = PlanTransitionStore.consumeOriginAgent(sessionID);
        if (origin != null && !origin.isBlank()) {
            return origin.trim();
        }
        return null;
    }
}