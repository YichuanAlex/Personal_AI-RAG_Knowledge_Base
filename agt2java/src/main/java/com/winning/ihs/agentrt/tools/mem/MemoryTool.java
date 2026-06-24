package com.winning.ihs.agentrt.tools.mem;

import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.tools.base.ToolScope;

/** 记忆工具基类 — memory_write / memory_search / session_search */
public abstract class MemoryTool extends AbstractAgentTool {

    @Override
    public boolean isRegistered(ToolScope scope) {
        return MemoryToolSupport.isEnabled();
    }
}
