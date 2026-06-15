package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.*;
import com.winning.ihs.agentrt.core.memory.model.MemoryStatus;

import com.winning.ihs.agentrt.core.memory.Tokenizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.*;

public class MemoryService {
    private static final Logger log = LoggerFactory.getLogger(MemoryService.class);
    public static volatile MemoryService INSTANCE;

    private MemoryStore store;
    private MemoryConfig config;

    public MemoryStore getStore() { return store; }
    public MemoryConfig getConfig() { return config; }

    public MemoryService() { INSTANCE = this; }

    public void init(MemoryStore store, MemoryConfig config) {
        this.store = store;
        this.config = config;
    }

    // ==================== 写入 ====================

    public Memory write(String userId, String scope, MemoryType type, String content, String chapter) {
        // 安全检查
        ContentScanner.ScanResult scan = ContentScanner.scan(content);
        if (!scan.isSafe()) {
            log.warn("Memory write blocked by ContentScanner: {}", scan.getReasons());
            return null;
        }

        // 内容长度校验
        int maxLen = type == MemoryType.PROJECT_PORTRAIT
            ? config.getWrite().getPortraitMaxContentLength()
            : config.getWrite().getMaxContentLength();
        if (content.length() > maxLen) {
            content = content.substring(0, maxLen);
        }

        // 画像特殊处理：更新指定章节
        if (type == MemoryType.PROJECT_PORTRAIT && chapter != null) {
            return writePortraitChapter(userId, scope, chapter, content);
        }

        // scope：用户层强制 global
        if (type.isUserLevel()) scope = MemoryWorkspaceScope.forUserLevel();

        // 生成 embedding
        float[] embedding = generateEmbedding(content);

        // 去重检查（需要有效的 embedding）
        if (embedding != null && embedding.length > 0) {
            Memory similar = store.findSimilar(userId, scope, type, embedding);
            if (similar != null && cosineSimilarity(similar.getEmbeddingVector(), embedding) > config.getWrite().getDeduplicationThreshold()) {
                similar.setContent(content);
                similar.setEmbeddingVector(embedding);
                similar.setUpdatedAt(Instant.now());
                store.update(similar);
                return similar;
            }
        }

        // 新增
        Memory memory = new Memory();
        memory.setUserId(userId);
        memory.setWorkspaceScope(scope);
        memory.setType(type);
        memory.setContent(content);
        memory.setEmbeddingVector(embedding);
        memory.setConfidence(1.0);
        memory.setStatusEnum(MemoryStatus.ACTIVE);
        memory.setCreatedAt(Instant.now());
        memory.setUpdatedAt(Instant.now());
        store.insert(memory);
        return memory;
    }

    public List<Memory> batchWrite(List<Memory> entries) {
        List<Memory> written = new ArrayList<>();
        for (Memory entry : entries) {
            try {
                if (entry.getContent() == null || entry.getContent().isBlank()) continue;
                if (entry.getCreatedAt() == null) entry.setCreatedAt(Instant.now());
                if (entry.getUpdatedAt() == null) entry.setUpdatedAt(Instant.now());
                if (entry.getEmbeddingVector() == null) {
                    entry.setEmbeddingVector(generateEmbedding(entry.getContent()));
                }
                store.insert(entry);
                written.add(entry);
            } catch (Exception e) {
                log.error("batchWrite entry failed: {}", e.getMessage());
            }
        }
        return written;
    }

    public void archive(Long memoryId) {
        store.archiveById(memoryId);
    }

    // ==================== 画像 ====================

    private Memory writePortraitChapter(String userId, String scope, String chapter, String chapterContent) {
        Memory portrait = store.findPortrait(userId, scope);
        String fullContent;
        if (portrait == null) {
            fullContent = buildPortraitTemplate(chapter, chapterContent);
            portrait = new Memory();
            portrait.setUserId(userId);
            portrait.setWorkspaceScope(scope);
            portrait.setType(MemoryType.PROJECT_PORTRAIT);
            portrait.setContent(fullContent);
            portrait.setEmbeddingVector(generateEmbedding(fullContent));
            portrait.setConfidence(1.0);
            portrait.setStatusEnum(MemoryStatus.ACTIVE);
            portrait.setCreatedAt(Instant.now());
            portrait.setUpdatedAt(Instant.now());
            store.insert(portrait);
        } else {
            fullContent = replaceChapter(portrait.getContent(), chapter, chapterContent);
            portrait.setContent(fullContent);
            portrait.setEmbeddingVector(generateEmbedding(fullContent));
            portrait.setUpdatedAt(Instant.now());
            store.update(portrait);
        }
        return portrait;
    }

    public Memory getPortrait(String userId, String scope) {
        return store.findPortrait(userId, scope);
    }

    public Memory updatePortraitChapter(String userId, String scope, String chapter, String content) {
        return writePortraitChapter(userId, scope, chapter, content);
    }

    // ==================== 读取 ====================

    public List<Memory> loadPin(String userId) {
        return store.findPin(userId, 3);
    }

    public List<Memory> loadForPreload(String userId, String scope, String query) {
        float[] queryVector = generateEmbedding(query);
        List<Memory> vectorResults;

        if (queryVector != null && queryVector.length > 0) {
            vectorResults = store.searchByVector(userId, scope, queryVector, config.getPreload().getMaxEntries() * 2);
        } else {
            // 降级：向量不可用时使用文本搜索
            log.info("Embedding unavailable for preload, falling back to text search");
            vectorResults = store.searchByText(userId, scope, query, config.getPreload().getMaxEntries() * 2);
        }

        // 向量搜索结果为空时也降级到文本搜索
        if (vectorResults.isEmpty() && (queryVector != null && queryVector.length > 0)) {
            List<Memory> textResults = store.searchByText(userId, scope, query, config.getPreload().getMaxEntries() * 2);
            if (!textResults.isEmpty()) {
                log.debug("Vector search returned empty, using text search results");
                vectorResults = textResults;
            }
        }

        List<Memory> longTerm = vectorResults.stream()
            .filter(m -> m.getType() != null && m.getType().isLongTerm())
            .limit(8)
            .toList();
        List<Memory> shortTerm = vectorResults.stream()
            .filter(m -> m.getType() != null && m.getType().isShortTerm())
            .limit(config.getPreload().getShortTermMaxEntries())
            .toList();

        List<Memory> combined = new ArrayList<>(longTerm);
        combined.addAll(shortTerm);

        int totalTokens = 0;
        List<Memory> result = new ArrayList<>();
        for (Memory m : combined) {
            int tokens = Tokenizer.estimateTokens(m.getContent());
            if (totalTokens + tokens > config.getPreload().getMaxTokens()) break;
            if (result.size() >= config.getPreload().getMaxEntries()) break;
            result.add(m);
            totalTokens += tokens;
        }

        if (!result.isEmpty()) {
            touchAccessed(result.stream().map(Memory::getId).toList());
        }

        return result;
    }

    public List<Memory> search(String userId, String scope, String query,
                               List<MemoryType> types, boolean includeArchived, int limit) {
        List<Memory> results;
        float[] queryVector = generateEmbedding(query);

        if (queryVector != null && queryVector.length > 0) {
            List<MemoryType> effectiveTypes = types != null && !types.isEmpty() ? types : List.of(MemoryType.values());
            results = store.searchFiltered(userId, scope, queryVector, effectiveTypes, includeArchived, limit);

            // 向量搜索无结果时降级到文本搜索
            if (results.isEmpty()) {
                List<Memory> textResults = store.searchByText(userId, scope, query, limit);
                if (!textResults.isEmpty()) {
                    log.debug("Vector search returned empty, falling back to text search");
                    results = textResults;
                }
            }
        } else {
            // 降级：向量不可用时直接使用文本搜索
            log.info("Embedding unavailable for search, falling back to text search");
            results = store.searchByText(userId, scope, query, limit);
        }

        if (!results.isEmpty()) {
            touchAccessed(results.stream().map(Memory::getId).toList());
        }
        return results;
    }

    public List<Map<String, Object>> searchSession(String userId, String query, String sessionId, int limit) {
        // session_search 走消息表
        List<Map<String, Object>> results = new ArrayList<>();
        try {
            if (sessionId != null && !sessionId.isBlank()) {
                // 搜索指定 session
                searchInSession(sessionId, query, limit, results);
            } else if (MapperHolder.INSTANCE != null && MapperHolder.INSTANCE.sessionMapper != null) {
                // 搜索用户最近 session
                long cutoff = Instant.now().minus(7, java.time.temporal.ChronoUnit.DAYS).toEpochMilli();
                var sessions = MapperHolder.INSTANCE.sessionMapper.listByUser(userId, 0);
                int count = 0;
                for (var session : sessions) {
                    if (results.size() >= limit || count >= 20) break;
                    searchInSession(session.getId(), query, limit - results.size(), results);
                    count++;
                }
            }
        } catch (Exception e) {
            log.warn("searchSession failed: {}", e.getMessage());
        }
        return results;
    }

    private void searchInSession(String sessionId, String query, int limit, List<Map<String, Object>> results) {
        List<com.winning.ihs.agentrt.msg.core.ChatMessage> messages = MessageService.INSTANCE.getMessages(sessionId);
        if (messages == null) return;
        String lowerQuery = query.toLowerCase();
        for (var msg : messages) {
            if (results.size() >= limit) break;
            if (msg.getParts() == null) continue;
            for (var part : msg.getParts()) {
                String text = part.getText();
                if (text != null && text.toLowerCase().contains(lowerQuery)) {
                    Map<String, Object> item = new java.util.LinkedHashMap<>();
                    item.put("session_id", sessionId);
                    item.put("role", msg.getInfo() != null ? msg.getInfo().getRole() : "unknown");
                    item.put("content", text.length() > 500 ? text.substring(0, 500) + "..." : text);
                    results.add(item);
                    break; // 每条消息只取一次
                }
            }
        }
    }

    // ==================== 维护 ====================

    public void touchAccessed(List<Long> memoryIds) {
        if (memoryIds == null || memoryIds.isEmpty()) return;
        store.touchAccessed(memoryIds);
    }

    public int decayAndArchive() {
        int longTermDecayed = store.batchDecay("IDENTITY,PREFERENCE,PRACTICE,PROJECT_PORTRAIT", 0.001);
        int shortTermDecayed = store.batchDecay("PROJECT_JOURNAL,PROJECT_LESSON", 0.01);
        int archived = store.archiveDecayed(
            config.getJobs().getMaintain().getArchiveConfidenceThreshold(),
            config.getJobs().getMaintain().getArchiveMinAgeDays());
        int deleted = store.deleteExpiredArchived(
            config.getJobs().getMaintain().getDeleteArchivedAgeDays());
        log.info("Maintain: decayed={}, archived={}, deleted={}", longTermDecayed + shortTermDecayed, archived, deleted);
        return longTermDecayed + shortTermDecayed + archived + deleted;
    }

    public int deduplicate(String userId, String scope) {
        return 0;
    }

    // ==================== 内部方法 ====================

    private float[] generateEmbedding(String text) {
        try {
            return EmbeddingService.INSTANCE.embed(text);
        } catch (Exception e) {
            log.warn("Embedding generation failed: {}", e.getMessage());
            return null;
        }
    }

    private double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length) return 0;
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    private String buildPortraitTemplate(String chapter, String content) {
        String[] chapters = {"概况与架构", "技术栈与决策", "协作与流程", "进展与里程碑"};
        StringBuilder sb = new StringBuilder();
        for (String ch : chapters) {
            sb.append("## ").append(ch).append("\n");
            sb.append(ch.equals(chapter) ? content : "").append("\n\n");
        }
        return sb.toString().trim();
    }

    private String replaceChapter(String fullContent, String chapter, String newContent) {
        if (fullContent == null) return buildPortraitTemplate(chapter, newContent);
        String marker = "## " + chapter;
        String[] sections = fullContent.split("(?=\\n## |^## )", -1);
        StringBuilder sb = new StringBuilder();
        boolean found = false;
        for (String section : sections) {
            String trimmed = section.stripLeading();
            if (trimmed.startsWith(marker)) {
                sb.append(marker).append("\n").append(newContent).append("\n\n");
                found = true;
            } else {
                sb.append(section);
            }
        }
        if (!found) {
            sb.append("\n").append(marker).append("\n").append(newContent);
        }
        return sb.toString().trim();
    }
}
