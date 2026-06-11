package com.winning.ihs.agentrt.core.agents;

import java.util.ArrayList;
import java.util.List;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;


/**
 * Insert reminders into user message — mirrors TS session/prompt/core/InsertReminders.ts 1:1.
 *
 * TS InsertReminders.insertReminders(input):
 * 1. Find the last user message in the message list
 * 2. Based on the current agent name and previous assistant agent:
 *    - "ask" agent → append ASK_REMINDER synthetic text
 *    - "plan" agent → append PLAN_REMINDER synthetic text
 *    - Switching from "plan" → 任意执行智能体 → append EXECUTION_SWITCH reminder
 *    - Plan mode: append detailed Phase 1-5 workflow reminder
 * 3. Reminders are synthetic TextPart (ignored by LLM but visible in context)
 *
 * Java adaptation: reminder text is simplified. Full plan-mode workflow
 * reminders will be added when plan mode is fully supported.
 */
public class InsertReminders {

    // ===== 提醒常量 — 对应 TS 提醒文本模板 =====

    private static final String ASK_REMINDER = // Ask 智能体提醒文本
            "You are the 'ask' agent. Answer the user's question clearly and concisely. " +
            "Do not write code or make file changes. Focus on explaining concepts.";

    private static final String PLAN_REMINDER = // Plan 智能体提醒文本
            "You are the 'plan' agent. Analyze the task and create a structured plan. " +
            "Do not execute the plan — just design it. Use plan_enter to enter plan mode.";

    private static final String EXECUTION_SWITCH = // Plan→执行智能体切换提醒文本
            "You are now in execution mode outside the 'plan' agent. " +
            "Execute the approved plan from planning mode step by step.";

    /** 输入类型 — 对应 TS InsertRemindersInput */
    public static class InsertRemindersInput {
        public List<ChatMessage> messages; // 消息列表
        public String agentName; // 当前智能体名称
        public String sessionID; // 会话ID
    }

    /** 向最后一条用户消息插入合成提醒文本
     * 对应 TS InsertReminders.insertReminders(input)
     * @param input 包含消息列表、智能体名称、会话ID 的输入
     * @return 附加了提醒文本的消息列表 */
    public static List<ChatMessage> insertReminders(InsertRemindersInput input) {
        if (input.messages == null || input.messages.isEmpty()) return input.messages;

        // 查找最后一条用户消息 — 对应 TS findLast
        ChatMessage lastUser = null;
        String lastAssistantAgent = null;

        for (ChatMessage msg : input.messages) {
            if (msg.getInfo().getMessageType() == ChatMsgType.USER) {
                lastUser = msg;
            }
            if (msg.getInfo().getMessageType() == ChatMsgType.ASSISTANT
                    && msg.getInfo().getAgent() != null) {
                lastAssistantAgent = msg.getInfo().getAgent();
            }
        }

        if (lastUser == null) return input.messages;

        // 根据当前智能体名称决定插入哪种提醒 — 对应 TS 分支逻辑
        String reminderText = null;

        if ("ask".equals(input.agentName)) {
            reminderText = ASK_REMINDER;
        } else if ("plan".equals(input.agentName)) {
            reminderText = PLAN_REMINDER;
        } else if (!"plan".equals(input.agentName) && !"ask".equals(input.agentName) && "plan".equals(lastAssistantAgent)) {
            reminderText = EXECUTION_SWITCH;
        }

        if (reminderText == null) return input.messages;

        // 向最后一条用户消息附加合成文本部分 — 对应 TS pushSyntheticText
        List<ChatMessage> result = new ArrayList<>(input.messages);
        for (int i = 0; i < result.size(); i++) {
            ChatMessage msg = result.get(i);
            if (msg.getInfo().getId().equals(lastUser.getInfo().getId())) {
                List<MessagePart> newParts = new ArrayList<>(msg.getParts());
                MessagePart reminderPart = MessagePart.builder()
                        .type(MsgPartType.TEXT)
                        .id("part_reminder_" + System.nanoTime())
                        .sessionID(input.sessionID)
                        .messageID(msg.getInfo().getId())
                        .text(reminderText)
                        .synthetic(true)  // 合成标记 — 对应 TS synthetic 标志
                        .build();
                newParts.add(reminderPart);
                result.set(i, ChatMessage.builder()
                        .info(msg.getInfo())
                        .parts(newParts)
                        .build());
                break;
            }
        }

        return result;
    }
}
