package com.winning.ihs.agentrt.core.gurad;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.utils.Identifier;
import com.winning.ihs.agentrt.chat.state.ProcessorContext;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.MsgPartType;
import com.winning.ihs.agentrt.msg.part.ToolState;
import com.winning.ihs.agentrt.tools.db.DbMetadataIntent;
import com.winning.ihs.agentrt.tools.db.DbSchemaTool;
import com.winning.ihs.agentrt.tools.db.WorkspaceDbGate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DB 元数据轮次守卫：服务端预调 db_schema + 防编造校验。
 *
 * 流程：
 * 1. 意图命中 → 在 LLM 首轮推理前执行 db_schema，注入已完成工具 Part
 * 2. end-turn 前校验回复是否 grounded；未 grounded 则 nudge 重试或输出失败说明
 */
public final class DbMDTurnGuard implements AgentGuard {

    private static final int MAX_METADATA_NUDGES = 2;
    private static final Pattern TABLE_COUNT_CLAIM = Pattern.compile("(\\d+)\\s*张表");
    private static final Pattern MARKDOWN_TABLE_ROW = Pattern.compile("\\|\\s*\\d+\\s*\\|\\s*([A-Z][A-Z0-9_]*)\\s*\\|");

    public static final DbMDTurnGuard INSTANCE = new DbMDTurnGuard();

    private DbMDTurnGuard() {}

    @Override
    public String guardId() {
        return "db-metadata-turn";
    }

    public static String resolveSchemaAction(DbMetadataIntent intent) {
        return intent == DbMetadataIntent.DOMAIN_LIST ? "domains" : "datasources";
    }

    /**
     * 服务端预调 db_schema，将真实结果注入 assistant 消息，供 LLM 仅做摘要。
     *
     * @return true 表示工具成功返回数据；false 表示不可用或执行失败
     */
    public static boolean applyPreflight(ProcessorContext ctx, DbMetadataIntent intent) {
        if (ctx == null || intent == null) {
            return false;
        }
        if (!DbSchemaTool.hasSchemaCatalog() || !WorkspaceDbGate.isDbAvailableForCurrentSession()) {
            return false;
        }
        if (DbSchemaTool.INSTANCE == null) {
            return false;
        }
        ChatMessage assistant = ctx.getAssistantMessage();
        if (assistant == null || hasSuccessfulDbSchema(assistant)) {
            return false;
        }

        String action = resolveSchemaAction(intent);
        Map<String, Object> input = Map.of("action", action);
        long start = System.currentTimeMillis();
        Map<String, Object> result = DbSchemaTool.INSTANCE.dbSchema(action, null, null, null, null);

        boolean ok = !result.containsKey("error");
        ToolState state = ok
                ? ToolState.completed(
                        input,
                        String.valueOf(result.getOrDefault("output", "")),
                        String.valueOf(result.getOrDefault("title", "db_schema")),
                        metadataMap(result.get("metadata")),
                        start)
                : ToolState.error(input, String.valueOf(result.get("error")), start);

        String sessionId = ctx.getSessionID();
        String messageId = assistant.getInfo().getId();
        String callId = "call_db_preflight_" + System.nanoTime();
        MessagePart toolPart = MessagePart.builder()
                .type(MsgPartType.TOOL)
                .id(Identifier.ascending("part"))
                .sessionID(sessionId)
                .messageID(messageId)
                .callID(callId)
                .tool("db_schema")
                .state(state)
                .build();

        MessageService.INSTANCE.updatePart(toolPart);
        ctx.emitPartUpdated(toolPart, null);
        assistant.getParts().add(toolPart);
        appendPreflightTransitionIfMissing(ctx, intent, ok);
        return ok;
    }

    public static boolean hasSuccessfulDbSchema(ChatMessage assistantMessage) {
        return extractDbSchemaOutput(assistantMessage, ToolState.ToolStatus.COMPLETED) != null;
    }

    public static boolean shouldNudgeForUngroundedMetadata(
            DbMetadataIntent intent,
            ChatMessage assistantMessage,
            boolean preflightApplied,
            int nudgeCount) {
        if (intent == null || nudgeCount >= MAX_METADATA_NUDGES) {
            return false;
        }
        if (!preflightApplied && !hasAnyDbToolAttempt(assistantMessage)) {
            return true;
        }
        String toolOutput = extractDbSchemaOutput(assistantMessage, ToolState.ToolStatus.COMPLETED);
        if (toolOutput == null) {
            return hasConcreteMetadataClaims(longestResponseText(assistantMessage));
        }
        return looksLikeFabricatedMetadata(longestResponseText(assistantMessage), toolOutput);
    }

    public static String synthesisReminder(DbMetadataIntent intent) {
        boolean zh = isZh();
        if (zh) {
            return "【系统】db_schema 结果已在上方工具输出中给出。"
                    + "请仅依据该输出回答用户，完整展示域数/表数等事实，禁止编造表名、表数或字段。"
                    + (intent == DbMetadataIntent.DOMAIN_LIST
                    ? " 用户问的是域列表，请逐域列出表数。"
                    : " 用户问的是表总数，请引用数据源摘要中的表数。");
        }
        return "[System] db_schema output is already available above. "
                + "Answer ONLY from that output; do not invent table names or counts.";
    }

    public static String metadataGroundingReminder() {
        if (isZh()) {
            return "你上一轮回复中的表名/表数无法从 db_schema 工具输出中验证。"
                    + "请删除编造内容，仅逐字引用 db_schema 返回的数据后重新回答。";
        }
        return "Your prior reply contains table names/counts not found in db_schema output. "
                + "Remove invented content and answer strictly from the tool output.";
    }

    public static String preflightFailureReply(DbMetadataIntent intent) {
        if (isZh()) {
            return "未能从 db_schema 获取数据库元数据（工具执行失败）。"
                    + "请稍后重试，或指定域名后使用 db_schema(action=tables, domain=...) 查看单域表列表。"
                    + "在工具成功返回前，我无法提供表数量或表名。";
        }
        return "Failed to load database metadata via db_schema. Retry later or query a specific domain. "
                + "I cannot provide table names or counts without a successful tool response.";
    }

    public static void stripUngroundedMetadataText(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) {
            return;
        }
        List<MessagePart> toRemove = new ArrayList<>();
        for (MessagePart part : assistantMessage.getParts()) {
            if (part.getType() != MsgPartType.TEXT || part.getText() == null) {
                continue;
            }
            if (hasConcreteMetadataClaims(part.getText())) {
                toRemove.add(part);
            }
        }
        assistantMessage.getParts().removeAll(toRemove);
    }

    public static void appendFailureReply(ProcessorContext ctx) {
        if (ctx == null || ctx.getAssistantMessage() == null) {
            return;
        }
        ChatMessage assistant = ctx.getAssistantMessage();
        if (longestResponseText(assistant) != null && !longestResponseText(assistant).isBlank()) {
            return;
        }
        String sessionId = ctx.getSessionID();
        String messageId = assistant.getInfo().getId();
        MessagePart part = MessagePart.textPart(
                Identifier.ascending("part"),
                sessionId,
                messageId,
                preflightFailureReply(null));
        MessageService.INSTANCE.updatePart(part);
        ctx.emitPartUpdated(part, null);
        assistant.getParts().add(part);
    }

    static boolean looksLikeFabricatedMetadata(String responseText, String toolOutput) {
        if (responseText == null || responseText.isBlank()) {
            return false;
        }
        if (toolOutput == null || toolOutput.isBlank()) {
            return hasConcreteMetadataClaims(responseText);
        }
        Matcher countMatcher = TABLE_COUNT_CLAIM.matcher(responseText);
        if (countMatcher.find()) {
            String claimed = countMatcher.group(1);
            if (!toolOutput.contains("表=" + claimed) && !toolOutput.contains("tables=" + claimed)) {
                if (!toolOutput.contains(claimed)) {
                    return true;
                }
            }
        }
        Matcher rowMatcher = MARKDOWN_TABLE_ROW.matcher(responseText);
        while (rowMatcher.find()) {
            String tableName = rowMatcher.group(1);
            if (!toolOutput.toUpperCase(Locale.ROOT).contains(tableName)) {
                return true;
            }
        }
        return false;
    }

    static boolean hasConcreteMetadataClaims(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        if (TABLE_COUNT_CLAIM.matcher(text).find()) {
            return true;
        }
        return text.contains("| 表名 |") || text.contains("| 序号 | 表名 |")
                || MARKDOWN_TABLE_ROW.matcher(text).find();
    }

    private static boolean hasAnyDbToolAttempt(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) {
            return false;
        }
        for (MessagePart part : assistantMessage.getParts()) {
            if (part != null && part.getType() == MsgPartType.TOOL) {
                String tool = part.getTool();
                if ("db_schema".equals(tool) || "db_query".equals(tool) || "db_help".equals(tool)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String extractDbSchemaOutput(ChatMessage assistantMessage, ToolState.ToolStatus requiredStatus) {
        if (assistantMessage == null || assistantMessage.getParts() == null) {
            return null;
        }
        for (MessagePart part : assistantMessage.getParts()) {
            if (part == null || part.getType() != MsgPartType.TOOL || !"db_schema".equals(part.getTool())) {
                continue;
            }
            ToolState state = part.getState();
            if (state == null || state.getStatus() != requiredStatus) {
                continue;
            }
            String output = state.getOutput();
            if (output != null && !output.isBlank()) {
                return output;
            }
        }
        return null;
    }

    private static String longestResponseText(ChatMessage assistantMessage) {
        if (assistantMessage == null || assistantMessage.getParts() == null) {
            return null;
        }
        String longest = null;
        for (MessagePart part : assistantMessage.getParts()) {
            if (part.getType() == MsgPartType.TEXT && part.getText() != null && !part.getText().isBlank()) {
                if (longest == null || part.getText().length() > longest.length()) {
                    longest = part.getText();
                }
            }
        }
        return longest;
    }

    private static void appendPreflightTransitionIfMissing(ProcessorContext ctx, DbMetadataIntent intent, boolean ok) {
        if (longestResponseText(ctx.getAssistantMessage()) != null) {
            return;
        }
        String text = isZh()
                ? (ok
                ? (intent == DbMetadataIntent.DOMAIN_LIST
                ? "正在从 db_schema 拉取各域表数汇总。"
                : "正在从 db_schema 拉取数据源表数摘要。")
                : "db_schema 查询失败，无法获取元数据。")
                : (ok ? "Loading db_schema metadata summary." : "db_schema query failed.");
        ChatMessage assistant = ctx.getAssistantMessage();
        MessagePart part = MessagePart.textPart(
                Identifier.ascending("part"),
                ctx.getSessionID(),
                assistant.getInfo().getId(),
                text);
        MessageService.INSTANCE.updatePart(part);
        ctx.emitPartUpdated(part, null);
        assistant.getParts().add(part);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> metadataMap(Object metadata) {
        if (metadata instanceof Map<?, ?> raw) {
            Map<String, Object> mapped = new LinkedHashMap<>();
            raw.forEach((k, v) -> mapped.put(String.valueOf(k), v));
            return mapped;
        }
        return null;
    }

    private static boolean isZh() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage());
    }
}
