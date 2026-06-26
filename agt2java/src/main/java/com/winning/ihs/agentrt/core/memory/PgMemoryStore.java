package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import com.winning.ihs.agentrt.base.model.Memory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.stream.Collectors;

/**
 * PostgreSQL 存储实现
 */
public class PgMemoryStore implements MemoryStore {

    private static final Logger log = LoggerFactory.getLogger(PgMemoryStore.class);
    private final MemoryMapper mapper;

    public PgMemoryStore(MemoryMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void insert(Memory memory) {
        mapper.insert(memory);
    }

    @Override
    public void update(Memory memory) {
        mapper.update(memory);
    }

    @Override
    public Memory findById(String id) {
        return mapper.findById(id);
    }

    @Override
    public void deleteById(String id) {
        mapper.deleteById(id);
    }

    @Override
    public List<Memory> findPin(String userId, int limit) {
        return mapper.findPin(userId, limit);
    }

    @Override
    public List<Memory> searchByVector(String userId, String workspaceScope, float[] queryVector, int maxResults) {
        String vectorStr = floatArrayToPgVector(queryVector);
        return mapper.searchByVectorScoped(userId, workspaceScope, vectorStr, maxResults);
    }

    @Override
    public List<Memory> searchByText(String userId, String workspaceScope, String query, int maxResults) {
        return mapper.searchByTextScoped(userId, workspaceScope, query, maxResults);
    }

    @Override
    public List<Memory> searchHybrid(String userId, String workspaceScope, float[] queryVector, String query, int maxResults) {
        String vectorStr = floatArrayToPgVector(queryVector);
        return mapper.searchHybridScoped(userId, workspaceScope, vectorStr, query, maxResults);
    }

    @Override
    public List<Memory> searchFiltered(String userId, String workspaceScope, float[] queryVector,
                                       List<MemoryType> types, boolean includeArchived, int maxResults) {
        String vectorStr = floatArrayToPgVector(queryVector);
        String typesCsv = types.stream().map(t -> "'" + t.name() + "'").collect(Collectors.joining(","));
        String status = includeArchived ? "'ACTIVE','ARCHIVED'" : "'ACTIVE'";
        return mapper.searchFiltered(userId, workspaceScope, vectorStr, typesCsv, status, maxResults);
    }

    @Override
    public Memory findPortrait(String userId, String workspaceScope) {
        return mapper.findPortrait(userId, workspaceScope);
    }

    @Override
    public Memory findSimilar(String userId, String workspaceScope, MemoryType type, float[] queryVector) {
        String vectorStr = floatArrayToPgVector(queryVector);
        return mapper.findSimilar(userId, workspaceScope, type.name(), vectorStr);
    }

    /** DB 模式下 embedding 总可用，文本兜底不需要实现 — 直接返回 null */
    @Override
    public Memory findSimilarByText(String userId, String workspaceScope, MemoryType type, String queryContent) {
        return null;
    }

    @Override
    public List<Memory> findActiveShortTerm(String userId, String workspaceScope) {
        return mapper.findActiveShortTerm(userId, workspaceScope);
    }

    @Override
    public List<Memory> searchShortTermByVector(String userId, String workspaceScope, float[] queryVector, int maxResults) {
        String vectorStr = floatArrayToPgVector(queryVector);
        return mapper.searchShortTermByVector(userId, workspaceScope, vectorStr, maxResults);
    }

    @Override
    public List<String[]> findDistinctWorkspaceGroups() {
        return mapper.findDistinctWorkspaceGroups().stream()
            .map(m -> new String[]{m.getUserId(), m.getWorkspaceScope()})
            .toList();
    }

    @Override
    public List<String[]> findAllActiveWorkspaceGroups() {
        return mapper.findAllActiveWorkspaceGroups().stream()
            .map(m -> new String[]{m.getUserId(), m.getWorkspaceScope()})
            .toList();
    }

    @Override
    public List<Memory> findActiveByScope(String userId, String workspaceScope, int limit) {
        return mapper.findActiveByScope(userId, workspaceScope, limit);
    }

    @Override
    public List<Memory> findAllActiveByUser(String userId, int limit) {
        return mapper.findAllActiveByUser(userId, limit);
    }

    @Override
    public List<Memory> searchAllByUser(String userId, float[] queryVector, String query,
                                         List<MemoryType> types, int maxResults) {
        String typesCsv = types != null && !types.isEmpty()
            ? types.stream().map(t -> "'" + t.name() + "'").collect(Collectors.joining(","))
            : null;

        if (queryVector == null || queryVector.length == 0) {
            return mapper.searchAllByText(userId, query, typesCsv, maxResults);
        }

        String vectorStr = floatArrayToPgVector(queryVector);
        List<Memory> results = mapper.searchAllByUser(userId, vectorStr, query, typesCsv, maxResults);
        if (results.isEmpty()) {
            return mapper.searchAllByText(userId, query, typesCsv, maxResults);
        }
        return results;
    }

    @Override
    public int countTodayByType(String userId, String workspaceScope, MemoryType type) {
        return mapper.countTodayByType(userId, workspaceScope, type.name());
    }

    @Override
    public int batchDecay(String typesCsv, double lambda) {
        return mapper.batchDecay(typesCsv, lambda);
    }

    @Override
    public int archiveDecayed(double threshold, int minAgeDays) {
        return mapper.archiveDecayed(threshold, minAgeDays);
    }

    @Override
    public int deleteExpiredArchived(int maxAgeDays) {
        return mapper.deleteExpiredArchived(maxAgeDays);
    }

    @Override
    public void archiveById(String id) {
        mapper.archiveById(id);
    }

    @Override
    public void touchAccessed(List<String> ids) {
        if (ids == null || ids.isEmpty()) return;
        mapper.touchAccessed(ids);
    }

    @Override
    public List<Memory> findNullEmbedding(int limit) {
        return mapper.findNullEmbedding(limit);
    }

    @Override
    public void ensureEmbeddingIndex() {
        try {
            mapper.createEmbeddingIndexIfAbsent();
            log.info("Embedding HNSW index ensured on agentrt_memory");
        } catch (Exception e) {
            log.warn("Failed to create embedding index (may need pgvector extension): {}", e.getMessage());
        }
    }

    private String floatArrayToPgVector(float[] vec) {
        if (vec == null) return null;
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < vec.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(vec[i]);
        }
        sb.append("]");
        return sb.toString();
    }
}
