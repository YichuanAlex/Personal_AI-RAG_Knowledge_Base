package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.List;

/**
 * 记忆 content 统一 Markdown 模板 — Daily / Extractor / Consolidator / archive 等被动写入共用。
 */
public final class MemoryMarkdown {

    private MemoryMarkdown() {
    }

    public static String trimTo(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        if (maxChars <= 0 || text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars) + "...";
    }

    /** 仅从 TEXT part 取正文，不回落 MessageInfo.data（避免 JSON 进 content）。 */
    public static String plainTextFromMessage(ChatMessage msg, int maxChars) {
        if (msg == null || msg.getInfo() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (msg.getParts() != null) {
            for (MessagePart part : msg.getParts()) {
                if (part == null || part.getType() != MsgPartType.TEXT || part.getText() == null) {
                    continue;
                }
                String t = part.getText().trim();
                if (!t.isEmpty()) {
                    sb.append(t).append('\n');
                }
            }
        }
        String raw = sb.toString().trim();
        if (raw.isEmpty()) {
            return "- （无文本内容）";
        }
        return trimTo(raw, maxChars);
    }

    /** 截断到 maxTurns 轮（每轮 user+assistant 各计一条消息，按列表顺序保留前 N*2 条）。 */
    public static List<ChatMessage> capMessages(List<ChatMessage> messages, int maxTurns) {
        if (messages == null || messages.isEmpty()) {
            return List.of();
        }
        int maxMessages = Math.max(1, maxTurns) * 2;
        return messages.size() <= maxMessages ? messages : messages.subList(0, maxMessages);
    }

    public static String dailySessionLog(String title, String sessionId, String created, String updated,
                                         int userCount, int total, String bodySection,
                                         String extractorRefLine) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 会话日志 · ").append(escapeInline(title)).append('\n');
        sb.append('\n');
        sb.append("| 字段 | 值 |\n");
        sb.append("|------|-----|\n");
        sb.append("| session | `").append(sessionId).append("` |\n");
        sb.append("| 时间 | ").append(created).append(" ~ ").append(updated).append(" |\n");
        sb.append("| 消息 | ").append(userCount).append('/').append(total).append(" |\n");
        sb.append('\n');
        sb.append("### 要点\n");
        if (bodySection != null && !bodySection.isBlank()) {
            sb.append(bodySection.trim()).append('\n');
        } else {
            sb.append("- （暂无用户/助手文本要点）\n");
        }
        if (extractorRefLine != null && !extractorRefLine.isBlank()) {
            sb.append('\n').append("---\n");
            sb.append("### 关联\n");
            sb.append(extractorRefLine.trim()).append('\n');
        }
        return sb.toString().trim();
    }

    public static String extractorReferenceLine(String sessionId, String preview) {
        return "- 提取记忆: `memory/extracted/" + sessionId + "/summary`"
                + (preview != null && !preview.isBlank() ? " — " + escapeInline(preview) : "");
    }

    public static String sessionExcerpt(String sessionId, String highlightsSection,
                                        List<String> userBullets, List<String> assistantBullets) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 会话摘录 · `").append(sessionId).append("`\n\n");
        if (highlightsSection != null && !highlightsSection.isBlank()) {
            sb.append("### 摘录\n");
            sb.append(highlightsSection.trim()).append('\n');
        }
        appendBulletSection(sb, "### 用户", userBullets);
        appendBulletSection(sb, "### 助手", assistantBullets);
        return sb.toString().trim();
    }

    public static String consolidatedMemory(List<Memory> cluster) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 整合记忆\n\n");
        sb.append("### 来源\n");
        if (cluster == null || cluster.isEmpty()) {
            sb.append("- （无来源）\n");
            return sb.toString().trim();
        }
        for (Memory m : cluster) {
            if (m == null) {
                continue;
            }
            String dir = m.getDirectory() != null ? m.getDirectory() : "";
            String path = m.getPath() != null ? m.getPath() : "";
            String preview = firstLinePreview(m.getContent(), 120);
            sb.append("- `").append(dir).append('/').append(path).append("`");
            if (!preview.isBlank()) {
                sb.append(" — ").append(escapeInline(preview));
            }
            sb.append('\n');
        }
        sb.append('\n');
        sb.append("### 合并摘要\n");
        for (Memory m : cluster) {
            if (m == null || m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            String block = trimTo(m.getContent().replace('\n', ' ').trim(), 200);
            sb.append("- ").append(block).append('\n');
        }
        return sb.toString().trim();
    }

    public static String archiveSession(String sessionId, String userId, String title, String timestamp) {
        String displayTitle = title != null && !title.isBlank() ? title.trim() : "无标题";
        return """
                ## 会话归档

                | 字段 | 值 |
                |------|-----|
                | session | `%s` |
                | 用户 | `%s` |
                | 归档时间 | %s |

                ### 标题
                %s
                """.formatted(sessionId, userId, timestamp, escapeInline(displayTitle)).trim();
    }

    /** 若 LLM 输出非 Markdown，包一层标题。 */
    public static String longTermSummary(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("##")) {
            return trimmed;
        }
        return "## 长期摘要\n\n" + trimmed;
    }

    static String highlightsFromHeuristic(String heuristicBody) {
        if (heuristicBody == null || heuristicBody.isBlank()) {
            return "";
        }
        String[] parts = heuristicBody.split(";");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            String line = part.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (!line.startsWith("- ")) {
                sb.append("- ").append(line).append('\n');
            } else {
                sb.append(line).append('\n');
            }
        }
        if (sb.length() > 0) {
            return sb.toString().trim();
        }
        return "- " + heuristicBody.trim() + "\n";
    }

    private static void appendBulletSection(StringBuilder sb, String heading, List<String> bullets) {
        if (bullets == null || bullets.isEmpty()) {
            return;
        }
        sb.append('\n').append(heading).append('\n');
        for (String b : bullets) {
            if (b == null || b.isBlank()) {
                continue;
            }
            String line = b.trim();
            sb.append(line.startsWith("- ") ? line : "- " + line).append('\n');
        }
    }

    private static String firstLinePreview(String content, int maxChars) {
        if (content == null || content.isBlank()) {
            return "";
        }
        String oneLine = content.lines().findFirst().orElse("").replace('\n', ' ').trim();
        return trimTo(oneLine, maxChars);
    }

    private static String escapeInline(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("|", "\\|").replace("\n", " ");
    }

    /** 从 capped 消息收集用户/助手要点（去重、限条数）。 */
    public static void collectRoleSnippets(List<ChatMessage> messages, int maxPerRole, int maxChars,
                                           List<String> userOut, List<String> assistantOut) {
        if (messages == null) {
            return;
        }
        for (ChatMessage msg : messages) {
            if (msg == null || msg.getInfo() == null) {
                continue;
            }
            ChatMsgType type = msg.getInfo().getMessageType();
            String text = plainTextFromMessage(msg, maxChars);
            if (text.equals("- （无文本内容）")) {
                continue;
            }
            if (type == ChatMsgType.USER && userOut.size() < maxPerRole) {
                userOut.add(text);
            } else if (type == ChatMsgType.ASSISTANT && assistantOut.size() < maxPerRole) {
                assistantOut.add(text);
            }
        }
    }
}
