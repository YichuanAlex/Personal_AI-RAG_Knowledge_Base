package com.winning.ihs.agentrt.chat.extend;

import com.winning.ihs.agentrt.chat.plugin.TurnContext;
import com.winning.ihs.agentrt.chat.plugin.TurnExtension;
import com.winning.ihs.agentrt.chat.plugin.TurnExtensionResult;
import com.winning.ihs.agentrt.chat.plugin.TurnPhase;
import com.winning.ihs.agentrt.chat.loop.DbMetadataTurnGuard;
import com.winning.ihs.agentrt.tools.db.DbMetadataIntent;
import com.winning.ihs.agentrt.tools.db.DbMetadataIntentDetector;
import com.winning.ihs.agentrt.tools.db.DbSchemaTool;
import com.winning.ihs.agentrt.tools.db.WorkspaceDbGate;
import org.springframework.ai.chat.messages.SystemMessage;

import java.util.EnumSet;
import java.util.Set;

/** DB 元数据轮次扩展：服务端 preflight db_schema + 防编造 grounding */
public final class DbMetadataTurnExtension implements TurnExtension {

    private static final String KEY_INTENT = "dbMetadata.intent";
    private static final String KEY_PREFLIGHT = "dbMetadata.preflightApplied";
    private static final String KEY_NUDGE = "dbMetadata.nudgeCount";

    @Override
    public String id() {
        return "db-metadata";
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public Set<TurnPhase> phases() {
        return EnumSet.of(TurnPhase.PREFLIGHT, TurnPhase.BEFORE_END_TURN);
    }

    @Override
    public boolean supports(TurnContext ctx) {
        if (!DbSchemaTool.hasSchemaCatalog() || !WorkspaceDbGate.isDbAvailableForCurrentSession()) {
            return false;
        }
        DbMetadataIntent intent = DbMetadataIntentDetector.detect(ctx.userText());
        if (intent != null) {
            ctx.putState(KEY_INTENT, intent);
            return true;
        }
        return ctx.getState(KEY_INTENT, DbMetadataIntent.class) != null;
    }

    @Override
    public TurnExtensionResult onPhase(TurnPhase phase, TurnContext ctx) {
        DbMetadataIntent intent = resolveIntent(ctx);
        if (intent == null) {
            return TurnExtensionResult.pass();
        }
        return switch (phase) {
            case PREFLIGHT -> onPreflight(ctx, intent);
            case BEFORE_END_TURN -> onBeforeEndTurn(ctx, intent);
            default -> TurnExtensionResult.pass();
        };
    }

    private TurnExtensionResult onPreflight(TurnContext ctx, DbMetadataIntent intent) {
        if (Boolean.TRUE.equals(ctx.getState(KEY_PREFLIGHT, Boolean.class))) {
            return TurnExtensionResult.pass();
        }
        boolean ok = DbMetadataTurnGuard.applyPreflight(ctx.processorCtx(), intent);
        ctx.putState(KEY_PREFLIGHT, true);
        ctx.putState(KEY_INTENT, intent);
        if (ok) {
            ctx.setNudge(new SystemMessage(DbMetadataTurnGuard.synthesisReminder(intent)));
        }
        return TurnExtensionResult.pass();
    }

    private TurnExtensionResult onBeforeEndTurn(TurnContext ctx, DbMetadataIntent intent) {
        boolean preflightApplied = Boolean.TRUE.equals(ctx.getState(KEY_PREFLIGHT, Boolean.class));
        int nudgeCount = ctx.nudgeCount(KEY_NUDGE);
        var assistant = ctx.processorCtx().getAssistantMessage();

        if (DbMetadataTurnGuard.shouldNudgeForUngroundedMetadata(
                intent, assistant, preflightApplied, nudgeCount)) {
            ctx.incrementNudgeCount(KEY_NUDGE);
            DbMetadataTurnGuard.stripUngroundedMetadataText(assistant);
            return TurnExtensionResult.retry(
                    new SystemMessage(DbMetadataTurnGuard.metadataGroundingReminder()),
                    "db metadata reply ungrounded");
        }
        if (!DbMetadataTurnGuard.hasSuccessfulDbSchema(assistant)) {
            DbMetadataTurnGuard.appendFailureReply(ctx.processorCtx());
        }
        return TurnExtensionResult.pass();
    }

    private static DbMetadataIntent resolveIntent(TurnContext ctx) {
        DbMetadataIntent cached = ctx.getState(KEY_INTENT, DbMetadataIntent.class);
        if (cached != null) {
            return cached;
        }
        DbMetadataIntent detected = DbMetadataIntentDetector.detect(ctx.userText());
        if (detected != null) {
            ctx.putState(KEY_INTENT, detected);
        }
        return detected;
    }
}
