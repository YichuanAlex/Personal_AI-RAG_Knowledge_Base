package com.winning.ihs.agentrt.base.api;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.memory.MemoryStatus;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.tools.mem.MemoryListQuery;
import com.winning.ihs.agentrt.tools.mem.MemoryListResult;
import com.winning.ihs.agentrt.tools.mem.MemoryManagementSupport;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 记忆 API 实现类 — 委托 {@link MemoryService} 执行所有记忆操作。
 *
 * <p>对外暴露简化的 CRUD 和搜索接口，宿主无需关心 embedding 生成、
 * 去重检查、scope 适配等内部逻辑。</p>
 *
 * <p>Disk 模式下 {@link MemoryService#INSTANCE} 由 {@link DiskMemoryServiceInitializer} 初始化，
 * 使用 {@link DiskMemoryStore}（JSON 文件存储 + 内存 cosine 计算 + 关词匹配搜索）。</p>
 *
 * <p>当 MemoryService 未初始化（极端异常场景），所有方法返回空结果/null/false，
 * 不会抛 NPE。</p>
 */
@Component
public class MemoryApiImpl implements MemoryApi {

    private static final Logger log = LoggerFactory.getLogger(MemoryApiImpl.class);

    /** 全局静态实例 — Spring 初始化后可用 */
    public static volatile MemoryApiImpl INSTANCE;

    public MemoryApiImpl() {
        INSTANCE = this;
        MemoryApiHolder.INSTANCE = this;
    }

    /** 检查 MemoryService 是否可用 — 不可用时记录警告 */
    private boolean serviceAvailable() {
        if (MemoryService.INSTANCE == null) {
            log.warn("MemoryService not initialized — memory operations unavailable");
            return false;
        }
        return true;
    }

    // ── 新增 ──

    @Override
    public Memory create(String userId, String workspaceScope, MemoryType memoryType, String content) {
        return create(userId, workspaceScope, memoryType, content, null);
    }

    @Override
    public Memory create(String userId, String workspaceScope, MemoryType memoryType, String content,
                         Map<String, Object> metadata) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
        if (memoryType == null) throw new IllegalArgumentException("memoryType is required");
        if (content == null || content.isBlank()) throw new IllegalArgumentException("content is required");
        if (!serviceAvailable()) return null;

        String scope = resolveScope(workspaceScope, memoryType);
        LinkedHashMap<String, Object> mergedMetadata = new LinkedHashMap<>();
        if (metadata != null) {
            mergedMetadata.putAll(metadata);
        }

        // MemoryService.write 支持 chapter 参数，非 portrait 类型 chapter 传 null
        String chapter = null;
        if (memoryType == MemoryType.PROJECT_PORTRAIT && mergedMetadata.get("chapter") instanceof String c) {
            chapter = c;
        }

        Memory result = MemoryService.INSTANCE.write(userId, scope, memoryType, content, chapter);

        // write 可能因去重合并返回已有记录，此时附加 metadata
        if (result != null && !mergedMetadata.isEmpty()) {
            result.setMetadata(MemoryService.INSTANCE.toJsonString(mergedMetadata));
            MemoryService.INSTANCE.getStore().update(result);
        }

        if (result != null) {
            log.info("Memory created: id={} userId={} type={} scope={}", result.getId(), userId, memoryType, scope);
        }
        return result;
    }

    // ── 查询 ──

    @Override
    public List<Memory> queryByUser(String userId, String workspaceScope, String query,
                                     List<MemoryType> types, Integer limit) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
        if (query == null || query.isBlank()) throw new IllegalArgumentException("query is required");
        if (!serviceAvailable()) return List.of();

        String scope = workspaceScope != null ? workspaceScope : "";
        int maxResults = limit != null && limit > 0 ? limit : 10;
        boolean includeArchived = false;

        return MemoryService.INSTANCE.search(userId, scope, query, types, includeArchived, maxResults);
    }

    @Override
    public List<Memory> listByUser(String userId, String workspaceScope, Integer limit) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
        if (!serviceAvailable()) return List.of();

        String scope = workspaceScope != null ? workspaceScope : "";
        int max = limit != null && limit > 0 ? limit : 50;

        return MemoryService.INSTANCE.getStore().findActiveByScope(userId, scope, max);
    }

    @Override
    public List<Memory> loadPin(String userId) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
        if (!serviceAvailable()) return List.of();
        return MemoryService.INSTANCE.loadPin(userId);
    }

    @Override
    public Memory getById(String memoryId) {
        if (memoryId == null || memoryId.isBlank()) return null;
        if (!serviceAvailable()) return null;
        return MemoryService.INSTANCE.getStore().findById(memoryId);
    }

    // ── 修改 ──

    @Override
    public Memory update(String memoryId, String content, MemoryType memoryType,
                         Map<String, Object> metadata) {
        if (memoryId == null || memoryId.isBlank()) throw new IllegalArgumentException("memoryId is required");
        if (!serviceAvailable()) return null;

        Memory existing = MemoryService.INSTANCE.getStore().findById(memoryId);
        if (existing == null) throw new IllegalArgumentException("Memory not found: " + memoryId);

        if (content != null && !content.isBlank()) {
            existing.setContent(content);
            // 内容变更时重新生成 embedding
            float[] embedding = MemoryService.INSTANCE.generateEmbeddingPublic(content);
            if (embedding != null) existing.setEmbeddingVector(embedding);
        }
        if (memoryType != null) {
            existing.setType(memoryType);
        }
        if (metadata != null) {
            existing.setMetadata(MemoryService.INSTANCE.toJsonString(metadata));
        }

        MemoryService.INSTANCE.getStore().update(existing);
        log.info("Memory updated: id={}", memoryId);
        return existing;
    }

    // ── 删除 ──

    @Override
    public boolean deleteById(String memoryId) {
        if (memoryId == null || memoryId.isBlank()) return false;
        if (!serviceAvailable()) return false;

        Memory existing = MemoryService.INSTANCE.getStore().findById(memoryId);
        if (existing == null) return false;

        MemoryService.INSTANCE.getStore().deleteById(memoryId);
        log.info("Memory deleted: id={}", memoryId);
        return true;
    }

    @Override
    public boolean archiveById(String memoryId) {
        if (memoryId == null || memoryId.isBlank()) return false;
        if (!serviceAvailable()) return false;

        Memory existing = MemoryService.INSTANCE.getStore().findById(memoryId);
        if (existing == null) return false;
        if (!existing.isActive()) return false; // 已归档

        MemoryService.INSTANCE.archive(memoryId);
        log.info("Memory archived: id={}", memoryId);
        return true;
    }

    @Override
    public MemoryListResult listVisible(String userId, String directory, MemoryListQuery query) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
        if (!serviceAvailable()) return new MemoryListResult(List.of(), 0);
        return MemoryManagementSupport.listVisible(userId, directory, query);
    }

    @Override
    public Map<String, Object> summary(String userId, String directory) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
        if (!serviceAvailable()) return Map.of();
        return MemoryManagementSupport.buildSummary(userId, directory);
    }

    @Override
    public boolean restoreById(String memoryId) {
        if (memoryId == null || memoryId.isBlank()) return false;
        if (!serviceAvailable()) return false;

        Memory existing = MemoryService.INSTANCE.getStore().findById(memoryId);
        if (existing == null || existing.isActive()) return false;

        existing.setStatusEnum(MemoryStatus.ACTIVE);
        MemoryService.INSTANCE.getStore().update(existing);
        log.info("Memory restored: id={}", memoryId);
        return true;
    }

    // ── scope 适配 ──

    private static String resolveScope(String workspaceScope, MemoryType memoryType) {
        if (memoryType.isUserLevel()) return MemoryWorkspaceScope.forUserLevel();
        return workspaceScope != null ? workspaceScope : "";
    }
}
