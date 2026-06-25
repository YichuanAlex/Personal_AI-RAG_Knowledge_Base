package com.winning.ihs.agentrt.base.api;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 记忆 API 实现类 — 委托 {@link MemoryService} 执行所有记忆操作。
 *
 * <p>Disk 模式由 {@link com.winning.ihs.agentrt.auto.configure.MemoryServiceDiskAutoConfiguration} 初始化；
 * PG 模式由 {@link com.winning.ihs.agentrt.auto.configure.MemoryServiceAutoConfiguration} 初始化。</p>
 *
 * <p>原有 CRUD/搜索接口在 MemoryService 未就绪时软失败（空/null/false）；
 * 新增的跨 scope 管理接口 {@link #listAllByUser} / {@link #searchAllByUser} 会显式抛错。</p>
 */
@Component
public class MemoryApiImpl implements MemoryApi {

    private static final Logger log = LoggerFactory.getLogger(MemoryApiImpl.class);

    public static volatile MemoryApiImpl INSTANCE;

    private final MemoryService memoryService;

    @Autowired
    public MemoryApiImpl(@Autowired(required = false) MemoryService memoryService) {
        this.memoryService = memoryService;
        INSTANCE = this;
    }

    private MemoryService ms() {
        if (memoryService != null && memoryService.getStore() != null) {
            return memoryService;
        }
        MemoryService legacy = MemoryService.INSTANCE;
        if (legacy != null && legacy.getStore() != null) {
            return legacy;
        }
        return null;
    }

    private MemoryService requireMs() {
        MemoryService svc = ms();
        if (svc == null) {
            log.error("MemoryService not initialized — memory operations unavailable");
            throw new IllegalStateException("MemoryService not initialized");
        }
        return svc;
    }

    private boolean serviceAvailable() {
        if (ms() == null) {
            log.warn("MemoryService not initialized — memory operations unavailable");
            return false;
        }
        return true;
    }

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

        MemoryService svc = ms();
        String scope = resolveScope(workspaceScope, memoryType);
        String metadataJson = metadata != null ? svc.toJsonString(metadata) : null;

        String chapter = null;
        if (memoryType == MemoryType.PROJECT_PORTRAIT && metadata != null) {
            chapter = (String) metadata.get("chapter");
        }

        Memory result = svc.write(userId, scope, memoryType, content, chapter);

        if (result != null && metadataJson != null) {
            result.setMetadata(metadataJson);
            svc.getStore().update(result);
        }

        if (result != null) {
            log.info("Memory created: id={} userId={} type={} scope={}", result.getId(), userId, memoryType, scope);
        }
        return result;
    }

    @Override
    public List<Memory> queryByUser(String userId, String workspaceScope, String query,
                                     List<MemoryType> types, Integer limit) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
        if (query == null || query.isBlank()) throw new IllegalArgumentException("query is required");
        if (!serviceAvailable()) return List.of();

        MemoryService svc = ms();
        String scope = workspaceScope != null ? workspaceScope : "";
        int maxResults = limit != null && limit > 0 ? limit : 10;
        return svc.search(userId, scope, query, types, false, maxResults);
    }

    @Override
    public List<Memory> listByUser(String userId, String workspaceScope, Integer limit) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
        if (!serviceAvailable()) return List.of();

        MemoryService svc = ms();
        String scope = workspaceScope != null ? workspaceScope : "";
        int max = limit != null && limit > 0 ? limit : 50;
        return svc.getStore().findActiveByScope(userId, scope, max);
    }

    @Override
    public List<Memory> listAllByUser(String userId, Integer limit) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
        MemoryService svc = requireMs();
        int max = limit != null && limit > 0 ? limit : 200;
        return svc.getStore().findAllActiveByUser(userId, max);
    }

    @Override
    public List<Memory> searchAllByUser(String userId, String query,
                                         List<MemoryType> types, Integer limit) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
        if (query == null || query.isBlank()) throw new IllegalArgumentException("query is required");
        MemoryService svc = requireMs();
        int maxResults = limit != null && limit > 0 ? limit : 50;
        float[] embedding = svc.generateEmbeddingPublic(query);
        return svc.getStore().searchAllByUser(userId, embedding, query, types, maxResults);
    }

    @Override
    public List<Memory> loadPin(String userId) {
        if (userId == null || userId.isBlank()) throw new IllegalArgumentException("userId is required");
        if (!serviceAvailable()) return List.of();
        return ms().loadPin(userId);
    }

    @Override
    public Memory getById(String memoryId) {
        if (memoryId == null || memoryId.isBlank()) return null;
        if (!serviceAvailable()) return null;
        return ms().getStore().findById(memoryId);
    }

    @Override
    public Memory update(String memoryId, String content, MemoryType memoryType,
                         Map<String, Object> metadata) {
        if (memoryId == null || memoryId.isBlank()) throw new IllegalArgumentException("memoryId is required");
        if (!serviceAvailable()) return null;

        MemoryService svc = ms();
        Memory existing = svc.getStore().findById(memoryId);
        if (existing == null) throw new IllegalArgumentException("Memory not found: " + memoryId);

        if (content != null && !content.isBlank()) {
            existing.setContent(content);
            float[] embedding = svc.generateEmbeddingPublic(content);
            if (embedding != null) existing.setEmbeddingVector(embedding);
        }
        if (memoryType != null) {
            existing.setType(memoryType);
        }
        if (metadata != null) {
            existing.setMetadata(svc.toJsonString(metadata));
        }

        svc.getStore().update(existing);
        log.info("Memory updated: id={}", memoryId);
        return existing;
    }

    @Override
    public boolean deleteById(String memoryId) {
        if (memoryId == null || memoryId.isBlank()) return false;
        if (!serviceAvailable()) return false;

        MemoryService svc = ms();

        Memory existing = svc.getStore().findById(memoryId);
        if (existing == null) return false;

        svc.getStore().deleteById(memoryId);
        log.info("Memory deleted: id={}", memoryId);
        return true;
    }

    @Override
    public boolean archiveById(String memoryId) {
        if (memoryId == null || memoryId.isBlank()) return false;
        if (!serviceAvailable()) return false;

        MemoryService svc = ms();
        Memory existing = svc.getStore().findById(memoryId);
        if (existing == null) return false;
        if (!existing.isActive()) return false;

        svc.archive(memoryId);
        log.info("Memory archived: id={}", memoryId);
        return true;
    }

    private static String resolveScope(String workspaceScope, MemoryType memoryType) {
        if (memoryType.isUserLevel()) return MemoryWorkspaceScope.forUserLevel();
        return workspaceScope != null ? workspaceScope : "";
    }
}
