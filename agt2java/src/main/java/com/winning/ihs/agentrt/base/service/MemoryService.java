package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.asset.avatar.AvatarInfo;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.*;
import com.winning.ihs.agentrt.core.memory.MemoryStatus;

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
        if (AvatarInfo.isAvatarSession()) {
            log.debug("Memory write skipped: avatar session");
            return null;
        }
        // 空内容拒绝
        if (content == null || content.isBlank()) {
            log.warn("Memory write rejected: content is blank");
            return null;
        }
        // PORTRAIT 类型必须有 chapter 且 chapter 名称合规
        if (type == MemoryType.PROJECT_PORTRAIT) {
            if (chapter == null || chapter.isBlank()) {
                log.warn("Memory write rejected: PROJECT_PORTRAIT requires chapter");
                return null;
            }
            if (!isValidChapter(chapter)) {
                log.warn("Memory write rejected: invalid PORTRAIT chapter '{}'", chapter);
                return null;
            }
            return writePortraitChapter(userId, scope, chapter, content);
        }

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

        // scope：用户层强制 global
        if (type.isUserLevel()) scope = MemoryWorkspaceScope.forUserLevel();

        // 生成 embedding
        float[] embedding = generateEmbedding(content);

        // 去重检查
        if (embedding != null && embedding.length > 0) {
            Memory similar = store.findSimilar(userId, scope, type, embedding);
            if (similar != null && cosineSimilarity(similar.getEmbeddingVector(), embedding) > config.getWrite().getDeduplicationThreshold()) {
                similar.setContent(content);
                similar.setEmbeddingVector(embedding);
                similar.setUpdatedAt(Instant.now());
                store.update(similar);
                return similar;
            }
        } else {
            // embedding 不可用 → 文本关键词兜底去重
            Memory similar = store.findSimilarByText(userId, scope, type, content);
            if (similar != null) {
                log.info("Memory dedup by text: merged with existing memoryId={}", similar.getId());
                similar.setContent(content);
                similar.setUpdatedAt(Instant.now());
                store.update(similar);
                return similar;
            }
        }

        // 新增（MyBatis 不触发 @PrePersist，需手动赋值 id/timestamps）
        Memory memory = new Memory();
        memory.setId(Memory.generateId());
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
        return batchWrite(entries, config.getWrite().getDeduplicationThreshold(), 0.85);
    }

    /** 会话抽取写入 — 使用 extract 专用去重阈值（通常低于 UI 写入） */
    public List<Memory> batchWriteExtract(List<Memory> entries) {
        double threshold = config.getJobs().getExtract().getExtractionSimilarityThreshold();
        return batchWrite(entries, threshold, threshold);
    }

    private List<Memory> batchWrite(List<Memory> entries, double dedupThreshold, double innerBatchThreshold) {
        List<Memory> written = new ArrayList<>();

        // 组内去重：同批次中语义高度相似的条目只保留第一条
        List<Memory> dedupedEntries = dedupWithinBatch(entries, innerBatchThreshold);

        for (Memory entry : dedupedEntries) {
            try {
                if (entry.getContent() == null || entry.getContent().isBlank()) continue;
                if (entry.getId() == null) entry.setId(Memory.generateId());
                if (entry.getCreatedAt() == null) entry.setCreatedAt(Instant.now());
                if (entry.getUpdatedAt() == null) entry.setUpdatedAt(Instant.now());
                if (entry.getEmbeddingVector() == null) {
                    entry.setEmbeddingVector(generateEmbedding(entry.getContent()));
                }

                // 去重检查：同 user+scope+type 下 embedding 相似度 > 阈值 → 合并更新而非新增
                float[] embedding = entry.getEmbeddingVector();
                if (embedding != null && embedding.length > 0 && entry.getType() != null) {
                    Memory similar = store.findSimilar(entry.getUserId(), entry.getWorkspaceScope(), entry.getType(), embedding);
                    if (similar != null && !similar.getId().equals(entry.getId())
                        && cosineSimilarity(similar.getEmbeddingVector(), embedding) > dedupThreshold) {
                        similar.setContent(entry.getContent());
                        similar.setEmbeddingVector(embedding);
                        similar.setUpdatedAt(Instant.now());
                        store.update(similar);
                        written.add(similar);
                        continue;
                    }
                } else if (entry.getType() != null && entry.getContent() != null) {
                    // embedding 不可用 → 文本关键词兜底去重
                    Memory similar = store.findSimilarByText(entry.getUserId(), entry.getWorkspaceScope(), entry.getType(), entry.getContent());
                    if (similar != null) {
                        log.info("batchWrite dedup by text: merged with existing memoryId={}", similar.getId());
                        similar.setContent(entry.getContent());
                        similar.setUpdatedAt(Instant.now());
                        store.update(similar);
                        written.add(similar);
                        continue;
                    }
                }

                store.insert(entry);
                written.add(entry);
            } catch (Exception e) {
                log.error("batchWrite entry failed: {}", e.getMessage());
            }
        }
        return written;
    }

    /** 批次内去重 — 同批次中语义相似度 > innerThreshold 的条目只保留第一条 */
    private List<Memory> dedupWithinBatch(List<Memory> entries, double innerThreshold) {
        if (entries == null || entries.size() <= 1) return entries;
        List<Memory> result = new ArrayList<>();
        for (Memory candidate : entries) {
            if (candidate.getContent() == null || candidate.getContent().isBlank()) continue;
            boolean duplicate = false;
            for (Memory kept : result) {
                // 同 user+scope+type 才比较；不同 scope 的内容不互斥
                if (!Objects.equals(candidate.getUserId(), kept.getUserId())
                    || !Objects.equals(candidate.getWorkspaceScope(), kept.getWorkspaceScope())
                    || candidate.getType() != kept.getType()) continue;

                float[] candEmb = candidate.getEmbeddingVector();
                float[] keptEmb = kept.getEmbeddingVector();
                if (candEmb != null && keptEmb != null && candEmb.length == keptEmb.length) {
                    double sim = cosineSimilarity(candEmb, keptEmb);
                    if (sim > innerThreshold) {
                        log.debug("batchWrite inner dedup: discarding '{}' (sim={:.3f} vs '{}')",
                            candidate.getContent().substring(0, Math.min(50, candidate.getContent().length())),
                            sim,
                            kept.getContent().substring(0, Math.min(50, kept.getContent().length())));
                        duplicate = true;
                        break;
                    }
                }
            }
            if (!duplicate) result.add(candidate);
        }
        return result;
    }

    public void archive(String memoryId) {
        store.archiveById(memoryId);
    }

    // ==================== 画像 ====================

    private static final String[] PORTRAIT_CHAPTERS = {"概况与架构", "技术栈与决策", "协作与流程", "进展与里程碑"};

    /** 校验 chapter 是否属于 PORTRAIT 规范列表 */
    private boolean isValidChapter(String chapter) {
        for (String ch : PORTRAIT_CHAPTERS) {
            if (ch.equals(chapter)) return true;
        }
        return false;
    }

    private Memory writePortraitChapter(String userId, String scope, String chapter, String chapterContent) {
        // 空内容或过短内容拒绝 — 空标题模板不是有效画像
        if (chapterContent == null || chapterContent.isBlank() || chapterContent.trim().length() < 20) {
            log.warn("PORTRAIT chapter '{}' content too short or empty, write rejected", chapter);
            return null;
        }
        Memory portrait = store.findPortrait(userId, scope);
        String fullContent;
        String metadata;

        // 构建 metadata：记录每个章节距上次主动写入的天数
        // 当前更新的章节设 0（今天写入），其他章节从旧 metadata 读取
        java.util.Map<String, Object> chapterDaysMap = new java.util.LinkedHashMap<>();
        if (portrait != null && portrait.getMetadata() != null) {
            java.util.Map<String, Object> oldMeta = parseMetadataJson(portrait.getMetadata());
            java.util.Map<String, Object> oldDays = oldMeta.get("chapterUpdatedDaysAgo") instanceof java.util.Map ? (java.util.Map<String, Object>) oldMeta.get("chapterUpdatedDaysAgo") : null;
            if (oldDays != null) {
                for (String ch : PORTRAIT_CHAPTERS) {
                    if (ch.equals(chapter)) {
                        chapterDaysMap.put(ch, 0);  // 本次写入的章节
                    } else {
                        Object oldVal = oldDays.get(ch);
                        // 旧值可能是整数，保留；null/不存在也保留 null
                        chapterDaysMap.put(ch, oldVal);
                    }
                }
            } else {
                // 无旧 metadata：被更新的章节设 0，其他设 null
                for (String ch : PORTRAIT_CHAPTERS) {
                    chapterDaysMap.put(ch, ch.equals(chapter) ? 0 : null);
                }
            }
        } else {
            // 新画像：当前章节设 0，其他设 null
            for (String ch : PORTRAIT_CHAPTERS) {
                chapterDaysMap.put(ch, ch.equals(chapter) ? 0 : null);
            }
        }

        java.util.Map<String, Object> metaMap = new java.util.LinkedHashMap<>();
        if (portrait != null && portrait.getMetadata() != null) {
            java.util.Map<String, Object> oldMeta = parseMetadataJson(portrait.getMetadata());
            if (oldMeta.containsKey("lastConsolidateAt")) {
                metaMap.put("lastConsolidateAt", oldMeta.get("lastConsolidateAt"));
            }
        }
        metaMap.put("chapterUpdatedDaysAgo", chapterDaysMap);
        metadata = toJsonString(metaMap);

        if (portrait == null) {
            fullContent = buildPortraitTemplate(chapter, chapterContent);
            portrait = new Memory();
            portrait.setId(Memory.generateId());
            portrait.setUserId(userId);
            portrait.setWorkspaceScope(scope);
            portrait.setType(MemoryType.PROJECT_PORTRAIT);
            portrait.setContent(fullContent);
            portrait.setEmbeddingVector(generateEmbedding(fullContent));
            portrait.setConfidence(1.0);
            portrait.setStatusEnum(MemoryStatus.ACTIVE);
            portrait.setMetadata(metadata);
            portrait.setCreatedAt(Instant.now());
            portrait.setUpdatedAt(Instant.now());
            store.insert(portrait);
        } else {
            fullContent = replaceChapter(portrait.getContent(), chapter, chapterContent);
            portrait.setContent(fullContent);
            portrait.setEmbeddingVector(generateEmbedding(fullContent));
            portrait.setMetadata(metadata);
            portrait.setUpdatedAt(Instant.now());
            store.update(portrait);
        }
        return portrait;
    }

    /** 解析 metadata JSON 为 Map */
    public java.util.Map<String, Object> parseMetadataJson(String json) {
        if (json == null || json.isBlank()) return new java.util.LinkedHashMap<>();
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().readValue(json, java.util.Map.class);
        } catch (Exception e) {
            log.warn("Failed to parse portrait metadata: {}", e.getMessage());
            return new java.util.LinkedHashMap<>();
        }
    }

    /** 将 Map 序列化为 JSON 字符串 */
    public String toJsonString(java.util.Map<String, Object> map) {
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(map);
        } catch (Exception e) {
            log.warn("Failed to serialize portrait metadata: {}", e.getMessage());
            return "{}";
        }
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
        List<Memory> results;

        // Spec §6.5：hybrid search（cosine × 0.7 + text × 0.3 × confidence 融合排序）
        if (queryVector != null && queryVector.length > 0) {
            results = store.searchHybrid(userId, scope, queryVector, query, config.getPreload().getMaxEntries() * 2);
            // hybrid search 无结果时降级到纯文本搜索
            if (results.isEmpty()) {
                List<Memory> textResults = store.searchByText(userId, scope, query, config.getPreload().getMaxEntries() * 2);
                if (!textResults.isEmpty()) {
                    log.debug("Hybrid search returned empty, using text search results");
                    results = textResults;
                }
            }
        } else {
            // 向量不可用时降级到纯文本搜索
            log.info("Embedding unavailable for preload, falling back to text search");
            results = store.searchByText(userId, scope, query, config.getPreload().getMaxEntries() * 2);
        }

        List<Memory> longTerm = results.stream()
            .filter(m -> m.getType() != null && m.getType().isLongTerm())
            .limit(8)
            .toList();
        List<Memory> shortTerm = results.stream()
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

    public void touchAccessed(List<String> memoryIds) {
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
        double threshold = config.getJobs().getMaintain().getDeduplicationThreshold();
        int deduped = 0;

        List<Memory> all = store.findActiveByScope(userId, scope, 100);
        if (all.size() < 2) return 0;

        // 按 memoryType 分组后 pairwise 比较
        java.util.Map<String, List<Memory>> byType = new java.util.LinkedHashMap<>();
        for (Memory m : all) {
            String typeKey = m.getMemoryType();
            byType.computeIfAbsent(typeKey, k -> new ArrayList<>()).add(m);
        }

        for (java.util.Map.Entry<String, List<Memory>> entry : byType.entrySet()) {
            List<Memory> group = entry.getValue();
            if (group.size() < 2) continue;

            // pairwise cosine 比较
            java.util.Set<String> alreadyArchived = new java.util.HashSet<>();
            for (int i = 0; i < group.size(); i++) {
                Memory a = group.get(i);
                if (a.getEmbeddingVector() == null || alreadyArchived.contains(a.getId())) continue;

                for (int j = i + 1; j < group.size(); j++) {
                    Memory b = group.get(j);
                    if (b.getEmbeddingVector() == null || alreadyArchived.contains(b.getId())) continue;

                    double sim = cosineSimilarity(a.getEmbeddingVector(), b.getEmbeddingVector());
                    if (sim > threshold) {
                        // 归档较旧的（updated_at 更早的）
                        Memory older = a.getUpdatedAt().isBefore(b.getUpdatedAt()) ? a : b;
                        store.archiveById(older.getId());
                        alreadyArchived.add(older.getId());
                        deduped++;
                        log.debug("Dedup: archived memory {} (type={}, sim={})", older.getId(), entry.getKey(), String.format("%.3f", sim));
                    }
                }
            }
        }
        return deduped;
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

    /** 公开 generateEmbedding — 供 ConsolidateJob 等外部调用 */
    public float[] generateEmbeddingPublic(String text) {
        return generateEmbedding(text);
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

    /** 公开 cosineSimilarity — 供 ConsolidateJob 等外部调用 */
    public static double computeCosineSimilarity(float[] a, float[] b) {
        return INSTANCE.cosineSimilarity(a, b);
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
