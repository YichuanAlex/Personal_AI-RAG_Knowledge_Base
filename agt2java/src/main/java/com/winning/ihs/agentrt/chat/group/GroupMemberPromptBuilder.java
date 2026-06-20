package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.hoster.RelaySeat;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.List;

/**
 * 成员发言 prompt — 注入用户议题、主持交棒语与会话内此前发言摘要。
 */
public final class GroupMemberPromptBuilder {

    private static final int SESSION_TAIL_CHARS = 2400;
    private static final int MAX_PRIOR_ASSISTANT_TURNS = 8;

    private GroupMemberPromptBuilder() {}

    public static String build(
            GroupMember member,
            String groupSessionId,
            String groupId,
            RelaySeat seat,
            String relayNote) {
        return build(member, groupSessionId, groupId, seat, relayNote, null, null);
    }

    public static String build(
            GroupMember member,
            String groupSessionId,
            String groupId,
            RelaySeat seat,
            String relayNote,
            String userTopicOverride,
            String directNote) {
        boolean zh = AgentRTProp.INSTANCE.isZh();
        StringBuilder sb = new StringBuilder();
        if (member.getRole() != null && !member.getRole().isBlank()) {
            sb.append(zh ? "【你的角色】" : "[Role] ").append(member.getRole()).append("\n");
        }
        if (!member.getSkillFocus().isEmpty()) {
            sb.append(zh ? "【须加载技能】" : "[Skills to load] ")
                    .append(String.join("、", member.getSkillFocus()))
                    .append(zh ? "（发言前按技能流程分析）\n" : "\n");
        }
        if (!member.getCapabilities().isEmpty()) {
            sb.append(zh ? "【能力范围】" : "[Capabilities] ")
                    .append(String.join("、", member.getCapabilities()))
                    .append("\n");
        }

        String userTopic = userTopicOverride;
        if (userTopic == null || userTopic.isBlank()) {
            userTopic = resolveLatestUserTopic(groupSessionId);
        }
        if (userTopic != null && !userTopic.isBlank()) {
            sb.append(zh ? "【用户议题】" : "[User topic] ").append(userTopic.trim()).append("\n");
        }
        if (directNote != null && !directNote.isBlank()) {
            sb.append(directNote.trim()).append("\n");
        }
        if (relayNote != null && !relayNote.isBlank()) {
            sb.append(zh ? "【主持交棒】" : "[Host relay] ").append(relayNote.trim()).append("\n");
        }
        if (seat != null && seat.hint() != null && !seat.hint().isBlank()) {
            sb.append(zh ? "【本轮要求】" : "[This turn] ").append(seat.hint().trim()).append("\n");
        }

        String sessionTail = readSessionTail(groupSessionId);
        if (sessionTail != null && !sessionTail.isBlank()) {
            sb.append(zh ? "【此前发言（主会话）】\n" : "[Prior turns in session]\n").append(sessionTail).append("\n");
        }

        sb.append(zh
                ? """
                【模式】群组讨论接力发言：就上述议题给出可核验的专业判断。
                【发言方式】正文用中文写结论与依据；会实时出现在群组主时间线（主会话普通 turn）。
                【取证要求】发言前须用只读工具（read/grep/glob/list、行情与财报类 MCP 等）尝试取证；
                若确实无数据，须在正文中写明「已尝试哪些查询、为何仍不足」，禁止空泛「等待输入/观望」敷衍。
                【禁止】task 委派、写文件、bash。
                """
                : """
                [Mode] Group relay: give verifiable professional judgment on the topic above.
                [Evidence] Use read-only tools before concluding; if data is missing, state what you tried.
                [Avoid] task delegation, writes, bash.
                """);
        if (seat != null && seat.topic() != null && !seat.topic().isBlank()) {
            sb.append("\n").append(seat.topic().trim());
        }
        return sb.toString();
    }

    /** 从主会话最近一条真实 user 文本取议题（不读 goal.md）。 */
    public static String resolveLatestUserTopic(String groupSessionId) {
        if (groupSessionId == null || groupSessionId.isBlank()) return null;
        try {
            List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(groupSessionId);
            if (msgs == null) return null;
            for (int i = msgs.size() - 1; i >= 0; i--) {
                ChatMessage m = msgs.get(i);
                if (m == null || m.getInfo() == null || m.getInfo().getMessageType() != ChatMsgType.USER) continue;
                if (m.getParts() == null) continue;
                for (MessagePart p : m.getParts()) {
                    if (p == null || p.getType() != MsgPartType.TEXT) continue;
                    if (Boolean.TRUE.equals(p.getSynthetic())) continue;
                    String text = p.getText();
                    if (text != null && !text.isBlank()) return text.trim();
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** 从主会话消息历史截取最近若干 assistant 可见正文（不依赖 thread.md）。 */
    static String readSessionTail(String groupSessionId) {
        if (groupSessionId == null || groupSessionId.isBlank()) return null;
        try {
            List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(groupSessionId);
            if (msgs == null || msgs.isEmpty()) return null;
            List<String> blocks = new ArrayList<>();
            int assistantTurns = 0;
            for (int i = msgs.size() - 1; i >= 0 && assistantTurns < MAX_PRIOR_ASSISTANT_TURNS; i--) {
                ChatMessage m = msgs.get(i);
                if (m == null || m.getInfo() == null || m.getInfo().getMessageType() != ChatMsgType.ASSISTANT) {
                    continue;
                }
                String agent = m.getInfo().getAgent();
                String text = collectAssistantVisibleText(m);
                if (text.isBlank()) continue;
                blocks.add(0, (agent != null ? agent + ": " : "") + text);
                assistantTurns++;
            }
            if (blocks.isEmpty()) return null;
            String joined = String.join("\n---\n", blocks).trim();
            if (joined.length() <= SESSION_TAIL_CHARS) return joined;
            return "…\n" + joined.substring(joined.length() - SESSION_TAIL_CHARS);
        } catch (Exception ignored) {
            return null;
        }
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
}
