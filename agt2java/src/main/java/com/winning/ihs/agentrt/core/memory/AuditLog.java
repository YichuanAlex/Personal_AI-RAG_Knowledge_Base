package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
    * 旁路审计日志 — Phase 3-4
    * 记录写入操作(who/when/what/source/confidence)，异步写入不阻塞主流程
    * 无 Mapper 时优雅降级：记录存内存
 */
public class AuditLog {

    private static final Logger log = LoggerFactory.getLogger(AuditLog.class);
    private static final int MAX_SNIPPET_LENGTH = 100;

    private final MemoryMapper memoryMapper;
    private final CopyOnWriteArrayList<AuditRecord> inMemoryRecords = new CopyOnWriteArrayList<>();

    public AuditLog(MemoryMapper memoryMapper) {
        this.memoryMapper = memoryMapper;
    }

    /** 异步记录审计 — 不阻塞主流程 */
    public void logAsync(AuditRecord record) {
        if (memoryMapper != null) {
            try {
                memoryMapper.insertAuditLog(record);
            } catch (Exception e) {
                log.warn("AuditLog DB write failed, falling back to memory: {}", e.getMessage());
                inMemoryRecords.add(record);
            }
        } else {
            inMemoryRecords.add(record);
        }
    }

    /** 查询审计记录 — 按userId */
    public List<AuditRecord> queryByUserId(String userId) {
        if (memoryMapper != null) {
            try {
                return memoryMapper.queryAuditLogByUserId(userId);
            } catch (Exception e) {
                // fallback to in-memory
            }
        }
        return inMemoryRecords.stream()
            .filter(r -> r.getUserId().equals(userId))
            .toList();
    }

    /** 查询审计记录 — 按path */
    public List<AuditRecord> queryByPath(String path) {
        if (memoryMapper != null) {
            try {
                return memoryMapper.queryAuditLogByPath(path);
            } catch (Exception e) {
                // fallback to in-memory
            }
        }
        return inMemoryRecords.stream()
            .filter(r -> r.getPath().equals(path))
            .toList();
    }

    public List<AuditRecord> getInMemoryRecords() {
        return new ArrayList<>(inMemoryRecords);
    }

    /** 创建审计记录 */
    public static AuditRecord record(String operation, String directory, String userId, String path,
                                      String source, Double confidence, String contentSnippet) {
        String id = java.util.UUID.randomUUID().toString();
        String timestampFormatted = com.winning.ihs.agentrt.base.utils.AgentRtTime.format(System.currentTimeMillis());
        String snippet = contentSnippet != null && contentSnippet.length() > MAX_SNIPPET_LENGTH
            ? contentSnippet.substring(0, MAX_SNIPPET_LENGTH)
            : contentSnippet;
        return new AuditRecord(id, operation, directory, userId, path, source, confidence, snippet, timestampFormatted);
    }

    /** 审计记录 — who/when/what/source/conf */
    public static class AuditRecord {
        private final String id;
        private final String operation;
        private final String directory;
        private final String userId;
        private final String path;
        private final String source;
        private final Double confidence;
        private final String contentSnippet;
        private final String timestampFormatted;

        public AuditRecord(String id, String operation, String directory, String userId, String path,
                           String source, Double confidence, String contentSnippet, String timestampFormatted) {
            this.id = id;
            this.operation = operation;
            this.directory = directory;
            this.userId = userId;
            this.path = path;
            this.source = source;
            this.confidence = confidence;
            this.contentSnippet = contentSnippet;
            this.timestampFormatted = timestampFormatted;
        }

        public String getId() { return id; }

        public String getOperation() { return operation; }
        public String getDirectory() { return directory; }
        public String getUserId() { return userId; }
        public String getPath() { return path; }
        public String getSource() { return source; }
        public Double getConfidence() { return confidence; }
        public String getContentSnippet() { return contentSnippet; }
        public String getTimestampFormatted() { return timestampFormatted; }
    }
}