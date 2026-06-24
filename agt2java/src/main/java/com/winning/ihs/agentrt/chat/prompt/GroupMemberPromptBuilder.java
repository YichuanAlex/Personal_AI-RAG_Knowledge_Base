package com.winning.ihs.agentrt.chat.prompt;

import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.chat.group.GroupSessionState;
import com.winning.ihs.agentrt.chat.group.RelayContextBuilder;
import com.winning.ihs.agentrt.chat.group.RelaySeat;
import com.winning.ihs.agentrt.chat.group.UtteranceKind;
import com.winning.ihs.agentrt.asset.group.GroupMember;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.List;

/**
 * 成员发言 prompt — 注入用户议题、动态总管指令与会话内此前发言摘要。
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

    /** 主持器 relay 叫席 — 薄 {@code orchestrator-turn} + 动态 {@code coordinator-ask}；上下文靠 MainLoop 全历史。 */
    public static String buildRelayTurn(
            GroupMember member,
            String groupSessionId,
            String groupId,
            RelaySeat seat,
            RelayContextBuilder.RelayDispatchContext ctx) {
        boolean zh = INSTANCE.zh();
        StringBuilder sb = new StringBuilder();

        appendMemberOverlay(sb, member, zh, null);

        sb.append(wrapTag("orchestrator-turn", ctx.orchestratorTurnBody()));

        String userTopic = resolveLatestUserTopic(groupSessionId);
        if (userTopic != null && !userTopic.isBlank()) {
            sb.append(wrapTag("user-topic", userTopic.trim()));
        }
        if (ctx.coordinatorAsk() != null && !ctx.coordinatorAsk().isBlank()) {
            sb.append(wrapTag("coordinator-ask", ctx.coordinatorAsk().trim()));
        }

        sb.append(wrapTag("mode", buildModeBlock(zh, member, null, true)));
        return sb.toString();
    }

    /** 主持器唤醒总管 — 薄信号 + user-topic，不写固定业务话术；上下文靠 MainLoop 全历史。 */
    public static String buildCoordinatorWake(String groupSessionId, GroupSessionState gdc) {
        boolean zh = INSTANCE.zh();
        StringBuilder sb = new StringBuilder();
        UtteranceKind lastKind = gdc != null ? gdc.getLastUtteranceKind() : null;
        String kind = lastKind == UtteranceKind.CLOSE_REQUEST ? "wake_close"
                : lastKind == UtteranceKind.CONTINUE ? "wake_continue"
                : "wake_relay_drained";
        int round = gdc != null ? gdc.getRound() : 0;
        sb.append(wrapTag("orchestrator-turn",
                "kind=" + kind + " round=" + round + " relay_remaining=0"));

        String userTopic = resolveLatestUserTopic(groupSessionId);
        if (userTopic != null && !userTopic.isBlank()) {
            sb.append(wrapTag("user-topic", userTopic.trim()));
        }
        sb.append(wrapTag("mode", buildCoordinatorWakeMode(zh, lastKind)));
        return sb.toString();
    }

    private static void appendMemberOverlay(StringBuilder sb, GroupMember member, boolean zh, UtteranceKind directKind) {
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

        appendMemberOverlay(sb, member, zh, directKind);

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
        // relayNote 仅保留给 legacy/direct 路径；relay 叫席请用 buildRelayTurn
        if (relayNote != null && !relayNote.isBlank()) {
            sb.append(wrapTag("coordinator-ask", relayNote.trim()));
        }

        boolean relayTurn = relayNote != null && !relayNote.isBlank();
        sb.append(wrapTag("mode", buildModeBlock(zh, member, directKind, relayTurn)));

        return sb.toString();
    }

    private static String buildCoordinatorWakeMode(boolean zh, UtteranceKind lastKind) {
        if (lastKind == UtteranceKind.CLOSE_REQUEST) {
            return zh
                    ? "用户请求结束会商：结合主会话历史正文收尾，seat_queue pause，再 end_turn。"
                    : "User requested close: wrap up from session history, seat_queue pause, end_turn.";
        }
        if (lastKind == UtteranceKind.CONTINUE) {
            return zh
                    ? "用户续议：结合 user-topic 与主会话近期发言评进展，决定再 seat_queue 或 pause 收尾。"
                    : "User continue: review session history and user-topic, then seat_queue or pause.";
        }
        return zh
                ? "本段叫席队列已空：结合主会话评进展/收尾；续议则 seat_queue（hints 须具体可执行），结束则 pause。"
                : "Seat queue drained: review session history; seat_queue with concrete hints or pause.";
    }

    private static String buildModeBlock(boolean zh, GroupMember member, UtteranceKind directKind, boolean hostRelay) {
        if (directKind == UtteranceKind.DIRECT_QA) {
            return zh
                    ? "单席点名问答：直接回答 user-topic，列出本席实际可用的技能、连接器与工具。\n"
                      + "无需调用行情/涨停类 MCP，禁止 task 委派、写文件、bash。"
                    : "Direct QA: answer user-topic with this seat's skills, connectors, and tools.\n"
                      + "No market MCP required; no task delegation, writes, or bash.";
        }
        if (directKind == UtteranceKind.DIRECT_REVIEW) {
            return zh
                    ? "单席点评：从本席专业角度评价主会话近期发言，给出依据。\n"
                      + "禁止重新做完整 MSPA/主线预测或重跑全套技能流程；仅在必要时用只读工具核验关键点。\n"
                      + "禁止 task 委派、写文件、bash。"
                    : "Direct review: critique recent session turns from this seat's perspective.\n"
                      + "Do not rerun full prediction pipelines; use read-only tools only when needed.\n"
                      + "No task delegation, writes, or bash.";
        }
        if (hostRelay) {
            StringBuilder mode = new StringBuilder();
            mode.append(zh
                    ? "群组讨论接力发言：就上述议题给出可核验的专业判断。\n"
                      + "正文用中文写结论与依据；会实时出现在群组主时间线（主会话普通 turn）。\n"
                    : "Group relay: give verifiable professional judgment on the topic above.\n");
            if (hasSkillFocus(member, "主线预测")) {
                mode.append(zh
                        ? "本席含「主线预测」：须先 skill(\"主线预测\") 读取 SKILL，再 todo_add 按技能待办逐步执行；\n"
                          + "禁止跳过 skill 直接堆 MCP 结论；todo 执行期间勿 end_turn。\n"
                        : "Skill 主线预测: call skill(\"主线预测\") then todo_add per SKILL; do not skip to MCP-only.\n");
            }
            mode.append(zh
                    ? "发言前须用只读工具（read/grep/glob/list、行情与财报类 MCP 等）尝试取证；\n"
                      + "若确实无数据，须在正文中写明「已尝试哪些查询、为何仍不足」，禁止空泛「等待输入/观望」敷衍。\n"
                      + "禁止 task 工具（派生子会话/写文件/bash）；允许 skill 与 todo_add。"
                    : "Use read-only tools before concluding; no task tool; skill and todo_add allowed.");
            return mode.toString();
        }
        return zh
                ? "群组 direct 发言：就 user-topic 给出可核验的专业判断。\n"
                  + "发言前须用只读工具尝试取证；禁止 task 工具；允许 skill 与 todo_add。"
                : "Group direct: answer user-topic with verifiable judgment.\n"
                  + "Use read-only tools when needed; no task tool; skill and todo_add allowed.";
    }

    private static boolean hasSkillFocus(GroupMember member, String skillName) {
        if (member == null || skillName == null || skillName.isBlank()) {
            return false;
        }
        for (String focus : member.getSkillFocus()) {
            if (skillName.equals(focus)) {
                return true;
            }
        }
        return false;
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
