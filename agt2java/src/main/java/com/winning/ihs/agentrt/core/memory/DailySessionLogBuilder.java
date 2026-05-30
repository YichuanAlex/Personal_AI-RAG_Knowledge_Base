package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.utils.AgentRtTime;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * DailyJob 会话日志摘要拼装 — 对应记忆系统架构 DailyJob「写摘要 / 自动写日志」。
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
            String text = extractPlainText(msg, cfg.getMaxSnippetChars() * 2);
            if (text.contains(COMPACTION_MARKER)) {
                compactionSummary = trimTo(text, cfg.getMaxContentChars());
            }
            if (type == ChatMsgType.USER) {
                userCount++;
                if (!text.isBlank() && userSnippets.size() < cfg.getMaxMessageSnippets()) {
                    userSnippets.add(trimTo(text, cfg.getMaxSnippetChars()));
                }
            } else if (type == ChatMsgType.ASSISTANT && assistantSnippet == null && !text.isBlank()) {
                assistantSnippet = trimTo(text, cfg.getMaxSnippetChars());
            }
        }

        String created = session != null ? AgentRtTime.format(session.getCreatedAt()) : "-";
        String updated = session != null ? AgentRtTime.format(session.getUpdatedAt()) : "-";

        StringBuilder content = new StringBuilder();
        content.append("[会话日志] ").append(title).append(" · ").append(sessionId).append('\n');
        content.append("时间: ").append(created).append(" ~ ").append(updated)
                .append(" · 消息: ").append(userCount).append('/').append(total).append('\n');
        content.append("要点:\n");

        if (compactionSummary != null && !compactionSummary.isBlank()) {
            content.append(compactionSummary.trim()).append('\n');
        } else if (userSnippets.isEmpty() && assistantSnippet == null) {
            content.append("- （暂无用户/助手文本要点）\n");
        } else {
            for (String snippet : userSnippets) {
                content.append("- ").append(snippet).append('\n');
            }
            if (assistantSnippet != null) {
                content.append("助手: ").append(assistantSnippet).append('\n');
            }
        }

        appendExtractorReference(content, extractorMemory, sessionId, cfg.getExtractorPreviewChars());

        String finalContent = trimTo(content.toString().trim(), cfg.getMaxContentChars());
        String description = buildDescription(title, sessionId, userSnippets, cfg.getMaxDescriptionChars());
        MemoryType type = MemoryType.inferFromContent(finalContent);
        String fingerprint = computeFingerprint(sessionId, total, userCount, lastMsgUpdated, userSnippets, assistantSnippet, compactionSummary);

        return new DailyLogDraft(finalContent, description, fingerprint);
    }

    private static void appendExtractorReference(StringBuilder content, Memory extractorMemory, String sessionId,
                                                 int previewChars) {
        if (extractorMemory == null || extractorMemory.getContent() == null || extractorMemory.getContent().isBlank()) {
            return;
        }
        content.append("---\n提取记忆: memory/").append(extractorSummaryPath(sessionId))
                .append(" · ").append(trimTo(extractorMemory.getContent().replace('\n', ' '), previewChars))
                .append('\n');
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
            if (desc.length() > 0) {
                desc.append("：");
            }
            desc.append(hint);
        }
        return trimTo(desc.toString(), maxChars);
    }

    private static String extractPlainText(ChatMessage msg, int maxChars) {
        StringBuilder sb = new StringBuilder();
        if (msg.getParts() != null) {
            for (MessagePart part : msg.getParts()) {
                if (part == null || part.getType() != MsgPartType.TEXT || part.getText() == null) {
                    continue;
                }
                sb.append(part.getText().trim()).append('\n');
            }
        }
        if (sb.isEmpty() && msg.getInfo().getData() != null && !msg.getInfo().getData().isBlank()) {
            sb.append(msg.getInfo().getData().trim());
        }
        return trimTo(sb.toString().trim(), maxChars);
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
                compactionSummary != null ? compactionSummary : ""));
    }

    static String trimTo(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        if (maxChars <= 0 || text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars) + "...";
    }
}
