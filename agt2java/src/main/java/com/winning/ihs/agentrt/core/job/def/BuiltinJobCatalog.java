package com.winning.ihs.agentrt.core.job.def;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.job.schedule.JobNextFireSupport;
import org.springframework.stereotype.Component;

@Component
public class BuiltinJobCatalog {

    private final JobDefRepository repository;

    public BuiltinJobCatalog(JobDefRepository repository) {
        this.repository = repository;
    }

    public void registerAll() {
        MemoryConfig.ScheduleConfig schedule = AgentRTProp.INSTANCE.getMemory().getSchedule();
        if (schedule.getDaily().isEnabled()) {
            upsertMemoryDef("memory.daily", "memory.daily", schedule.getDaily().getIntervalMinutes());
        }
        if (schedule.getLongTerm().isEnabled()) {
            upsertMemoryDef("memory.longTerm", "memory.longTerm", schedule.getLongTerm().getIntervalMinutes());
        }
    }

    private void upsertMemoryDef(String name, String handler, int intervalMinutes) {
        JobDef def = new JobDef();
        def.setJobKey(JobKey.of("builtin", "global", name).canonical());
        def.setSource("builtin");
        def.setScope("global");
        def.setName(name);
        def.setDisplayName(name);
        def.setHandler(handler);
        def.setRunMode("BEAN");
        def.setTriggerType("fixed_delay");
        def.setTriggerExpr("fixed_delay:" + Math.max(1, intervalMinutes) + "m");
        def.setRouteStrategy("any");
        def.setMisfireStrategy(JobDefRecord.MISFIRE_IGNORE);
        def.setBlockStrategy(JobDefRecord.BLOCK_SERIAL);
        def.setTimeoutSec(3600);
        def.setMaxRetries(0);
        def.setRetryIntervalSec(60);
        def.setEnabled(1);
        def.setNextFireAt(JobNextFireSupport.initialNextFire(def, System.currentTimeMillis()));
        def.setVersion(1);
        repository.upsert(def);
    }
}
