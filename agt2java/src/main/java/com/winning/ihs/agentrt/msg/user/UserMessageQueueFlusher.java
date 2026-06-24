package com.winning.ihs.agentrt.msg.user;

import com.winning.ihs.agentrt.chat.group.GroupOrch;
import com.winning.ihs.agentrt.chat.group.GroupRouting;
import com.winning.ihs.agentrt.chat.group.GroupRouteDecision;
import com.winning.ihs.agentrt.chat.group.GroupRouteResolver;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchState;
import com.winning.ihs.agentrt.chat.orchest.TodoOrchestrator;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 用户消息队列 flush — 每条 item 携带 groupRouting 时再 resolve 并按 direct/host 执行。
 */
public final class UserMessageQueueFlusher {

    private static final Logger log = LoggerFactory.getLogger(UserMessageQueueFlusher.class);

    public record Result(
            int flushedCount,
            GroupRouteDecision lastDecision,
            boolean directDispatched) {}

    private UserMessageQueueFlusher() {}

    public static Result flush(
            String sessionId,
            String agent,
            String modelId,
            String directory,
            GroupInfo group,
            GroupSessionState gdc) {
        if (sessionId == null || sessionId.isBlank() || group == null || gdc == null) {
            return new Result(0, null, false);
        }

        var items = UserMessageQueue.listPending(sessionId);
        if (items.isEmpty()) {
            return new Result(0, null, false);
        }

        GroupRouteDecision lastDecision = null;
        int flushed = 0;
        UserMessageQueue.Item lastItem = null;

        for (int i = 0; i < items.size(); i++) {
            UserMessageQueue.Item item = items.get(i);
            GroupRouting routing = GroupRouting.fromMap(item.groupRouting());
            GroupRouteDecision decision = GroupRouteResolver.resolve(
                    group, item.text(), routing, sessionId);
            lastDecision = decision;
            lastItem = item;

            boolean lastItemDirect = i == items.size() - 1
                    && decision.isDirect() && decision.explicitRouting();
            if (!lastItemDirect) {
                UserMessageQueue.writeUserBubble(
                        sessionId, item.text(), agent, modelId, directory, routing, decision);
            }
            gdc.setLastUtteranceKind(decision.utteranceKind());
            flushed++;
        }

        UserMessageQueue.markFlushed(sessionId, items.stream().map(UserMessageQueue.Item::id).toList());

        boolean directDispatched = false;
        if (lastDecision != null && lastDecision.isDirect() && lastDecision.explicitRouting() && lastItem != null) {
            if (TodoOrchestrator.forSession(sessionId).getState() == TodoOrchState.RUNNING) {
                log.warn("UserMessageQueueFlusher skip direct — todo orchestrator running session={}", sessionId);
            } else {
                GroupRouting lastRouting = GroupRouting.fromMap(lastItem.groupRouting());
                GroupOrch.start(sessionId, lastItem.text(), group, gdc, lastDecision, lastRouting, modelId);
                directDispatched = true;
                log.info("UserMessageQueueFlusher group orch session={} seat={} flushed={}",
                        sessionId, lastDecision.seatIds(), flushed);
            }
        } else {
            log.info("UserMessageQueueFlusher host flush session={} flushed={} kind={}",
                    sessionId, flushed, lastDecision != null ? lastDecision.utteranceKind() : null);
        }

        return new Result(flushed, lastDecision, directDispatched);
    }
}
