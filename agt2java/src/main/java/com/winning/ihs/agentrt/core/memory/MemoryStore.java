package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import java.util.List;

/**
 * 记忆存储接口 — 保留抽象，仅实现 PgMemoryStore
 */
public interface MemoryStore {

    void insert(Memory memory);

    void update(Memory memory);

    Memory findById(Long id);

    void deleteById(Long id);

    /** Pin 加载：IDENTITY + PREFERENCE */
    List<Memory> findPin(String userId, int limit);

    /** 向量检索（scoped） */
    List<Memory> searchByVector(String userId, String workspaceScope, float[] queryVector, int maxResults);

    /** 文本检索（scoped） */
    List<Memory> searchByText(String userId, String workspaceScope, String query, int maxResults);

    /** 带类型过滤的检索 */
    List<Memory> searchFiltered(String userId, String workspaceScope, float[] queryVector,
                                List<MemoryType> types, boolean includeArchived, int maxResults);

    /** 获取项目画像 */
    Memory findPortrait(String userId, String workspaceScope);

    /** 查找相似记忆（去重用） */
    Memory findSimilar(String userId, String workspaceScope, MemoryType type, float[] queryVector);

    /** 获取 ACTIVE 短期记忆 */
    List<Memory> findActiveShortTerm(String userId, String workspaceScope);

    /** 获取所有有短期记忆的 workspace 分组 */
    List<String[]> findDistinctWorkspaceGroups();

    /** 当日计数 */
    int countTodayByType(String userId, String workspaceScope, MemoryType type);

    /** 批量衰减 */
    int batchDecay(String typesCsv, double lambda);

    /** 归档低置信度 */
    int archiveDecayed(double threshold, int minAgeDays);

    /** 清理过期归档 */
    int deleteExpiredArchived(int maxAgeDays);

    /** 归档单条 */
    void archiveById(Long id);

    /** 更新访问时间 */
    void touchAccessed(List<Long> ids);

    /** 查找无 embedding 的记录 */
    List<Memory> findNullEmbedding(int limit);
}
