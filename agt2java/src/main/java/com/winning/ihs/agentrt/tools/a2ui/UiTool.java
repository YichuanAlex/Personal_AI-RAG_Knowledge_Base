package com.winning.ihs.agentrt.tools.a2ui;

import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.tools.base.BatchEligibility;

/** A2UI 交互工具基类 — ask_question / display_surface / await_surface 等 */
public abstract class UiTool extends AbstractAgentTool {

    @Override
    public BatchEligibility batchEligibility() {
        return BatchEligibility.DENY;
    }
}
