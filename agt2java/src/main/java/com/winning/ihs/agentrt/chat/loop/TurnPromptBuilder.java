package com.winning.ihs.agentrt.chat.loop;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.MessageInfo;
import com.winning.ihs.agentrt.base.model.MessagePart;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.rag.api.KnowledgePassage;
import com.winning.ihs.agentrt.rag.api.RagQuery;
import com.winning.ihs.agentrt.rag.api.RagService;
import com.winning.ihs.agentrt.rag.api.RetrieveMode;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.chat.prompt.ReminderBuilder;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.msg.convert.MessageConverter;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;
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

        // Build system content baseline (for agent priority filtering)
        StringBuilder systemContentBuilder = new StringBuilder();
        for (String segment : systemSegments) {
            if (segment != null && !segment.isBlank()) {
                aiMessages.add(new SystemMessage(segment));
                systemContentBuilder.append(segment).append("\n");
            }
        }
        aiMessages.addAll(MessageConverter.toModelMessages(promptMsgs));

        // Knowledge preload (step 1 only; avatars have no memory/knowledge)
        // 对齐记忆设计 §7.1/§11：Knowledge（RAG）优先级高于 Memory，注入在 memory 之前
        if (step == 1 && !com.winning.ihs.agentrt.asset.avatar.AvatarInfo.isAvatar(agent)) {
            String knowledgeText = loadKnowledge(sessionId, systemContentBuilder.toString(), agent);
            if (knowledgeText != null && !knowledgeText.isEmpty()) {
                aiMessages.add(new SystemMessage(knowledgeText));
            }
        }

        // Memory preload (step 1 only; avatars have no memory)
        if (step == 1 && !com.winning.ihs.agentrt.asset.avatar.AvatarInfo.isAvatar(agent)) {
            String preloadText = loadMemoryPreload(sessionId, systemContentBuilder.toString());
            log.info("Memory preload result: length={}, content={}", preloadText != null ? preloadText.length() : 0,
                preloadText != null && preloadText.length() > 200 ? preloadText.substring(0, 200) + "..." : preloadText);
            if (preloadText != null && !preloadText.isEmpty()) {
                aiMessages.add(new SystemMessage(preloadText));
            }
        }

        // Reminders
        if (step > 1 && step % 5 == 0) {
            String reminder = ReminderBuilder.buildReminder(modelId, agent);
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

    // ===== Knowledge 预加载（接缝 B：<knowledge> 块，优先级高于 memory） =====

    /** Knowledge token 预算上限（不挤占 memory 2000 tok 池）。 */
    private static final int KNOWLEDGE_MAX_TOKENS = 1500;
    /** 粗略 token 估算：3 字符/token。 */
    private static final int CHARS_PER_TOKEN = 3;

    private static String loadKnowledge(String sessionId, String baseline, Object agent) {
        RagService svc = RagService.Holder.INSTANCE;
        if (svc == null) return "";

        // 用最后一条用户 query 作为 RAG 检索输入
        String userQuery = extractLastUserQuery(sessionId);
        if (userQuery == null || userQuery.isEmpty()) return "";

        // workspace scope
        Session session = SessionService.INSTANCE != null ? SessionService.INSTANCE.getById(sessionId) : null;
        String sessionDirectory = session != null ? session.getDirectory() : null;
        String scope = MemoryWorkspaceScope.resolve(null, sessionDirectory);

        try {
            RagQuery ragQuery = new RagQuery(
                    userQuery, scope, null, null,
                    5,       // topK: knowledge 块只注最相关的 5 条
                    0.3,
                    RetrieveMode.HYBRID
            );
            List<KnowledgePassage> passages = svc.retrieve(ragQuery);
            if (passages == null || passages.isEmpty()) return "";

            return formatKnowledgeBlock(passages);
        } catch (Exception e) {
            log.warn("Knowledge preload failed: {}", e.getMessage());
            return "";
        }
    }

    private static String formatKnowledgeBlock(List<KnowledgePassage> passages) {
        StringBuilder sb = new StringBuilder();
        sb.append("<knowledge>\n");
        int totalChars = 0;
        int maxChars = KNOWLEDGE_MAX_TOKENS * CHARS_PER_TOKEN;

        for (KnowledgePassage p : passages) {
            String content = p.content();
            if (content == null || content.isEmpty()) continue;

            // token 预算控制
            if (totalChars + content.length() > maxChars) {
                // 截断最后一条
                int remaining = maxChars - totalChars;
                if (remaining > 50) {
                    sb.append(content, 0, remaining).append("...\n");
                }
                break;
            }
            sb.append(content).append("\n");
            totalChars += content.length();
        }
        sb.append("</knowledge>\n");
        return sb.toString();
    }

    private static String loadMemoryPreload(String sessionId, String baseline) {
        if (MemoryService.INSTANCE == null) return "";
        MemoryConfig cfg = AgentRTProp.INSTANCE.getMemory();
        if (!cfg.isEnabled() || !cfg.getPreload().isEnabled()) return "";

        String userId = RequestCtx.currentUserId();
        if (userId == null) return "";

        Session session = SessionService.INSTANCE != null ? SessionService.INSTANCE.getById(sessionId) : null;
        String sessionDirectory = session != null ? session.getDirectory() : null;
        String scope = MemoryWorkspaceScope.resolve(null, sessionDirectory);

        // Pin
        List<Memory> pins = MemoryService.INSTANCE.loadPin(userId);
        // 智能体/分身优先级过滤
        boolean hasIdentity = baselineContains(baseline, "identity", "身份", "角色");
        boolean hasPreference = baselineContains(baseline, "preference", "偏好", "风格");
        pins = pins.stream()
            .filter(m -> !(hasIdentity && "IDENTITY".equals(m.getMemoryType())))
            .filter(m -> !(hasPreference && "PREFERENCE".equals(m.getMemoryType())))
            .toList();

        // Preload
        String userQuery = extractLastUserQuery(sessionId);
        List<Memory> recalls = MemoryService.INSTANCE.loadForPreload(userId, scope, userQuery);

        return formatMemoryPreload(pins, recalls);
    }

    private static boolean baselineContains(String baseline, String... keywords) {
        if (baseline == null) return false;
        String lower = baseline.toLowerCase();
        for (String kw : keywords) {
            if (lower.contains(kw.toLowerCase())) return true;
        }
        return false;
    }

    private static String formatMemoryPreload(List<Memory> pins, List<Memory> recalls) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n<memory_preload>\n");
        if (!pins.isEmpty()) {
            sb.append("  <pin>\n");
            for (Memory p : pins) {
                String tag = p.getMemoryType().toLowerCase();
                sb.append("    <").append(tag).append(">")
                  .append(p.getContent())
                  .append("</").append(tag).append(">\n");
            }
            sb.append("  </pin>\n");
        }
        if (!recalls.isEmpty()) {
            sb.append("  <recall>\n");
            for (Memory r : recalls) {
                String tag = r.getMemoryType().toLowerCase();
                sb.append("    <").append(tag).append(">")
                  .append(r.getContent())
                  .append("</").append(tag).append(">\n");
            }
            sb.append("  </recall>\n");
        }
        sb.append("</memory_preload>\n");
        return sb.toString();
    }

    private static String extractLastUserQuery(String sessionId) {
        if (MessageService.INSTANCE == null || sessionId == null) return "";
        List<ChatMessage> msgs = MessageService.INSTANCE.getMessages(sessionId);
        if (msgs == null) return "";
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg == null || msg.getInfo() == null) continue;
            if (msg.getInfo().getMessageType() != ChatMsgType.USER) continue;
            String text = textFromMessage(msg);
            if (!text.isBlank()) return text;
        }
        return "";
    }
}