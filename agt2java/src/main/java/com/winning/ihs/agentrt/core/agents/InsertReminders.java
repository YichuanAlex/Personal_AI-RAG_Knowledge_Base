package com.winning.ihs.agentrt.core.agents;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import java.util.ArrayList;
import java.util.List;

/**
 * Insert reminders into user message — mirrors TS session/prompt/core/InsertReminders.ts 1:1.
 */
public class InsertReminders {

    private static final String ASK_REMINDER_EN =
            "You are the 'ask' agent. Answer the user's question clearly and concisely. " +
            "Do not write code or make file changes. Focus on explaining concepts.";

    private static final String ASK_REMINDER_ZH =
            "你是 'ask' 智能体。请清晰、简洁地回答用户问题。" +
            "不要写代码或修改文件，专注于解释概念。";

    private static final String PLAN_REMINDER_EN =
            "You are the 'plan' agent. Analyze the task and create a structured plan. " +
            "Do not execute the plan — just design it. Use plan_enter to enter plan mode.";

    private static final String PLAN_REMINDER_ZH =
            "你是 'plan' 智能体。请分析任务并输出结构化计划。" +
            "不要执行计划，只做规划。需要时使用 plan_enter 进入规划模式。";

    private static final String EXECUTION_SWITCH_EN =
            "You are now in execution mode outside the 'plan' agent. " +
            "Execute the approved plan from planning mode step by step.";

    private static final String EXECUTION_SWITCH_ZH =
            "你已离开 'plan' 智能体，进入执行模式。" +
            "请按规划模式确认的计划逐步执行。";

    public static class InsertRemindersInput {
        public List<ChatMessage> messages;
        public String agentName;
        public String sessionID;
    }

    public static List<ChatMessage> insertReminders(InsertRemindersInput input) {
        if (input.messages == null || input.messages.isEmpty()) return input.messages;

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

        String reminderText = null;
        boolean zh = AgentRTProp.INSTANCE.isZh();

        if ("ask".equals(input.agentName)) {
            reminderText = zh ? ASK_REMINDER_ZH : ASK_REMINDER_EN;
        } else if ("plan".equals(input.agentName)) {
            reminderText = zh ? PLAN_REMINDER_ZH : PLAN_REMINDER_EN;
        } else if (!"plan".equals(input.agentName) && !"ask".equals(input.agentName)
                && "plan".equals(lastAssistantAgent)) {
            reminderText = zh ? EXECUTION_SWITCH_ZH : EXECUTION_SWITCH_EN;
        }

        if (reminderText == null) return input.messages;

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
                        .synthetic(true)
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
