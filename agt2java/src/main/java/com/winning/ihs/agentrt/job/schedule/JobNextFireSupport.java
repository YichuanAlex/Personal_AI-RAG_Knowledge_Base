package com.winning.ihs.agentrt.job.schedule;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.job.definition.JobDefRecord;

import java.util.Objects;

/**
 * 任务首次/更新后的 {@code next_fire_at} 计算 — 登记时不应立即 due，而应对齐 trigger 的下一触发点。
 */
public final class JobNextFireSupport {

    private static final CronNextFireCalculator CALCULATOR = new CronNextFireCalculator();

    /** once 任务已生成 Todo 后的 {@code next_fire_at}；{@link com.winning.ihs.agentrt.core.job.DiskJobStore#listDue} 要求 &gt; 0，故不再调度 */
    public static final long ONCE_CONSUMED = 0L;

    private JobNextFireSupport() {}

    /** 严格大于 {@code afterMs} 的下一触发时刻（cron / fixed_delay / fixed_rate）。 */
    public static long initialNextFire(JobDef def, long afterMs) {
        return CALCULATOR.nextFireAfter(def, afterMs);
    }

    /**
     * dialog 等 upsert 时：仅改 prompt/agent 等非 trigger 字段且原 next_fire 仍在未来 → 保留原调度时刻。
     */
    public static boolean shouldPreserveNextFire(JobDef existing, JobDef incoming, long nowMs) {
        if (existing == null || incoming == null) {
            return false;
        }
        if (existing.getNextFireAt() <= nowMs) {
            return false;
        }
        return Objects.equals(normalize(existing.getTriggerType()), normalize(incoming.getTriggerType()))
                && Objects.equals(normalize(existing.getTriggerExpr()), normalize(incoming.getTriggerExpr()))
                && Objects.equals(normalize(existing.getTriggerTz()), normalize(incoming.getTriggerTz()));
    }

    /**
     * Todo 生成（或 SERIAL 阻塞跳过）后的下一 {@code next_fire_at}。
     * once：置 {@link #ONCE_CONSUMED}，保证只调度一次；cron/interval 按计算器推进。
     */
    public static long nextFireAfterTodoGenerated(JobDef def, long nowMs, CronNextFireCalculator calculator) {
        if ("once".equals(normalize(def.getTriggerType()))) {
            return ONCE_CONSUMED;
        }
        long next = calculator.nextFireAfter(def, Math.max(nowMs, def.getNextFireAt()));
        if (JobDefRecord.MISFIRE_IGNORE.equals(def.getMisfireStrategy())) {
            while (next < nowMs) {
                next = calculator.nextFireAfter(def, next);
            }
        }
        return next;
    }

    private static String normalize(String s) {
        return s == null ? "" : s.trim();
    }
}
