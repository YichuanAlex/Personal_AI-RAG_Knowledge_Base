package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import java.util.List;

/**
 * 记忆存储接口 — 保留抽象，仅实现 PgMemoryStore
 */
public interface MemoryStore {

    void insert(Memory memory);

    void update(Memory memory);

    Memory findById(String id);

    void deleteById(String id);

    /** Pin 加载：IDENTITY + PREFERENCE */
    List<Memory> findPin(String userId, int limit);

    /** 向量检索（scoped） */
    List<Memory> searchByVector(String userId, String workspaceScope, float[] queryVector, int maxResults);

    /** 文本检索（scoped） */
    List<Memory> searchByText(String userId, String workspaceScope, String query, int maxResults);

    /** Hybrid 检索（向量 × 0.7 + 文本 × 0.3 × confidence 融合排序） */
    List<Memory> searchHybrid(String userId, String workspaceScope, float[] queryVector, String query, int maxResults);

    /** 带类型过滤的检索 */
    List<Memory> searchFiltered(String userId, String workspaceScope, float[] queryVector,
                                List<MemoryType> types, boolean includeArchived, int maxResults);

    /** 获取项目画像 */
    Memory findPortrait(String userId, String workspaceScope);

    /** 查找相似记忆（去重用） */
    Memory findSimilar(String userId, String workspaceScope, MemoryType type, float[] queryVector);

    /** 基于文本关键词重叠查找相似记忆（embedding 不可用时兜底去重） */
    Memory findSimilarByText(String userId, String workspaceScope, MemoryType type, String queryContent);

    /** 获取 ACTIVE 短期记忆 */
    List<Memory> findActiveShortTerm(String userId, String workspaceScope);

    /** 向量检索短期记忆（沉淀相关性检测用） */
    List<Memory> searchShortTermByVector(String userId, String workspaceScope, float[] queryVector, int maxResults);

    /** 获取所有有短期记忆的 workspace 分组 */
    List<String[]> findDistinctWorkspaceGroups();

    /** 获取所有有 ACTIVE 记忆的 workspace 分组（全类型，去重用） */
    List<String[]> findAllActiveWorkspaceGroups();

    /** 获取某 scope 下所有 ACTIVE 记忆（去重用） */
    List<Memory> findActiveByScope(String userId, String workspaceScope, int limit);

    /** 获取某 scope 下所有 ARCHIVED 记忆（管理 UI 归档页签） */
    List<Memory> findArchivedByScope(String userId, String workspaceScope, int limit);

    /** 当日计数 */
    int countTodayByType(String userId, String workspaceScope, MemoryType type);

    /** 某会话来源（metadata.sourceSessionId）下 ACTIVE 记忆计数 */
    int countBySourceSession(String userId, String workspaceScope, MemoryType type, String sourceSessionId);

    /** 批量衰减 */
    int batchDecay(String typesCsv, double lambda);

    /** 归档低置信度 */
    int archiveDecayed(double threshold, int minAgeDays);

    /** 清理过期归档 */
    int deleteExpiredArchived(int maxAgeDays);

    /** 归档单条 */
    void archiveById(String id);

    /** 更新访问时间 */
    void touchAccessed(List<String> ids);

    /** 查找无 embedding 的记录 */
    List<Memory> findNullEmbedding(int limit);

    /** 确保 embedding 向量索引存在（HNSW） */
    void ensureEmbeddingIndex();
}
