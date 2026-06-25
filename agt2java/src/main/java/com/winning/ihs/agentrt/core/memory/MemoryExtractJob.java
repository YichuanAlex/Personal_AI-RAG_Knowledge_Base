package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.service.SessionService;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class MemoryExtractJob implements JobHandler {
    private static final Logger log = LoggerFactory.getLogger(MemoryExtractJob.class);

    private final JournalExtractor journalExtractor = new JournalExtractor();
    private final LessonExtractor lessonExtractor = new LessonExtractor();

    @Override
    public String handlerName() { return "memory.extract"; }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        if (MemoryService.INSTANCE == null) return JobResult.fail("MemoryService not initialized");
        if (SessionService.INSTANCE == null) return JobResult.fail("SessionService not initialized");

        MemoryConfig.ExtractConfig cfg = AgentRTProp.INSTANCE.getMemory().getJobs().getExtract();
        if (!cfg.isEnabled()) return JobResult.success("MemoryExtractJob disabled");

        log.info("MemoryExtractJob started");
        int totalWritten = 0;
        int sessionsProcessed = 0;

        try {
            // 1. 计算截止时间（24h 前）
            long cutoffTime = Instant.now().minus(24, ChronoUnit.HOURS).toEpochMilli();
            List<Session> sessions = SessionService.INSTANCE.listRecent(cutoffTime, cfg.getMaxSessionsPerRun());
            log.info("MemoryExtractJob: found {} sessions updated in last 24h", sessions.size());

            for (Session session : sessions) {
                try {
                    int written = processSession(session, cfg);
                    totalWritten += written;
                    sessionsProcessed++;
                } catch (Exception e) {
                    log.warn("MemoryExtractJob: session {} failed: {}", session.getId(), e.getMessage());
                }
            }

            String summary = String.format("processed %d sessions, wrote %d memories", sessionsProcessed, totalWritten);
            log.info("MemoryExtractJob completed: {}", summary);
            return JobResult.success(summary);
        } catch (Exception e) {
            log.error("MemoryExtractJob failed: {}", e.getMessage());
            return JobResult.fail(e.getMessage());
        }
    }

    private int processSession(Session session, MemoryConfig.ExtractConfig cfg) {
        // 2. 读取消息
        List<ChatMessage> messages = MessageService.INSTANCE.getMessages(session.getId());
        if (messages == null || messages.size() < 4) return 0; // 太少消息不值得抽取

        // 4. 信号检测：tool 调用（主信号） + 可配置关键词（辅助信号）
        if (!hasProjectSignals(messages, cfg)) return 0;

        // 3. 构建对话文本（只取 TEXT 部分，tool 部分不纳入 LLM 抽取）
        String conversationText = buildConversationText(messages);

        // 5. 解析 workspace_scope
        String scope = MemoryWorkspaceScope.resolve(null, session.getDirectory());
        String userId = session.getUserId();
        String sessionId = session.getId();
        LocalDate today = LocalDate.now();
        MemoryStore store = MemoryService.INSTANCE.getStore();

        int written = 0;
        written += extractJournals(cfg, conversationText, userId, scope, sessionId, today, store);
        written += extractLessons(cfg, conversationText, userId, scope, sessionId, today, store);

        if (written > 0) {
            log.info("MemoryExtractJob: session {} → wrote {} memories", sessionId, written);
        }
        return written;
    }

    private int extractJournals(MemoryConfig.ExtractConfig cfg, String conversationText,
                                String userId, String scope, String sessionId, LocalDate today,
                                MemoryStore store) {
        int existing = store.countBySourceSession(userId, scope, MemoryType.PROJECT_JOURNAL, sessionId);
        if (existing >= cfg.getJournalCapPerSession()) {
            log.debug("MemoryExtractJob: journal session cap reached ({}/{}) session={}",
                    existing, cfg.getJournalCapPerSession(), sessionId);
            return 0;
        }

        int journalToday = store.countTodayByType(userId, scope, MemoryType.PROJECT_JOURNAL);
        if (journalToday >= cfg.getJournalCapPerDay()) {
            log.info("MemoryExtractJob: journal daily cap reached ({}/{}) for user={}, scope={}",
                    journalToday, cfg.getJournalCapPerDay(), userId, scope);
            return 0;
        }

        int slots = Math.min(cfg.getJournalCapPerSession() - existing, cfg.getJournalCapPerDay() - journalToday);
        if (slots <= 0) return 0;

        List<Map<String, String>> journals = journalExtractor.extract(conversationText, slots);
        List<Memory> batch = new ArrayList<>();
        for (Map<String, String> j : journals) {
            String content = j.getOrDefault("content", "");
            if (content.isBlank()) continue;
            content = MemoryExtractSupport.normalizeJournalContent(content, today);

            Memory m = new Memory();
            m.setId(Memory.generateId());
            m.setUserId(userId);
            m.setWorkspaceScope(scope);
            m.setType(MemoryType.PROJECT_JOURNAL);
            m.setContent(content);
            m.setConfidence(0.8);
            m.setMetadata(MemoryExtractSupport.buildMetadata(sessionId, today));
            m.setCreatedAt(Instant.now());
            m.setUpdatedAt(Instant.now());
            batch.add(m);
        }
        if (batch.isEmpty()) return 0;
        return MemoryService.INSTANCE.batchWriteExtract(batch).size();
    }

    private int extractLessons(MemoryConfig.ExtractConfig cfg, String conversationText,
                               String userId, String scope, String sessionId, LocalDate today,
                               MemoryStore store) {
        int existing = store.countBySourceSession(userId, scope, MemoryType.PROJECT_LESSON, sessionId);
        if (existing >= cfg.getLessonCapPerSession()) {
            log.debug("MemoryExtractJob: lesson session cap reached ({}/{}) session={}",
                    existing, cfg.getLessonCapPerSession(), sessionId);
            return 0;
        }

        int lessonToday = store.countTodayByType(userId, scope, MemoryType.PROJECT_LESSON);
        if (lessonToday >= cfg.getLessonCapPerDay()) {
            log.info("MemoryExtractJob: lesson daily cap reached ({}/{}) for user={}, scope={}",
                    lessonToday, cfg.getLessonCapPerDay(), userId, scope);
            return 0;
        }

        int slots = Math.min(cfg.getLessonCapPerSession() - existing, cfg.getLessonCapPerDay() - lessonToday);
        if (slots <= 0) return 0;

        List<Map<String, String>> lessons = lessonExtractor.extract(conversationText, slots);
        List<Memory> batch = new ArrayList<>();
        for (Map<String, String> l : lessons) {
            String content = l.getOrDefault("content", "");
            if (content.isBlank()) continue;

            Memory m = new Memory();
            m.setId(Memory.generateId());
            m.setUserId(userId);
            m.setWorkspaceScope(scope);
            m.setType(MemoryType.PROJECT_LESSON);
            m.setContent(content);
            m.setConfidence(0.8);
            m.setMetadata(MemoryExtractSupport.buildMetadata(sessionId, today));
            m.setCreatedAt(Instant.now());
            m.setUpdatedAt(Instant.now());
            batch.add(m);
        }
        if (batch.isEmpty()) return 0;
        return MemoryService.INSTANCE.batchWriteExtract(batch).size();
    }

    /** 构建对话文本 — 仅取 TEXT 类型 part，排除 REASONING/TOOL 等非对话内容 */
    private String buildConversationText(List<ChatMessage> messages) {
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (ChatMessage msg : messages) {
            if (count >= 50) break;
            String role = msg.getInfo() != null ? msg.getInfo().getRole() : "unknown";
            if (msg.getParts() != null) {
                for (var part : msg.getParts()) {
                    // 只提取 TEXT 类型的 part，REASONING（agent 内部推理）、TOOL 等不属于对话内容
                    if (part.getType() != com.winning.ihs.agentrt.msg.core.MsgPartType.TEXT) continue;
                    String text = part.getText();
                    if (text != null && !text.isBlank()) {
                        sb.append(role).append(": ").append(text.length() > 500 ? text.substring(0, 500) : text).append("\n");
                        count++;
                    }
                }
            }
        }
        return sb.toString();
    }

    /**
     * 信号检测：两层通用信号，适配任何业务领域的 Agent。
     *
     * 主信号 — tool 调用：消息中存在 finish="tool-calls" 或 MsgPartType.TOOL，
     * 表示 agent 在认真做事（开发/业务/医疗/财务…所有领域通用）。
     *
     * 辅助信号 — 可配置关键词：从 cfg.signalWords 中匹配，
     * 允许各业务 Agent 自行定义触发词（如"准入审核"、"理赔"），
     * 默认为空列表（只依赖 tool 调用）。
     */
    private boolean hasProjectSignals(List<ChatMessage> messages, MemoryConfig.ExtractConfig cfg) {
        // 主信号：tool 调用（通用，适配所有领域）
        for (ChatMessage msg : messages) {
            if (msg.getInfo() != null) {
                String finish = msg.getInfo().getFinish();
                if ("tool-calls".equals(finish)) return true;
            }
            if (msg.getParts() != null) {
                for (var part : msg.getParts()) {
                    if (part.getType() == com.winning.ihs.agentrt.msg.core.MsgPartType.TOOL) return true;
                }
            }
        }

        // 辅助信号：可配置关键词（可选）
        List<String> signalWords = cfg.getSignalWords();
        if (signalWords != null && !signalWords.isEmpty()) {
            String lowerText = buildConversationText(messages).toLowerCase();
            for (String signal : signalWords) {
                if (lowerText.contains(signal.toLowerCase())) return true;
            }
        }

        return false;
    }
}
