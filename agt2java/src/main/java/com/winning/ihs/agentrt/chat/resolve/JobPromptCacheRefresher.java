package com.winning.ihs.agentrt.chat.resolve;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * {@link JobPrompt} 缓存定时刷新器 — 周期 10s 重拉 JobApi 数据 + 合并 internal.* builtin job，
 * 避免每轮 LLM 调用都扫盘。始终装配（不受 {@code agentrt.job.enabled} 限制），
 * 因为 builtin job（memory.* / internal.*）的可观测性独立于 job 子系统启停。
 */
@Component
public class JobPromptCacheRefresher {

    private static final Logger log = LoggerFactory.getLogger(JobPromptCacheRefresher.class);

    @Scheduled(fixedDelayString = "${agentrt.job.prompt-cache-refresh-ms:10000}",
            initialDelayString = "${agentrt.job.prompt-cache-refresh-ms:10000}")
    public void refreshTick() {
        try {
            JobPrompt.refreshCacheIfDirty();
        } catch (Exception e) {
            log.debug("JobPromptCacheRefresher tick failed: {}", e.getMessage());
        }
    }
}
