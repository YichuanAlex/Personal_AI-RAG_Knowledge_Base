package com.winning.ihs.agentrt.job.definition;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.job.schedule.JobNextFireSupport;
import org.springframework.stereotype.Component;

@Component
public class BuiltinJobCatalog {

    private final JobDefRepository repository;

    public BuiltinJobCatalog(JobDefRepository repository) {
        this.repository = repository;
    }

    public void registerAll() {
        MemoryConfig.JobsConfig jobs = AgentRTProp.INSTANCE.getMemory().getJobs();
        if (jobs.getExtract().isEnabled()) {
            upsertMemoryDef("memory.extract", "memory.extract", jobs.getExtract().getInterval());
        }
        if (jobs.getConsolidate().isEnabled()) {
            upsertMemoryDef("memory.consolidate", "memory.consolidate", jobs.getConsolidate().getCron());
        }
        if (jobs.getMaintain().isEnabled()) {
            upsertMemoryDef("memory.maintain", "memory.maintain", jobs.getMaintain().getCron());
        }
    }

    private void upsertMemoryDef(String name, String handler, String intervalOrCron) {
        JobDef def = new JobDef();
        def.setJobKey(JobKey.of("builtin", "global", name).canonical());
        def.setSource("builtin");
        def.setScope("global");
        def.setName(name);
        def.setDisplayName(name);
        def.setHandler(handler);
        def.setRunMode("BEAN");
        // Detect whether it's a cron expression or a fixed-delay interval
        if (intervalOrCron != null && intervalOrCron.contains(" ")) {
            def.setTriggerType("cron");
            def.setTriggerExpr(intervalOrCron);
        } else {
            def.setTriggerType("fixed_delay");
            def.setTriggerExpr("fixed_delay:" + (intervalOrCron != null ? intervalOrCron : "5m"));
        }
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
