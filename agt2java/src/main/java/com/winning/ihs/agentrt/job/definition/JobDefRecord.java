package com.winning.ihs.agentrt.job.definition;

import com.winning.ihs.agentrt.base.model.JobDef;

/**
    * 任务定义领域对象（与 DB 行互转）
 */
public class JobDefRecord {
    public static final String MISFIRE_IGNORE = "IGNORE";
    public static final String MISFIRE_EXECUTE_ONCE = "EXECUTE_ONCE";
    public static final String BLOCK_SERIAL = "SERIAL";
    public static final String BLOCK_DISCARD_LATER = "DISCARD_LATER";
    public static final String BLOCK_COVER_EARLY = "COVER_EARLY";

    private final JobDef def;

    public JobDefRecord(JobDef def) {
        this.def = def;
    }

    public JobDef getDef() { return def; }

    public String getJobKey() { return def.getJobKey(); }
    public boolean isEnabled() { return def.getEnabled() == 1; }
    public String getMisfireStrategy() { return def.getMisfireStrategy(); }
    public String getBlockStrategy() { return def.getBlockStrategy(); }
    public int getMaxRetries() { return def.getMaxRetries(); }
    public int getRetryIntervalSec() { return def.getRetryIntervalSec(); }
    public int getTimeoutSec() { return def.getTimeoutSec(); }

    public static JobDefRecord from(JobDef def) {
        return new JobDefRecord(def);
    }
}
