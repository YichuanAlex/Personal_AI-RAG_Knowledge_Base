package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.sess.state.SessionStateTracker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 群组 direct 编排恢复 — 处理重启后 orphaned RUNNING、席位 turn 卡住、以及新 @ 前的 stale 协调。
 */
final class GroupOrchRecovery {

    private static final Logger log = LoggerFactory.getLogger(GroupOrchRecovery.class);

    private GroupOrchRecovery() {}

    /**
     * 从磁盘恢复 RUNNING 后立即协调：推进已完成席、重派 orphan、或 fail 卡死席。
     */
    static void reconcileRecoveredRun(GroupOrch orch, GroupOrchIdleHandler idleHandler) {
        reconcileInternal(orch, idleHandler, ReconcileMode.RECOVERED);
    }

    /**
     * 新 @ 启动前协调 stale RUNNING。
     *
     * @return true 若 RUNNING 已被 reconcile 清除（failed 或 advanced to completion）
     */
    static boolean reconcileBeforeStart(GroupOrch orch, GroupOrchIdleHandler idleHandler) {
        GroupOrchContext ctx = orch.context();
        if (ctx.state != GroupOrchState.RUNNING) {
            return true;
        }
        reconcileInternal(orch, idleHandler, ReconcileMode.BEFORE_START);
        return ctx.state != GroupOrchState.RUNNING;
    }

    private enum ReconcileMode {
        /** 进程重启后恢复 — 可 re-dispatch orphan 席位 */
        RECOVERED,
        /** 用户新发 @ — 仅 fail/advance，orphan 留给 supersede */
        BEFORE_START
    }

    private static void reconcileInternal(
            GroupOrch orch, GroupOrchIdleHandler idleHandler, ReconcileMode mode) {
        GroupOrchContext ctx = orch.context();
        synchronized (ctx.advanceLock) {
            if (ctx.state != GroupOrchState.RUNNING) {
                return;
            }
            if (ctx.runQueue == null || ctx.runQueue.isEmpty()) {
                orch.finishOrchestrator(false, mode.name().toLowerCase() + ":empty_run_queue");
                return;
            }

            if (isSessionBusy(ctx.sessionId)) {
                log.info("GroupOrch {} session={} still busy at runIndex={}/{}, waiting for idle",
                        mode, ctx.sessionId, ctx.runIndex, ctx.runQueue.size());
                idleHandler.triggerReconcileSoon();
                return;
            }

            GroupOrchTurn turn = GroupOrchTurn.assessTerminalTurn(ctx.sessionId);
            if (turn.terminal() && GroupOrchTurn.isGroupOrchSeatTurn(ctx.sessionId, turn)) {
                log.info("GroupOrch {} session={} found terminal seat turn, advancing", mode, ctx.sessionId);
                idleHandler.onSessionIdleForTurnExtension();
                return;
            }

            if (turn.messageId() != null && GroupOrchTurn.isGroupOrchSeatTurn(ctx.sessionId, turn)) {
                log.warn("GroupOrch {} session={} stalled seat finish={} at runIndex={}/{}",
                        mode, ctx.sessionId, turn.finish(), ctx.runIndex, ctx.runQueue.size());
                orch.finishOrchestrator(false, mode.name().toLowerCase() + ":stalled_seat:" + turn.finish());
                return;
            }

            if (mode == ReconcileMode.BEFORE_START) {
                log.info("GroupOrch {} session={} stale RUNNING at runIndex={}/{}, awaiting supersede",
                        mode, ctx.sessionId, ctx.runIndex, ctx.runQueue.size());
                return;
            }

            log.info("GroupOrch {} orphan re-dispatch session={} runIndex={}/{} activeSeat={}",
                    mode, ctx.sessionId, ctx.runIndex, ctx.runQueue.size(), ctx.activeSeatId);
            ctx.activeSeatId = null;
            ctx.idleRetryCount = 0;
            GroupSpeechContext.unregister(ctx.sessionId);
            GroupOrchPersistence.persist(ctx);
            GroupOrchPools.scheduler.submit(orch::advanceToNext);
        }
    }

    static boolean isSessionBusy(String sessionId) {
        return SessionStateTracker.INSTANCE != null && SessionStateTracker.INSTANCE.isBusy(sessionId);
    }
}
