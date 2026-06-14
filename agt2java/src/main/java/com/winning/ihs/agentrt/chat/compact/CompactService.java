package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 压缩上下文管理门面 — 内存缓存 + DB 持久化 + LLM 拼接路径。
 * 核心方法：
 * - getLLMMessages(): 拼接 compactMessages + 新原始消息（LLM 读取路径）
 * - save(): 压缩完成后保存（内存立即 + DB 异步）
 * - loadFromDb(): 会话恢复时从 DB 加载到内存
 * - clear(): 清除（会话删除时）
 */
@Service
public class CompactService {

    public CompactService() { INSTANCE = this; }
    public static volatile CompactService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(CompactService.class);

    /** 内存缓存：sessionId → CompactContext */
    private final ConcurrentHashMap<String, CompactContext> cache = new ConcurrentHashMap<>();

    /** DB 持久化 */
    private final CompactPersistence persistence = new CompactPersistence();

    // ===== LLM 读取路径 =====

    /**
     * 获取 LLM 可见的消息列表。
     * 拼接逻辑：
     * 1. 如果无压缩上下文 → 返回原始消息（和之前一样）
     * 2. 如果有压缩上下文 → compactMessages + 原始消息中位于 lastOriginalMsgId 之后的消息（按列表序号，非字符串比较）
     */
    public List<ChatMessage> getLLMMessages(String sessionId) {
        CompactContext ctx = cache.get(sessionId);

        if (ctx == null) {
            // 惰性加载：内存缓存无数据时，尝试从 DB 恢复（服务重启后冷启动）
            loadFromDb(sessionId);
            ctx = cache.get(sessionId);
        }

        if (ctx == null) {
            return new ArrayList<>(MessageService.INSTANCE.getMessages(sessionId));
        }

        List<ChatMessage> originals = MessageService.INSTANCE.getMessages(sessionId);
        List<ChatMessage> result = new ArrayList<>(ctx.getCompactMessages());

        String lastId = ctx.getLastOriginalMsgId();
        if (lastId != null) {
            int lastIdx = findMessageIndexById(originals, lastId);
            if (lastIdx >= 0) {
                for (int i = lastIdx + 1; i < originals.size(); i++) {
                    result.add(originals.get(i));
                }
            } else {
                // ID 未命中时按 createdAt 兜底（兼容非单调 ID）
                Long lastCreatedAt = findCreatedAtById(originals, lastId);
                if (lastCreatedAt != null) {
                    for (ChatMessage msg : originals) {
                        if (msg.getInfo() != null && msg.getInfo().getCreatedAt() != null
                                && msg.getInfo().getCreatedAt() > lastCreatedAt) {
                            result.add(msg);
                        }
                    }
                } else {
                    // lastOriginalMsgId 在原始列表中完全找不到：用 compacted 消息，不追加任何原始消息
                    // 避免 addAll(originals) 导致上下文膨胀（compactMessages + 全量 originals）
                    log.warn("[CompactCtx] lastOriginalMsgId={} 在原始消息列表中未找到且无 createdAt "
                            + "兜底，仅返回 compact 消息（不追加原始消息），session={}",
                            lastId, sessionId);
                }
            }
        } else {
            // lastOriginalMsgId 为空：仅返回 compact 消息，不追加全量原始消息
            // 避免 N 倍膨胀的恶性循环（compactMessages + 全量 originals → 溢出 → 再压缩）
            log.warn("[CompactCtx] lastOriginalMsgId 为空，仅返回 compact 消息（不追加原始消息），"
                    + "session={}", sessionId);
        }

        log.debug("[CompactCtx] LLM 拼接: session={}, compact={}msgs, new={}msgs, total={}msgs",
                sessionId, ctx.getCompactMessages().size(),
                result.size() - ctx.getCompactMessages().size(), result.size());

        return result;
    }

    // ===== 压缩完成后保存 =====

    /**
     * 保存压缩结果 — 内存立即写入 + DB 异步写入。
     * 内存写入保证 LLM 下一 Turn 立即可用；
     * DB 异步写入不阻塞主循环，失败也不影响运行。
     */
    public void save(String sessionId, PipelineResult pipelineResult) {
        if (pipelineResult == null || pipelineResult.getResultMessages() == null) {
            log.warn("[CompactCtx] 管道结果为空，跳过保存: session={}", sessionId);
            return;
        }

        CompactContext ctx = CompactContext.fromPipelineResult(pipelineResult);
        saveWithGeneration(sessionId, ctx);
    }

    /** 直接保存 CompactContext（用于 ensureUserMessagePreserved 修正后） */
    public void save(String sessionId, CompactContext ctx) {
        if (ctx == null) {
            log.warn("[CompactCtx] CompactContext 为空，跳过保存: session={}", sessionId);
            return;
        }
        saveWithGeneration(sessionId, ctx);
    }

    private void saveWithGeneration(String sessionId, CompactContext ctx) {
        CompactContext old = cache.get(sessionId);
        int generation = old != null ? old.getGeneration() + 1 : 1;
        ctx.setGeneration(generation);
        if (generation >= 3) {
            log.warn("[CompactCtx] 多链压缩 generation={} session={}，长会话事实保真可能衰减", generation, sessionId);
        }
        cache.put(sessionId, ctx);
        persistence.saveAsync(sessionId, ctx);

        log.info("[CompactCtx] 保存完成: session={}, layer={}, generation={}, compact={}msgs, lastOriginalId={}, tokens={}",
                sessionId, ctx.getLayer(), ctx.getGeneration(), ctx.getCompactMessages().size(),
                ctx.getLastOriginalMsgId(), ctx.getTokenCount());
    }

    // ===== 会话恢复 =====

    /** 从 DB 加载压缩上下文到内存。用于：服务重启后恢复、会话冷启动。 */
    public void loadFromDb(String sessionId) {
        CompactContext ctx = persistence.load(sessionId);
        if (ctx != null) {
            cache.put(sessionId, ctx);
            log.info("[CompactCtx] DB 加载完成: session={}, layer={}, msgs={}",
                    sessionId, ctx.getLayer(), ctx.getCompactMessages().size());
        }
    }

    // ===== 清除 =====

    /** 清除会话的压缩上下文（内存 + DB）。用于：会话删除、reset 命令。 */
    public void clear(String sessionId) {
        cache.remove(sessionId);
        persistence.delete(sessionId);
        log.info("[CompactCtx] 清除完成: session={}", sessionId);
    }

    /** 仅清除内存缓存（DB 保留）。用于：会话结束但需保留历史。 */
    public void clearCache(String sessionId) {
        cache.remove(sessionId);
    }

    /** 是否有压缩上下文 */
    public boolean hasCompact(String sessionId) {
        return cache.containsKey(sessionId);
    }

    private static int findMessageIndexById(List<ChatMessage> messages, String messageId) {
        for (int i = 0; i < messages.size(); i++) {
            ChatMessage msg = messages.get(i);
            if (msg.getInfo() != null && messageId.equals(msg.getInfo().getId())) {
                return i;
            }
        }
        return -1;
    }

    private static Long findCreatedAtById(List<ChatMessage> messages, String messageId) {
        for (ChatMessage msg : messages) {
            if (msg.getInfo() != null && messageId.equals(msg.getInfo().getId())) {
                return msg.getInfo().getCreatedAt();
            }
        }
        return null;
    }
}