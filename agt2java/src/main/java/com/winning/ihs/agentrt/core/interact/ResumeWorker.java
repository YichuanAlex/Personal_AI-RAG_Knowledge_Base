package com.winning.ihs.agentrt.core.interact;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.msg.part.ToolState;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.dgspace.DgSpaceRuntimeBinder;
import com.winning.ihs.agentrt.chat.loop.MainTurnRouter;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.service.ChatService;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.chat.handler.PostSurfaceReplyContext;


/**
 * Agent 恢复工作器 — 由 InteractService.reply()/reject() 异步触发。
 * 对应 TS ResumeWorker.ts 1:1。
 *
 * 输出格式化委托给 InteractionOutputFormatter。
 */
public class ResumeWorker {
    private static final Logger log = LoggerFactory.getLogger(ResumeWorker.class);
    private static final String AWAIT_SURFACE_WAITING_TEXT = "Waiting for user to complete the form";

    /**
     * 恢复一个 Agent 转向。
     */
    public static void enqueue(InteractRequest req, String resultType) {
        try {
            if (req.getToolContext() == null) {
                log.warn("resume: request has no toolContext, cannot resume",
                        Map.of("requestID", req.getRequestID()));
                return;
            }

            log.info("resume: starting", Map.of(
                    "requestID", req.getRequestID(),
                    "type", req.getType(),
                    "resultType", resultType));

            // 查找对应的工具片段
            String messageID = req.getToolContext().getMessageID();
            String callID = req.getToolContext().getCallID();

            MessagePart partToUpdate = findToolPart(req.getSessionID(), messageID, callID, req.getRequestID());

            if (partToUpdate == null) {
                log.warn("resume: part not found", Map.of("messageID", messageID, "callID", callID));
                return;
            }

            // 格式化输出文本
            String output = InteractionOutputFormatter.formatOutput(req, resultType);

            // 构建元数据 — 对应 TS ResumeWorker.enqueue 元数据结构
            Map<String, Object> partMetadata = new java.util.LinkedHashMap<>();
            if ("timed_out".equals(resultType)) {
                Map<String, Object> existingMeta = partToUpdate.getState() != null && partToUpdate.getState().getMetadata() != null
                        ? partToUpdate.getState().getMetadata() : Map.of();
                Object existingAnswers = existingMeta.get("answers");
                partMetadata.put("answers", existingAnswers != null ? existingAnswers : Map.of());
            } else {
                Map<String, Object> replyData = req.getReplyData() != null ? req.getReplyData() : Map.of();
                if ("question".equals(req.getType())) {
                    partMetadata.put("answers", extractQuestionAnswers(replyData));
                } else {
                    partMetadata.put("answers", replyData);
                }
            }
            partMetadata.put("surfaceId", req.getSurfaceId());
            partMetadata.put("interactType", req.getType());
            partMetadata.put("interactStatus", resultType);
            Long startTimeRaw = partToUpdate.getState() != null ? partToUpdate.getState().getStartTime() : null;
            long startTime = startTimeRaw != null ? startTimeRaw : System.currentTimeMillis();
            long interactCompletedAt = System.currentTimeMillis();

            // 构建完成状态
            ToolState completedState = ToolState.completed(
                    partToUpdate.getState() != null ? partToUpdate.getState().getInput() : Map.of(),
                    output,
                    partToUpdate.getTool() != null ? partToUpdate.getTool() : "",
                    partMetadata,
                    startTime
            );
            partToUpdate.setState(completedState);

            // 持久化更新
            MessageService.INSTANCE.updatePart(partToUpdate);
            emitPartUpdatedEvent(partToUpdate, null);

            log.info("resume: starting agent turn", Map.of(
                    "sessionID", req.getSessionID(), "requestID", req.getRequestID()));

            // 表单/问答提交后的下一段 text 标记为 response，并保证 time 序晚于交互完成
            if ("replied".equals(resultType)
                    && ("surface".equals(req.getType()) || "question".equals(req.getType()))) {
                PostSurfaceReplyContext.markPending(req.getSessionID(), interactCompletedAt);
            }

            // 启动新的 Agent 转向
            // resume-worker 线程的 ThreadLocal 为空，需要先绑定 RequestCtx 和 DgSpaceRef，
            // 否则 SkillService 只能加载 "system" scope（不含 agent skill），导致 skill 调用 "not found"
            String agentName = MainTurnRouter.resolveCurrentAgentForResume(req.getSessionID());
            RequestCtx.setCurrent(req.getSessionID(), null, null);
            DgSpaceRuntimeBinder.bindForAgentName(agentName);

            ChatService.INSTANCE.mainLoopPublic(req.getSessionID());

        } catch (Exception e) {
            log.error("agent resume failed", Map.of("requestID", req.getRequestID(), "error", e.getMessage()));
        }
    }

    /**
     * Question 交互统一提取 answers，兼容两种结构：
     * 1) { answers: string[][] }（标准）
     * 2) { data: { answers: string[][] } }（历史/兼容）
     */
    private static Object extractQuestionAnswers(Map<String, Object> replyData) {
        Object direct = replyData.get("answers");
        if (direct != null) return direct;
        Object nested = replyData.get("data");
        if (nested instanceof Map<?, ?> nestedMap) {
            Object nestedAnswers = nestedMap.get("answers");
            return nestedAnswers != null ? nestedAnswers : Map.of();
        }
        return Map.of();
    }

    /**
     * 查找待更新的 tool part：
     * 1) 优先从缓存读取（热路径）
     * 2) 缓存未命中时回落到持久层（兼容页面刷新/服务重启后 reply 的场景）
     */
    private static MessagePart findToolPart(String sessionID, String messageID, String callID, String requestID) {
        java.util.List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionID);
        for (ChatMessage msg : msgs) {
            if (!Objects.equals(msg.getInfo().getId(), messageID)) {
                continue;
            }
            MessagePart cached = findToolPartInMessage(msg, callID);
            if (cached != null) {
                return cached;
            }
        }

        ChatMessage message = MessageService.INSTANCE.getMessageById(sessionID, messageID);
        MessagePart fromMessage = findToolPartInMessage(message, callID);
        if (fromMessage != null) {
            return fromMessage;
        }

        // toolContext 可能因历史数据/迁移差异失真，兜底按 requestID 回查。
        MessagePart byRequestId = findToolPartByRequestId(msgs, requestID);
        if (byRequestId != null) {
            return byRequestId;
        }
        java.util.List<ChatMessage> dbMessages = MessageService.INSTANCE.getMessagesFromDb(sessionID);
        return findToolPartByRequestId(dbMessages, requestID);
    }

    private static MessagePart findToolPartInMessage(ChatMessage message, String callID) {
        if (message == null || message.getParts() == null) {
            return null;
        }
        for (MessagePart part : message.getParts()) {
            if (part.getType() == MsgPartType.TOOL && Objects.equals(callID, part.getCallID())) {
                return part;
            }
        }
        return null;
    }

    private static MessagePart findToolPartByRequestId(java.util.List<ChatMessage> messages, String requestID) {
        if (messages == null || requestID == null || requestID.isBlank()) {
            return null;
        }
        for (ChatMessage msg : messages) {
            if (msg == null || msg.getParts() == null) {
                continue;
            }
            for (MessagePart part : msg.getParts()) {
                if (part == null || part.getType() != MsgPartType.TOOL) {
                    continue;
                }
                ToolState state = part.getState();
                Map<String, Object> metadata = state != null ? state.getMetadata() : null;
                Object value = metadata != null ? metadata.get("requestID") : null;
                if (Objects.equals(requestID, value != null ? String.valueOf(value) : null)) {
                    return part;
                }
            }
        }
        return null;
    }

    /**
     * 读时兜底修复 await_surface：
     * 某些历史场景下回复已入 InteractStore，但 tool part 仍停留在 waiting 文案。
     * 当 message 接口读取到该状态时，按 requestID 回查交互记录并即时修复。
     */
    public static boolean tryRepairCompletedAwaitSurfacePart(MessagePart part, String sessionID) {
        if (part == null || part.getType() != MsgPartType.TOOL) {
            return false;
        }
        if (!"await_surface".equals(part.getTool()) || part.getState() == null) {
            return false;
        }
        ToolState state = part.getState();
        if (state.getStatus() != ToolState.ToolStatus.COMPLETED) {
            return false;
        }
        String output = state.getOutput();
        if (output == null || !output.contains(AWAIT_SURFACE_WAITING_TEXT)) {
            return false;
        }

        Map<String, Object> metadata = state.getMetadata();
        String requestID = metadata != null ? String.valueOf(metadata.getOrDefault("requestID", "")) : "";
        if (requestID.isBlank()) {
            return false;
        }

        if (InteractService.INSTANCE == null || InteractService.INSTANCE.getStore() == null) {
            return false;
        }
        InteractRequest req = InteractService.INSTANCE.getStore().get(requestID);
        if (req == null || !"replied".equals(req.getStatus())) {
            return false;
        }
        if (sessionID != null && !Objects.equals(sessionID, req.getSessionID())) {
            return false;
        }

        String repairedOutput = InteractionOutputFormatter.formatOutput(req, "replied");
        Map<String, Object> repairedMetadata = new java.util.LinkedHashMap<>();
        Map<String, Object> replyData = req.getReplyData() != null ? req.getReplyData() : Map.of();
        repairedMetadata.put("answers", replyData);
        repairedMetadata.put("surfaceId", req.getSurfaceId());
        repairedMetadata.put("interactType", req.getType());
        repairedMetadata.put("interactStatus", "replied");
        Long startTimeRaw = state.getStartTime();
        long startTime = startTimeRaw != null ? startTimeRaw : System.currentTimeMillis();

        part.setState(ToolState.completed(
                state.getInput() != null ? state.getInput() : Map.of(),
                repairedOutput,
                part.getTool(),
                repairedMetadata,
                startTime
        ));
        MessageService.INSTANCE.updatePart(part);
        return true;
    }

    /** 推送 message.part.updated SSE，确保前端实时替换 waiting 文案。 */
    private static void emitPartUpdatedEvent(MessagePart part, String delta) {
        if (GlobalBus.INSTANCE == null) {
            return;
        }
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("part", part);
        if (delta != null) {
            properties.put("delta", delta);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("type", "message.part.updated");
        data.put("properties", properties);
        GlobalBus.INSTANCE.broadcast("message.part.updated", data);
    }
}