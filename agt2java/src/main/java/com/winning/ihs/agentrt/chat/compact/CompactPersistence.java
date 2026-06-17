package com.winning.ihs.agentrt.chat.compact;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.Compact;
import com.winning.ihs.agentrt.core.project.Storage;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 压缩上下文持久化 — 遵循 agentrt.store 开关双模式（对齐 MessagePersistenceService）。
 * - disk 模式：CompactContext 整体写 {root}/compact/{sessionId}.json（保留 generation 等元数据）。
 * - db 模式：写入 agentrt_compact 表，先查是否已存在行，再决定 INSERT/UPDATE。
 * 写入失败不阻塞主循环——内存数据仍有效。
 */
public class CompactPersistence {

    private static final Logger log = LoggerFactory.getLogger(CompactPersistence.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    /** 磁盘存储 key 前缀：{root}/compact/{sessionId}.json */
    private static final String DISK_NAMESPACE = "compact";

    private static String[] diskKey(String sessionId) {
        return new String[]{DISK_NAMESPACE, sessionId};
    }

    /** 同步保存：disk 模式写文件，db 模式写表（INSERT or UPDATE） */
    public void save(String sessionId, CompactContext ctx) {
        if (Storage.isDisk()) {
            try {
                Storage.write(diskKey(sessionId), ctx);
                log.debug("[CompactPersist] DISK write: session={}", sessionId);
            } catch (Exception e) {
                log.warn("[CompactPersist] DISK 写入失败（不影响运行）: session={}, error={}", sessionId, e.getMessage());
            }
            return;
        }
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

    /** 加载：disk 模式读文件，db 模式反序列化 compact_data JSON → CompactContext */
    public CompactContext load(String sessionId) {
        if (Storage.isDisk()) {
            try {
                return Storage.read(diskKey(sessionId), CompactContext.class);
            } catch (Storage.NotFoundError e) {
                return null;
            } catch (Exception e) {
                log.warn("[CompactPersist] DISK 加载失败: session={}, error={}", sessionId, e.getMessage());
                return null;
            }
        }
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

    /** 删除会话的压缩上下文：disk 模式删文件，db 模式删表行 */
    public void delete(String sessionId) {
        if (Storage.isDisk()) {
            Storage.remove(diskKey(sessionId));
            return;
        }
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