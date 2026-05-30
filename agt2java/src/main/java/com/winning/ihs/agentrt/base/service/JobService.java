package com.winning.ihs.agentrt.base.service;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;

import com.winning.ihs.agentrt.base.model.JobLog;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.ColdStorage;
import com.winning.ihs.agentrt.core.memory.MemoryConsolidator;
import com.winning.ihs.agentrt.core.memory.MemorySource;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.List;
import java.util.UUID;
import java.util.Map;

import org.springframework.stereotype.Service;

/**
 * 定时任务服务 — 执行内存的日常整理与长期归档任务。
 * 包括每日记忆合并、长期记忆提取（通过 LLM 摘要）。
 */
@Service
public class JobService {

    /** Spring 构造后设置静态实例 */
    public JobService() { INSTANCE = this; }
    /** 全局静态实例 */
    public static volatile JobService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(JobService.class);


    /**
     * 每日记忆整理任务 — 扫描近期 session 并将摘要写入 memory 条目。
     * 定时执行（默认间隔 5 分钟）。
     */
    @Scheduled(fixedDelayString = "${agentrt.memory.schedule.daily.intervalMinutes:300000}")

    public void memoryDailyJob() {
        if (!AgentRTProp.INSTANCE.getMemory().getSchedule().getDaily().isEnabled()) return;
        log.info("Running memory daily job...");
        logJob("memory.daily", "info", "Memory daily job started");

        try {
            int lookbackHours = AgentRTProp.INSTANCE.getMemory().getSchedule().getDaily().getLookbackHours();
            int maxSessions = AgentRTProp.INSTANCE.getMemory().getSchedule().getDaily().getMaxSessionsPerRun();
            long cutoffTime = System.currentTimeMillis() - (lookbackHours * 3600 * 1000L);

            // 获取近期活跃的 session（在回溯窗口内更新过的）
            List<Session> recentSessions = MapperHolder.INSTANCE.sessionMapper.listRecent(cutoffTime, maxSessions);

            // 对每个尚未归档的 session，创建记忆条目
            int processed = 0;
            for (Session session : recentSessions) {
                if (processed >= maxSessions) break;
                if (session.getUpdatedAt() < cutoffTime) continue;

                String effectiveUserId = session.getUserId() != null ? session.getUserId() : "usr_default";
                String archiveDir = "daily";
                String archivePath = "sessions/" + session.getId() + "/summary";
                String summaryContent = "Session " + session.getId() + " archived at " + System.currentTimeMillis();

                // 通过 MemoryService 写入 — 走完整管线(ContentScanner+AuditLog+embedding+file-store)
                if (MemoryService.INSTANCE != null) {
                    Memory result = MemoryService.INSTANCE.write(archiveDir, effectiveUserId, archivePath,
                        summaryContent, MemoryType.inferFromContent(summaryContent), null);
                    if (result != null) processed++;
                } else {
                    // fallback: 直接写入mapper(无Spring上下文时)
                    Memory m = new Memory();
                    m.setId(UUID.randomUUID().toString());
                    m.setDirectory(archiveDir);
                    m.setUserId(effectiveUserId);
                    m.setPath(archivePath);
                    m.setContent(summaryContent);
                    m.setType(MemoryType.inferFromContent(summaryContent));
                    m.setConfidence(MemorySource.PASSIVE.getInitConfidence());
                    m.setSource(MemorySource.PASSIVE.name());
                    m.setCreatedAt(System.currentTimeMillis());
                    m.setUpdatedAt(System.currentTimeMillis());
                    MapperHolder.INSTANCE.memoryMapper.insertOrUpdate(m);
                    processed++;
                }
            }

            logJob("memory.daily", "info", "Memory daily job completed: processed " + processed + " sessions");
        } catch (Exception e) {
            log.error("Memory daily job error: {}", e.getMessage(), e);
            logJob("memory.daily", "error", "Memory daily job error: " + e.getMessage());
        }
    }

    /**
     * 长期记忆提取任务 — 从每日记忆中提取值得长期保存的信息，通过 LLM 摘要提升。
     * 定时执行（默认间隔 10 分钟）。
     */
    @Scheduled(fixedDelayString = "${agentrt.memory.schedule.longTerm.intervalMinutes:600000}")
    public void memoryLongTermJob() {
        if (!AgentRTProp.INSTANCE.getMemory().getSchedule().getLongTerm().isEnabled()) return;
        log.info("Running memory long-term job...");
        logJob("memory.longTerm", "info", "Memory long-term job started");

        try {
            int lookbackHours = AgentRTProp.INSTANCE.getMemory().getSchedule().getLongTerm().getLookbackHours();
            int maxSessions = AgentRTProp.INSTANCE.getMemory().getSchedule().getLongTerm().getMaxSessionsPerRun();

            // 遍历所有用户，不再硬编码 "usr_default"
            List<String> allUsers = MapperHolder.INSTANCE.memoryMapper.listAllUserIds();
            if (allUsers.isEmpty()) allUsers = List.of("usr_default"); // fallback

            // 扫描每日记忆条目，查找值得提升为长期记忆的内容
            int promoted = 0;
            for (String userId : allUsers) {
                List<String> dailyPaths = MapperHolder.INSTANCE.memoryMapper.listPaths("daily", userId);
                List<String> memoryPaths = MapperHolder.INSTANCE.memoryMapper.listPaths("MEMORY", userId);
                log.info("Long-term job: userId={}, {} daily entries, {} MEMORY entries", userId, dailyPaths.size(), memoryPaths.size());

                for (String path : dailyPaths) {
                    if (promoted >= maxSessions) break;
                    Memory dailyMemory = MapperHolder.INSTANCE.memoryMapper.getByPath("daily", userId, path);
                    if (dailyMemory == null || dailyMemory.getContent() == null) continue;

                    if (MemoryConsolidator.isOldEnough(dailyMemory, 24)) {
                        String summary = summarizeForLongTerm(dailyMemory.getContent());
                        if (summary != null && !summary.isEmpty()) {
                            String promotePath = "consolidated/" + path;
                            // 通过 MemoryService 写入 — 走完整管线(ContentScanner+AuditLog+embedding+file-store)
                            if (MemoryService.INSTANCE != null) {
                                Memory result = MemoryService.INSTANCE.write("MEMORY", userId, promotePath,
                                    summary, MemoryType.inferFromContent(summary), null);
                                if (result != null) promoted++;
                            } else {
                                // fallback: 直接写入mapper
                                Memory m = new Memory();
                                m.setId(UUID.randomUUID().toString());
                                m.setDirectory("MEMORY");
                                m.setUserId(userId);
                                m.setPath(promotePath);
                                m.setContent(summary);
                                m.setType(MemoryType.inferFromContent(summary));
                                m.setConfidence(MemorySource.PASSIVE.getInitConfidence());
                                m.setSource(MemorySource.PASSIVE.name());
                                m.setCreatedAt(System.currentTimeMillis());
                                m.setUpdatedAt(System.currentTimeMillis());
                                MapperHolder.INSTANCE.memoryMapper.insertOrUpdate(m);
                                promoted++;
                            }
                        }
                    }
                }
            }

            // 衰减持久化: 遍历所有用户
            int decayed = 0;
            if (MemoryService.INSTANCE != null) {
                for (String userId : allUsers) {
                    decayed += MemoryService.INSTANCE.persistDecay(userId, maxSessions);
                }
            }

            // 冷存储归档: conf<0.2 + >90天的记忆迁移到archive表
            int archived = archiveColdMemories(0.2, 90, maxSessions);
            // 自动归档: conf<0.1的记忆不论年龄直接归档
            int autoArchived = autoArchiveMemories(maxSessions);
            // 归档超期删除: >180天的archive记录删除
            int expired = deleteExpiredArchive(180);

            logJob("memory.longTerm", "info",
                    "Memory long-term job completed: promoted " + promoted +
                    " entries, decay persisted " + decayed + ", archived " + archived +
                    ", auto-archived " + autoArchived + ", deleted " + expired);
        } catch (Exception e) {
            log.error("Memory long-term job error: {}", e.getMessage(), e);
            logJob("memory.longTerm", "error", "Memory long-term job error: " + e.getMessage());
        }
    }

    /**
     * 使用 LLM 对内容进行摘要，用于长期存储。
     */
    private String summarizeForLongTerm(String content) {
        try {
            ChatModel chatModel = ChatModelFactory.INSTANCE.getDefaultChatModel();
            String promptText = "请从以下内容中提取值得长期保存的关键信息。" +
                    "包括：偏好、决策、重要事实、模式与规律。" +
                    "忽略临时信息和具体任务细节。输出简洁的总结。\n\n" +
                    content;

            ChatResponse response = chatModel.call(new Prompt(List.of(
                    new SystemMessage("你是一个记忆整理助手，负责从对话记录中提取长期有价值的信息。"),
                    new UserMessage(promptText)
            )));

            return response.getResult().getOutput().getText();
        } catch (Exception e) {
            log.warn("LLM summarization failed: {}", e.getMessage());
            // Fallback: truncate content
            return content.length() > 200 ? content.substring(0, 200) + "..." : content;
        }
    }

    /** 归档冷记忆: conf<threshold + >minAgeDays → 迁移到archive表 */
    private int archiveColdMemories(double confThreshold, int minAgeDays, int maxResults) {
        try {
            long cutoffTime = System.currentTimeMillis() - (minAgeDays * 24L * 60 * 60 * 1000);
            String cutoffFormatted = com.winning.ihs.agentrt.base.utils.AgentRtTime.format(cutoffTime);
            List<Memory> coldMemories = MapperHolder.INSTANCE.memoryMapper.findColdMemories(confThreshold, cutoffFormatted, maxResults);
            int archived = 0;
            for (Memory m : coldMemories) {
                ColdStorage.ArchiveRecord record = ColdStorage.ArchiveRecord.from(m, System.currentTimeMillis());
                MapperHolder.INSTANCE.memoryMapper.insertArchive(record);
                MapperHolder.INSTANCE.memoryMapper.delete(m.getId());
                archived++;
                log.info("Archived cold memory: id={}, path={}, conf={}", m.getId(), m.getPath(), m.getConfidence());
            }
            return archived;
        } catch (Exception e) {
            log.warn("Cold archive failed: {}", e.getMessage());
            return 0;
        }
    }

    /** 删除超期归档: >expiryDays天的archive记录 */
    private int deleteExpiredArchive(int expiryDays) {
        try {
            long expiryTime = System.currentTimeMillis() - (expiryDays * 24L * 60 * 60 * 1000);
            String expiryFormatted = com.winning.ihs.agentrt.base.utils.AgentRtTime.format(expiryTime);
            int deleted = MapperHolder.INSTANCE.memoryMapper.deleteExpiredArchive(expiryFormatted);
            if (deleted > 0) {
                log.info("Deleted {} expired archive records (>{} days)", deleted, expiryDays);
            }
            return deleted;
        } catch (Exception e) {
            log.warn("Expired archive deletion failed: {}", e.getMessage());
            return 0;
        }
    }

    /** 自动归档: conf<0.1的记忆不论年龄直接归档 — persistDecay后的stored值已反映衰减 */
    private int autoArchiveMemories(int maxResults) {
        try {
            List<String> allUsers = MapperHolder.INSTANCE.memoryMapper.listAllUserIds();
            if (allUsers.isEmpty()) allUsers = List.of("usr_default");
            int archived = 0;
            for (String userId : allUsers) {
                if (archived >= maxResults) break;
                List<Memory> all = MapperHolder.INSTANCE.memoryMapper.findAllForDecay(userId);
                for (Memory m : all) {
                    if (archived >= maxResults) break;
                    if (ColdStorage.shouldAutoArchive(m)) {
                        ColdStorage.ArchiveRecord record = ColdStorage.ArchiveRecord.from(m, System.currentTimeMillis());
                        MapperHolder.INSTANCE.memoryMapper.insertArchive(record);
                        MapperHolder.INSTANCE.memoryMapper.delete(m.getId());
                        archived++;
                        log.info("Auto-archived memory: id={}, path={}, conf={}, userId={}", m.getId(), m.getPath(), m.getConfidence(), userId);
                    }
                }
            }
            return archived;
        } catch (Exception e) {
            log.warn("Auto-archive failed: {}", e.getMessage());
            return 0;
        }
    }

    /** 记录定时任务日志到数据库 */
    private void logJob(String service, String level, String message) {
        JobLog jobLog = new JobLog();
        jobLog.setId(UUID.randomUUID().toString());
        jobLog.setService(service);
        jobLog.setLevel(level);
        jobLog.setMessage(message);
        jobLog.setCreatedAt(System.currentTimeMillis());
        MapperHolder.INSTANCE.jobLogMapper.insert(jobLog);
    }
}