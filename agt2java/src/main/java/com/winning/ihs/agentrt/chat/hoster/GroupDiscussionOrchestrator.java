package com.winning.ihs.agentrt.chat.hoster;

import com.winning.ihs.agentrt.chat.group.GroupConvergence;
import com.winning.ihs.agentrt.chat.group.GroupPromptDispatcher;
import com.winning.ihs.agentrt.chat.group.UtteranceKind;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 群组会商编排器 — 任意席位 {@code end_turn} 后同步看队列，经 {@link com.winning.ihs.agentrt.chat.group.GroupPromptDispatcher} 异步叫下一席。
 *
 * <p>设计见 {@code docinfos/设计方案/群组设计.md} v0.4：主会话普通 assistant turn，一拍一 dispatch，无专用线程池。
 */
public final class GroupDiscussionOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(GroupDiscussionOrchestrator.class);

    private GroupDiscussionOrchestrator() {}

    /** 群组主会话任意席位一轮 {@code end_turn} 后由 Turn 扩展回调。 */
    public static void notifyTurnComplete(String sessionId, String finishedAgent) {
        if (sessionId == null || sessionId.isBlank()) return;
        try {
            advanceAfterTurn(sessionId, finishedAgent);
        } catch (Exception e) {
            log.error("Group orchestrator advanceAfterTurn failed session={}: {}", sessionId, e.getMessage(), e);
        }
    }

    private static void advanceAfterTurn(String sessionId, String finishedAgent) {
        GroupDiscussionController.restoreIfPresent(sessionId);
        GroupDiscussionController gdc = GroupDiscussionController.forSession(sessionId);
        if (!shouldOrchestrate(gdc)) return;

        GroupInfo group = GroupRegistry.get(gdc.getGroupId());
        if (group == null) return;

        boolean coordinator = group.isCoordinatorAgent(finishedAgent);
        if (!coordinator) {
            GroupConvergence.Decision convergence = evaluateConvergence(sessionId, gdc, group);
            gdc.updateConvergence(convergence);
            if (convergence.shouldConverge() && isHardLimitReason(convergence.reason())) {
                log.info("Group hard limit reached session={} reason={}", sessionId, convergence.reason());
                gdc.setAwaitingUser(true);
                return;
            }
        }

        if (coordinator) {
            if (gdc.relayQueueSize() > 0) {
                markGroupSessionBusy(sessionId);
                GroupRelayService.dispatchNextSeatAsync(sessionId, gdc);
            }
            return;
        }

        if (gdc.relayQueueSize() > 0) {
            markGroupSessionBusy(sessionId);
            GroupRelayService.dispatchNextSeatAsync(sessionId, gdc);
        } else {
            wakeCoordinatorAsync(sessionId, gdc, group);
        }
    }

    private static GroupConvergence.Decision evaluateConvergence(
            String sessionId, GroupDiscussionController gdc, GroupInfo group) {
        GroupInfo.Convergence cfg = group.getDiscussion().getConvergence();
        if (gdc.isInterrupted()) {
            return new GroupConvergence.Decision(true, false, "user_interrupt");
        }
        return GroupConvergence.evaluate(sessionId, gdc.getRound(), cfg);
    }

    private static void markGroupSessionBusy(String sessionId) {
        if (SessionStateTracker.INSTANCE != null) {
            SessionStateTracker.INSTANCE.start(sessionId);
        }
    }

    private static boolean shouldOrchestrate(GroupDiscussionController gdc) {
        if (gdc.getGroupId() == null || gdc.getGroupId().isBlank()) return false;
        if (gdc.isAwaitingUser()) return false;
        if (gdc.isInterrupted()) return false;
        return gdc.getPhase() == GroupDiscussionController.Phase.DISCUSS;
    }

    private static boolean isHardLimitReason(String reason) {
        return "max_rounds".equals(reason) || "max_duration".equals(reason);
    }

    private static void wakeCoordinatorAsync(String sessionId, GroupDiscussionController gdc, GroupInfo group) {
        String coordinator = group.getCoordinatorAgent();
        if (coordinator == null || coordinator.isBlank()) return;
        String prompt = buildCoordinatorWakePrompt(gdc);
        log.info("Group orchestrator waking coordinator={} session={}", coordinator, sessionId);
        markGroupSessionBusy(sessionId);
        GroupPromptDispatcher.promptSyntheticUserAsync(sessionId, prompt, coordinator, null);
    }

    static String buildCoordinatorWakePrompt(GroupDiscussionController gdc) {
        UtteranceKind lastKind = gdc.getLastUtteranceKind();
        if (AgentRTProp.INSTANCE.isZh()) {
            if (lastKind == UtteranceKind.CLOSE_REQUEST) {
                return "【主持器】用户请求结束会商（/结束）。\n"
                        + "请正文宣告收尾，relay_queue pauseOrchestrator=true，然后 end_turn。\n"
                        + "当前 phase=" + gdc.getPhase().name() + " round=" + gdc.getRound() + "。";
            }
            if (lastKind == UtteranceKind.CONTINUE) {
                return "【主持器】用户续议插话已写入主会话。\n"
                        + "请结合近期群聊发言评进展，决定是否 relay_queue 再 relay 或 pauseOrchestrator 收尾。\n"
                        + "当前 phase=" + gdc.getPhase().name() + " round=" + gdc.getRound() + "。";
            }
            if (lastKind == UtteranceKind.DIRECT_QA || lastKind == UtteranceKind.DIRECT_TASK) {
                return "【主持器】用户点名单席已完成发言。\n"
                        + "请简短收尾：若用户仅做 QA 可提示「若要开题请输入 /讨论」；"
                        + "若需继续多席会商可 relay_queue 点下一席。\n"
                        + "当前 phase=" + gdc.getPhase().name() + " round=" + gdc.getRound() + "。";
            }
            return "【主持器】本段接力队列已发言完毕（relay_remaining=0）。\n"
                    + "请直接输出评进展/收尾正文：\n"
                    + "  · 若需继续讨论：relay_queue action=set 设定新顺序（可带 hints），然后 end_turn；\n"
                    + "  · 若本议题可结束：正文宣告会商结束，relay_queue pauseOrchestrator=true，主持器将暂停自动推进。\n"
                    + "当前 phase=" + gdc.getPhase().name()
                    + " round=" + gdc.getRound()
                    + (lastKind != null ? " last_user_utterance=" + lastKind.name() : "")
                    + "。";
        }
        if (lastKind == UtteranceKind.CLOSE_REQUEST) {
            return "[Orchestrator] User requested close (/结束). Wrap up and relay_queue pauseOrchestrator=true.";
        }
        if (lastKind == UtteranceKind.CONTINUE) {
            return "[Orchestrator] User continue interjection flushed. Review recent discussion and relay or close.";
        }
        if (lastKind == UtteranceKind.DIRECT_QA || lastKind == UtteranceKind.DIRECT_TASK) {
            return "[Orchestrator] Direct seat turn finished. Brief wrap-up; suggest /discuss for deliberation if needed.";
        }
        return "[Orchestrator] Relay queue drained. Reply in normal text: "
                + "relay_queue set for another segment, or pauseOrchestrator=true on relay_queue to close.";
    }
}
