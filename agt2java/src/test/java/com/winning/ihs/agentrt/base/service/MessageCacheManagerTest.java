package com.winning.ihs.agentrt.base.service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import com.winning.ihs.agentrt.msg.core.ChatMessage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MessageCacheManager 单元测试 — 覆盖 cache-aside、不可变视图、append 幂等语义、
 * replace、invalidate、peek 不回源、有界淘汰等核心行为。
 */
class MessageCacheManagerTest {

    private static final String SID = "sess_1";

    private MessageCacheManager newManager() {
        return new MessageCacheManager(1000L, 60L);
    }

    private ChatMessage msg() {
        return new ChatMessage();
    }

    /** loader 计数器，便于断言回源次数。 */
    private static class CountingLoader implements Function<String, List<ChatMessage>> {
        final AtomicInteger calls = new AtomicInteger();
        private final List<ChatMessage> seed;

        CountingLoader(List<ChatMessage> seed) {
            this.seed = seed;
        }

        @Override
        public List<ChatMessage> apply(String key) {
            calls.incrementAndGet();
            return new ArrayList<>(seed);
        }
    }

    @Test
    void getMessages_loadsFromLoaderOnMiss_thenServesFromCacheOnHit() {
        MessageCacheManager mgr = newManager();
        CountingLoader loader = new CountingLoader(List.of(msg(), msg()));

        List<ChatMessage> first = mgr.getMessages(SID, loader);
        assertEquals(2, first.size());
        assertEquals(1, loader.calls.get(), "miss 应触发一次回源");

        List<ChatMessage> second = mgr.getMessages(SID, loader);
        assertEquals(2, second.size());
        assertEquals(1, loader.calls.get(), "命中不应再次回源");
    }

    @Test
    void getMessages_returnsUnmodifiableView() {
        MessageCacheManager mgr = newManager();
        List<ChatMessage> view = mgr.getMessages(SID, k -> new ArrayList<>());
        assertThrows(UnsupportedOperationException.class, () -> view.add(msg()),
                "只读视图禁止直接修改会话消息列表");
    }

    @Test
    void append_addsToAlreadyLoadedSession() {
        MessageCacheManager mgr = newManager();
        Function<String, List<ChatMessage>> emptyLoader = k -> new ArrayList<>();

        mgr.getMessages(SID, emptyLoader); // 触发加载（空）
        mgr.append(SID, msg());

        assertEquals(1, mgr.getMessages(SID, emptyLoader).size());
    }

    @Test
    void append_isNoOpWhenSessionNotLoaded_andReloadYieldsFullList() {
        MessageCacheManager mgr = newManager();
        ChatMessage persisted = msg();
        // 模拟该消息已落库：loader 回源即包含它
        CountingLoader loader = new CountingLoader(List.of(persisted));

        mgr.append(SID, persisted);            // 未加载 → no-op，避免与回源重复
        assertNull(mgr.peek(SID), "未加载会话 append 不应创建缓存条目");

        List<ChatMessage> got = mgr.getMessages(SID, loader);
        assertEquals(1, got.size(), "回源应得到全量且不重复");
    }

    @Test
    void replaceMessages_replacesEntireList() {
        MessageCacheManager mgr = newManager();
        Function<String, List<ChatMessage>> loader = k -> new ArrayList<>(List.of(msg(), msg(), msg()));
        assertEquals(3, mgr.getMessages(SID, loader).size());

        mgr.replaceMessages(SID, List.of(msg()));
        // 替换后命中缓存，不再回源
        assertEquals(1, mgr.getMessages(SID, k -> {
            throw new AssertionError("替换后不应回源");
        }).size());
    }

    @Test
    void invalidate_forcesReloadOnNextAccess() {
        MessageCacheManager mgr = newManager();
        CountingLoader loader = new CountingLoader(List.of(msg()));

        mgr.getMessages(SID, loader);
        assertEquals(1, loader.calls.get());

        mgr.invalidate(SID);
        assertNull(mgr.peek(SID), "失效后缓存应为空");

        mgr.getMessages(SID, loader);
        assertEquals(2, loader.calls.get(), "失效后再访问应重新回源");
    }

    @Test
    void peek_doesNotTriggerLoad() {
        MessageCacheManager mgr = newManager();
        assertNull(mgr.peek(SID), "peek 不应回源，未加载返回 null");
    }

    @Test
    void loadOrCreate_returnsLiveMutableList() {
        MessageCacheManager mgr = newManager();
        List<ChatMessage> live = mgr.loadOrCreate(SID, k -> new ArrayList<>());
        live.add(msg());
        // 同一会话再次获取应看到刚追加的内容（同一底层列表）
        assertEquals(1, mgr.getMessages(SID, k -> {
            throw new AssertionError("已加载不应回源");
        }).size());
        assertSame(live, mgr.loadOrCreate(SID, k -> new ArrayList<>()));
    }

    @Test
    void invalidateIfLoaded_onlyClearsWhenSessionWasLoaded() {
        MessageCacheManager mgr = newManager();
        CountingLoader loader = new CountingLoader(List.of(msg()));

        mgr.getMessages(SID, loader);
        mgr.invalidateIfLoaded(SID);
        assertNull(mgr.peek(SID), "已加载会话同步未命中应失效缓存");

        mgr.invalidateIfLoaded("other_session");
        assertEquals(1, loader.calls.get(), "未加载会话不应触发回源");

        mgr.getMessages(SID, loader);
        assertEquals(2, loader.calls.get(), "失效后再次访问应回源");
    }

    @Test
    void eviction_isBoundedByMaximumSize() {
        MessageCacheManager mgr = new MessageCacheManager(100L, 60L);
        for (int i = 0; i < 1000; i++) {
            mgr.getMessages("s_" + i, k -> new ArrayList<>(List.of(msg())));
        }
        mgr.cleanUp(); // 强制执行 Caffeine 待处理淘汰，使 size 收敛
        assertTrue(mgr.size() <= 100,
                "有界缓存 cleanUp 后会话数应不超过上限，实际=" + mgr.size());
    }
}
