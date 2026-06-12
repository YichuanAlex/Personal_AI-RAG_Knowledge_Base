package com.winning.ihs.agentrt.base.service;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.stats.CacheStats;

import com.winning.ihs.agentrt.msg.core.ChatMessage;


/**
 * 消息缓存管理器 — 会话消息的进程内热缓存（cache-aside + 有界淘汰）。
 *
 * <p>设计要点（详见 docs/设计方案/消息缓存.md）：
 * <ul>
 *   <li>底层 Caffeine：{@code maximumSize} + {@code expireAfterAccess}，自动淘汰，避免无界增长；</li>
 *   <li>读路径 cache-aside：miss 时通过调用方传入的 loader 回源 DB，杜绝冷启动/重启后历史丢失；</li>
 *   <li>写穿透前提下，缓存为「只读重建型」缓存——淘汰即丢弃，下次 miss 回源重建，无需淘汰前 flush；</li>
 *   <li>内层使用 {@link CopyOnWriteArrayList}，保证并发读写与迭代安全；</li>
 *   <li>不持有 {@code MessagePersistenceService}，回源 loader 由门面层注入，避免循环依赖。</li>
 * </ul>
 */
@Service
public class MessageCacheManager {

    private static final Logger log = LoggerFactory.getLogger(MessageCacheManager.class);

    private final Cache<String, List<ChatMessage>> cache;

    public MessageCacheManager(
            @Value("${agentrt.cache.max-sessions:1000}") long maxSessions,
            @Value("${agentrt.cache.ttl-minutes:60}") long ttlMinutes) {
        this.cache = Caffeine.newBuilder()
                .maximumSize(maxSessions)
                .expireAfterAccess(Duration.ofMinutes(ttlMinutes))
                .recordStats()
                .build();
        log.info("MessageCacheManager initialized: maxSessions={}, ttlMinutes={}", maxSessions, ttlMinutes);
    }

    /**
     * cache-aside 读取：命中返回缓存，miss 时通过 loader 回源 DB 并写入缓存。
     * 返回只读视图，禁止调用方直接修改会话消息列表（写入须走落库 API）。
     */
    public List<ChatMessage> getMessages(String sessionId, Function<String, List<ChatMessage>> loader) {
        return Collections.unmodifiableList(loadOrCreate(sessionId, loader));
    }

    /**
     * 返回会话的可变内部列表（cache-aside 回源）。
     * 仅供门面/持久化层在「写穿透」场景内部使用，外部读取请用 {@link #getMessages}。
     */
    List<ChatMessage> loadOrCreate(String sessionId, Function<String, List<ChatMessage>> loader) {
        return cache.get(sessionId, k -> new CopyOnWriteArrayList<>(loader.apply(k)));
    }

    /**
     * 向<b>已加载</b>的会话缓存追加一条消息；会话尚未加载时不操作
     * （下次 cache-aside 读取会回源，得到含该消息的全量列表，避免重复追加）。
     * 落库由调用方负责（写穿透），本方法仅维护缓存。
     */
    public void append(String sessionId, ChatMessage message) {
        List<ChatMessage> cached = cache.getIfPresent(sessionId);
        if (cached != null) {
            cached.add(message);
        }
    }

    /**
     * 仅查看缓存中已加载的会话列表，不触发回源；未加载返回 {@code null}。
     * 用于 part 同步、消息原地更新等「缓存有才同步」的场景。
     */
    List<ChatMessage> peek(String sessionId) {
        return cache.getIfPresent(sessionId);
    }

    /** 全量替换会话消息列表（压缩管道返回替换后的消息）。 */
    public void replaceMessages(String sessionId, List<ChatMessage> newMessages) {
        cache.put(sessionId, new CopyOnWriteArrayList<>(newMessages));
    }

    /** 失效会话缓存（会话删除、写穿透未命中时调用）。 */
    public void invalidate(String sessionId) {
        cache.invalidate(sessionId);
    }

    /**
     * 写穿透未能同步到已加载缓存时失效会话，迫使下次 {@link #getMessages} 从 DB 回源。
     * 仅在缓存已加载但目标消息/分片不在列表中时调用；未加载（peek 为 null）时无需失效。
     */
    public void invalidateIfLoaded(String sessionId) {
        if (cache.getIfPresent(sessionId) != null) {
            cache.invalidate(sessionId);
            log.debug("Session cache invalidated after sync miss: session={}", sessionId);
        }
    }

    /** 缓存运行统计（命中率/淘汰数/加载耗时等），用于可观测性。 */
    public CacheStats stats() {
        return cache.stats();
    }

    /** 当前缓存的会话数（估算值）。 */
    public long size() {
        return cache.estimatedSize();
    }

    /** 立即执行 Caffeine 待处理的淘汰/过期维护（用于测试与运维诊断）。 */
    void cleanUp() {
        cache.cleanUp();
    }
}
