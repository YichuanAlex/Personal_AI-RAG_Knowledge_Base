package com.winning.ihs.agentrt.core.shedule;

import com.winning.ihs.agentrt.base.service.JobService;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.config.JobProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 记忆定时刷新调度器 — 长期/短期记忆的日常整理与归档。
 * 当 job 框架启用时跳过（由 JobHandler 接管调度），否则作为兜底直接调度。
 */
@Component
public class MemoryRefreshScheduler {

    private static final Logger log = LoggerFactory.getLogger(MemoryRefreshScheduler.class);

    private final JobProperties jobProperties;

    @Autowired
    public MemoryRefreshScheduler(JobProperties jobProperties) {
        this.jobProperties = jobProperties != null ? jobProperties : new JobProperties();
    }

    /** 每日记忆整理 — 扫描近期 session 并写入摘要记忆，默认间隔 5 分钟 */
    @Scheduled(fixedDelayString = "${agentrt.memory.schedule.daily.intervalMinutes:300000}")
    public void dailyJob() {
        if (jobProperties.isEnabled()) return;
        if (!AgentRTProp.INSTANCE.getMemory().getSchedule().getDaily().isEnabled()) return;
        if (JobService.INSTANCE == null) return;
        JobService.INSTANCE.runDaily();
    }

    /** 长期记忆提取 — LLM 摘要提升、衰减、归档，默认间隔 10 分钟 */
    @Scheduled(fixedDelayString = "${agentrt.memory.schedule.longTerm.intervalMinutes:600000}")
    public void longTermJob() {
        if (jobProperties.isEnabled()) return;
        if (!AgentRTProp.INSTANCE.getMemory().getSchedule().getLongTerm().isEnabled()) return;
        if (JobService.INSTANCE == null) return;
        JobService.INSTANCE.runLongTerm();
    }
}