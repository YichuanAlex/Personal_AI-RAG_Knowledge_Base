package com.winning.ihs.agentrt.tools.a2ui;

import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.tools.base.BatchEligibility;
import com.winning.ihs.agentrt.tools.job.AutomationExecutionSupport;

import java.util.Map;

/** A2UI 交互工具基类 — ask_question / display_surface / await_surface 等 */
public abstract class UiTool extends AbstractAgentTool {

    @Override
    public BatchEligibility batchEligibility() {
        return BatchEligibility.DENY;
    }

    /** 自动化无人值守：返回错误 Map；正常聊天返回 null。 */
    protected Map<String, Object> blockInteractIfAutomation() {
        if (RequestCtx.isAllowSuspend()) {
            return null;
        }
        return AutomationExecutionSupport.noInteractError();
    }
}
