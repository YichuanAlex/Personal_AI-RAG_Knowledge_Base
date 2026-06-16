package com.winning.ihs.agentrt.core.gurad;

import java.util.List;

/**
 * 已注册护栏清单，便于日志、监控与扩展点统一发现。
 */
public final class AgentGuards {

    private AgentGuards() {}

    public static final List<AgentGuard> ALL = List.of(
            PlanTurnGuard.INSTANCE,
            TodoTurnGuard.INSTANCE,
            DbMDTurnGuard.INSTANCE,
            DgSpacePathGuard.INSTANCE,
            OutputGuardSanitizer.INSTANCE,
            ToolGuardrail.INSTANCE,
            BatchPathGuard.INSTANCE
    );
}
