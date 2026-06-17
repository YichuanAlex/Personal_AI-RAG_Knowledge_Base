package com.winning.ihs.agentrt.chat.plugin;

import com.winning.ihs.agentrt.chat.extend.DbMetadataTurnExtension;
import com.winning.ihs.agentrt.chat.extend.PlanTurnExtension;
import com.winning.ihs.agentrt.chat.extend.TodoTurnExtension;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.Message;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Turn 扩展注册中心 — 按 order 调度各 Phase */
public final class TurnExtensionRegistry {

    private static final Logger log = LoggerFactory.getLogger(TurnExtensionRegistry.class);
    private static final List<TurnExtension> EXTENSIONS = new CopyOnWriteArrayList<>();

    private TurnExtensionRegistry() {}

    public static void register(TurnExtension extension) {
        if (extension == null) {
            return;
        }
        EXTENSIONS.add(extension);
        EXTENSIONS.sort(Comparator.comparingInt(TurnExtension::order));
        log.info("Registered turn extension: {}", extension.id());
    }

    public static void clearForTests() {
        EXTENSIONS.clear();
    }

    public static List<TurnExtension> extensions() {
        return List.copyOf(EXTENSIONS);
    }

    public static TurnPhaseOutcome run(TurnPhase phase, TurnContext ctx) {
        TurnVerdict strongest = TurnVerdict.PASS;
        Message nudge = null;
        String finishOverride = null;
        String reason = null;

        for (TurnExtension extension : EXTENSIONS) {
            if (!extension.phases().contains(phase) || !extension.supports(ctx)) {
                continue;
            }
            TurnExtensionResult result = extension.onPhase(phase, ctx);
            if (result == null || result.verdict() == TurnVerdict.PASS) {
                continue;
            }
            log.debug("Turn extension {} phase {} -> {} ({})",
                    extension.id(), phase, result.verdict(), result.reason());
            if (result.isStrongerThan(strongest)) {
                strongest = result.verdict();
                finishOverride = result.finishOverride();
                reason = result.reason();
                nudge = result.nudge();
            } else if (result.verdict() == strongest && result.nudge() != null && nudge == null) {
                nudge = result.nudge();
            }
        }

        if (strongest == TurnVerdict.PASS) {
            return TurnPhaseOutcome.pass();
        }
        return new TurnPhaseOutcome(strongest, nudge, finishOverride, reason);
    }

    public static void apply(TurnPhaseOutcome outcome, TurnContext ctx) {
        if (outcome == null || outcome.verdict() == TurnVerdict.PASS) {
            return;
        }
        if (outcome.nudge() != null) {
            ctx.setNudge(outcome.nudge());
        }
        if (outcome.finishOverride() != null) {
            ctx.setFinish(outcome.finishOverride());
        }
    }

    /** 默认内置扩展（测试或未 Bootstrap 时使用） */
    public static void ensureDefaults() {
        if (!EXTENSIONS.isEmpty()) {
            return;
        }
        register(new DbMetadataTurnExtension());
        register(new PlanTurnExtension());
        register(new TodoTurnExtension());
    }
}
