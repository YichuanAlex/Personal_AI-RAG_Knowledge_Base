package com.winning.ihs.agentrt.tools.web;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.time.Duration;

/** 引擎暂停管理 — 验证码检测后暂停引擎，Caffeine 缓存自动过期恢复。 */
public class EngineSuspendManager {

    /** 暂停记录：key=引擎名，value=暂停截止时间戳(epoch ms) */
    private final Cache<String, Long> suspendCache = Caffeine.newBuilder()
            .expireAfterWrite(Duration.ofHours(24))    // 最长暂停 24h 后自动过期恢复
            .maximumSize(20)
            .build();

    /** 默认暂停时长（秒） */
    private static final int DEFAULT_SUSPEND_SECONDS = 86400; // 24h

    /** 暂停引擎 — 检测到验证码等异常后调用 */
    public void suspend(String engine) {
        suspend(engine, DEFAULT_SUSPEND_SECONDS);
    }

    /** 暂停引擎，指定时长 */
    public void suspend(String engine, int seconds) {
        long until = System.currentTimeMillis() + seconds * 1000L;
        suspendCache.put(engine, until);
    }

    /** 引擎是否暂停中 */
    public boolean isSuspended(String engine) {
        Long until = suspendCache.getIfPresent(engine);
        if (until == null) return false;
        if (System.currentTimeMillis() > until) {
            suspendCache.invalidate(engine); // 已过暂停期，清除记录
            return false;
        }
        return true;
    }

    /** 手动恢复引擎 */
    public void resume(String engine) {
        suspendCache.invalidate(engine);
    }
}
