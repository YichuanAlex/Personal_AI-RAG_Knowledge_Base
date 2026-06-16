package com.winning.ihs.agentrt.chat.compact;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.Compact;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 压缩上下文 DB 持久化 — 将 CompactContext 写入 agentrt_compact 表。
 * 写入策略：先查是否已存在行，再决定 INSERT/UPDATE。
 * DB 写入失败不阻塞主循环——内存数据仍有效。
 */
public class CompactPersistence {

    private static final Logger log = LoggerFactory.getLogger(CompactPersistence.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    /** 同步保存：写入 DB（INSERT or UPDATE）；standalone 无 DB 时仅依赖内存缓存 */
    public void save(String sessionId, CompactContext ctx) {
        if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.compactMapper == null) {
            return;
        }
        try {
            Compact existing = MapperHolder.INSTANCE.compactMapper.selectBySessionId(sessionId);
            Compact row = toRow(sessionId, ctx);

            if (existing != null) {
                row.setCreatedAt(existing.getCreatedAt()); // 保留首次创建时间
                MapperHolder.INSTANCE.compactMapper.updateRow(row);
                log.debug("[CompactPersist] UPDATE: session={}", sessionId);
            } else {
                MapperHolder.INSTANCE.compactMapper.insertRow(row);
                log.debug("[CompactPersist] INSERT: session={}", sessionId);
            }
        } catch (Exception e) {
            log.warn("[CompactPersist] DB 写入失败（不影响运行）: session={}, error={}", sessionId, e.getMessage());
        }
    }

    /** 异步保存：不阻塞主推理循环 */
    public CompletableFuture<Void> saveAsync(String sessionId, CompactContext ctx) {
        return CompletableFuture.runAsync(() -> save(sessionId, ctx));
    }

    /** 从 DB 加载：反序列化 compact_data JSON → CompactContext */
    public CompactContext load(String sessionId) {
        if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.compactMapper == null) {
            return null;
        }
        try {
            Compact row = MapperHolder.INSTANCE.compactMapper.selectBySessionId(sessionId);
            if (row == null) return null;

            List<ChatMessage> msgs = JSON.readValue(row.getCompactData(),
                    JSON.getTypeFactory().constructCollectionType(List.class, ChatMessage.class));

            return new CompactContext(msgs, row.getLastCoveredMsgId(),
                    row.getLayer(), row.getTokenCount(),
                    row.getCompactAt());
        } catch (Exception e) {
            log.warn("[CompactPersist] DB 加载失败: session={}, error={}", sessionId, e.getMessage());
            return null;
        }
    }

    /** 删除会话的压缩上下文行 */
    public void delete(String sessionId) {
        if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.compactMapper == null) {
            return;
        }
        try {
            MapperHolder.INSTANCE.compactMapper.deleteBySessionId(sessionId);
        } catch (Exception e) {
            log.warn("[CompactPersist] DB 删除失败: session={}, error={}", sessionId, e.getMessage());
        }
    }

    /** CompactContext → CompactContextRow 转换 */
    private Compact toRow(String sessionId, CompactContext ctx) {
        try {
            String compactJson = JSON.writeValueAsString(ctx.getCompactMessages());
            Long now = System.currentTimeMillis();

            Compact row = new Compact();
            row.setSessionId(sessionId);
            row.setCompactData(compactJson);
            row.setLastCoveredMsgId(ctx.getLastOriginalMsgId());
            row.setLayer(ctx.getLayer());
            row.setTokenCount(ctx.getTokenCount());
            row.setCompactAt(now);
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            return row;
        } catch (Exception e) {
            log.error("[CompactPersist] JSON 序列化失败: session={}", sessionId, e);
            throw new RuntimeException("CompactContext serialization failed", e);
        }
    }
}