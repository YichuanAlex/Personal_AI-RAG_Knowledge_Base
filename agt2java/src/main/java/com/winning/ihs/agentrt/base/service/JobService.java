package com.winning.ihs.agentrt.base.service;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;

import com.winning.ihs.agentrt.base.model.JobLog;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.ColdStorage;
import com.winning.ihs.agentrt.core.memory.DailySessionLogBuilder;
import com.winning.ihs.agentrt.core.memory.DailySessionLogBuilder.DailyLogDraft;
import com.winning.ihs.agentrt.core.memory.MemoryConsolidator;
import com.winning.ihs.agentrt.core.memory.MemorySource;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.core.provider.ChatModelFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Map;

import com.winning.ihs.agentrt.job.config.JobProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
    * 定时任务服务 — 执行内存的日常整理与长期归档任务
    * 包括每日记忆合并、长期记忆提取（通过 LLM 摘要）
 */
@Service
public class JobService {

    /** 全局静态实例 */
    public static volatile JobService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(JobService.class);

    private final JobProperties jobProperties;

    @Autowired
    public JobService(JobProperties jobProperties) {
        this.jobProperties = jobProperties != null ? jobProperties : new JobProperties();
        INSTANCE = this;
    }

    /**
        * 每日记忆整理任务 — 扫描近期 session 并将摘要写入 memory 条目
        * 定时执行（默认间隔 5 分钟）
     */
    /** fixedDelay 单位为毫秒；勿用 interval-minutes（会被当成 10ms 误触发） */
    @Scheduled(fixedDelayString = "${agentrt.memory.schedule.daily.interval-ms:300000}")
    public void memoryDailyJob() {
        if (shouldSkipLegacySchedule()) return;
        if (!isMemoryScheduleActive()) return;
        if (!AgentRTProp.INSTANCE.getMemory().getSchedule().getDaily().isEnabled()) return;
        runDaily();
    }

    private boolean shouldSkipLegacySchedule() {
        return jobProperties.isEnabled();
    }

    private static boolean isMemoryScheduleActive() {
        return AgentRTProp.INSTANCE.getMemory().isEnabled();
    }

    /** 供 JobHandler memory.daily 调用（与 @Scheduled 双写期共用逻辑） */
    public void runDaily() {
        if (!isMemoryScheduleActive()) return;
        if (!AgentRTProp.INSTANCE.getMemory().getSchedule().getDaily().isEnabled()) return;
        log.info("Running memory daily job...");
        logJob("memory.daily", "info", "Memory daily job started");

        try {
            int lookbackHours = AgentRTProp.INSTANCE.getMemory().getSchedule().getDaily().getLookbackHours();
            int maxSessions = AgentRTProp.INSTANCE.getMemory().getSchedule().getDaily().getMaxSessionsPerRun();
            long cutoffTime = System.currentTimeMillis() - (lookbackHours * 3600 * 1000L);

            // 获取近期活跃的 session（在回溯窗口内更新过的）
            List<Session> recentSessions = MapperHolder.INSTANCE.sessionMapper.listRecent(cutoffTime, maxSessions);

            MemoryConfig.DailyConfig dailyConfig = AgentRTProp.INSTANCE.getMemory().getSchedule().getDaily();
            int written = 0;
            int skippedUnchanged = 0;
            for (Session session : recentSessions) {
                if (written >= maxSessions) break;
                if (session.getUpdatedAt() < cutoffTime) continue;

                String effectiveUserId = session.getUserId() != null ? session.getUserId() : "usr_default";
                String archivePath = DailySessionLogBuilder.sessionSummaryPath(session.getId());

                List<ChatMessage> messages = loadSessionMessages(session.getId());
                String sessionScope = com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope
                        .resolveFromSessionMessages(messages);
                Memory extractor = null;
                if (MapperHolder.INSTANCE != null && MapperHolder.INSTANCE.memoryMapper != null) {
                    extractor = MapperHolder.INSTANCE.memoryMapper.getByPath(
                            DailySessionLogBuilder.MEMORY_DIRECTORY, effectiveUserId, sessionScope,
                            DailySessionLogBuilder.extractorSummaryPath(session.getId()));
                }
                DailyLogDraft draft = DailySessionLogBuilder.build(session, messages, extractor, dailyConfig);

                Memory existing = MapperHolder.INSTANCE != null && MapperHolder.INSTANCE.memoryMapper != null
                        ? MapperHolder.INSTANCE.memoryMapper.getByPath(
                                DailySessionLogBuilder.DAILY_DIRECTORY, effectiveUserId, sessionScope, archivePath)
                        : null;
                if (DailySessionLogBuilder.shouldSkipUnchanged(existing, draft.messageFingerprint(), dailyConfig.isSkipIfUnchanged())) {
                    skippedUnchanged++;
                    continue;
                }

                MemoryType type = MemoryType.inferFromContent(draft.content());
                if (MemoryService.INSTANCE != null) {
                    Memory result = MemoryService.INSTANCE.writePassive(
                            DailySessionLogBuilder.DAILY_DIRECTORY, effectiveUserId, sessionScope, archivePath,
                            draft.content(), type, draft.description(), draft.messageFingerprint());
                    if (result != null) written++;
                } else if (MapperHolder.INSTANCE != null && MapperHolder.INSTANCE.memoryMapper != null) {
                    Memory m = new Memory();
                    m.setId(existing != null ? existing.getId() : UUID.randomUUID().toString());
                    m.setDirectory(DailySessionLogBuilder.DAILY_DIRECTORY);
                    m.setUserId(effectiveUserId);
                    m.setWorkspaceScope(sessionScope);
                    m.setPath(archivePath);
                    m.setContent(draft.content());
                    m.setDescription(draft.description());
                    m.setContentHash(draft.messageFingerprint());
                    m.setType(type);
                    m.setConfidence(existing != null && existing.getConfidence() != null
                            ? existing.getConfidence() : MemorySource.PASSIVE.getInitConfidence());
                    m.setSource(MemorySource.PASSIVE.name());
                    long now = System.currentTimeMillis();
                    m.setCreatedAt(existing != null ? existing.getCreatedAt() : now);
                    m.setUpdatedAt(now);
                    MapperHolder.INSTANCE.memoryMapper.insertOrUpdate(m);
                    written++;
                }
            }

            logJob("memory.daily", "info",
                    "Memory daily job completed: written=" + written + " skippedUnchanged=" + skippedUnchanged);
        } catch (Exception e) {
            log.error("Memory daily job error: {}", e.getMessage(), e);
            logJob("memory.daily", "error", "Memory daily job error: " + e.getMessage());
        }
    }

    /**
        * 长期记忆提取任务 — 从每日记忆中提取值得长期保存的信息，通过 LLM 摘要提升
        * 定时执行（默认间隔 10 分钟）
     */
    @Scheduled(fixedDelayString = "${agentrt.memory.schedule.long-term.interval-ms:600000}")
    public void memoryLongTermJob() {
        if (shouldSkipLegacySchedule()) return;
        if (!isMemoryScheduleActive()) return;
        if (!AgentRTProp.INSTANCE.getMemory().getSchedule().getLongTerm().isEnabled()) return;
        runLongTerm();
    }

    /** 供 JobHandler memory.longTerm 调用 */
    public void runLongTerm() {
        if (!isMemoryScheduleActive()) return;
        if (!AgentRTProp.INSTANCE.getMemory().getSchedule().getLongTerm().isEnabled()) return;
        log.info("Running memory long-term job...");
        logJob("memory.longTerm", "info", "Memory long-term job started");

        try {
            int lookbackHours = AgentRTProp.INSTANCE.getMemory().getSchedule().getLongTerm().getLookbackHours();
            int maxSessions = AgentRTProp.INSTANCE.getMemory().getSchedule().getLongTerm().getMaxSessionsPerRun();

            // 遍历所有用户，不再硬编码 "usr_default"
            List<String> allUsers = MapperHolder.INSTANCE.memoryMapper.listAllUserIds();
            if (allUsers.isEmpty()) allUsers = List.of("usr_default"); // fallback

            int embeddingFilled = backfillNullEmbeddings(maxSessions);
            int consolidated = 0;
            int llmFallback = 0;
            for (String userId : allUsers) {
                if (consolidated >= maxSessions) break;
                int userConsolidated = consolidateDailyMemories(userId, maxSessions - consolidated);
                consolidated += userConsolidated;
                if (consolidated >= maxSessions) break;
                llmFallback += promoteDailyViaLlmFallback(userId, maxSessions - consolidated);
            }
            int promoted = consolidated + llmFallback;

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
                    "Memory long-term job completed: consolidated=" + consolidated +
                    " llmFallback=" + llmFallback + " embeddingFilled=" + embeddingFilled +
                    ", decay persisted " + decayed + ", archived " + archived +
                    ", auto-archived " + autoArchived + ", deleted " + expired);
        } catch (Exception e) {
            log.error("Memory long-term job error: {}", e.getMessage(), e);
            logJob("memory.longTerm", "error", "Memory long-term job error: " + e.getMessage());
        }
    }

    /**
        * 使用 LLM 对内容进行摘要，用于长期存储
     */
    private String summarizeForLongTerm(String content) {
        try {
            ChatModel chatModel = ChatModelFactory.INSTANCE.getDefaultChatModel();
            String promptText = "请从以下内容中提取值得长期保存的关键信息。" +
                    "包括：偏好、决策、重要事实、模式与规律。" +
                    "忽略临时信息和具体任务细节。" +
                    "仅输出 Markdown：以 ## 为标题，用列表归纳要点。\n\n" +
                    content;

            ChatResponse response = chatModel.call(new Prompt(List.of(
                    new SystemMessage("你是一个记忆整理助手，负责从对话记录中提取长期有价值的信息。输出必须是 Markdown。"),
                    new UserMessage(promptText)
            )));

            return com.winning.ihs.agentrt.core.memory.MemoryMarkdown.longTermSummary(
                    response.getResult().getOutput().getText());
        } catch (Exception e) {
            log.warn("LLM summarization failed: {}", e.getMessage());
            String fallback = content.length() > 200 ? content.substring(0, 200) + "..." : content;
            return com.winning.ihs.agentrt.core.memory.MemoryMarkdown.longTermSummary(fallback);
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

    private List<ChatMessage> loadSessionMessages(String sessionId) {
        try {
            if (MessageService.INSTANCE != null) {
                List<ChatMessage> cached = MessageService.INSTANCE.getMessages(sessionId);
                if (cached != null && !cached.isEmpty()) {
                    return cached;
                }
                return MessageService.INSTANCE.getMessagesFromDb(sessionId);
            }
        } catch (Exception e) {
            log.warn("Daily job: load messages failed for {}: {}", sessionId, e.getMessage());
        }
        return List.of();
    }

    /** embedding IS NULL 批量补齐 */
    private int backfillNullEmbeddings(int maxResults) {
        if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.memoryMapper == null
                || EmbeddingService.INSTANCE == null || !EmbeddingService.INSTANCE.isAvailable()) {
            return 0;
        }
        List<Memory> missing = MapperHolder.INSTANCE.memoryMapper.findNullEmbedding(maxResults);
        int filled = 0;
        for (Memory row : missing) {
            if (filled >= maxResults) break;
            if (row.getContent() == null || row.getContent().isBlank()) continue;
            try {
                if (row.getDirectory() == null || row.getUserId() == null || row.getPath() == null) continue;
                String scope = row.getWorkspaceScope() != null ? row.getWorkspaceScope() : "";
                Memory full = MapperHolder.INSTANCE.memoryMapper.getByPath(
                        row.getDirectory(), row.getUserId(), scope, row.getPath());
                if (full == null || full.getContent() == null || full.getContent().isBlank()) continue;
                float[] vec = EmbeddingService.INSTANCE.embed(full.getContent());
                if (vec == null || vec.length == 0) continue;
                full.setEmbedding(vec);
                full.setUpdatedAt(System.currentTimeMillis());
                MapperHolder.INSTANCE.memoryMapper.updateContent(full);
                filled++;
            } catch (Exception e) {
                log.warn("Embedding backfill failed for id={}: {}", row.getId(), e.getMessage());
            }
        }
        return filled;
    }

    /** Consolidator 聚类整合 daily 域 ≥24h 记忆 */
    private int consolidateDailyMemories(String userId, int maxPromoted) {
        if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.memoryMapper == null
                || MemoryService.INSTANCE == null || maxPromoted <= 0) {
            return 0;
        }
        if (!MemoryConsolidator.tryAcquireLock(userId)) {
            return 0;
        }
        int promoted = 0;
        try {
            List<Memory> refs = MapperHolder.INSTANCE.memoryMapper.findAllForDecay(userId);
            List<Memory> candidates = new ArrayList<>();
            for (Memory ref : refs) {
                if (!DailySessionLogBuilder.DAILY_DIRECTORY.equals(ref.getDirectory())) continue;
                String scope = ref.getWorkspaceScope() != null ? ref.getWorkspaceScope() : "";
                Memory full = MapperHolder.INSTANCE.memoryMapper.getByPath(
                        ref.getDirectory(), ref.getUserId(), scope, ref.getPath());
                if (full == null || full.getContent() == null || full.getContent().isBlank()) continue;
                if (!MemoryConsolidator.isOldEnough(full, 24)) continue;
                candidates.add(full);
            }
            if (candidates.size() < MemoryConsolidator.MIN_CLUSTER_SIZE) {
                return 0;
            }
            List<List<Memory>> clusters = MemoryConsolidator.cluster(candidates, 0.8);
            for (List<Memory> cluster : clusters) {
                if (promoted >= maxPromoted) break;
                MemoryConsolidator.ConsolidationResult result = MemoryConsolidator.refine(cluster, userId, DailySessionLogBuilder.DAILY_DIRECTORY);
                if (result.isSkipped()) continue;
                String clusterScope = cluster.get(0).getWorkspaceScope() != null
                        ? cluster.get(0).getWorkspaceScope() : "";
                Memory written = MemoryService.INSTANCE.writePassive("MEMORY", userId, clusterScope, result.getPath(),
                        result.getRefinedContent(), result.getType(), null);
                if (written == null) continue;
                promoted++;
                List<Memory> downgraded = MemoryConsolidator.downgrade(
                        MemoryConsolidator.findDowngradeCandidates(cluster, 0.3));
                MemoryService.INSTANCE.downgradeConfidence(downgraded);
            }
        } finally {
            MemoryConsolidator.releaseLock(userId);
        }
        return promoted;
    }

    /** Consolidator 未命中时，对单条足够长的 daily 日志做 LLM 提升（fallback） */
    private int promoteDailyViaLlmFallback(String userId, int maxPromoted) {
        if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.memoryMapper == null
                || MemoryService.INSTANCE == null || maxPromoted <= 0) {
            return 0;
        }
        int promoted = 0;
        List<Memory> refs = MapperHolder.INSTANCE.memoryMapper.findAllForDecay(userId);
        for (Memory ref : refs) {
            if (promoted >= maxPromoted) break;
            if (!DailySessionLogBuilder.DAILY_DIRECTORY.equals(ref.getDirectory())) continue;
            String scope = ref.getWorkspaceScope() != null ? ref.getWorkspaceScope() : "";
            Memory dailyMemory = MapperHolder.INSTANCE.memoryMapper.getByPath(
                    DailySessionLogBuilder.DAILY_DIRECTORY, userId, scope, ref.getPath());
            if (dailyMemory == null || dailyMemory.getContent() == null) continue;
            if (!MemoryConsolidator.isOldEnough(dailyMemory, 24)) continue;
            if (dailyMemory.getContent().length() < 80) continue;
            if (dailyMemory.getContent().matches("(?s).*Session\\s+\\S+\\s+archived at\\s+\\d{10,}.*")) {
                continue;
            }
            String promotePath = "consolidated/" + ref.getPath();
            if (MapperHolder.INSTANCE.memoryMapper.getByPath("MEMORY", userId, scope, promotePath) != null) {
                continue;
            }
            String summary = summarizeForLongTerm(dailyMemory.getContent());
            if (summary == null || summary.isBlank()) continue;
            Memory result = MemoryService.INSTANCE.writePassive("MEMORY", userId, scope, promotePath,
                    summary, MemoryType.inferFromContent(summary), null);
            if (result != null) {
                promoted++;
                log.info("Long-term LLM fallback promoted: userId={}, path={}", userId, promotePath);
            }
        }
        return promoted;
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