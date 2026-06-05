package com.winning.ihs.agentrt.core.job.execute;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;

public record ExecutionContext(
        JobTodo todo,
        JobDef def,
        String instanceId
) {}
