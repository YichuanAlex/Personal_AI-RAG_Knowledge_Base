package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.hoster.GroupDiscussionController;
import com.winning.ihs.agentrt.chat.prompt.GroupMemberPromptBuilder;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolver;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolved;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;

/** 用户点名 direct 路径 — 跳过总管 mainLoop，直接叫席（v0.6）。 */
public final class GroupDirectDispatch {

    private static final Logger log = LoggerFactory.getLogger(GroupDirectDispatch.class);

    private GroupDirectDispatch() {}

    public static ChatMessage dispatch(
            String sessionId,
            String userContent,
            GroupInfo group,
            GroupDiscussionController gdc,
            GroupUserRoutingDecision decision,
            GroupRouting routingMeta,
            String modelId) {
        String seatId = decision.seatIds().get(0);
        GroupMember member = group.findMember(seatId);
        GroupMemberResolved resolved = GroupMemberResolver.resolve(member);
        if (resolved == null) {
            throw new IllegalStateException("Cannot resolve group member: " + seatId);
        }

        gdc.setLastUtteranceKind(decision.utteranceKind());
        if (decision.seatIds().size() > 1) {
            gdc.replaceRelayQueue(decision.seatIds().subList(1, decision.seatIds().size()));
        } else {
            gdc.clearRelayQueue();
        }

        ChatMessage userMsg = MessageCreate.createUserMessage(sessionId, userContent);
        userMsg.getInfo().setAgent(group.getCoordinatorAgent());
        userMsg.getInfo().setModel(modelId);
        userMsg.getInfo().setDirectory(Instance.directory());
        attachRoutingMetadata(userMsg, decision, routingMeta);

        MessageService.INSTANCE.getOrCreateSessionMessages(sessionId);
        MessageService.INSTANCE.addMessage(sessionId, userMsg);
        emitUserMessageEvents(userMsg);

        if (SessionStateTracker.INSTANCE != null) {
            SessionStateTracker.INSTANCE.start(sessionId);
        }

        String userTopic = userContent != null ? userContent.trim() : "";
        String directNote = buildDirectNote(decision.utteranceKind(), seatId, member);
        String prompt = GroupMemberPromptBuilder.build(
                member, sessionId, group.getId(), null, null, userTopic, directNote);

        GroupSpeechContext.register(sessionId, new GroupSpeechContext.Speech(
                group.getId(), sessionId, seatId, "DISCUSS", gdc.getRound()));
        gdc.markMemberDispatched(seatId, prompt);

        GroupPromptDispatcher.promptSyntheticUserAsync(
                sessionId, prompt, resolved.executorAgentName(), modelId);

        log.info("GroupDirectDispatch session={} seat={} kind={} executor={}",
                sessionId, seatId, decision.utteranceKind(), resolved.executorAgentName());
        return userMsg;
    }

    private static void attachRoutingMetadata(
            ChatMessage userMsg, GroupUserRoutingDecision decision, GroupRouting routingMeta) {
        if (userMsg.getParts() == null) return;
        Map<String, Object> meta = routingMeta != null && routingMeta.isExplicit()
                ? routingMeta.toUserPartMetadata()
                : buildImplicitMetadata(decision);
        for (MessagePart part : userMsg.getParts()) {
            if (part != null && part.getType() == MsgPartType.TEXT) {
                part.setMetadata(meta);
                break;
            }
        }
    }

    private static Map<String, Object> buildImplicitMetadata(GroupUserRoutingDecision decision) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("kind", "group.user_routing");
        meta.put("mode", "direct");
        meta.put("seatIds", decision.seatIds());
        meta.put("utteranceKind", decision.utteranceKind().name());
        meta.put("resolvedBy", "text");
        return meta;
    }

    private static String buildDirectNote(UtteranceKind kind, String seatId, GroupMember member) {
        String name = member.getDisplayName() != null ? member.getDisplayName() : seatId;
        return switch (kind) {
            case DIRECT_QA -> name + " — 单席问答，直接回应即可。";
            case DIRECT_TASK -> name + " — 请就用户议题完成所请求的分析。";
            default -> name + " — 请回应用户。";
        };
    }

    private static void emitUserMessageEvents(ChatMessage userMsg) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put("info", userMsg.getInfo());
        GlobalBus.INSTANCE.broadcast("message.updated", Map.of(
                "type", "message.updated", "properties", properties));
        if (userMsg.getParts() != null) {
            for (MessagePart part : userMsg.getParts()) {
                Map<String, Object> partProps = new LinkedHashMap<>();
                partProps.put("part", part);
                GlobalBus.INSTANCE.broadcast("message.part.updated", Map.of(
                        "type", "message.part.updated", "properties", partProps));
            }
        }
    }
}
