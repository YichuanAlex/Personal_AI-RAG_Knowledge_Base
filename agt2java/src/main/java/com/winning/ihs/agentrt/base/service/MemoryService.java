package com.winning.ihs.agentrt.base.service;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;

import com.winning.ihs.agentrt.core.avatar.AvatarMemoryConflictPolicy;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.memory.AuditLog;
import com.winning.ihs.agentrt.core.memory.ContentScanner;
import com.winning.ihs.agentrt.core.memory.ConfidenceCalculator;
import com.winning.ihs.agentrt.core.memory.MemoryConsolidator;
import com.winning.ihs.agentrt.core.memory.MemoryDomain;
import com.winning.ihs.agentrt.core.memory.MemoryExtractor;
import com.winning.ihs.agentrt.core.memory.MemoryFactory;
import com.winning.ihs.agentrt.core.memory.MemorySource;
import com.winning.ihs.agentrt.core.memory.MemoryStore;
import com.winning.ihs.agentrt.core.memory.FileMemoryStore;
import com.winning.ihs.agentrt.core.memory.PgMemoryStore;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.SmartPreload;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.memory.HybridSearchOptions;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.base.model.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

import org.springframework.stereotype.Service;

/**
    * 记忆存储与检索服务 — 解耦版本
    * CRUD 统一走 MemoryFactory.get() 获取 Store 后操作，不再直接调 MapperHolder
    * search 降级为关键词匹配（Phase 1 升级为 Hybrid Search）
 */
@Service
public class MemoryService {

    /** Spring 构造后设置静态实例 */
    public MemoryService() { INSTANCE = this; }
    /** 全局静态实例，供非 Spring 管理类（如 MemoryTool）访问 */
    public static volatile MemoryService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(MemoryService.class);

    /** 获取当前 Store（通过 Factory 解耦） */
    private MemoryStore store() {
        return MemoryFactory.get();
    }

    /** 当前请求的工作空间 scope（每轮 prompt 刷新，不固化 session） */
    public static String currentReadScope() {
        String ctx = RequestCtx.currentWorkspaceScope();
        if (ctx != null && !ctx.isBlank()) {
            return MemoryWorkspaceScope.normalize(ctx);
        }
        return MemoryWorkspaceScope.storageGlobal();
    }

    private static String writeScopeFor(MemoryType type) {
        return MemoryWorkspaceScope.scopeForWrite(type, currentReadScope());
    }

    private static HybridSearchOptions preloadSearchOptions() {
        HybridSearchOptions opts = new HybridSearchOptions();
        opts.setWorkspaceScope(currentReadScope());
        opts.setIncludeGlobal(AgentRTProp.INSTANCE.getMemory().getPreload().isIncludeGlobal());
        return opts;
    }

    /** 按路径获取记忆（当前 workspace scope） */
    public Memory get(String directory, String userId, String path) {
        return store().get(directory, userId, currentReadScope(), path);
    }

    /** 写入或更新记忆 — 写入前经过 ContentScanner 安全扫描 + AuditLog审计 + 互斥标记 */
    public Memory write(String directory, String userId, String path, String content) {
        return write(directory, userId, path, content, null, null);
    }

    /** 写入(含sessionId) — 主动写入时标记会话互斥 */
    public Memory write(String directory, String userId, String path, String content, String sessionId) {
        return write(directory, userId, path, content, null, null, sessionId);
    }

    /** 写入(含type/description) — 首次持久化包含分类字段+置信度 */
    public Memory write(String directory, String userId, String path, String content,
                         MemoryType type, String description) {
        return write(directory, userId, path, content, type, description, null);
    }

    /** 写入(含type/description+sessionId) — 主动写入时标记会话互斥+置信度按来源初始化 */
    public Memory write(String directory, String userId, String path, String content,
                         MemoryType type, String description, String sessionId) {
        ContentScanner.ScanResult scan = ContentScanner.scan(content);
        if (scan.isDanger()) {
            log.warn("Memory write BLOCKED by ContentScanner: {}", scan.getReasons());
            return null;
        }
        if (scan.isWarning()) {
            log.warn("Memory write WARNING from ContentScanner: {}", scan.getReasons());
        }
        if (sessionId != null) {
            MemoryExtractor.markSessionWrite(sessionId);
        }
        MemoryType inferredType = type != null ? type : MemoryType.inferFromPath(path);
        String avatarBaseline = AvatarMemoryConflictPolicy.resolveBaselinePrompt();
        if (AvatarMemoryConflictPolicy.shouldRejectWrite(inferredType, content, avatarBaseline)) {
            log.info("Memory write skipped: content duplicates avatar .agent baseline, path={}, type={}",
                    path, inferredType);
            return null;
        }
        double confidence = MemorySource.ACTIVE.getInitConfidence();
        log.info("Memory write: dir={}, userId={}, path={}, type={}, desc={}, conf={}", directory, userId, path, inferredType, description, confidence);
        Memory result = writeToStore(directory, userId, currentReadScope(), path, content, inferredType, description,
                confidence, MemorySource.ACTIVE, null);
        auditLog("write", directory, userId, path, MemorySource.ACTIVE.name(),
            result != null ? confidence : null, content);
        return result;
    }

    /** 被动写入 — 定时 Job / 后台归档；不标记会话互斥，source=PASSIVE，confidence=0.7 */
    public Memory writePassive(String directory, String userId, String path, String content,
                              MemoryType type, String description) {
        return writePassive(directory, userId, path, content, type, description, null);
    }

    public Memory writePassive(String directory, String userId, String workspaceScope, String path, String content,
                              MemoryType type, String description) {
        return writePassive(directory, userId, workspaceScope, path, content, type, description, null);
    }

    /** 被动写入（含消息指纹）— DailyJob 用指纹跳过无变化写入 */
    public Memory writePassive(String directory, String userId, String path, String content,
                              MemoryType type, String description, String messageFingerprint) {
        return writePassive(directory, userId, currentReadScope(), path, content, type, description, messageFingerprint);
    }

    public Memory writePassive(String directory, String userId, String workspaceScope, String path, String content,
                              MemoryType type, String description, String messageFingerprint) {
        ContentScanner.ScanResult scan = ContentScanner.scan(content);
        if (scan.isDanger()) {
            log.warn("Memory writePassive BLOCKED by ContentScanner: {}", scan.getReasons());
            return null;
        }
        if (scan.isWarning()) {
            log.warn("Memory writePassive WARNING from ContentScanner: {}", scan.getReasons());
        }
        MemoryType inferredType = type != null ? type : MemoryType.inferFromPath(path);
        double confidence = MemorySource.PASSIVE.getInitConfidence();
        log.info("Memory writePassive: dir={}, userId={}, path={}, type={}, conf={}", directory, userId, path, inferredType, confidence);
        MemoryStore memoryStore = store();
        Memory result;
        String scope = MemoryWorkspaceScope.normalize(workspaceScope);
        if (memoryStore instanceof PgMemoryStore pg) {
            result = pg.write(directory, userId, scope, path, content, inferredType, description,
                    confidence, MemorySource.PASSIVE, messageFingerprint);
        } else {
            result = memoryStore.write(directory, userId, path, content, inferredType, description,
                    confidence, MemorySource.PASSIVE);
        }
        auditLog("write", directory, userId, path, MemorySource.PASSIVE.name(),
            result != null ? (result.getConfidence() != null ? result.getConfidence() : confidence) : null, content);
        return result;
    }

    /** 追加内容到已有记忆（若无则新建） — 写入前经过 ContentScanner 安全扫描 + AuditLog审计 + 互斥标记 */
    public Memory append(String directory, String userId, String path, String content) {
        return append(directory, userId, path, content, null, null);
    }

    /** 追加(含sessionId) — 主动追加时标记会话互斥 */
    public Memory append(String directory, String userId, String path, String content, String sessionId) {
        return append(directory, userId, path, content, null, null, sessionId);
    }

    /** 追加(含type/description) — 首次持久化包含分类字段 */
    public Memory append(String directory, String userId, String path, String content,
                          MemoryType type, String description) {
        return append(directory, userId, path, content, type, description, null);
    }

    /** 追加(含type/description+sessionId) — 主动追加时标记会话互斥+置信度按来源初始化 */
    public Memory append(String directory, String userId, String path, String content,
                          MemoryType type, String description, String sessionId) {
        ContentScanner.ScanResult scan = ContentScanner.scan(content);
        if (scan.isDanger()) {
            log.warn("Memory append BLOCKED by ContentScanner: {}", scan.getReasons());
            return null;
        }
        if (scan.isWarning()) {
            log.warn("Memory append WARNING from ContentScanner: {}", scan.getReasons());
        }
        if (sessionId != null) {
            MemoryExtractor.markSessionWrite(sessionId);
        }
        MemoryType inferredType = type != null ? type : MemoryType.inferFromPath(path);
        String avatarBaseline = AvatarMemoryConflictPolicy.resolveBaselinePrompt();
        if (AvatarMemoryConflictPolicy.shouldRejectWrite(inferredType, content, avatarBaseline)) {
            log.info("Memory append skipped: content duplicates avatar .agent baseline, path={}, type={}",
                    path, inferredType);
            return null;
        }
        MemoryStore memoryStore = store();
        Memory result;
        if (memoryStore instanceof PgMemoryStore pg) {
            result = pg.append(directory, userId, currentReadScope(), path, content, inferredType, description, MemorySource.ACTIVE);
        } else if (memoryStore instanceof FileMemoryStore file) {
            result = file.appendScoped(directory, userId, currentReadScope(), path, content, inferredType, description, MemorySource.ACTIVE);
        } else {
            result = memoryStore.append(directory, userId, path, content, inferredType, description, MemorySource.ACTIVE);
        }
        auditLog("append", directory, userId, path, MemorySource.ACTIVE.name(),
            result != null ? MemorySource.ACTIVE.getInitConfidence() : null, content);
        return result;
    }

    /** 删除指定路径的记忆 */
    public void remove(String directory, String userId, String path) {
        store().remove(directory, userId, currentReadScope(), path);
        auditLog("remove", directory, userId, path, MemorySource.ACTIVE.name(), null, null);
        log.info("Memory removed: {}/{}/{}", directory, userId, path);
    }

    /** 列出指定目录和用户下的所有记忆路径 */
    public List<String> listPaths(String directory, String userId) {
        return store().listPaths(directory, userId);
    }

    /** 搜索记忆 — 降级关键词搜索 */
    public List<Memory> search(String query, String directory, String userId, int maxResults, double minScore) {
        String effectiveDir = directory != null ? directory : "memory";
        String effectiveUser = userId != null ? userId : "usr_default";
        return store().search(query, effectiveDir, effectiveUser, maxResults, minScore);
    }

    /** Hybrid Search — 自动生成query向量后混合搜索(向量+BM25+Reranker) */
    public List<Memory> hybridSearch(String query, String directory, String userId, int maxResults, double minScore) {
        // directory=null时不限定目录，搜索所有directory（preload场景）
        String effectiveUser = userId != null ? userId : "usr_default";
        float[] queryVector = null;
        boolean embeddingAvailable = EmbeddingService.INSTANCE != null && EmbeddingService.INSTANCE.isAvailable();
        log.info("hybridSearch: query='{}', dir={}, user={}, embeddingAvailable={}", query, directory, effectiveUser, embeddingAvailable);
        if (embeddingAvailable) {
            queryVector = EmbeddingService.INSTANCE.embed(query);
        }
        List<Memory> results;
        HybridSearchOptions opts = preloadSearchOptions();
        if (queryVector != null) {
            results = store().hybridSearch(query, queryVector, directory, effectiveUser, maxResults, minScore, opts);
        } else {
            log.info("hybridSearch: falling back to keyword search (no embedding)");
            results = store().search(query, directory, effectiveUser, maxResults, minScore);
        }
        // 衰减过滤 — 确保即使persistDecay尚未运行，搜索结果也排除过度衰减的记忆
        results = ConfidenceCalculator.filterDecayed(results, minScore);
        // 搜索命中reinforce — 被引用的记忆confidence回升到init×0.8
        reinforceAsync(results);
        return results;
    }

    /** Hybrid Search — 向量+BM25+Reranker混合搜索（手动提供queryVector） */
    public List<Memory> hybridSearch(String query, float[] queryVector, String directory, String userId, int maxResults, double minScore) {
        String effectiveUser = userId != null ? userId : "usr_default";
        HybridSearchOptions opts = preloadSearchOptions();
        return store().hybridSearch(query, queryVector, directory, effectiveUser, maxResults, minScore, opts);
    }

    /** 加载记忆预加载 — hybridSearch + SmartPreload.dedup + selectTopK + format */
    public String loadPreload(String sessionId, String userQuery, String userId) {
        if (!AgentRTProp.INSTANCE.getMemory().isEnabled() || !AgentRTProp.INSTANCE.getMemory().getPreload().isEnabled()) {
            log.info("Memory preload skipped: memory.enabled={}, preload.enabled={}",
                AgentRTProp.INSTANCE.getMemory().isEnabled(), AgentRTProp.INSTANCE.getMemory().getPreload().isEnabled());
            return "";
        }

        try {
            int maxEntries = AgentRTProp.INSTANCE.getMemory().getPreload().getMaxEntries();
            int maxTokens = AgentRTProp.INSTANCE.getMemory().getPreload().getMaxTokens();
            log.info("Memory preload: sessionId={}, userId={}, query={}, maxEntries={}", sessionId, userId, userQuery, maxEntries);

            // hybridSearch: 向量+BM25混合检索（embedding不可用时降级为关键词）
            List<Memory> relevant = hybridSearch(userQuery, null, userId, maxEntries, 0.5);
            log.info("Memory preload scope={}", currentReadScope());
            log.info("Memory preload search: found {} results", relevant.size());
            if (relevant.isEmpty()) return "";

            String avatarBaseline = AvatarMemoryConflictPolicy.resolveBaselinePrompt();
            if (avatarBaseline != null) {
                relevant = AvatarMemoryConflictPolicy.filterPreload(relevant, avatarBaseline);
                log.info("Memory preload after avatar filter: {} results", relevant.size());
                if (relevant.isEmpty()) return "";
            }

            // SmartPreload: dedup去重 → selectTopK筛选 → format格式化
            List<Memory> deduped = SmartPreload.dedup(relevant, List.of()); // 首次preload无alreadySurfaced
            List<Memory> selected = SmartPreload.selectTopK(deduped, maxEntries);
            String formatted = SmartPreload.format(selected, maxTokens);
            if (avatarBaseline != null && formatted != null && !formatted.isBlank()) {
                formatted = AvatarMemoryConflictPolicy.preloadPreamble() + formatted;
            }
            return formatted;
        } catch (Exception e) {
            log.warn("Memory preload failed: {}", e.getMessage(), e);
            return "";
        }
    }

    /** 归档 session 概要到记忆 — PASSIVE来源，后台操作，经ContentScanner扫描 */
    public void archiveSession(String sessionId, String userId, String directory) {
        log.info("Memory archive session: sessionId={}, userId={}, directory={}", sessionId, userId, directory);
        String archivePath = "sessions/" + sessionId + "/summary";
        // 尝试获取session标题生成更有意义的内容
        String title = "";
        try {
            var sessionMapper = MapperHolder.INSTANCE != null ? MapperHolder.INSTANCE.sessionMapper : null;
            if (sessionMapper != null) {
                Session session = sessionMapper.getById(sessionId);
                if (session != null && session.getTitle() != null) title = session.getTitle();
            }
        } catch (Exception ignored) {}
        String timestamp = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(System.currentTimeMillis());
        String content = com.winning.ihs.agentrt.core.memory.MemoryMarkdown.archiveSession(
                sessionId, userId, title, timestamp);
        // 被动写入也需安全扫描
        ContentScanner.ScanResult scan = ContentScanner.scan(content);
        if (scan.isDanger()) {
            log.warn("Memory archiveSession BLOCKED by ContentScanner: {}", scan.getReasons());
            return;
        }
        String scope = currentReadScope();
        writeToStore(directory, userId, scope, archivePath, content, MemoryType.PROJECT_FACT, null,
                MemorySource.PASSIVE.getInitConfidence(), MemorySource.PASSIVE, null);
        auditLog("archive_session", directory, userId, archivePath, MemorySource.PASSIVE.name(),
            MemorySource.PASSIVE.getInitConfidence(), content);
    }

    /** 会话结束后触发后台记忆提取(若无主动写入) — 委托 MemoryExtractor，最终写入经ContentScanner二次验证 */
    public MemoryExtractor.ExtractionResult triggerExtraction(String sessionId, String userId,
                                                               String directory, List<com.winning.ihs.agentrt.msg.core.ChatMessage> messages) {
        if (!AgentRTProp.INSTANCE.getMemory().isEnabled()) {
            return MemoryExtractor.ExtractionResult.safe("", MemoryType.PROJECT_FACT, "");
        }
        try {
            MemoryExtractor.ExtractionResult result =
                    MemoryExtractor.extractFromMessages(sessionId, userId, directory, messages);
            if (result.isSafe() && result.getContent() != null && !result.getContent().isEmpty()) {
                // 被动提取: source=PASSIVE, confidence=0.7 — 优先使用ExtractionResult携带的directory/userId
                MemoryType type = result.getType() != null ? result.getType() : MemoryType.inferFromContent(result.getContent());
                String effectiveDir = result.getDirectory() != null ? result.getDirectory() : directory;
                String effectiveUser = result.getUserId() != null ? result.getUserId() : userId;
                // 二次安全扫描 — MemoryExtractor.scanAndClassify已做一次，此处对最终内容再次验证
                ContentScanner.ScanResult scan = ContentScanner.scan(result.getContent());
                if (scan.isDanger()) {
                    log.warn("Memory extraction BLOCKED by ContentScanner(2nd check): sessionId={}, reasons={}", sessionId, scan.getReasons());
                    return MemoryExtractor.ExtractionResult.blocked("ContentScanner blocked: " + scan.getReasons(), result.getPath());
                }
                String scope = writeScopeFor(type);
                writeToStore(effectiveDir, effectiveUser, scope, result.getPath(), result.getContent(), type, null,
                        MemorySource.PASSIVE.getInitConfidence(), MemorySource.PASSIVE, null);
                auditLog("extraction", effectiveDir, effectiveUser, result.getPath(), MemorySource.PASSIVE.name(),
                    MemorySource.PASSIVE.getInitConfidence(), result.getContent());
                log.info("Memory extraction completed for session {}: type={}, source=PASSIVE, conf=0.7", sessionId, type);
            } else if (!result.isSafe()) {
                log.warn("Memory extraction blocked for session {}: {}", sessionId, result.getReasons());
            }
            return result;
        } finally {
            MemoryExtractor.clearSessionTracking(sessionId);
        }
    }

    /** 搬运临时域记忆至主域 — 分身(avatar)结束后搬运(Phase 7-2) */
    public int migrateDirectory(String fromDirectory, String toDirectory, String userId) {
        log.info("Migrating memories: {} → {}, userId={}", fromDirectory, toDirectory, userId);
        int migrated = 0;
        try {
            List<String> paths = listPaths(fromDirectory, userId);
            for (String path : paths) {
                Memory m = get(fromDirectory, userId, path);
                if (m != null && m.getContent() != null) {
                    String newPath = MemoryDomain.transformPath(path);
                    MemorySource source = MemorySource.fromString(m.getSource());
                    double conf = m.getConfidence() != null ? m.getConfidence() : MemorySource.ACTIVE.getInitConfidence();
                    store().write(toDirectory, userId, newPath, m.getContent(), m.getType(), m.getDescription(), conf, source);
                    remove(fromDirectory, userId, path);
                    migrated++;
                }
            }
            log.info("Migration completed: {} memories migrated from {} to {}", migrated, fromDirectory, toDirectory);
        } catch (Exception e) {
            log.error("Migration failed: {}", e.getMessage());
        }
        return migrated;
    }

    /** 团队共享查询 — directory=/team/时组内可见(Phase 7-3) */
    public List<Memory> searchTeam(String query, String teamName, int maxResults, double minScore) {
        String teamDir = MemoryDomain.teamDirectory(teamName);
        MemoryDomain.TeamShareConfig config = MemoryDomain.teamShareConfig(teamName);
        return store().search(query, teamDir, config.getUserId() != null ? config.getUserId() : "usr_default",
            maxResults, minScore);
    }

    /** 批量降权 — 将指定记忆的confidence降到目标值，由冷存储归档接管 */
    public int downgradeConfidence(List<Memory> candidates) {
        if (candidates == null || candidates.isEmpty()) return 0;
        int count = 0;
        for (Memory m : candidates) {
            try {
                var mapper = MapperHolder.INSTANCE != null ? MapperHolder.INSTANCE.memoryMapper : null;
                if (mapper != null) {
                    m.setUpdatedAt(System.currentTimeMillis());
                    mapper.updateConfidence(m.getId(), m.getConfidence(), m.getUpdatedAt());
                    count++;
                    auditLog("downgrade", m.getDirectory(), m.getUserId(), m.getPath(),
                        "CONSOLIDATOR", m.getConfidence(), null);
                }
            } catch (Exception e) {
                log.warn("downgradeConfidence failed for path {}: {}", m.getPath(), e.getMessage());
            }
        }
        log.info("Downgraded {} memories to confidence {}", count, candidates.get(0).getConfidence());
        return count;
    }

    /** 衰减持久化 — 计算decay()，若衰减值与stored差异>threshold则持久化+重置updatedAt */
    public int persistDecay(String userId, int maxResults) {
        var mapper = MapperHolder.INSTANCE != null ? MapperHolder.INSTANCE.memoryMapper : null;
        if (mapper == null) return 0;

        List<Memory> memories = mapper.findAllForDecay(userId != null ? userId : "usr_default");
        if (memories.isEmpty()) return 0;

        double threshold = 0.05; // 差异>0.05才持久化，避免频繁写DB
        int updated = 0;
        long now = System.currentTimeMillis();

        for (Memory m : memories) {
            if (updated >= maxResults) break;
            double decayed = ConfidenceCalculator.decay(m);
            double stored = m.getConfidence() != null ? m.getConfidence() : 1.0;
            if (stored - decayed > threshold) {
                try {
                    m.setConfidence(decayed);
                    m.setUpdatedAt(now);
                    mapper.updateConfidence(m.getId(), decayed, now);
                    auditLog("decay", m.getDirectory(), m.getUserId(), m.getPath(),
                        "DECAY_JOB", decayed, null);
                    updated++;
                } catch (Exception e) {
                    log.warn("persistDecay failed for path {}: {}", m.getPath(), e.getMessage());
                }
            }
        }
        log.info("persistDecay: userId={}, processed={}, updated={}", userId, memories.size(), updated);
        return updated;
    }

    /** 记忆整合 — 聚类+精炼+降权（不直接删除） */
    public void consolidate(String directory, String userId) {
        if (!AgentRTProp.INSTANCE.getMemory().isEnabled()) return;
        if (!MemoryConsolidator.tryAcquireLock(userId)) {
            log.info("Consolidate skipped: lock held for userId={}", userId);
            return;
        }
        try {
            // 获取该用户所有记忆
            List<Memory> allMemories = store().search("", directory, userId, 100, 0);
            if (allMemories.size() < MemoryConsolidator.MIN_CLUSTER_SIZE) {
                log.info("Consolidate skipped: only {} memories for userId={}", allMemories.size(), userId);
                return;
            }

            // 聚类
            List<List<Memory>> clusters = MemoryConsolidator.cluster(allMemories, 0.8);
            int refinedCount = 0;
            int downgradedCount = 0;

            for (List<Memory> cluster : clusters) {
                // 精炼：≥5条→1条精华
                MemoryConsolidator.ConsolidationResult result = MemoryConsolidator.refine(cluster, userId, directory);
                if (!result.isSkipped()) {
                    // 被动写入也需安全扫描
                    ContentScanner.ScanResult scan = ContentScanner.scan(result.getRefinedContent());
                    if (scan.isDanger()) {
                        log.warn("Memory consolidate BLOCKED by ContentScanner: path={}, reasons={}", result.getPath(), scan.getReasons());
                        continue;
                    }
                    // 写入精炼后的记忆（被动来源，conf=0.7）
                    MemoryType type = result.getType();
                    String scope = cluster.get(0).getWorkspaceScope() != null
                            ? cluster.get(0).getWorkspaceScope() : MemoryWorkspaceScope.storageGlobal();
                    writeToStore(directory, userId, scope, result.getPath(), result.getRefinedContent(), type,
                            result.getRefinedContent(), MemorySource.PASSIVE.getInitConfidence(), MemorySource.PASSIVE, null);
                    auditLog("consolidate", directory, userId, result.getPath(), MemorySource.PASSIVE.name(),
                        MemorySource.PASSIVE.getInitConfidence(), result.getRefinedContent());
                    refinedCount++;

                    // 对原cluster中低价值记忆降权（不删除）
                    List<Memory> lowValue = MemoryConsolidator.findDowngradeCandidates(cluster, 0.3);
                    if (!lowValue.isEmpty()) {
                        MemoryConsolidator.downgrade(lowValue);
                        downgradeConfidence(lowValue);
                        downgradedCount += lowValue.size();
                    }
                }
            }
            log.info("Consolidation completed: userId={}, clusters={}, refined={}, downgraded={}",
                userId, clusters.size(), refinedCount, downgradedCount);
        } catch (Exception e) {
            log.warn("Consolidation failed: {}", e.getMessage(), e);
        } finally {
            MemoryConsolidator.releaseLock(userId);
        }
    }

    /** 搜索命中reinforce — 被引用的记忆confidence回升到init×0.8，异步持久化 */
    private void reinforceAsync(List<Memory> results) {
        if (results == null || results.isEmpty()) return;
        var mapper = MapperHolder.INSTANCE != null ? MapperHolder.INSTANCE.memoryMapper : null;
        if (mapper == null) return;
        for (Memory m : results) {
            try {
                MemorySource source = MemorySource.fromString(m.getSource());
                double initConf = source != null ? source.getInitConfidence() : MemorySource.ACTIVE.getInitConfidence();
                double reinforced = ConfidenceCalculator.reinforce(initConf);
                double currentConf = m.getConfidence() != null ? m.getConfidence() : 0;
                if (reinforced > currentConf) {
                    long now = System.currentTimeMillis();
                    m.setConfidence(reinforced);
                    m.setUpdatedAt(now);
                    mapper.updateConfidence(m.getId(), reinforced, now);
                    auditLog("reinforce", m.getDirectory(), m.getUserId(), m.getPath(),
                        source != null ? source.name() : "UNKNOWN", reinforced, null);
                }
            } catch (Exception e) {
                log.warn("reinforceAsync failed for path {}: {}", m.getPath(), e.getMessage());
            }
        }
    }

    /** 异步审计 — 不阻塞主流程 */
    private Memory writeToStore(String directory, String userId, String workspaceScope, String path, String content,
                                MemoryType type, String description, double confidence, MemorySource source,
                                String contentHashOverride) {
        MemoryStore memoryStore = store();
        if (memoryStore instanceof PgMemoryStore pg) {
            return pg.write(directory, userId, workspaceScope, path, content, type, description,
                    confidence, source, contentHashOverride);
        }
        if (memoryStore instanceof FileMemoryStore file) {
            return file.writeScoped(directory, userId, workspaceScope, path, content, type, description,
                    confidence, source);
        }
        return memoryStore.write(directory, userId, path, content, type, description, confidence, source);
    }

    private void auditLog(String operation, String directory, String userId, String path,
                          String source, Double confidence, String content) {
        try {
            var mapper = MapperHolder.INSTANCE != null ? MapperHolder.INSTANCE.memoryMapper : null;
            AuditLog auditLog = new AuditLog(mapper);
            auditLog.logAsync(AuditLog.record(operation, directory, userId, path, source, confidence, content));
        } catch (Exception e) {
            log.warn("AuditLog failed: {}", e.getMessage());
        }
    }
}