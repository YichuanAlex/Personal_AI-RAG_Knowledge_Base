package com.winning.ihs.agentrt.job.standalone;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.job.definition.JobDefRecord;
import com.winning.ihs.agentrt.job.definition.JobKey;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

/**
    * standalone + agentrt.job.enabled：内存队列调度，不写 agentrt_job_* 表
 */
@Component
@ConditionalOnProperty(prefix = "agentrt.job", name = "enabled", havingValue = "true")
public class StandaloneJobCoordinator {

    private final StandaloneJobQueue queue;
    private final StandaloneJobRunner runner;

    public StandaloneJobCoordinator(StandaloneJobQueue queue, StandaloneJobRunner runner) {
        this.queue = queue;
        this.runner = runner;
    }

    @PostConstruct
    public void enqueueBuiltinDefs() {
        if (!isStandalone()) {
            return;
        }
        long now = System.currentTimeMillis();
        MemoryConfig.ScheduleConfig schedule = AgentRTProp.INSTANCE.getMemory().getSchedule();
        if (schedule.getDaily().isEnabled()) {
            queue.enqueue(buildMemoryDef("memory.daily", "memory.daily", schedule.getDaily().getIntervalMinutes()), now);
        }
        if (schedule.getLongTerm().isEnabled()) {
            queue.enqueue(buildMemoryDef("memory.longTerm", "memory.longTerm", schedule.getLongTerm().getIntervalMinutes()), now);
        }
    }

    @Scheduled(fixedDelayString = "${agentrt.job.scheduler.schedule-tick-ms:5000}")
    public void runnerTick() {
        if (!isStandalone()) {
            return;
        }
        runner.tick();
    }

    private static boolean isStandalone() {
        return "standalone".equalsIgnoreCase(AgentRTProp.INSTANCE.getDeployment().getMode());
    }

    private static JobDef buildMemoryDef(String name, String handler, int intervalMinutes) {
        JobDef def = new JobDef();
        def.setJobKey(JobKey.of("builtin", "global", name).canonical());
        def.setSource("builtin");
        def.setScope("global");
        def.setName(name);
        def.setHandler(handler);
        def.setRunMode("BEAN");
        def.setTriggerType("fixed_delay");
        def.setTriggerExpr("fixed_delay:" + Math.max(1, intervalMinutes) + "m");
        def.setRouteStrategy("any");
        def.setMisfireStrategy(JobDefRecord.MISFIRE_IGNORE);
        def.setBlockStrategy(JobDefRecord.BLOCK_SERIAL);
        def.setTimeoutSec(3600);
        def.setMaxRetries(0);
        def.setEnabled(1);
        return def;
    }
}
