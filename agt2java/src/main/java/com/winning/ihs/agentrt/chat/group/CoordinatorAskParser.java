package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 从总管最近一条 assistant 正文抽取「对本席的任务说明」——用于拟合 {@code coordinator-ask}，非 seat 配置兜底。
 */
public final class CoordinatorAskParser {

    private static final int MAX_DIRECTIVE_CHARS = 600;
    private static final Pattern NEXT_SPEAKER = Pattern.compile(
            "(下一|接着|然后|请|轮到).{0,40}", Pattern.CASE_INSENSITIVE);

    private CoordinatorAskParser() {}

    /**
     * 为指定席位抽取总管指令。优先级由 {@link RelayContextBuilder} 与 hint/topic 合并。
     */
    public static String extractForMember(
            String sessionId,
            String coordinatorAgent,
            String memberId,
            GroupMember member) {
        if (sessionId == null || sessionId.isBlank()) {
            return null;
        }
        String coordinatorText = findLastCoordinatorVisibleText(sessionId, coordinatorAgent);
        if (coordinatorText == null || coordinatorText.isBlank()) {
            return null;
        }
        String byMention = extractLineMentioningMember(coordinatorText, memberId, member);
        if (byMention != null) {
            return trimToMax(byMention);
        }
        String byNext = extractNextSpeakerBlock(coordinatorText, memberId, member);
        if (byNext != null) {
            return trimToMax(byNext);
        }
        return trimToMax(extractLastSubstantiveParagraph(coordinatorText));
    }

    static String findLastCoordinatorVisibleText(String sessionId, String coordinatorAgent) {
        try {
            List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
            if (msgs == null || msgs.isEmpty()) {
                return null;
            }
            for (int i = msgs.size() - 1; i >= 0; i--) {
                ChatMessage m = msgs.get(i);
                if (m == null || m.getInfo() == null
                        || m.getInfo().getMessageType() != ChatMsgType.ASSISTANT) {
                    continue;
                }
                if (coordinatorAgent != null && !coordinatorAgent.isBlank()) {
                    String agent = m.getInfo().getAgent();
                    if (agent == null || !coordinatorAgent.equals(agent)) {
                        continue;
                    }
                }
                String text = collectAssistantVisibleText(m);
                if (!text.isBlank()) {
                    return text.trim();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    static String extractLineMentioningMember(String text, String memberId, GroupMember member) {
        if (text == null || text.isBlank()) {
            return null;
        }
        List<String> needles = mentionNeedles(memberId, member);
        String[] lines = text.split("\\R");
        List<String> hits = new ArrayList<>();
        for (String raw : lines) {
            if (raw == null) continue;
            String line = raw.trim();
            if (line.isEmpty()) continue;
            if (lineMentions(line, needles)) {
                hits.add(line);
            }
        }
        if (hits.isEmpty()) {
            return null;
        }
        if (hits.size() == 1) {
            return hits.get(0);
        }
        return String.join("\n", hits.subList(Math.max(0, hits.size() - 2), hits.size()));
    }

    static String extractNextSpeakerBlock(String text, String memberId, GroupMember member) {
        if (text == null) return null;
        List<String> needles = mentionNeedles(memberId, member);
        int idx = -1;
        for (String needle : needles) {
            idx = text.toLowerCase(Locale.ROOT).indexOf(needle.toLowerCase(Locale.ROOT));
            if (idx >= 0) break;
        }
        if (idx < 0) return null;
        int start = Math.max(0, text.lastIndexOf('\n', idx));
        if (start < 0) start = 0;
        int end = text.indexOf('\n', idx);
        if (end < 0) end = text.length();
        String line = text.substring(start, end).trim();
        if (line.startsWith("|") || line.matches("^[-|]+\\s*$")) {
            return null;
        }
        if (NEXT_SPEAKER.matcher(line).find() || lineMentions(line, needles)) {
            return line;
        }
        return null;
    }

    static String extractLastSubstantiveParagraph(String text) {
        if (text == null || text.isBlank()) return null;
        String[] parts = text.split("\\n\\n+");
        for (int i = parts.length - 1; i >= 0; i--) {
            String p = parts[i].trim();
            if (p.isEmpty()) continue;
            if (p.startsWith("|") || p.startsWith("```")) continue;
            if (p.length() < 20) continue;
            return p;
        }
        return null;
    }

    private static List<String> mentionNeedles(String memberId, GroupMember member) {
        List<String> needles = new ArrayList<>();
        if (memberId != null && !memberId.isBlank()) {
            needles.add(memberId.trim());
        }
        if (member != null && member.getRole() != null && !member.getRole().isBlank()) {
            String role = member.getRole().trim();
            needles.add(role);
            if (role.length() > 4) {
                needles.add(role.substring(0, Math.min(6, role.length())));
            }
        }
        if (member != null && member.getDisplayName() != null && !member.getDisplayName().isBlank()) {
            needles.add(member.getDisplayName().trim());
        }
        return needles;
    }

    private static boolean lineMentions(String line, List<String> needles) {
        String lower = line.toLowerCase(Locale.ROOT);
        for (String n : needles) {
            if (n != null && !n.isBlank() && lower.contains(n.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static String collectAssistantVisibleText(ChatMessage message) {
        if (message.getParts() == null) return "";
        StringBuilder sb = new StringBuilder();
        for (MessagePart part : message.getParts()) {
            if (part == null || part.getType() != MsgPartType.TEXT) continue;
            String text = part.getText();
            if (text != null && !text.isBlank()) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(text.trim());
            }
        }
        return sb.toString();
    }

    private static String trimToMax(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.isEmpty()) return null;
        if (t.length() <= MAX_DIRECTIVE_CHARS) return t;
        return t.substring(0, MAX_DIRECTIVE_CHARS) + "…";
    }
}
