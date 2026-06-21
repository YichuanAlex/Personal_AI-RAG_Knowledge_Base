package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.chat.hoster.GroupDiscussionController;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolver;
import com.winning.ihs.agentrt.asset.group.GroupMemberResolved;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 群组 direct 编排席位 LLM 执行 */
final class GroupOrchExecution {

    private static final Logger log = LoggerFactory.getLogger(GroupOrchExecution.class);

    private GroupOrchExecution() { }

    static void submit(GroupOrchContext ctx, GroupOrchHost host, GroupInfo group, String seatId, long generation) {
        GroupOrchPools.executionExecutor.submit(() -> runWithContext(ctx, () -> {
            try {
                if (generation != ctx.runGeneration || ctx.state != GroupOrchState.RUNNING) {
                    log.debug("GroupOrch skip stale dispatch session={} seat={} gen={}/{}",
                            ctx.sessionId, seatId, generation, ctx.runGeneration);
                    return;
                }
                dispatchSeat(ctx, group, seatId, generation);
            } catch (Throwable e) {
                log.error("GroupOrch execution failed for session {} seat {}: {}",
                        ctx.sessionId, seatId, e.getMessage(), e);
                ctx.reason = "execute_failed: " + e.getMessage();
                host.finishOrchestrator(false, ctx.reason);
            }
        }));
    }

    private static void dispatchSeat(GroupOrchContext ctx, GroupInfo group, String seatId, long generation) {
        if (generation != ctx.runGeneration || ctx.state != GroupOrchState.RUNNING) {
            return;
        }
        GroupMember member = group.findMember(seatId);
        GroupMemberResolved resolved = GroupMemberResolver.resolve(member);
        if (resolved == null) {
            throw new IllegalStateException("Cannot resolve group member: " + seatId);
        }

        ctx.activeSeatId = seatId;
        GroupOrchPersistence.persist(ctx);

        int seatCount = ctx.runQueue != null ? ctx.runQueue.size() : 1;
        String userContent = GroupDirectSeatPrompt.resolveUserContent(ctx.userTopic, ctx.sessionId);
        String extraSystemPrompt = GroupDirectSeatPrompt.buildExtraSystemPrompt(
                ctx.utteranceKind, member, seatCount, ctx.sessionId);

        GroupDiscussionController gdc = GroupDiscussionController.forSession(ctx.sessionId);
        GroupSpeechContext.register(ctx.sessionId, new GroupSpeechContext.Speech(
                group.getId(), ctx.sessionId, seatId, "DISCUSS", gdc.getRound()));

        String modelId = ctx.modelId != null && !ctx.modelId.isBlank()
                ? ctx.modelId
                : com.winning.ihs.agentrt.core.provider.ChatModelFactory.INSTANCE.getDefaultModelId();

        GroupPromptDispatcher.promptGroupOrchSeatAsync(
                ctx.sessionId, userContent, resolved.executorAgentName(), modelId, seatId, extraSystemPrompt);

        log.info("GroupOrch dispatch session={} seat={} index={}/{} executor={} passthrough={}",
                ctx.sessionId, seatId, ctx.runIndex + 1,
                ctx.runQueue != null ? ctx.runQueue.size() : 0,
                resolved.executorAgentName(),
                userContent != null && userContent.length() > 80
                        ? userContent.substring(0, 80) + "…"
                        : userContent);
    }

    private static void runWithContext(GroupOrchContext ctx, Runnable action) {
        String userId = null;
        String workspaceDir = Instance.directory();
        if (SessionService.INSTANCE != null) {
            Session session = SessionService.INSTANCE.getById(ctx.sessionId);
            if (session != null) {
                userId = session.getUserId();
                if (session.getDirectory() != null && !session.getDirectory().isBlank()) {
                    workspaceDir = session.getDirectory().trim();
                }
            }
        }
        final String resolvedWorkspaceDir = workspaceDir;
        RequestCtx.setCurrent(ctx.sessionId, userId, null);
        try {
            InstanceContext.run(resolvedWorkspaceDir, action);
        } finally {
            RequestCtx.clear();
        }
    }
}
