package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.chat.core.SystemPromptBuilder;
import com.winning.ihs.agentrt.msg.convert.MessageConverter;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.msg.core.MsgPartType;

import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;

import java.util.*;

/**
 * 轮次 Prompt 构建 — 组装 system segments、AI 消息、记忆预加载、step 提醒。
 */
public class TurnPromptBuilder {
    private static final Logger log = LoggerFactory.getLogger(TurnPromptBuilder.class);

    /** 构建 Prompt 构建结果 */
    public record PromptBuildResult(List<Message> aiMessages) {}

    /** 组装完整 AI 消息列表：system segments + 对话消息 + 记忆预加载 + 提醒 */
    public static PromptBuildResult build(List<String> systemSegments,
                                          List<ChatMessage> promptMsgs,
                                          String sessionId, int step,
                                          String modelId, String extraSystemPrompt,
                                          AgentInfo agent) {
        List<Message> aiMessages = new ArrayList<>();

        // System segments
        for (String segment : systemSegments) {
            if (segment != null && !segment.isBlank()) {
                aiMessages.add(new SystemMessage(segment));
            }
        }
        aiMessages.addAll(MessageConverter.toModelMessages(promptMsgs));

        // Memory preload (step 1 only)
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (step == 1 && props.getMemory().isEnabled() && props.getMemory().getPreload().isEnabled()) {
            String preloadText = loadMemoryPreload(sessionId);
            log.info("Memory preload result: length={}, content={}", preloadText != null ? preloadText.length() : 0,
                preloadText != null && preloadText.length() > 200 ? preloadText.substring(0, 200) + "..." : preloadText);
            if (preloadText != null && !preloadText.isEmpty()) {
                aiMessages.add(new SystemMessage(preloadText));
            }
        }

        // Reminders
        if (step > 1 && step % 5 == 0) {
            String reminder = SystemPromptBuilder.buildReminder(modelId, agent);
            aiMessages.add(new SystemMessage(reminder));
        }

        return new PromptBuildResult(aiMessages);
    }

    // ===== 文本提取 =====

    /** 从 promptMsgs 中根据 lastUser ID 提取用户文本 */
    static String userTextFrom(List<ChatMessage> msgs, MessageInfo lastUser) {
        if (lastUser == null || msgs == null) {
            return "";
        }
        for (ChatMessage msg : msgs) {
            if (msg.getInfo() == null || !lastUser.getId().equals(msg.getInfo().getId())) {
                continue;
            }
            String text = textFromMessage(msg);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    /** 兜底：会话内最近一条用户文本 */
    static String lastUserTextInSession(String sessionId) {
        if (MessageService.INSTANCE == null || sessionId == null) {
            return "";
        }
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg == null || hasToolPart(msg)) {
                continue;
            }
            if (msg.getInfo() != null && msg.getInfo().getMessageType() == ChatMsgType.USER) {
                String text = textFromMessage(msg);
                if (!text.isBlank()) {
                    return text;
                }
            }
        }
        for (ChatMessage msg : msgs) {
            if (msg == null || hasToolPart(msg)) {
                continue;
            }
            String text = textFromMessage(msg);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private static boolean hasToolPart(ChatMessage msg) {
        if (msg.getParts() == null) {
            return false;
        }
        for (MessagePart part : msg.getParts()) {
            if (part != null && part.getType() == MsgPartType.TOOL) {
                return true;
            }
        }
        return false;
    }

    private static String textFromMessage(ChatMessage msg) {
        if (msg.getParts() == null) {
            return "";
        }
        for (MessagePart part : msg.getParts()) {
            if (part == null) {
                continue;
            }
            if (part.getType() == MsgPartType.TEXT && part.getText() != null && !part.getText().isBlank()) {
                return part.getText();
            }
        }
        return "";
    }

    private static String loadMemoryPreload(String sessionId) {
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
        String userQuery = "";
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg == null || msg.getInfo() == null) continue;
            if (msg.getInfo().getMessageType() != ChatMsgType.USER) continue;
            userQuery = textFromMessage(msg);
            if (!userQuery.isBlank()) break;
        }
        if (userQuery.isEmpty()) return "";
        String userId = RequestCtx.currentUserId();
        if (userId == null) userId = "usr_default";
        return MemoryService.INSTANCE.loadPreload(sessionId, userQuery, userId);
    }
}