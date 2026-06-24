package com.winning.ihs.agentrt.tools.todo;

import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.tools.base.BatchEligibility;

/** 待办工具基类 — todo_get / todo_add / todo_del / todo_orchestrate 等 */
public abstract class TodoTool extends AbstractAgentTool {

    @Override
    public BatchEligibility batchEligibility() {
        return BatchEligibility.DENY;
    }
}
