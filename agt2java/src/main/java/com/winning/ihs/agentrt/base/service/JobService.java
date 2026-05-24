package com.winning.ihs.agentrt.base.service;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;

import com.winning.ihs.agentrt.base.model.JobLog;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.Session;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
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

                // 归档 session 概要到 memory
                String archivePath = "daily/" + new java.text.SimpleDateFormat("yyyy-MM-dd").format(session.getUpdatedAt());
                MemoryService.INSTANCE.archiveSession(session.getId(), session.getUserId(), archivePath);
                processed++;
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

            // 扫描每日记忆条目，查找值得提升为长期记忆的内容
            List<String> dailyPaths = MapperHolder.INSTANCE.memoryMapper.listPaths("daily", "usr_default");
            List<String> memoryPaths = MapperHolder.INSTANCE.memoryMapper.listPaths("MEMORY", "usr_default");

            log.info("Long-term job: {} daily entries, {} MEMORY entries", dailyPaths.size(), memoryPaths.size());

            // 对每条每日记忆，判断是否值得提升
            int promoted = 0;
            for (String path : dailyPaths) {
                if (promoted >= maxSessions) break;
                Memory dailyMemory = MapperHolder.INSTANCE.memoryMapper.getByPath("daily", "usr_default", path);
                if (dailyMemory == null || dailyMemory.getContent() == null) continue;

                // 简单启发式：内容超过 500 字符的条目值得提升
                // 完整实现：使用 LLM 决定哪些内容值得长期保存
                if (dailyMemory.getContent().length() > 500) {
                    String summary = summarizeForLongTerm(dailyMemory.getContent());
                    if (summary != null && !summary.isEmpty()) {
                        MemoryService.INSTANCE.write("MEMORY", "usr_default",
                                "consolidated/" + path, summary);
                        promoted++;
                    }
                }
            }

            logJob("memory.longTerm", "info",
                    "Memory long-term job completed: promoted " + promoted + " entries");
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