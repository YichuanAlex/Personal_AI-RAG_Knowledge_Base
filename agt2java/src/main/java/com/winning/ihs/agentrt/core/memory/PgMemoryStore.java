package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.EmbeddingService;
import com.winning.ihs.agentrt.core.memory.search.Bm25Strategy;
import com.winning.ihs.agentrt.core.memory.search.HybridSearchOptions;
import com.winning.ihs.agentrt.core.memory.search.HybridSearchPipeline;
import com.winning.ihs.agentrt.core.memory.search.PgVectorStrategy;
import com.winning.ihs.agentrt.core.memory.MemorySource;
import com.winning.ihs.agentrt.core.memory.MemoryType;

import java.util.*;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PostgreSQL 记忆存储 — 独立实现，直接操作 MemoryMapper。
 * 解耦后不再委托 MemoryService，消除 Factory→Adapter→Service→Mapper 循环。
 * CRUD 直调 Mapper，search 降级为关键词匹配（Phase 1 升级为 Hybrid Search）。
 */
public class PgMemoryStore implements MemoryStore {

    private static final Logger log = LoggerFactory.getLogger(PgMemoryStore.class);
    private final MemoryMapper memoryMapper;
    private final EmbeddingService embeddingService;
    private final HybridSearchPipeline searchPipeline;

    public PgMemoryStore(MemoryMapper memoryMapper) {
        this(memoryMapper, null);
    }

    public PgMemoryStore(MemoryMapper memoryMapper, EmbeddingService embeddingService) {
        this.memoryMapper = memoryMapper;
        this.embeddingService = embeddingService;
        this.searchPipeline = new HybridSearchPipeline(memoryMapper, embeddingService);
    }

    @Override
    public Memory get(String directory, String userId, String workspaceScope, String path) {
        return memoryMapper.getByPath(directory, userId,
                MemoryWorkspaceScope.normalize(workspaceScope), path);
    }

    @Override
    public Memory write(String directory, String userId, String path, String content,
                         MemoryType type, String description, double confidence, MemorySource source) {
        return write(directory, userId, path, content, type, description, confidence, source, null);
    }

    /**
     * 写入记忆；contentHashOverride 用于 DailyJob 消息指纹；PASSIVE 更新时保留已有 confidence（衰减值）。
     */
    public Memory write(String directory, String userId, String path, String content,
                         MemoryType type, String description, double confidence, MemorySource source,
                         String contentHashOverride) {
        return write(directory, userId, MemoryWorkspaceScope.storageGlobal(), path, content, type,
                description, confidence, source, contentHashOverride);
    }

    public Memory write(String directory, String userId, String workspaceScope, String path, String content,
                         MemoryType type, String description, double confidence, MemorySource source,
                         String contentHashOverride) {
        long now = System.currentTimeMillis();
        String scope = MemoryWorkspaceScope.scopeForWrite(
                type != null ? type : MemoryType.inferFromPath(path),
                workspaceScope);
        String hash = contentHashOverride != null && !contentHashOverride.isBlank()
                ? contentHashOverride
                : String.valueOf(content.hashCode());
        Memory existing = memoryMapper.getByPath(directory, userId, scope, path);

        MemoryType inferredType = type != null ? type : MemoryType.inferFromPath(path);

        if (existing != null) {
            double effectiveConf = confidence;
            if (source == MemorySource.PASSIVE && existing.getConfidence() != null) {
                effectiveConf = existing.getConfidence();
            }
            existing.setContent(content);
            existing.setContentHash(hash);
            existing.setUpdatedAt(now);
            existing.setType(inferredType);
            if (description != null && !description.isBlank()) existing.setDescription(description);
            existing.setConfidence(effectiveConf);
            if (source != null) existing.setSource(source.name());
            if (embeddingService != null && embeddingService.isAvailable()) {
                float[] vec = embeddingService.embed(content);
                existing.setEmbedding(vec);
            }
            memoryMapper.updateContent(existing);
            return existing;
        }

        Memory memory = new Memory();
        memory.setId(UUID.randomUUID().toString());
        memory.setDirectory(directory);
        memory.setUserId(userId);
        memory.setWorkspaceScope(scope);
        memory.setPath(path);
        memory.setContent(content);
        memory.setContentHash(hash);
        memory.setType(inferredType);
        if (description != null && !description.isBlank()) memory.setDescription(description);
        memory.setConfidence(confidence);
        if (source != null) memory.setSource(source.name());
        memory.setCreatedAt(now);
        memory.setUpdatedAt(now);
        if (embeddingService != null && embeddingService.isAvailable()) {
            float[] vec = embeddingService.embed(content);
            memory.setEmbedding(vec);
        }
        memoryMapper.insertOrUpdate(memory);
        return memory;
    }

    @Override
    public Memory write(String directory, String userId, String path, String content,
                         MemoryType type, String description, double confidence) {
        return write(directory, userId, path, content, type, description, confidence, null);
    }

    @Override
    public Memory write(String directory, String userId, String path, String content) {
        return write(directory, userId, path, content, null, null, 1.0, MemorySource.ACTIVE);
    }

    @Override
    public Memory append(String directory, String userId, String path, String content,
                          MemoryType type, String description, MemorySource source) {
        return append(directory, userId, MemoryWorkspaceScope.storageGlobal(), path, content, type, description, source);
    }

    public Memory append(String directory, String userId, String workspaceScope, String path, String content,
                          MemoryType type, String description, MemorySource source) {
        String scope = MemoryWorkspaceScope.scopeForWrite(
                type != null ? type : MemoryType.inferFromPath(path), workspaceScope);
        Memory existing = memoryMapper.getByPath(directory, userId, scope, path);
        if (existing != null) {
            String currentHash = String.valueOf(existing.getContent().hashCode());
            if (existing.getContentHash() != null && !existing.getContentHash().equals(currentHash)) {
                return null;
            }
            String newContent = existing.getContent() + "\n" + content;
            double existingConf = existing.getConfidence() != null ? existing.getConfidence() : 1.0;
            return write(directory, userId, scope, path, newContent, type, description, existingConf, source, null);
        }
        double confidence = source != null ? source.getInitConfidence() : MemorySource.ACTIVE.getInitConfidence();
        return write(directory, userId, scope, path, content, type, description, confidence, source, null);
    }

    @Override
    public Memory append(String directory, String userId, String path, String content,
                          MemoryType type, String description) {
        return append(directory, userId, path, content, type, description, MemorySource.ACTIVE);
    }

    @Override
    public Memory append(String directory, String userId, String path, String content) {
        return append(directory, userId, path, content, null, null);
    }

    @Override
    public void remove(String directory, String userId, String workspaceScope, String path) {
        memoryMapper.deleteByPath(directory, userId, MemoryWorkspaceScope.normalize(workspaceScope), path);
    }

    @Override
    public List<Memory> search(String query, String directory, String userId, int maxResults, double minScore) {
        String effectiveUser = userId != null ? userId : "usr_default";
        List<Memory> allMemories = (directory != null)
            ? memoryMapper.listByDirectory(directory, effectiveUser)
            : memoryMapper.listByUser(effectiveUser);
        List<Memory> results = new ArrayList<>();
        for (Memory m : allMemories) {
            String scope = m.getWorkspaceScope() != null ? m.getWorkspaceScope() : MemoryWorkspaceScope.storageGlobal();
            Memory full = memoryMapper.getByPath(m.getDirectory(), m.getUserId(), scope, m.getPath());
            if (full != null && full.getContent() != null &&
                full.getContent().toLowerCase().contains(query.toLowerCase())) {
                results.add(full);
                if (results.size() >= maxResults) break;
            }
        }
        return results;
    }

    @Override
    public List<Memory> hybridSearch(String query, float[] queryVector, String directory, String userId,
                                     int maxResults, double minScore, HybridSearchOptions opts) {
        if (opts == null) opts = new HybridSearchOptions();
        // directory=null时不限定目录；userId为null时默认usr_default
        String effectiveUser = userId != null ? userId : "usr_default";
        int candidates = maxResults * opts.getCandidateMultiplier();

        List<Memory> vectorResults = List.of();
        List<Memory> textResults = List.of();

        // 向量搜索（单独try-catch，失败不阻断BM25）
        try {
            if (queryVector != null && embeddingService != null && embeddingService.isAvailable()) {
                PgVectorStrategy vectorStrat = new PgVectorStrategy(memoryMapper);
                vectorResults = vectorStrat.search(query, queryVector, directory, effectiveUser, candidates, minScore, opts);
                log.info("hybridSearch vector: {} results", vectorResults.size());
            }
        } catch (Exception e) {
            log.warn("hybridSearch vector failed: {}", e.getMessage());
        }

        // BM25文本搜索（单独try-catch，失败不阻断向量）
        try {
            Bm25Strategy textStrat = new Bm25Strategy(memoryMapper);
            textResults = textStrat.search(query, directory, effectiveUser, candidates, opts);
            log.info("hybridSearch BM25: {} results", textResults.size());
        } catch (Exception e) {
            log.warn("hybridSearch BM25 failed: {}", e.getMessage());
        }

        // 两路都失败→降级为关键词搜索
        if (vectorResults.isEmpty() && textResults.isEmpty()) {
            log.info("hybridSearch: both strategies failed, falling back to keyword search");
            return search(query, directory, userId, maxResults, minScore);
        }

        // 合并结果
        List<Memory> merged = searchPipeline.mergeAndWeight(vectorResults, textResults, opts);
        merged = searchPipeline.rerankIfNeeded(merged, query, opts);

        if (merged.size() <= maxResults) return merged;
        return merged.subList(0, maxResults);
    }

    @Override
    public List<String> listPaths(String directory, String userId) {
        return memoryMapper.listPaths(directory, userId);
    }

}