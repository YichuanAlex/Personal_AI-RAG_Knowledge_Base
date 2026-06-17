package com.winning.ihs.agentrt.chat.plugin;

import java.util.EnumSet;
import java.util.Set;

/** Turn 扩展接口 — 领域守卫通过实现本接口接入推理循环 */
public interface TurnExtension {

    String id();

    default int order() {
        return 100;
    }

    default Set<TurnPhase> phases() {
        return EnumSet.allOf(TurnPhase.class);
    }

    boolean supports(TurnContext ctx);

    TurnExtensionResult onPhase(TurnPhase phase, TurnContext ctx);
}
