package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.tools.base.ToolScope;

/** 定时任务工具基类 — job_list / job_schedule / job_pause 等 */
public abstract class JobTool extends AbstractAgentTool {

    @Override
    public boolean isRegistered(ToolScope scope) {
        return JobToolSupport.isEnabled();
    }
}
