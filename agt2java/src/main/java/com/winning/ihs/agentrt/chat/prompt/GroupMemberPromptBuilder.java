package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.hoster.RelaySeat;
import com.winning.ihs.agentrt.chat.group.UtteranceKind;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.List;

/**
 * 成员发言 prompt — 注入用户议题、主持交棒语与会话内此前发言摘要。
 *
 * <p>继承 {@link AbsSysPromptBuilder} 体系，使用 {@code wrapTag()} 与 {@code zh()}。
 * 群组 dispatch 参数不在 {@link SysPromptContext} 内，故保留 static {@code build()} 作为主入口；
 * 标准 pipeline 调用 {@code build(SysPromptContext)} 时返回空串。
 */
public final class GroupMemberPromptBuilder extends AbsSysPromptBuilder {

    static final GroupMemberPromptBuilder INSTANCE = new GroupMemberPromptBuilder();

    private static final int SESSION_TAIL_CHARS = 2400;
    private static final int MAX_PRIOR_ASSISTANT_TURNS = 8;

    private GroupMemberPromptBuilder() {
        super("group-member");
    }

    @Override
    public String build(SysPromptContext ctx) {
        return "";
    }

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
        return build(member, groupSessionId, groupId, seat, relayNote, userTopicOverride, directNote, null);
    }

    public static String build(
            GroupMember member,
            String groupSessionId,
            String groupId,
            RelaySeat seat,
            String relayNote,
            String userTopicOverride,
            String directNote,
            UtteranceKind directKind) {
        boolean zh = INSTANCE.zh();
        StringBuilder sb = new StringBuilder();

        if (member.getRole() != null && !member.getRole().isBlank()) {
            sb.append(wrapTag("role", member.getRole()));
        }
        if (!member.getSkillFocus().isEmpty()) {
            String skills = String.join(zh ? "、" : ", ", member.getSkillFocus());
            if (directKind != UtteranceKind.DIRECT_QA && directKind != UtteranceKind.DIRECT_REVIEW) {
                if (zh) skills += "（发言前按技能流程分析）";
            }
            sb.append(wrapTag("skills", skills));
        }
        if (!member.getCapabilities().isEmpty()) {
            sb.append(wrapTag("capabilities", String.join(zh ? "、" : ", ", member.getCapabilities())));
        }

        String userTopic = userTopicOverride;
        if (userTopic == null || userTopic.isBlank()) {
            userTopic = resolveLatestUserTopic(groupSessionId);
        }
        if (userTopic != null && !userTopic.isBlank()) {
            sb.append(wrapTag("user-topic", userTopic.trim()));
        }
        if (directNote != null && !directNote.isBlank()) {
            sb.append(wrapTag("direct-note", directNote.trim()));
        }
        if (relayNote != null && !relayNote.isBlank()) {
            sb.append(wrapTag("host-relay", relayNote.trim()));
        }
        if (seat != null && seat.hint() != null && !seat.hint().isBlank()) {
            sb.append(wrapTag("this-turn", seat.hint().trim()));
        }

        if (directKind != UtteranceKind.DIRECT_QA) {
            String sessionTail = readSessionTail(groupSessionId);
            if (sessionTail != null && !sessionTail.isBlank()) {
                sb.append(wrapTag("prior-turns", sessionTail));
            }
        }

        boolean hostRelay = relayNote != null && !relayNote.isBlank();
        sb.append(wrapTag("mode", buildModeBlock(zh, directKind, hostRelay)));

        if (seat != null && seat.topic() != null && !seat.topic().isBlank()) {
            sb.append("\n\n").append(seat.topic().trim());
        }
        return sb.toString();
    }

    private static String buildModeBlock(boolean zh, UtteranceKind directKind, boolean hostRelay) {
        if (directKind == UtteranceKind.DIRECT_QA) {
            return zh
                    ? "单席点名问答：直接回答 user-topic，列出本席实际可用的技能、连接器与工具。\n"
                      + "无需调用行情/涨停类 MCP，禁止 task 委派、写文件、bash。"
                    : "Direct QA: answer user-topic with this seat's skills, connectors, and tools.\n"
                      + "No market MCP required; no task delegation, writes, or bash.";
        }
        if (directKind == UtteranceKind.DIRECT_REVIEW) {
            return zh
                    ? "单席点评：结合 prior-turns 中上文，从本席专业角度给出评价与依据。\n"
                      + "禁止重新做完整 MSPA/主线预测或重跑全套技能流程；仅在必要时用只读工具核验关键点。\n"
                      + "禁止 task 委派、写文件、bash。"
                    : "Direct review: critique prior content from this seat's perspective.\n"
                      + "Do not rerun full prediction pipelines; use read-only tools only when needed.\n"
                      + "No task delegation, writes, or bash.";
        }
        if (hostRelay) {
            return zh
                    ? "群组讨论接力发言：就上述议题给出可核验的专业判断。\n"
                      + "正文用中文写结论与依据；会实时出现在群组主时间线（主会话普通 turn）。\n"
                      + "发言前须用只读工具（read/grep/glob/list、行情与财报类 MCP 等）尝试取证；\n"
                      + "若确实无数据，须在正文中写明「已尝试哪些查询、为何仍不足」，禁止空泛「等待输入/观望」敷衍。\n"
                      + "禁止 task 委派、写文件、bash。"
                    : "Group relay: give verifiable professional judgment on the topic above.\n"
                      + "Use read-only tools before concluding; if data is missing, state what you tried.\n"
                      + "Avoid task delegation, writes, bash.";
        }
        return zh
                ? "群组 direct 发言：就 user-topic 给出可核验的专业判断。\n"
                  + "发言前须用只读工具尝试取证；禁止 task 委派、写文件、bash。"
                : "Group direct: answer user-topic with verifiable judgment.\n"
                  + "Use read-only tools when needed; no task delegation, writes, or bash.";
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

    /** 供 @ direct 点评类 extraSystemPrompt 注入上文摘要。 */
    public static String readSessionTailPublic(String groupSessionId) {
        return readSessionTail(groupSessionId);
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
