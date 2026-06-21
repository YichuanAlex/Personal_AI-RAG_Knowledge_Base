package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.GlobalBus;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MessageCreate;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 群组 direct 编排器 — 显式 mode=direct + seatIds 时按序叫席，独立于 host relay 与 TodoOrch。
 *
 * <p>写一次用户气泡，自有 runQueue，全部席位完成后 COMPLETED，不唤醒总管。
 */
public final class GroupOrch implements GroupOrchCallbacks {

    private static final Logger log = LoggerFactory.getLogger(GroupOrch.class);

    private final GroupOrchContext ctx;
    private final GroupOrchIdleHandler idleHandler;

    GroupOrch(String sessionId) {
        this.ctx = new GroupOrchContext(sessionId);
        this.idleHandler = new GroupOrchIdleHandler(ctx, this);
        GroupOrchPersistence.restoreIfPresent(ctx);
        if (ctx.state == GroupOrchState.RUNNING && ctx.runQueue != null && !ctx.runQueue.isEmpty()) {
            idleHandler.subscribe();
            log.info("GroupOrch recovered RUNNING session={} runIndex={}/{}",
                    sessionId, ctx.runIndex, ctx.runQueue.size());
            GroupOrchRecovery.reconcileRecoveredRun(this, idleHandler);
        }
    }

    GroupOrchContext context() {
        return ctx;
    }

    public static GroupOrch forSession(String sessionId) {
        return GroupOrchRegistry.forSession(sessionId);
    }

    public static boolean isRunning(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return false;
        GroupOrch orch = GroupOrchRegistry.forSession(sessionId);
        return orch.getState() == GroupOrchState.RUNNING;
    }

    public GroupOrchState getState() {
        return ctx.state;
    }

    /**
     * 启动群组 direct 编排 — 仅 L1 explicit direct。
     *
     * @throws GroupOrchStartException 宿主 relay 忙或已在 RUNNING
     */
    public static ChatMessage start(
            String sessionId,
            String userContent,
            GroupInfo group,
            GroupSessionState gdc,
            GroupRouteDecision decision,
            GroupRouting routingMeta,
            String modelId) {
        GroupOrch orch = forSession(sessionId);
        if (!orch.tryStart(userContent, group, gdc, decision, routingMeta, modelId)) {
            throw new GroupOrchStartException(buildStartRejectedMessage(sessionId, orch));
        }
        return orch.lastUserMessage;
    }

    /** 抢占或 supersede 当前 direct 编排（mention jump / stale 新 @）。 */
    public static void abortRunning(String sessionId, String reason) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        GroupOrch orch = GroupOrchRegistry.forSession(sessionId);
        synchronized (orch.ctx.advanceLock) {
            if (orch.ctx.state != GroupOrchState.RUNNING) {
                return;
            }
            orch.finishOrchestrator(false, reason != null ? reason : "aborted");
        }
    }

    private static String buildStartRejectedMessage(String sessionId, GroupOrch orch) {
        if (orch.ctx.state == GroupOrchState.RUNNING) {
            if (GroupOrchRecovery.isSessionBusy(sessionId)) {
                return "Group direct orchestration busy for session " + sessionId;
            }
            return "Group direct orchestration rejected for session " + sessionId;
        }
        return "Group direct orchestration rejected for session " + sessionId;
    }

    private ChatMessage lastUserMessage;

    private boolean tryStart(
            String userContent,
            GroupInfo group,
            GroupSessionState gdc,
            GroupRouteDecision decision,
            GroupRouting routingMeta,
            String modelId) {
        resetTerminalStateForNewStart();

        if (ctx.state == GroupOrchState.RUNNING) {
            GroupOrchRecovery.reconcileBeforeStart(this, idleHandler);
        }
        if (ctx.state == GroupOrchState.RUNNING) {
            if (GroupOrchRecovery.isSessionBusy(ctx.sessionId)) {
                log.info("GroupOrch start deferred — session busy {}", ctx.sessionId);
                return false;
            }
            log.warn("GroupOrch superseding stale RUNNING for session {}", ctx.sessionId);
            finishOrchestrator(false, "superseded_by_new_direct");
        }
        if (decision == null || !decision.isDirect() || !decision.explicitRouting()) {
            log.warn("GroupOrch start rejected — not explicit direct for session {}", ctx.sessionId);
            return false;
        }
        if (group == null || decision.seatIds() == null || decision.seatIds().isEmpty()) {
            return false;
        }
        if (isHostRelayBusy(gdc)) {
            log.warn("GroupOrch start rejected — host relay busy for session {}", ctx.sessionId);
            return false;
        }

        List<String> seats = normalizeSeatIds(group, decision.seatIds());
        if (seats.isEmpty()) {
            return false;
        }

        gdc.setLastUtteranceKind(decision.utteranceKind());
        gdc.clearRelayQueue();

        lastUserMessage = writeUserBubble(ctx.sessionId, userContent, group, decision, routingMeta, modelId);
        emitUserMessageEvents(lastUserMessage);

        if (SessionStateTracker.INSTANCE != null) {
            SessionStateTracker.INSTANCE.start(ctx.sessionId);
        }

        ctx.groupId = group.getId();
        ctx.runQueue = seats;
        ctx.runIndex = 0;
        ctx.userTopic = userContent != null ? userContent.trim() : "";
        ctx.utteranceKind = decision.utteranceKind();
        ctx.modelId = modelId;
        ctx.activeSeatId = null;
        ctx.reason = null;
        ctx.lastAdvancedAssistantMessageId = null;
        ctx.idleRetryCount = 0;
        ctx.runGeneration++;
        ctx.state = GroupOrchState.RUNNING;

        GroupOrchPersistence.persist(ctx);
        idleHandler.subscribe();

        log.info("GroupOrch started session={} seats={} kind={}",
                ctx.sessionId, seats, decision.utteranceKind());

        GroupOrchPools.scheduler.submit(this::advanceToNext);
        return true;
    }

    /**
     * 统一 turn 完成入口 — direct {@link GroupOrchState#RUNNING} 走席位链，否则 DISCUSS seat_queue。
     */
    public static void notifyTurnComplete(String sessionId, String finishedAgent) {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        try {
            if (isRunning(sessionId)) {
                onSeatTurnComplete(sessionId, finishedAgent);
                return;
            }
            GroupRelayOrch.advanceAfterTurn(sessionId, finishedAgent);
        } catch (Exception e) {
            log.error("GroupOrch notifyTurnComplete failed session={}: {}", sessionId, e.getMessage(), e);
        }
    }

    /** 席位 turn 完成 — 由 {@link com.winning.ihs.agentrt.chat.extend.GroupTurnExtension} 回调 */
    public static void onSeatTurnComplete(String sessionId, String finishedAgent) {
        if (sessionId == null || sessionId.isBlank()) return;
        GroupOrch orch = forSession(sessionId);
        if (orch.ctx.state != GroupOrchState.RUNNING) return;

        GroupInfo group = GroupRegistry.get(orch.ctx.groupId);
        if (group == null) return;

        String memberId = group.resolveMemberIdByAgent(finishedAgent);
        if (memberId != null && orch.ctx.activeSeatId != null && !orch.ctx.activeSeatId.equals(memberId)) {
            log.debug("GroupOrch onSeatTurnComplete agent={} does not match activeSeat={}",
                    finishedAgent, orch.ctx.activeSeatId);
        }
        // SpeechContext 由 idle 推进成功后再 unregister，避免 isGroupOrchSeatTurn 误判跳过下一席
        GroupOrchPools.scheduler.submit(orch.idleHandler::onSessionIdleForTurnExtension);
    }

    void onSessionIdleForTurnExtension() {
        idleHandler.onSessionIdleForTurnExtension();
    }

    /** idle 推进时判定 assistant 是否属于当前 active 席位 */
    boolean activeSeatMatchesAgent(String agent) {
        if (ctx.state != GroupOrchState.RUNNING || ctx.activeSeatId == null || agent == null || agent.isBlank()) {
            return false;
        }
        GroupInfo group = GroupRegistry.get(ctx.groupId);
        if (group == null) {
            return false;
        }
        return ctx.activeSeatId.equals(group.resolveMemberIdByAgent(agent));
    }

    @Override
    public void advanceToNext() {
        try {
            advanceToNextInternal();
        } catch (Throwable t) {
            log.error("GroupOrch advanceToNext failed for session {} at runIndex {}: {}",
                    ctx.sessionId, ctx.runIndex, t.getMessage(), t);
            ctx.reason = "advance_failed: " + t.getMessage();
            finishOrchestrator(false, ctx.reason);
        }
    }

    private void advanceToNextInternal() {
        synchronized (ctx.advanceLock) {
            if (ctx.state != GroupOrchState.RUNNING) {
                return;
            }
            long generation = ctx.runGeneration;
            if (ctx.runQueue == null || ctx.runIndex < 0 || ctx.runIndex >= ctx.runQueue.size()) {
                finishOrchestrator(true, "all_seats_completed");
                return;
            }

            String seatId = ctx.runQueue.get(ctx.runIndex);
            GroupInfo group = GroupRegistry.get(ctx.groupId);
            if (group == null || group.findMember(seatId) == null) {
                ctx.reason = "invalid_seat_at_index_" + ctx.runIndex;
                finishOrchestrator(false, ctx.reason);
                return;
            }

            GroupOrchExecution.submit(ctx, this, group, seatId, generation);
        }
    }

    @Override
    public void finishOrchestrator(boolean success, String finishReason) {
        idleHandler.unsubscribe();
        ctx.runGeneration++;
        ctx.reason = finishReason;
        ctx.state = success ? GroupOrchState.COMPLETED : GroupOrchState.FAILED;
        ctx.activeSeatId = null;
        GroupSpeechContext.unregister(ctx.sessionId);
        GroupOrchPersistence.persist(ctx);
        if (success) {
            GroupOrchPersistence.clear(ctx.sessionId);
        }
        String groupId = ctx.groupId;
        String modelId = ctx.modelId;
        GroupOrchRegistry.remove(ctx.sessionId);
        log.info("GroupOrch finished session={} success={} reason={}", ctx.sessionId, success, finishReason);
        drainQueuedDirectMessages(groupId, modelId);
    }

    private void resetTerminalStateForNewStart() {
        if (ctx.state != GroupOrchState.FAILED && ctx.state != GroupOrchState.COMPLETED) {
            return;
        }
        GroupOrchPersistence.clear(ctx.sessionId);
        ctx.state = GroupOrchState.IDLE;
        ctx.groupId = null;
        ctx.runQueue = null;
        ctx.runIndex = -1;
        ctx.userTopic = null;
        ctx.utteranceKind = null;
        ctx.modelId = null;
        ctx.activeSeatId = null;
        ctx.reason = null;
        ctx.lastAdvancedAssistantMessageId = null;
        ctx.idleRetryCount = 0;
    }

    private void drainQueuedDirectMessages(String groupId, String modelId) {
        if (groupId == null || groupId.isBlank()) {
            return;
        }
        if (com.winning.ihs.agentrt.msg.user.UserMessageQueue.depth(ctx.sessionId) <= 0) {
            return;
        }
        GroupInfo group = GroupRegistry.get(groupId);
        if (group == null) {
            return;
        }
        GroupSessionState gdc = GroupSessionState.forSession(ctx.sessionId);
        String coordinator = group.getCoordinatorAgent();
        String effectiveModel = modelId != null && !modelId.isBlank()
                ? modelId
                : com.winning.ihs.agentrt.core.provider.ChatModelFactory.INSTANCE.getDefaultModelId();
        try {
            com.winning.ihs.agentrt.msg.user.UserMessageQueueFlusher.flush(
                    ctx.sessionId, coordinator, effectiveModel, Instance.directory(), group, gdc);
        } catch (Exception e) {
            log.warn("GroupOrch drain queued direct messages failed session={}: {}",
                    ctx.sessionId, e.getMessage());
        }
    }

    @Override
    public void unsubscribeIdle() {
        idleHandler.unsubscribe();
    }

    static boolean isHostRelayBusy(GroupSessionState gdc) {
        if (gdc == null) return false;
        return gdc.relayQueueSize() > 0 || gdc.hasActiveMemberTurn();
    }

    private static List<String> normalizeSeatIds(GroupInfo group, List<String> seatIds) {
        java.util.LinkedHashSet<String> ordered = new java.util.LinkedHashSet<>();
        for (String id : seatIds) {
            if (id == null || id.isBlank()) continue;
            String trimmed = id.trim();
            if (group.findMember(trimmed) != null) {
                ordered.add(trimmed);
            }
        }
        return List.copyOf(ordered);
    }

    private static ChatMessage writeUserBubble(
            String sessionId,
            String userContent,
            GroupInfo group,
            GroupRouteDecision decision,
            GroupRouting routingMeta,
            String modelId) {
        ChatMessage userMsg = MessageCreate.createUserMessage(sessionId, userContent);
        userMsg.getInfo().setAgent(group.getCoordinatorAgent());
        userMsg.getInfo().setModel(modelId);
        userMsg.getInfo().setDirectory(Instance.directory());
        attachRoutingMetadata(userMsg, decision, routingMeta);

        MessageService.INSTANCE.getOrCreateSessionMessages(sessionId);
        MessageService.INSTANCE.addMessage(sessionId, userMsg);
        return userMsg;
    }

    private static void attachRoutingMetadata(
            ChatMessage userMsg, GroupRouteDecision decision, GroupRouting routingMeta) {
        if (userMsg.getParts() == null) return;
        Map<String, Object> meta = routingMeta != null && routingMeta.isExplicit()
                ? routingMeta.toUserPartMetadata()
                : buildExplicitDirectMetadata(decision);
        for (MessagePart part : userMsg.getParts()) {
            if (part != null && part.getType() == MsgPartType.TEXT) {
                part.setMetadata(meta);
                break;
            }
        }
    }

    private static Map<String, Object> buildExplicitDirectMetadata(GroupRouteDecision decision) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("kind", "group.user_routing");
        meta.put("mode", "direct");
        meta.put("seatIds", decision.seatIds());
        if (decision.utteranceKind() != null) {
            meta.put("utteranceKind", decision.utteranceKind().name());
        }
        meta.put("resolvedBy", "explicit");
        return meta;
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

    /** 启动被拒绝时抛出 */
    public static final class GroupOrchStartException extends RuntimeException {
        public GroupOrchStartException(String message) {
            super(message);
        }
    }
}
