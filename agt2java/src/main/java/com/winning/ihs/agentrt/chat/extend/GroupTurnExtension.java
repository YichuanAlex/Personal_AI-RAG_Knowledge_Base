package com.winning.ihs.agentrt.chat.extend;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.chat.group.GroupIntentDetector;
import com.winning.ihs.agentrt.chat.group.GroupOrch;
import com.winning.ihs.agentrt.chat.group.GroupSessionBinder;
import com.winning.ihs.agentrt.chat.group.GroupSpeechContext;
import com.winning.ihs.agentrt.chat.handler.AfterLoopResult;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.chat.group.GroupTodoGate;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchState;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.chat.loop.LoopStateHelper;
import com.winning.ihs.agentrt.chat.plugin.TurnContext;
import com.winning.ihs.agentrt.chat.plugin.TurnExtension;
import com.winning.ihs.agentrt.chat.plugin.TurnExtensionResult;
import com.winning.ihs.agentrt.chat.plugin.TurnPhase;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** 群组会商轮次扩展 — 总管/成员 {@code end_turn} 后通知会商编排器推进下一席。 */
public final class GroupTurnExtension implements TurnExtension {

    @Override
    public String id() {
        return "group";
    }

    @Override
    public int order() {
        return 25;
    }

    @Override
    public Set<TurnPhase> phases() {
        return EnumSet.of(TurnPhase.POST_TURN);
    }

    @Override
    public boolean supports(TurnContext ctx) {
        String sessionId = ctx.sessionId();
        if (sessionId == null || sessionId.isBlank()) return false;
        String groupId = GroupSessionBinder.getBoundGroup(sessionId);
        if (groupId == null) return false;
        GroupInfo group = GroupRegistry.get(groupId);
        if (group == null) return false;
        String agent = ctx.processorCtx().getAssistantMessage().getInfo().getAgent();
        return group.isParticipantAgent(agent);
    }

    @Override
    public TurnExtensionResult onPhase(TurnPhase phase, TurnContext ctx) {
        if (phase != TurnPhase.POST_TURN) {
            return TurnExtensionResult.pass();
        }
        if (ctx.isSuspended() || ctx.afterLoopResult() == AfterLoopResult.SUSPEND) {
            return TurnExtensionResult.pass();
        }
        var finish = ctx.processorCtx().getAssistantMessage().getInfo().getFinish();
        if (!LoopStateHelper.isTerminalAssistantFinish(finish)) {
            return TurnExtensionResult.pass();
        }

        String sessionId = ctx.sessionId();
        ChatMessage assistant = ctx.processorCtx().getAssistantMessage();
        String agent = assistant.getInfo().getAgent();

        if (GroupOrch.isRunning(sessionId)) {
            if (GroupTodoGate.hasPendingAgentTodoAutoExecute(sessionId)
                    || TodoOrchestrator.forSession(sessionId).getState() == TodoOrchState.RUNNING) {
                return TurnExtensionResult.pass();
            }
            GroupOrch.onSeatTurnComplete(sessionId, agent);
            return TurnExtensionResult.pass();
        }

        GroupSessionState.restoreIfPresent(sessionId);
        GroupSessionState gdc = GroupSessionState.forSession(sessionId);
        if (gdc.getPhase() != GroupSessionState.Phase.DISCUSS) {
            return TurnExtensionResult.pass();
        }

        GroupInfo group = GroupRegistry.get(gdc.getGroupId());
        if (group == null) {
            return TurnExtensionResult.pass();
        }

        if (GroupTodoGate.hasPendingAgentTodoAutoExecute(sessionId)
                || TodoOrchestrator.forSession(sessionId).getState() == TodoOrchState.RUNNING) {
            return TurnExtensionResult.pass();
        }

        boolean coordinator = group.isCoordinatorAgent(agent);

        if (coordinator) {
            String text = collectAssistantVisibleText(assistant);
            if (GroupIntentDetector.announcesDiscussionEnd(text)) {
                gdc.toExecute();
                if (gdc.relayQueueSize() == 0) {
                    gdc.setAwaitingUser(true);
                }
            }
        } else {
            String memberId = group.resolveMemberIdByAgent(agent);
            if (memberId != null) {
                gdc.markMemberFinished(memberId);
                GroupSpeechContext.unregister(sessionId);
            }
        }

        GroupOrch.notifyTurnComplete(sessionId, agent);
        return TurnExtensionResult.pass();
    }

    private static String collectAssistantVisibleText(ChatMessage message) {
        if (message == null || message.getParts() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (MessagePart part : message.getParts()) {
            if (part == null || part.getType() != MsgPartType.TEXT) continue;
            Object rawMeta = part.getMetadata();
            if (rawMeta instanceof Map<?, ?> meta && meta.get("kind") != null) continue;
            if (part.getText() != null && !part.getText().isBlank()) {
                sb.append(part.getText().trim()).append('\n');
            }
        }
        return sb.toString().trim();
    }
}
