package com.winning.ihs.agentrt.core.memory;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.project.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Disk (JSON 文件) 存储实现 — 使用 {@link Storage} 进行 CRUD，
 * 在 Java 内存中计算 cosine similarity 和关键词匹配文本搜索。
 *
 * <p>存储 key 模式：["memory", userId, memoryId]
 * — 按 userId 分目录，list 时按用户前缀扫描，避免全量扫描。</p>
 *
 * <p>向量搜索：内存 cosine similarity 计算。
 * 文本搜索：关键词匹配评分（简化版 pg_trgm）。
 * 混合搜索：cosine × 0.7 + textScore × 0.3 × confidence，与 PgMemoryStore 一致。</p>
 */
public class DiskMemoryStore implements MemoryStore {

    private static final Logger log = LoggerFactory.getLogger(DiskMemoryStore.class);

    // ── 基础 CRUD ──

    @Override
    public void insert(Memory memory) {
        if (memory == null || memory.getId() == null) return;
        // 手动赋值默认值（prePersist 是包级私有方法，外部包不可调用）
        if (memory.getCreatedAt() == null) memory.setCreatedAt(Instant.now());
        if (memory.getUpdatedAt() == null) memory.setUpdatedAt(Instant.now());
        if (memory.getStatus() == null) memory.setStatus("ACTIVE");
        if (memory.getConfidence() == null) memory.setConfidence(1.0);
        if (memory.getWorkspaceScope() == null) memory.setWorkspaceScope("");
        Storage.write(key(memory.getUserId(), memory.getId()), memory);
        log.debug("Disk memory insert: id={} userId={}", memory.getId(), memory.getUserId());
    }

    @Override
    public void update(Memory memory) {
        if (memory == null || memory.getId() == null) return;
        memory.setUpdatedAt(Instant.now());
        Storage.write(key(memory.getUserId(), memory.getId()), memory);
        log.debug("Disk memory update: id={}", memory.getId());
    }

    @Override
    public Memory findById(String id) {
        if (id == null || id.isBlank()) return null;
        // 不知道 userId，需要全量扫描查找 — 但记忆 ID 是唯一的
        List<String[]> allMemoryKeys = Storage.list(new String[]{"memory"});
        for (String[] k : allMemoryKeys) {
            if (k.length >= 3 && k[2].equals(id)) {
                try {
                    return Storage.read(k, Memory.class);
                } catch (Storage.NotFoundError e) {
                    continue;
                }
            }
        }
        return null;
    }

    @Override
    public void deleteById(String id) {
        Memory m = findById(id);
        if (m != null) {
            Storage.remove(key(m.getUserId(), id));
            log.debug("Disk memory delete: id={}", id);
        }
    }

    // ── Pin 加载 ──

    @Override
    public List<Memory> findPin(String userId, int limit) {
        if (userId == null || userId.isBlank()) return List.of();
        List<Memory> all = scanByUser(userId);
        return all.stream()
            .filter(m -> m.isActive())
            .filter(m -> m.getType() == MemoryType.IDENTITY || m.getType() == MemoryType.PREFERENCE)
            .filter(m -> m.getWorkspaceScope() == null || m.getWorkspaceScope().isBlank())
            .sorted(Comparator.comparing(Memory::getConfidence, Comparator.reverseOrder()))
            .limit(limit)
            .toList();
    }

    // ── 向量搜索 ──

    @Override
    public List<Memory> searchByVector(String userId, String workspaceScope, float[] queryVector, int maxResults) {
        if (userId == null || queryVector == null) return List.of();
        List<Memory> candidates = activeScoped(userId, workspaceScope);
        return candidates.stream()
            .filter(m -> m.getEmbeddingVector() != null)
            .map(m -> new ScoredMemory(m, cosineSimilarity(m.getEmbeddingVector(), queryVector)))
            .sorted(Comparator.comparing(ScoredMemory::getScore, Comparator.reverseOrder()))
            .limit(maxResults)
            .map(ScoredMemory::getMemory)
            .toList();
    }

    // ── 文本搜索 ──

    @Override
    public List<Memory> searchByText(String userId, String workspaceScope, String query, int maxResults) {
        if (userId == null || query == null || query.isBlank()) return List.of();
        List<Memory> candidates = activeScoped(userId, workspaceScope);
        return candidates.stream()
            .map(m -> new ScoredMemory(m, textScore(m.getContent(), query)))
            .filter(sm -> sm.getScore() > 0)
            .sorted(Comparator.comparing(ScoredMemory::getScore, Comparator.reverseOrder()))
            .limit(maxResults)
            .map(ScoredMemory::getMemory)
            .toList();
    }

    // ── 混合搜索 ──

    @Override
    public List<Memory> searchHybrid(String userId, String workspaceScope, float[] queryVector, String query, int maxResults) {
        if (userId == null) return List.of();
        List<Memory> candidates = activeScoped(userId, workspaceScope);
        return candidates.stream()
            .map(m -> {
                double cosine = (queryVector != null && m.getEmbeddingVector() != null)
                    ? cosineSimilarity(m.getEmbeddingVector(), queryVector) : 0;
                double text = (query != null) ? textScore(m.getContent(), query) : 0;
                double confidence = (m.getConfidence() != null) ? m.getConfidence() : 1.0;
                double hybrid = cosine * 0.7 + text * 0.3 * confidence;
                return new ScoredMemory(m, hybrid);
            })
            .filter(sm -> sm.getScore() > 0)
            .sorted(Comparator.comparing(ScoredMemory::getScore, Comparator.reverseOrder()))
            .limit(maxResults)
            .map(ScoredMemory::getMemory)
            .toList();
    }

    // ── 带类型过滤的搜索 ──

    @Override
    public List<Memory> searchFiltered(String userId, String workspaceScope, float[] queryVector,
                                        List<MemoryType> types, boolean includeArchived, int maxResults) {
        if (userId == null) return List.of();
        Set<MemoryType> typeSet = (types != null && !types.isEmpty()) ? Set.copyOf(types) : null;
        List<Memory> candidates = includeArchived ? allScoped(userId, workspaceScope) : activeScoped(userId, workspaceScope);

        return candidates.stream()
            .filter(m -> typeSet == null || typeSet.contains(m.getType()))
            .map(m -> {
                double cosine = (queryVector != null && m.getEmbeddingVector() != null)
                    ? cosineSimilarity(m.getEmbeddingVector(), queryVector) : 0;
                double confidence = (m.getConfidence() != null) ? m.getConfidence() : 1.0;
                return new ScoredMemory(m, cosine * confidence);
            })
            .filter(sm -> sm.getScore() > 0)
            .sorted(Comparator.comparing(ScoredMemory::getScore, Comparator.reverseOrder()))
            .limit(maxResults)
            .map(ScoredMemory::getMemory)
            .toList();
    }

    // ── 画像 ──

    @Override
    public Memory findPortrait(String userId, String workspaceScope) {
        if (userId == null || userId.isBlank()) return null;
        List<Memory> all = scanByUser(userId);
        return all.stream()
            .filter(m -> m.isActive() && m.getType() == MemoryType.PROJECT_PORTRAIT)
            .filter(m -> scopeMatch(m.getWorkspaceScope(), workspaceScope))
            .findFirst()
            .orElse(null);
    }

    // ── 去重 ──

    @Override
    public Memory findSimilar(String userId, String workspaceScope, MemoryType type, float[] queryVector) {
        if (userId == null || type == null || queryVector == null) return null;
        List<Memory> all = activeScoped(userId, workspaceScope);
        return all.stream()
            .filter(m -> m.getType() == type && m.getEmbeddingVector() != null)
            .map(m -> new ScoredMemory(m, cosineSimilarity(m.getEmbeddingVector(), queryVector)))
            .max(Comparator.comparing(ScoredMemory::getScore))
            .filter(sm -> sm.getScore() > 0)
            .map(ScoredMemory::getMemory)
            .orElse(null);
    }

    // ── 短期记忆 ──

    @Override
    public List<Memory> findActiveShortTerm(String userId, String workspaceScope) {
        if (userId == null) return List.of();
        List<Memory> all = scanByUser(userId);
        return all.stream()
            .filter(m -> m.isActive())
            .filter(m -> m.getType() != null && m.getType().isShortTerm())
            .filter(m -> scopeMatch(m.getWorkspaceScope(), workspaceScope))
            .toList();
    }

    @Override
    public List<Memory> searchShortTermByVector(String userId, String workspaceScope, float[] queryVector, int maxResults) {
        if (userId == null || queryVector == null) return List.of();
        List<Memory> shortTerm = findActiveShortTerm(userId, workspaceScope);
        return shortTerm.stream()
            .filter(m -> m.getEmbeddingVector() != null)
            .map(m -> new ScoredMemory(m, cosineSimilarity(m.getEmbeddingVector(), queryVector)))
            .sorted(Comparator.comparing(ScoredMemory::getScore, Comparator.reverseOrder()))
            .limit(maxResults)
            .map(ScoredMemory::getMemory)
            .toList();
    }

    // ── workspace 分组 ──

    @Override
    public List<String[]> findDistinctWorkspaceGroups() {
        List<Memory> all = scanAll();
        return all.stream()
            .filter(m -> m.getType() != null && m.getType().isShortTerm())
            .map(m -> new String[]{m.getUserId(), m.getWorkspaceScope() != null ? m.getWorkspaceScope() : ""})
            .distinct()
            .toList();
    }

    @Override
    public List<String[]> findAllActiveWorkspaceGroups() {
        List<Memory> all = scanAll();
        return all.stream()
            .filter(m -> m.isActive())
            .map(m -> new String[]{m.getUserId(), m.getWorkspaceScope() != null ? m.getWorkspaceScope() : ""})
            .distinct()
            .toList();
    }

    // ── 按作用域列出 ──

    @Override
    public List<Memory> findActiveByScope(String userId, String workspaceScope, int limit) {
        if (userId == null) return List.of();
        List<Memory> all = activeScoped(userId, workspaceScope);
        List<Memory> sorted = new ArrayList<>(all);
        sorted.sort(Comparator
            .<Memory, String>comparing(m -> m.getType() != null ? m.getType().name() : "", Comparator.reverseOrder())
            .thenComparing(Memory::getUpdatedAt, Comparator.reverseOrder()));
        return sorted.stream().limit(limit).toList();
    }

    // ── 计数 ──

    @Override
    public int countTodayByType(String userId, String workspaceScope, MemoryType type) {
        if (userId == null || type == null) return 0;
        Instant todayStart = Instant.now().truncatedTo(ChronoUnit.DAYS);
        List<Memory> all = scanByUser(userId);
        return (int) all.stream()
            .filter(m -> m.isActive())
            .filter(m -> m.getType() == type)
            .filter(m -> scopeMatch(m.getWorkspaceScope(), workspaceScope))
            .filter(m -> m.getCreatedAt() != null && !m.getCreatedAt().isBefore(todayStart))
            .count();
    }

    // ── 衰减 / 归档 / 清理 ──

    @Override
    public int batchDecay(String typesCsv, double lambda) {
        Set<String> types = parseCsv(typesCsv);
        List<Memory> all = scanAll();
        int decayed = 0;
        for (Memory m : all) {
            if (!m.isActive()) continue;
            String mt = m.getMemoryType();
            if (!types.contains(mt)) continue;
            // 按天数衰减：confidence *= (1 - lambda * days)
            long days = m.getUpdatedAt() != null
                ? ChronoUnit.DAYS.between(m.getUpdatedAt(), Instant.now()) : 0;
            if (days <= 0) continue;
            double newConf = m.getConfidence() * (1 - lambda * days);
            if (newConf < 0) newConf = 0;
            m.setConfidence(newConf);
            Storage.write(key(m.getUserId(), m.getId()), m);
            decayed++;
        }
        return decayed;
    }

    @Override
    public int archiveDecayed(double threshold, int minAgeDays) {
        List<Memory> all = scanAll();
        int archived = 0;
        Instant cutoff = Instant.now().minus(minAgeDays, ChronoUnit.DAYS);
        for (Memory m : all) {
            if (!m.isActive()) continue;
            double conf = m.getConfidence() != null ? m.getConfidence() : 1.0;
            if (conf >= threshold) continue;
            if (m.getUpdatedAt() != null && m.getUpdatedAt().isAfter(cutoff)) continue;
            m.setStatusEnum(MemoryStatus.ARCHIVED);
            Storage.write(key(m.getUserId(), m.getId()), m);
            archived++;
        }
        return archived;
    }

    @Override
    public int deleteExpiredArchived(int maxAgeDays) {
        List<Memory> all = scanAll();
        int deleted = 0;
        Instant cutoff = Instant.now().minus(maxAgeDays, ChronoUnit.DAYS);
        for (Memory m : all) {
            if (m.getStatusEnum() != MemoryStatus.ARCHIVED) continue;
            if (m.getUpdatedAt() != null && m.getUpdatedAt().isAfter(cutoff)) continue;
            Storage.remove(key(m.getUserId(), m.getId()));
            deleted++;
        }
        return deleted;
    }

    @Override
    public void archiveById(String id) {
        Memory m = findById(id);
        if (m != null) {
            m.setStatusEnum(MemoryStatus.ARCHIVED);
            m.setUpdatedAt(Instant.now());
            Storage.write(key(m.getUserId(), m.getId()), m);
        }
    }

    @Override
    public void touchAccessed(List<String> ids) {
        if (ids == null || ids.isEmpty()) return;
        for (String id : ids) {
            Memory m = findById(id);
            if (m == null) continue;
            m.setUpdatedAt(Instant.now());
            double conf = m.getConfidence() != null ? m.getConfidence() : 1.0;
            m.setConfidence(Math.min(conf + 0.1, 1.0)); // 轻微 bump
            Storage.write(key(m.getUserId(), m.getId()), m);
        }
    }

    // ── embedding 维护 ──

    @Override
    public List<Memory> findNullEmbedding(int limit) {
        List<Memory> all = scanAll();
        return all.stream()
            .filter(m -> m.getEmbeddingVector() == null)
            .limit(limit)
            .toList();
    }

    @Override
    public void ensureEmbeddingIndex() {
        // 文件模式无索引概念，no-op
        log.info("DiskMemoryStore: ensureEmbeddingIndex — no-op (file mode has no vector index)");
    }

    // ==================== 内部方法 ====================

    /** 构造 Storage key: ["memory", userId, memoryId] */
    private static String[] key(String userId, String memoryId) {
        return new String[]{"memory", userId != null ? userId : "_unknown", memoryId};
    }

    /** 扫描指定用户的所有记忆；userId 为空时搜索全部用户 */
    private List<Memory> scanByUser(String userId) {
        String[] prefix = (userId != null && !userId.isBlank())
            ? new String[]{"memory", userId}
            : new String[]{"memory"};
        List<String[]> keys = Storage.list(prefix);
        List<Memory> result = new ArrayList<>();
        for (String[] k : keys) {
            try {
                result.add(Storage.read(k, Memory.class));
            } catch (Storage.NotFoundError e) {
                // 文件已被删除，跳过
            } catch (Exception e) {
                log.warn("Failed to read memory key={}: {}", String.join("/", k), e.getMessage());
            }
        }
        return result;
    }

    /** 全量扫描所有记忆 */
    private List<Memory> scanAll() {
        List<String[]> keys = Storage.list(new String[]{"memory"});
        List<Memory> result = new ArrayList<>();
        for (String[] k : keys) {
            try {
                result.add(Storage.read(k, Memory.class));
            } catch (Storage.NotFoundError e) {
                // 文件已被删除，跳过
            } catch (Exception e) {
                log.warn("Failed to read memory key={}: {}", String.join("/", k), e.getMessage());
            }
        }
        return result;
    }

    /** 返回用户+scope 下所有 ACTIVE 记忆 */
    private List<Memory> activeScoped(String userId, String workspaceScope) {
        return scanByUser(userId).stream()
            .filter(m -> m.isActive())
            .filter(m -> scopeMatch(m.getWorkspaceScope(), workspaceScope))
            .toList();
    }

    /** 返回用户+scope 下所有记忆（含 ARCHIVED） */
    private List<Memory> allScoped(String userId, String workspaceScope) {
        return scanByUser(userId).stream()
            .filter(m -> scopeMatch(m.getWorkspaceScope(), workspaceScope))
            .toList();
    }

    /** scope 匹配 — 空 scope = 全局，匹配全局 + 指定 scope */
    private boolean scopeMatch(String memoryScope, String queryScope) {
        String ms = memoryScope != null ? memoryScope : "";
        String qs = queryScope != null ? queryScope : "";
        // 全局记忆（scope=""）始终可见
        if (ms.isEmpty()) return true;
        // 精确匹配
        return ms.equals(qs);
    }

    /** cosine similarity 计算 */
    private static double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length != b.length || a.length == 0) return 0;
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        if (normA == 0 || normB == 0) return 0;
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    /** 关词匹配评分 — 简化版 pg_trgm */
    private static double textScore(String content, String query) {
        if (content == null || query == null || query.isBlank()) return 0;
        String lowerContent = content.toLowerCase();
        String[] keywords = query.toLowerCase().split("\\s+");
        int matched = 0;
        for (String kw : keywords) {
            if (kw.isBlank()) continue;
            if (lowerContent.contains(kw)) matched++;
        }
        int total = 0;
        for (String kw : keywords) {
            if (!kw.isBlank()) total++;
        }
        return total == 0 ? 0 : (double) matched / total;
    }

    /** CSV 解析为 Set */
    private static Set<String> parseCsv(String csv) {
        if (csv == null || csv.isBlank()) return Set.of();
        return Arrays.stream(csv.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toSet());
    }

    // ── 内部类：带分数的记忆 ──

    private static class ScoredMemory {
        private final Memory memory;
        private final double score;

        ScoredMemory(Memory memory, double score) {
            this.memory = memory;
            this.score = score;
        }

        Memory getMemory() { return memory; }
        double getScore() { return score; }
    }
}
