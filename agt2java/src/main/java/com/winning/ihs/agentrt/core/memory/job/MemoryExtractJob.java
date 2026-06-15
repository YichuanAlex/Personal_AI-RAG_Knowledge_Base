package com.winning.ihs.agentrt.core.memory.job;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.memory.extract.JournalExtractor;
import com.winning.ihs.agentrt.core.memory.extract.LessonExtractor;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import org.springframework.stereotype.Component;

import java.time.Instant;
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
        if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.sessionMapper == null) {
            return JobResult.fail("SessionMapper not available");
        }

        MemoryConfig.ExtractConfig cfg = AgentRTProp.INSTANCE.getMemory().getJobs().getExtract();
        if (!cfg.isEnabled()) return JobResult.success("MemoryExtractJob disabled");

        log.info("MemoryExtractJob started");
        int totalWritten = 0;
        int sessionsProcessed = 0;

        try {
            // 1. 计算截止时间（24h 前）
            long cutoffTime = Instant.now().minus(24, ChronoUnit.HOURS).toEpochMilli();
            List<Session> sessions = MapperHolder.INSTANCE.sessionMapper.listRecent(cutoffTime, cfg.getMaxSessionsPerRun());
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

        // 3. 构建对话文本
        String conversationText = buildConversationText(messages);

        // 4. 信号检测：是否包含项目向内容（tool 调用、决策关键词等）
        if (!hasProjectSignals(conversationText)) return 0;

        // 5. 解析 workspace_scope
        String scope = MemoryWorkspaceScope.resolve(null, session.getDirectory());
        String userId = session.getUserId();

        // 6. 调用抽取器
        List<Memory> toWrite = new ArrayList<>();

        // 流水抽取（cap 检查）
        int journalToday = MemoryService.INSTANCE.getStore().countTodayByType(userId, scope, MemoryType.PROJECT_JOURNAL);
        if (journalToday < cfg.getJournalCapPerDay()) {
            List<Map<String, String>> journals = journalExtractor.extract(conversationText, cfg.getJournalCapPerSession());
            for (Map<String, String> j : journals) {
                Memory m = new Memory();
                m.setUserId(userId);
                m.setWorkspaceScope(scope);
                m.setType(MemoryType.PROJECT_JOURNAL);
                m.setContent(j.getOrDefault("content", ""));
                m.setConfidence(0.8);
                m.setMetadata(String.format("{\"sourceSessionId\":\"%s\"}", session.getId()));
                toWrite.add(m);
            }
        }

        // 教训抽取（cap 检查）
        int lessonToday = MemoryService.INSTANCE.getStore().countTodayByType(userId, scope, MemoryType.PROJECT_LESSON);
        if (lessonToday < cfg.getLessonCapPerDay()) {
            List<Map<String, String>> lessons = lessonExtractor.extract(conversationText, cfg.getLessonCapPerSession());
            for (Map<String, String> l : lessons) {
                Memory m = new Memory();
                m.setUserId(userId);
                m.setWorkspaceScope(scope);
                m.setType(MemoryType.PROJECT_LESSON);
                m.setContent(l.getOrDefault("content", ""));
                m.setConfidence(0.8);
                m.setMetadata(String.format("{\"sourceSessionId\":\"%s\"}", session.getId()));
                toWrite.add(m);
            }
        }

        // 7. 批量写入
        if (!toWrite.isEmpty()) {
            List<Memory> written = MemoryService.INSTANCE.batchWrite(toWrite);
            log.info("MemoryExtractJob: session {} → wrote {} memories", session.getId(), written.size());
            return written.size();
        }
        return 0;
    }

    private String buildConversationText(List<ChatMessage> messages) {
        StringBuilder sb = new StringBuilder();
        int count = 0;
        for (ChatMessage msg : messages) {
            if (count >= 50) break;
            String role = msg.getInfo() != null ? msg.getInfo().getRole() : "unknown";
            if (msg.getParts() != null) {
                for (var part : msg.getParts()) {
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

    private boolean hasProjectSignals(String text) {
        // 简单关键词信号检测
        String lower = text.toLowerCase();
        String[] signals = {"部署", "配置", "bug", "错误", "修复", "超时", "失败", "决定", "选择",
            "技术栈", "架构", "重构", "优化", "数据库", "接口", "api", "服务",
            "nginx", "redis", "docker", "kafka", "mysql", "postgres", "spring",
            "lesson", "问题", "解决", "原因", "排查"};
        for (String signal : signals) {
            if (lower.contains(signal)) return true;
        }
        return false;
    }
}
