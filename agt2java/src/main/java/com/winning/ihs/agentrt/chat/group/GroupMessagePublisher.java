package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.state.SseEventEmitter;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 将成员发言写入群组主会话，并推送 SSE。
 */
public final class GroupMessagePublisher {

    private static final Logger log = LoggerFactory.getLogger(GroupMessagePublisher.class);

    private GroupMessagePublisher() {}

    public record PublishRequest(
            String groupSessionId,
            String memberId,
            String content,
            String groupId,
            String phase,
            int round,
            String role,
            String stance,
            Boolean hasNewInfo,
            List<String> openConcerns,
            String replyTo,
            String parentUserMessageId,
            String directory,
            String dispatchMode) {}

    public static void publish(PublishRequest req) {
        if (req == null || req.groupSessionId() == null || req.groupSessionId().isBlank()) return;
        String text = req.content() == null ? "" : req.content().trim();
        if (text.isEmpty()) return;

        try {
            GroupBlackboard board = req.groupId() != null ? GroupBlackboard.forGroup(req.groupId()) : null;
            long seq = board != null ? board.nextSeq() : System.nanoTime();

            Map<String, Object> meta = new LinkedHashMap<>();
            if (req.groupId() != null) meta.put("groupId", req.groupId());
            if (req.phase() != null) meta.put("phase", req.phase());
            meta.put("round", req.round());
            meta.put("seq", seq);
            if (req.role() != null && !req.role().isBlank()) meta.put("role", req.role());
            if (req.stance() != null && !req.stance().isBlank()) meta.put("stance", req.stance());
            if (req.hasNewInfo() != null) meta.put("hasNewInfo", req.hasNewInfo());
            if (req.openConcerns() != null && !req.openConcerns().isEmpty()) meta.put("openConcerns", req.openConcerns());
            if (req.replyTo() != null && !req.replyTo().isBlank()) meta.put("replyTo", req.replyTo());
            if (req.dispatchMode() != null) meta.put("dispatchMode", req.dispatchMode());

            String directory = resolveDirectory(req.groupSessionId(), req.directory());
            String modelId = ContextHolder.getModelID();
            String providerId = RequestCtx.currentProviderId();
            if (providerId == null || providerId.isBlank()) providerId = "wxp-dashscope";
            if (modelId == null || modelId.isBlank()) modelId = "glm-5.1";

            ChatMessage msg = MessageCreate.createAssistantMessage(req.groupSessionId(), modelId, providerId, directory);
            msg.getInfo().setAgent(req.memberId());
            msg.getInfo().setFinish("stop");
            if (req.parentUserMessageId() != null && !req.parentUserMessageId().isBlank()) {
                msg.getInfo().setParentId(req.parentUserMessageId());
            }

            String partId = "part_" + System.nanoTime();
            MessagePart part = MessagePart.builder()
                    .type(MsgPartType.TEXT)
                    .id(partId)
                    .sessionID(req.groupSessionId())
                    .messageID(msg.getInfo().getId())
                    .text(text)
                    .metadata(meta)
                    .build();
            msg.getParts().add(part);

            MessageService.INSTANCE.addMessage(req.groupSessionId(), msg);

            SseEventEmitter emitter = new SseEventEmitter(req.groupSessionId(), GlobalBus.INSTANCE);
            emitter.emitMessageUpdated(msg.getInfo());
            emitter.emitPartUpdated(part, null);

            Map<String, Object> event = new LinkedHashMap<>(meta);
            event.put("sessionId", req.groupSessionId());
            event.put("content", text);
            GroupSseHelper.broadcast("group.message", event);

            log.info("Published group.message speaker={} session={} bytes={}",
                    req.memberId(), req.groupSessionId(), text.length());
        } catch (Exception e) {
            log.error("Failed to publish group.message for {}: {}", req.memberId(), e.getMessage(), e);
            throw e;
        }
    }

    public static String latestUserMessageId(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return "";
        try {
            List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
            if (msgs == null) return "";
            for (int i = msgs.size() - 1; i >= 0; i--) {
                ChatMessage m = msgs.get(i);
                if (m != null && m.getInfo() != null && m.getInfo().getMessageType() == ChatMsgType.USER) {
                    return m.getInfo().getId();
                }
            }
        } catch (Exception e) {
            log.warn("latestUserMessageId failed for {}: {}", sessionId, e.getMessage());
        }
        return "";
    }

    public static String resolveDirectory(String sessionId, String hint) {
        if (hint != null && !hint.isBlank()) return hint.trim();
        if (sessionId != null && !sessionId.isBlank() && SessionService.INSTANCE != null) {
            var session = SessionService.INSTANCE.getById(sessionId);
            if (session != null && session.getDirectory() != null && !session.getDirectory().isBlank()) {
                return session.getDirectory().trim();
            }
        }
        String fromCtx = RequestCtx.sessionDirectory();
        return fromCtx != null ? fromCtx.trim() : "";
    }
}
