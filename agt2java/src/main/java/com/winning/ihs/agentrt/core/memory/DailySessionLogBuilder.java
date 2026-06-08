package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.utils.AgentRtTime;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
    * DailyJob 会话日志摘要拼装 — 对应记忆系统架构 DailyJob「写摘要 / 自动写日志」
 */
public final class DailySessionLogBuilder {

    public static final String DAILY_DIRECTORY = "daily";
    public static final String MEMORY_DIRECTORY = "memory";
    private static final String COMPACTION_MARKER = "[Compaction Summary]";

    private DailySessionLogBuilder() {
    }

    /** 拼装结果 */
    public record DailyLogDraft(String content, String description, String messageFingerprint) {
    }

    public static String sessionSummaryPath(String sessionId) {
        return "sessions/" + sessionId + "/summary";
    }

    public static String extractorSummaryPath(String sessionId) {
        return "extracted/" + sessionId + "/summary";
    }

    public static boolean shouldSkipUnchanged(Memory existing, String fingerprint, boolean skipIfUnchanged) {
        if (!skipIfUnchanged || existing == null || fingerprint == null) {
            return false;
        }
        return fingerprint.equals(existing.getContentHash());
    }

    public static DailyLogDraft build(Session session, List<ChatMessage> messages, Memory extractorMemory,
                                      MemoryConfig.DailyConfig config) {
        MemoryConfig.DailyConfig cfg = config != null ? config : new MemoryConfig.DailyConfig();
        List<ChatMessage> safeMessages = messages != null ? messages : List.of();
        String sessionId = session != null ? session.getId() : "unknown";
        String title = session != null && session.getTitle() != null && !session.getTitle().isBlank()
                ? session.getTitle().trim() : "无标题";

        int total = safeMessages.size();
        int userCount = 0;
        long lastMsgUpdated = 0L;
        List<String> userSnippets = new ArrayList<>();
        String assistantSnippet = null;
        String compactionSummary = null;

        for (ChatMessage msg : safeMessages) {
            if (msg == null || msg.getInfo() == null) {
                continue;
            }
            Long updated = msg.getInfo().getUpdatedAt();
            if (updated != null && updated > lastMsgUpdated) {
                lastMsgUpdated = updated;
            }
            ChatMsgType type = msg.getInfo().getMessageType();
            String text = MemoryMarkdown.plainTextFromMessage(msg, cfg.getMaxSnippetChars() * 2);
            if (text.contains(COMPACTION_MARKER)) {
                compactionSummary = MemoryMarkdown.trimTo(text, cfg.getMaxContentChars());
            }
            if (type == ChatMsgType.USER) {
                userCount++;
                if (!text.equals("- （无文本内容）") && userSnippets.size() < cfg.getMaxMessageSnippets()) {
                    userSnippets.add(MemoryMarkdown.trimTo(text, cfg.getMaxSnippetChars()));
                }
            } else if (type == ChatMsgType.ASSISTANT && assistantSnippet == null
                    && !text.equals("- （无文本内容）")) {
                assistantSnippet = MemoryMarkdown.trimTo(text, cfg.getMaxSnippetChars());
            }
        }

        String created = session != null ? AgentRtTime.format(session.getCreatedAt()) : "-";
        String updated = session != null ? AgentRtTime.format(session.getUpdatedAt()) : "-";

        String bodySection = buildBodySection(userSnippets, assistantSnippet, compactionSummary);
        String extractorRef = buildExtractorReference(extractorMemory, sessionId, cfg.getExtractorPreviewChars());

        String finalContent = MemoryMarkdown.trimTo(
                MemoryMarkdown.dailySessionLog(title, sessionId, created, updated, userCount, total,
                        bodySection, extractorRef),
                cfg.getMaxContentChars());
        String description = buildDescription(title, sessionId, userSnippets, cfg.getMaxDescriptionChars());
        String fingerprint = computeFingerprint(sessionId, total, userCount, lastMsgUpdated, userSnippets, assistantSnippet, compactionSummary);

        return new DailyLogDraft(finalContent, description, fingerprint);
    }

    private static String buildBodySection(List<String> userSnippets, String assistantSnippet, String compactionSummary) {
        if (compactionSummary != null && !compactionSummary.isBlank()) {
            return compactionSummary.trim();
        }
        StringBuilder sb = new StringBuilder();
        for (String snippet : userSnippets) {
            sb.append("- ").append(snippet).append('\n');
        }
        if (assistantSnippet != null) {
            sb.append("- **助手**: ").append(assistantSnippet).append('\n');
        }
        return sb.toString().trim();
    }

    private static String buildExtractorReference(Memory extractorMemory, String sessionId, int previewChars) {
        if (extractorMemory == null || extractorMemory.getContent() == null || extractorMemory.getContent().isBlank()) {
            return null;
        }
        String preview = MemoryMarkdown.trimTo(
                extractorMemory.getContent().replace('\n', ' ').trim(), previewChars);
        return MemoryMarkdown.extractorReferenceLine(sessionId, preview);
    }

    private static String buildDescription(String title, String sessionId, List<String> userSnippets, int maxChars) {
        StringBuilder desc = new StringBuilder();
        if (!"无标题".equals(title)) {
            desc.append(title);
        } else {
            desc.append("会话 ").append(sessionId.length() > 12 ? sessionId.substring(0, 12) + "…" : sessionId);
        }
        if (!userSnippets.isEmpty()) {
            String hint = userSnippets.get(userSnippets.size() - 1).replace('\n', ' ');
            if (!desc.isEmpty()) {
                desc.append("：");
            }
            desc.append(hint);
        }
        return MemoryMarkdown.trimTo(desc.toString(), maxChars);
    }

    static String computeFingerprint(String sessionId, int total, int userCount, long lastMsgUpdated,
                                     List<String> userSnippets, String assistantSnippet, String compactionSummary) {
        return Integer.toHexString(Objects.hash(
                sessionId,
                total,
                userCount,
                lastMsgUpdated,
                String.join("|", userSnippets),
                assistantSnippet != null ? assistantSnippet : "",
                compactionSummary != null ? compactionSummary : "",
                "md-v1"));
    }

    /** @deprecated 仅供测试；生产路径使用 {@link MemoryMarkdown#trimTo} */
    static String trimTo(String text, int maxChars) {
        return MemoryMarkdown.trimTo(text, maxChars);
    }
}
