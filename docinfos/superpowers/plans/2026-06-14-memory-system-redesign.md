# 记忆系统重构 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 重新设计记忆系统，建立 6 类记忆体系（IDENTITY/PREFERENCE/PRACTICE/PROJECT_PORTRAIT/PROJECT_JOURNAL/PROJECT_LESSON），覆盖写入、读取、定时 Job 全链路。

**Architecture:** Central Service 模式 — `MemoryService` 作为唯一入口，底层 `MemoryStore` 接口 + `PgMemoryStore` 实现。写入走 ContentScanner → 去重 → embedding → 落库；读取走 Pin（step=1 固定注入）+ Preload（hybrid search）+ 按需工具。3 个定时 Job Handler 复用项目 job 机制。

**Tech Stack:** Java 17, Spring Boot 3.4, Spring AI @Tool, MyBatis, PostgreSQL + pgvector (1024-dim), bge-m3 embedding

**Spec:** `docs/superpowers/specs/2026-06-14-memory-system-redesign.md`

---

## File Structure

### 新建文件

| 文件 | 职责 |
|------|------|
| `core/memory/model/MemoryStatus.java` | 状态枚举 ACTIVE/ARCHIVED |
| `core/memory/store/PgMemoryStore.java` | PG 存储实现（新接口） |
| `core/memory/extract/JournalExtractor.java` | LLM 流水抽取器 |
| `core/memory/extract/LessonExtractor.java` | LLM 教训抽取器 |
| `core/memory/job/MemoryExtractJob.java` | 定时抽取 Job Handler |
| `core/memory/job/MemoryConsolidateJob.java` | 定时沉淀 Job Handler |
| `core/memory/job/MemoryMaintainJob.java` | 定时维护 Job Handler |
| `core/memory/tool/MemoryTools.java` | 3 个 LLM 工具 |
| `docs/db_tables/migrations/20260614_memory_redesign.sql` | DB 迁移 SQL |

### 重写文件

| 文件 | 改动要点 |
|------|----------|
| `core/memory/MemoryType.java` | 重写为 6 类平级枚举 |
| `core/memory/MemoryStore.java` | 简化接口，去掉 path/directory 参数 |
| `base/model/Memory.java` | 字段重构 |
| `base/mapper/MemoryMapper.java` | 新 schema SQL |
| `base/service/MemoryService.java` | 方法集重定义 |
| `core/memory/MemoryWorkspaceScope.java` | 解析规则调整 |
| `core/config/MemoryConfig.java` | 配置项重构 |
| `core/memory/HybridSearchPipeline.java` | 简化权重 |
| `core/memory/SmartPreload.java` | 新注入格式 |
| `chat/loop/TurnPromptBuilder.java` | 新注入逻辑 + 智能体优先级 |
| `chat/core/ToolRegistry.java` | 7 工具 → 3 工具 |
| `tools/mem/MemoryToolSupport.java` | 更新工具名列表 |

### 删除文件（Phase 7）

`FileMemoryStore.java`, `MemoryFactory.java`, `IndexManager.java`, `MemoryAttachment.java`, `MultimodalSearch.java`, `DailySessionLogBuilder.java`, `MemoryMarkdown.java`, `MemorySource.java`, `ColdStorage.java`, `MemoryDomain.java`, `MemoryQuotaManager.java`, `StaleValidator.java`, `MemoryFacade.java`, `MemoryPreload.java`, `FileKeywordStrategy.java`, `MemoryExtractor.java`（旧版）, `MemoryConsolidator.java`（旧版）

### 删除代码（非整文件）

- `MainLoopRunner.triggerMemoryExtraction()` + `memoryFlushedSessions`
- `PromptState.memoryFlushedSessions`
- `CompactionConfig` 中 `memoryFlush` 相关字段
- `MemoryRefreshScheduler.java` 整个文件

---

## Phase 1: Foundation — 枚举、实体、配置、DB

### Task 1: 新建 MemoryStatus 枚举

**Files:**
- Create: `src/main/java/com/winning/ihs/agentrt/core/memory/model/MemoryStatus.java`

- [ ] **Step 1: 创建 MemoryStatus 枚举**

```java
package com.winning.ihs.agentrt.core.memory.model;

public enum MemoryStatus {
    ACTIVE,
    ARCHIVED;

    public static MemoryStatus fromString(String s) {
        if (s == null || s.isBlank()) return ACTIVE;
        try {
            return valueOf(s.toUpperCase());
        } catch (IllegalArgumentException e) {
            return ACTIVE;
        }
    }
}
```

- [ ] **Step 2: 验证编译**

Run: `cd agt2java && mvn compile -pl . -q`
Expected: BUILD SUCCESS

- [ ] **Step 3: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/model/MemoryStatus.java
git commit -m "feat(memory): add MemoryStatus enum"
```

### Task 2: 重写 MemoryType 枚举

**Files:**
- Rewrite: `src/main/java/com/winning/ihs/agentrt/core/memory/MemoryType.java`

- [ ] **Step 1: 重写为 6 类平级枚举**

```java
package com.winning.ihs.agentrt.core.memory;

import java.util.Set;

/**
 * 记忆类型枚举 — 6 类平级
 * 长期：IDENTITY, PREFERENCE, PRACTICE, PROJECT_PORTRAIT
 * 短期：PROJECT_JOURNAL, PROJECT_LESSON
 */
public enum MemoryType {
    IDENTITY(true),
    PREFERENCE(true),
    PRACTICE(true),
    PROJECT_PORTRAIT(true),
    PROJECT_JOURNAL(false),
    PROJECT_LESSON(false);

    private final boolean longTerm;

    MemoryType(boolean longTerm) {
        this.longTerm = longTerm;
    }

    public boolean isLongTerm() { return longTerm; }
    public boolean isShortTerm() { return !longTerm; }

    /** 用户层类型（workspace_scope 始终为空） */
    public boolean isUserLevel() {
        return this == IDENTITY || this == PREFERENCE || this == PRACTICE;
    }

    /** 工作空间层类型 */
    public boolean isWorkspaceLevel() {
        return !isUserLevel();
    }

    /** 衰减系数 λ（每天） */
    public double decayLambda() {
        return longTerm ? 0.001 : 0.01;
    }

    private static final Set<MemoryType> USER_LEVEL_TYPES = Set.of(IDENTITY, PREFERENCE, PRACTICE);

    public static MemoryType fromString(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return valueOf(s.toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
```

- [ ] **Step 2: 验证编译**

Run: `cd agt2java && mvn compile -pl . -q`
Expected: 可能有引用旧枚举值的编译错误，暂可接受（后续 Task 修复）

- [ ] **Step 3: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryType.java
git commit -m "refactor(memory): rewrite MemoryType to 6 flat types"
```

### Task 3: 重写 Memory 实体

**Files:**
- Rewrite: `src/main/java/com/winning/ihs/agentrt/base/model/Memory.java`

- [ ] **Step 1: 重写 Memory 实体字段**

```java
package com.winning.ihs.agentrt.base.model;

import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.model.MemoryStatus;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "agentrt_memory", indexes = {
    @Index(name = "idx_memory_user_ws", columnList = "user_id, workspace_scope"),
    @Index(name = "idx_memory_type", columnList = "memory_type"),
    @Index(name = "idx_memory_status", columnList = "status")
})
public class Memory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, length = 64)
    private String userId;

    @Column(name = "workspace_scope", length = 255)
    private String workspaceScope = "";

    @Column(name = "memory_type", nullable = false, length = 32)
    private String memoryType;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "embedding", columnDefinition = "vector(1024)")
    private float[] embeddingVector;

    @Column(name = "confidence")
    private Double confidence = 1.0;

    @Column(name = "status", length = 16)
    private String status = "ACTIVE";

    @Column(name = "metadata", columnDefinition = "JSONB")
    private String metadata;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    // --- 便捷方法 ---

    public MemoryType getType() {
        return MemoryType.fromString(memoryType);
    }

    public void setType(MemoryType type) {
        this.memoryType = type != null ? type.name() : null;
    }

    public MemoryStatus getStatusEnum() {
        return MemoryStatus.fromString(status);
    }

    public void setStatusEnum(MemoryStatus s) {
        this.status = s != null ? s.name() : "ACTIVE";
    }

    public boolean isActive() {
        return MemoryStatus.ACTIVE.equals(getStatusEnum());
    }

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
        if (status == null) status = "ACTIVE";
        if (confidence == null) confidence = 1.0;
        if (workspaceScope == null) workspaceScope = "";
    }

    @PreUpdate
    void preUpdate() {
        updatedAt = Instant.now();
    }

    // --- Getters/Setters ---

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getWorkspaceScope() { return workspaceScope; }
    public void setWorkspaceScope(String workspaceScope) { this.workspaceScope = workspaceScope; }

    public String getMemoryType() { return memoryType; }
    public void setMemoryType(String memoryType) { this.memoryType = memoryType; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }

    public float[] getEmbeddingVector() { return embeddingVector; }
    public void setEmbeddingVector(float[] embeddingVector) { this.embeddingVector = embeddingVector; }

    public Double getConfidence() { return confidence; }
    public void setConfidence(Double confidence) { this.confidence = confidence; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getMetadata() { return metadata; }
    public void setMetadata(String metadata) { this.metadata = metadata; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
```

- [ ] **Step 2: 验证编译**

Run: `cd agt2java && mvn compile -pl . -q 2>&1 | tail -5`
Expected: 有编译错误（旧代码引用旧字段），后续 Task 修复

- [ ] **Step 3: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/base/model/Memory.java
git commit -m "refactor(memory): rewrite Memory entity for new schema"
```

### Task 4: DB 迁移 SQL

**Files:**
- Create: `src/main/java/../../../docs/db_tables/migrations/20260614_memory_redesign.sql`

实际路径：`agt2java/docs/db_tables/migrations/20260614_memory_redesign.sql`

- [ ] **Step 1: 编写迁移 SQL**

```sql
-- 记忆系统重构：重建 agentrt_memory 表
-- 旧数据不迁移（Spec 明确不考虑迁移）

-- 1. 删除旧表（含索引、约束）
DROP TABLE IF EXISTS agentrt_memory_archive CASCADE;
DROP TABLE IF EXISTS agentrt_memory CASCADE;

-- 2. 确保 pgvector 扩展
CREATE EXTENSION IF NOT EXISTS vector;

-- 3. 创建新表
CREATE TABLE agentrt_memory (
    id              BIGSERIAL PRIMARY KEY,
    user_id         VARCHAR(64)  NOT NULL,
    workspace_scope VARCHAR(255) NOT NULL DEFAULT '',
    memory_type     VARCHAR(32)  NOT NULL,
    content         TEXT         NOT NULL,
    embedding       vector(1024),
    confidence      FLOAT        NOT NULL DEFAULT 1.0,
    status          VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    metadata        JSONB,
    created_at      TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at      TIMESTAMP    NOT NULL DEFAULT now()
);

-- 4. 索引
CREATE INDEX idx_memory_user_ws   ON agentrt_memory (user_id, workspace_scope);
CREATE INDEX idx_memory_type      ON agentrt_memory (memory_type);
CREATE INDEX idx_memory_status    ON agentrt_memory (status);
CREATE INDEX idx_memory_updated   ON agentrt_memory (updated_at);

-- 向量索引（ivfflat，数据量大后可切换为 hnsw）
-- 注意：ivfflat 需要表中有数据后才能创建，这里先注释
-- CREATE INDEX idx_memory_embedding ON agentrt_memory USING ivfflat (embedding vector_cosine_ops) WITH (lists = 100);
```

- [ ] **Step 2: Commit**

```bash
git add agt2java/docs/db_tables/migrations/20260614_memory_redesign.sql
git commit -m "feat(memory): add DB migration SQL for new schema"
```

### Task 5: 重写 MemoryMapper

**Files:**
- Rewrite: `src/main/java/com/winning/ihs/agentrt/base/mapper/MemoryMapper.java`

- [ ] **Step 1: 重写 MemoryMapper**

```java
package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.Memory;
import org.apache.ibatis.annotations.*;
import java.util.List;

@Mapper
public interface MemoryMapper {

    MemoryMapper INSTANCE = null; // set externally

    // --- CRUD ---

    @Insert("""
        INSERT INTO agentrt_memory (user_id, workspace_scope, memory_type, content, embedding, confidence, status, metadata, created_at, updated_at)
        VALUES (#{userId}, #{workspaceScope}, #{memoryType}, #{content},
                #{embeddingVector, typeHandler=com.winning.ihs.agentrt.base.mybatis.VectorTypeHandler},
                #{confidence}, #{status}, #{metadata}, #{createdAt}, #{updatedAt})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void insert(Memory memory);

    @Update("""
        UPDATE agentrt_memory
        SET content = #{content}, embedding = #{embeddingVector, typeHandler=com.winning.ihs.agentrt.base.mybatis.VectorTypeHandler},
            confidence = #{confidence}, status = #{status}, metadata = #{metadata}, updated_at = #{updatedAt}
        WHERE id = #{id}
        """)
    void update(Memory memory);

    @Select("SELECT * FROM agentrt_memory WHERE id = #{id}")
    Memory findById(@Param("id") Long id);

    @Delete("DELETE FROM agentrt_memory WHERE id = #{id}")
    void deleteById(@Param("id") Long id);

    // --- 查询 ---

    @Select("""
        SELECT * FROM agentrt_memory
        WHERE user_id = #{userId} AND workspace_scope = '' AND status = 'ACTIVE'
          AND memory_type IN ('IDENTITY', 'PREFERENCE')
        ORDER BY CASE memory_type WHEN 'IDENTITY' THEN 0 ELSE 1 END, confidence DESC
        LIMIT #{limit}
        """)
    List<Memory> findPin(@Param("userId") String userId, @Param("limit") int limit);

    @Select("""
        SELECT *, (1 - (embedding <=> #{queryVector}::vector)) * confidence AS score
        FROM agentrt_memory
        WHERE user_id = #{userId}
          AND (workspace_scope = #{workspaceScope} OR workspace_scope = '')
          AND status = 'ACTIVE'
          AND embedding IS NOT NULL
        ORDER BY embedding <=> #{queryVector}::vector
        LIMIT #{maxResults}
        """)
    List<Memory> searchByVectorScoped(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("queryVector") String queryVector,
        @Param("maxResults") int maxResults);

    @Select("""
        SELECT *, similarity(content, #{query}) AS score
        FROM agentrt_memory
        WHERE user_id = #{userId}
          AND (workspace_scope = #{workspaceScope} OR workspace_scope = '')
          AND status = 'ACTIVE'
          AND content ILIKE '%' || #{query} || '%'
        ORDER BY score DESC
        LIMIT #{maxResults}
        """)
    List<Memory> searchByTextScoped(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("query") String query,
        @Param("maxResults") int maxResults);

    // 注意：types 和 status 用 ${} 拼接（需上层做白名单校验防注入）
    // 或用 @SelectProvider 动态构建 SQL
    @Select("""
        SELECT * FROM agentrt_memory
        WHERE user_id = #{userId}
          AND (workspace_scope = #{workspaceScope} OR workspace_scope = '')
          AND status IN (${status})
          AND memory_type IN (${types})
          AND embedding IS NOT NULL
        ORDER BY (1 - (embedding <=> #{queryVector}::vector)) DESC
        LIMIT #{maxResults}
        """)
    List<Memory> searchFiltered(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("queryVector") String queryVector,
        @Param("types") String types,
        @Param("status") String status,
        @Param("maxResults") int maxResults);

    // --- 画像 ---

    @Select("""
        SELECT * FROM agentrt_memory
        WHERE user_id = #{userId} AND workspace_scope = #{workspaceScope}
          AND memory_type = 'PROJECT_PORTRAIT' AND status = 'ACTIVE'
        LIMIT 1
        """)
    Memory findPortrait(@Param("userId") String userId, @Param("workspaceScope") String workspaceScope);

    // --- 去重 ---

    @Select("""
        SELECT *, (1 - (embedding <=> #{queryVector}::vector)) AS score
        FROM agentrt_memory
        WHERE user_id = #{userId} AND workspace_scope = #{workspaceScope}
          AND memory_type = #{memoryType} AND status = 'ACTIVE'
          AND embedding IS NOT NULL
        ORDER BY embedding <=> #{queryVector}::vector
        LIMIT 1
        """)
    Memory findSimilar(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("memoryType") String memoryType,
        @Param("queryVector") String queryVector);

    // --- 批量操作 ---

    @Update("""
        UPDATE agentrt_memory
        SET confidence = confidence * (1 - #{lambda} * EXTRACT(EPOCH FROM (now() - updated_at)) / 86400.0)
        WHERE status = 'ACTIVE' AND memory_type IN (#{types})
        """)
    int batchDecay(@Param("types") String types, @Param("lambda") double lambda);

    @Update("""
        UPDATE agentrt_memory SET status = 'ARCHIVED', updated_at = now()
        WHERE status = 'ACTIVE' AND confidence < #{threshold}
          AND created_at < now() - make_interval(days => #{minAgeDays})
        """)
    int archiveDecayed(@Param("threshold") double threshold, @Param("minAgeDays") int minAgeDays);

    @Delete("""
        DELETE FROM agentrt_memory
        WHERE status = 'ARCHIVED' AND updated_at < now() - make_interval(days => #{maxAgeDays})
        """)
    int deleteExpiredArchived(@Param("maxAgeDays") int maxAgeDays);

    @Update("""
        UPDATE agentrt_memory SET status = 'ARCHIVED', updated_at = now() WHERE id = #{id}
        """)
    void archiveById(@Param("id") Long id);

    @Update("""
        UPDATE agentrt_memory SET updated_at = now(), confidence = LEAST(confidence + 0.01, 1.0)
        WHERE id IN (#{ids})
        """)
    void touchAccessed(@Param("ids") String ids);

    // --- 短期记忆聚合（沉淀用） ---

    @Select("""
        SELECT * FROM agentrt_memory
        WHERE user_id = #{userId} AND workspace_scope = #{workspaceScope}
          AND memory_type IN ('PROJECT_JOURNAL', 'PROJECT_LESSON')
          AND status = 'ACTIVE'
        ORDER BY updated_at DESC
        """)
    List<Memory> findActiveShortTerm(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope);

    @Select("""
        SELECT DISTINCT user_id, workspace_scope
        FROM agentrt_memory
        WHERE memory_type IN ('PROJECT_JOURNAL', 'PROJECT_LESSON')
          AND status = 'ACTIVE'
        """)
    List<Memory> findDistinctWorkspaceGroups();

    // --- 当日抽取计数 ---

    @Select("""
        SELECT COUNT(*) FROM agentrt_memory
        WHERE user_id = #{userId} AND workspace_scope = #{workspaceScope}
          AND memory_type = #{memoryType}
          AND created_at >= CURRENT_DATE
        """)
    int countTodayByType(
        @Param("userId") String userId,
        @Param("workspaceScope") String workspaceScope,
        @Param("memoryType") String memoryType);

    // --- 补 embedding ---

    @Select("SELECT * FROM agentrt_memory WHERE embedding IS NULL LIMIT #{limit}")
    List<Memory> findNullEmbedding(@Param("limit") int limit);

    // --- Audit Log（保留） ---

    @Insert("""
        INSERT INTO agentrt_audit_log (operation, directory, user_id, path, source, confidence, content_snippet, timestamp)
        VALUES (#{operation}, #{directory}, #{userId}, #{path}, #{source}, #{confidence}, #{contentSnippet}, #{timestamp})
        """)
    void insertAuditLog(@Param("operation") String operation, @Param("directory") String directory,
                        @Param("userId") String userId, @Param("path") String path,
                        @Param("source") String source, @Param("confidence") Double confidence,
                        @Param("contentSnippet") String contentSnippet, @Param("timestamp") String timestamp);
}
```

- [ ] **Step 2: 验证编译**

Run: `cd agt2java && mvn compile -pl . -q 2>&1 | tail -5`
Expected: 编译错误减少（旧代码引用旧方法仍存在）

- [ ] **Step 3: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/base/mapper/MemoryMapper.java
git commit -m "refactor(memory): rewrite MemoryMapper for new schema"
```

### Task 6: 重写 MemoryConfig

**Files:**
- Rewrite: `src/main/java/com/winning/ihs/agentrt/core/config/MemoryConfig.java`

- [ ] **Step 1: 重写配置类**

```java
package com.winning.ihs.agentrt.core.config;

public class MemoryConfig {
    private boolean enabled = false;
    private EmbeddingConfig embedding = new EmbeddingConfig();
    private PreloadConfig preload = new PreloadConfig();
    private PinConfig pin = new PinConfig();
    private WriteConfig write = new WriteConfig();
    private JobsConfig jobs = new JobsConfig();

    // --- Getters/Setters ---
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public EmbeddingConfig getEmbedding() { return embedding; }
    public PreloadConfig getPreload() { return preload; }
    public PinConfig getPin() { return pin; }
    public WriteConfig getWrite() { return write; }
    public JobsConfig getJobs() { return jobs; }

    public static class EmbeddingConfig {
        private String model = "bge-m3";
        private int dimension = 1024;
        private String endpoint = "http://localhost:8090/embedding";
        public String getModel() { return model; }
        public int getDimension() { return dimension; }
        public String getEndpoint() { return endpoint; }
    }

    public static class PreloadConfig {
        private boolean enabled = true;
        private int onlyStep = 1;
        private int maxEntries = 10;
        private int maxTokens = 2000;
        private int shortTermMaxEntries = 2;
        private double shortTermMaxTokenRatio = 0.2;
        private boolean includeArchived = false;
        public boolean isEnabled() { return enabled; }
        public int getOnlyStep() { return onlyStep; }
        public int getMaxEntries() { return maxEntries; }
        public int getMaxTokens() { return maxTokens; }
        public int getShortTermMaxEntries() { return shortTermMaxEntries; }
        public double getShortTermMaxTokenRatio() { return shortTermMaxTokenRatio; }
        public boolean isIncludeArchived() { return includeArchived; }
    }

    public static class PinConfig {
        private int identityMaxTokens = 300;
        private int optionalPreferenceMaxTokens = 150;
        public int getIdentityMaxTokens() { return identityMaxTokens; }
        public int getOptionalPreferenceMaxTokens() { return optionalPreferenceMaxTokens; }
    }

    public static class WriteConfig {
        private int maxContentLength = 300;
        private int portraitMaxContentLength = 3000;
        private double deduplicationThreshold = 0.95;
        public int getMaxContentLength() { return maxContentLength; }
        public int getPortraitMaxContentLength() { return portraitMaxContentLength; }
        public double getDeduplicationThreshold() { return deduplicationThreshold; }
    }

    public static class JobsConfig {
        private ExtractConfig extract = new ExtractConfig();
        private ConsolidateConfig consolidate = new ConsolidateConfig();
        private MaintainConfig maintain = new MaintainConfig();
        public ExtractConfig getExtract() { return extract; }
        public ConsolidateConfig getConsolidate() { return consolidate; }
        public MaintainConfig getMaintain() { return maintain; }
    }

    public static class ExtractConfig {
        private boolean enabled = true;
        private String interval = "5m";
        private String sessionWindow = "24h";
        private int maxSessionsPerRun = 20;
        private int journalCapPerSession = 2;
        private int journalCapPerDay = 5;
        private int lessonCapPerSession = 1;
        private int lessonCapPerDay = 3;
        private double extractionSimilarityThreshold = 0.9;
        public boolean isEnabled() { return enabled; }
        public String getInterval() { return interval; }
        public String getSessionWindow() { return sessionWindow; }
        public int getMaxSessionsPerRun() { return maxSessionsPerRun; }
        public int getJournalCapPerSession() { return journalCapPerSession; }
        public int getJournalCapPerDay() { return journalCapPerDay; }
        public int getLessonCapPerSession() { return lessonCapPerSession; }
        public int getLessonCapPerDay() { return lessonCapPerDay; }
        public double getExtractionSimilarityThreshold() { return extractionSimilarityThreshold; }
    }

    public static class ConsolidateConfig {
        private boolean enabled = true;
        private String cron = "0 3 2 * * *";
        private int minShortTermEntries = 10;
        private int minIntervalHours = 12;
        private int activeWriteProtectionDays = 7;
        private int minEntriesToConsolidate = 3;
        private double relevanceThreshold = 0.5;
        public boolean isEnabled() { return enabled; }
        public String getCron() { return cron; }
        public int getMinShortTermEntries() { return minShortTermEntries; }
        public int getMinIntervalHours() { return minIntervalHours; }
        public int getActiveWriteProtectionDays() { return activeWriteProtectionDays; }
        public int getMinEntriesToConsolidate() { return minEntriesToConsolidate; }
        public double getRelevanceThreshold() { return relevanceThreshold; }
    }

    public static class MaintainConfig {
        private boolean enabled = true;
        private String cron = "0 30 2 * * *";
        private double archiveConfidenceThreshold = 0.2;
        private int archiveMinAgeDays = 90;
        private int deleteArchivedAgeDays = 180;
        private double deduplicationThreshold = 0.95;
        public boolean isEnabled() { return enabled; }
        public String getCron() { return cron; }
        public double getArchiveConfidenceThreshold() { return archiveConfidenceThreshold; }
        public int getArchiveMinAgeDays() { return archiveMinAgeDays; }
        public int getDeleteArchivedAgeDays() { return deleteArchivedAgeDays; }
        public double getDeduplicationThreshold() { return deduplicationThreshold; }
    }
}
```

- [ ] **Step 2: 验证编译并提交**

```bash
cd agt2java && mvn compile -pl . -q
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/config/MemoryConfig.java
git commit -m "refactor(memory): rewrite MemoryConfig with new structure"
```

### Task 7: 重写 MemoryWorkspaceScope

**Files:**
- Rewrite: `src/main/java/com/winning/ihs/agentrt/core/memory/MemoryWorkspaceScope.java`

- [ ] **Step 1: 重写 scope 解析逻辑**

```java
package com.winning.ihs.agentrt.core.memory;

/**
 * workspace_scope 解析
 * 优先级：avatar > agent dirId > frontend directory > fallback agentName
 */
public class MemoryWorkspaceScope {

    public static final String GLOBAL = "";

    /**
     * 从会话上下文解析 workspace_scope
     */
    public static String resolve(String agentName, String sessionDirectory) {
        if (sessionDirectory == null || sessionDirectory.isBlank()) {
            return fallback(agentName);
        }

        // 优先级 1：avatar
        if (sessionDirectory.contains("/avatar-") || sessionDirectory.contains("/avatars/")) {
            String avatarDir = extractLastSegment(sessionDirectory);
            return "avatar:" + avatarDir;
        }

        // 优先级 2：agent 目录
        int agentsIdx = sessionDirectory.indexOf("/agents/");
        if (agentsIdx >= 0) {
            String rest = sessionDirectory.substring(agentsIdx + "/agents/".length());
            String agentDirId = rest.split("/")[0];
            if (!agentDirId.isBlank()) {
                return "agent:" + agentDirId;
            }
        }

        // 优先级 3：前端 directory
        String dirName = extractLastSegment(sessionDirectory);
        if (!dirName.isBlank() && !dirName.equals("/")) {
            return "wspace:" + dirName;
        }

        // 优先级 4：兜底
        return fallback(agentName);
    }

    /**
     * 用户层记忆始终返回 global
     */
    public static String forUserLevel() {
        return GLOBAL;
    }

    /**
     * 根据 MemoryType 决定 scope
     */
    public static String forType(MemoryType type, String agentName, String sessionDirectory) {
        if (type.isUserLevel()) {
            return GLOBAL;
        }
        return resolve(agentName, sessionDirectory);
    }

    private static String fallback(String agentName) {
        if (agentName != null && !agentName.isBlank()) {
            return "agent:" + agentName;
        }
        return GLOBAL;
    }

    private static String extractLastSegment(String path) {
        if (path == null) return "";
        String normalized = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        int lastSlash = normalized.lastIndexOf('/');
        return lastSlash >= 0 ? normalized.substring(lastSlash + 1) : normalized;
    }
}
```

- [ ] **Step 2: 验证编译并提交**

```bash
cd agt2java && mvn compile -pl . -q
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryWorkspaceScope.java
git commit -m "refactor(memory): rewrite MemoryWorkspaceScope with new priority rules"
```

---

## Phase 2: Storage Layer

### Task 8: 重写 MemoryStore 接口

**Files:**
- Rewrite: `src/main/java/com/winning/ihs/agentrt/core/memory/MemoryStore.java`

- [ ] **Step 1: 重写存储接口**

```java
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
```

- [ ] **Step 2: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryStore.java
git commit -m "refactor(memory): rewrite MemoryStore interface"
```

### Task 9: 实现 PgMemoryStore

**Files:**
- Create: `src/main/java/com/winning/ihs/agentrt/core/memory/store/PgMemoryStore.java`

- [ ] **Step 1: 实现 PgMemoryStore**

```java
package com.winning.ihs.agentrt.core.memory.store;

import com.winning.ihs.agentrt.base.mapper.MemoryMapper;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.MemoryStore;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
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
    public Memory findById(Long id) {
        return mapper.findById(id);
    }

    @Override
    public void deleteById(Long id) {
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
    public List<Memory> searchFiltered(String userId, String workspaceScope, float[] queryVector,
                                       List<MemoryType> types, boolean includeArchived, int maxResults) {
        String vectorStr = floatArrayToPgVector(queryVector);
        String typesCsv = types.stream().map(MemoryType::name).collect(Collectors.joining(","));
        String status = includeArchived ? "ACTIVE','ARCHIVED" : "ACTIVE";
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

    @Override
    public List<Memory> findActiveShortTerm(String userId, String workspaceScope) {
        return mapper.findActiveShortTerm(userId, workspaceScope);
    }

    @Override
    public List<String[]> findDistinctWorkspaceGroups() {
        return mapper.findDistinctWorkspaceGroups().stream()
            .map(m -> new String[]{m.getUserId(), m.getWorkspaceScope()})
            .toList();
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
    public void archiveById(Long id) {
        mapper.archiveById(id);
    }

    @Override
    public void touchAccessed(List<Long> ids) {
        if (ids == null || ids.isEmpty()) return;
        String idsCsv = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        mapper.touchAccessed(idsCsv);
    }

    @Override
    public List<Memory> findNullEmbedding(int limit) {
        return mapper.findNullEmbedding(limit);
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
```

- [ ] **Step 2: 验证编译并提交**

```bash
cd agt2java && mvn compile -pl . -q
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/store/PgMemoryStore.java
git commit -m "feat(memory): implement PgMemoryStore for new schema"
```

---

## Phase 3: Core Service

### Task 10: 重写 MemoryService

**Files:**
- Rewrite: `src/main/java/com/winning/ihs/agentrt/base/service/MemoryService.java`

- [ ] **Step 1: 实现新的 MemoryService**

核心方法：write, batchWrite, archive, loadPin, loadForPreload, search, searchSession, getPortrait, updatePortraitChapter, touchAccessed, decayAndArchive, deduplicate.

```java
package com.winning.ihs.agentrt.base.service;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.config.MemoryConfig;
import com.winning.ihs.agentrt.core.memory.*;
import com.winning.ihs.agentrt.core.memory.model.MemoryStatus;
import com.winning.ihs.agentrt.core.memory.store.PgMemoryStore;
import com.winning.ihs.agentrt.base.service.EmbeddingService;
import com.winning.ihs.agentrt.core.memory.ContentScanner;
import com.winning.ihs.agentrt.core.memory.Tokenizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class MemoryService {
    private static final Logger log = LoggerFactory.getLogger(MemoryService.class);
    public static volatile MemoryService INSTANCE;

    private MemoryStore store;
    private MemoryConfig config;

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
            log.warn("Memory write blocked by ContentScanner: {}", scan.getWarning());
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

        // 去重检查
        Memory similar = store.findSimilar(userId, scope, type, embedding);
        if (similar != null && cosineSimilarity(similar.getEmbeddingVector(), embedding) > config.getWrite().getDeduplicationThreshold()) {
            // 合并更新
            similar.setContent(content);
            similar.setEmbeddingVector(embedding);
            similar.setUpdatedAt(Instant.now());
            store.update(similar);
            return similar;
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
        store.insert(memory);
        return memory;
    }

    public List<Memory> batchWrite(List<Memory> entries) {
        List<Memory> written = new ArrayList<>();
        for (Memory entry : entries) {
            try {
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
        int maxTokens = config.getPin().getIdentityMaxTokens() + config.getPin().getOptionalPreferenceMaxTokens();
        return store.findPin(userId, 3);
    }

    public List<Memory> loadForPreload(String userId, String scope, String query) {
        float[] queryVector = generateEmbedding(query);
        if (queryVector == null) return Collections.emptyList();

        List<Memory> vectorResults = store.searchByVector(userId, scope, queryVector, config.getPreload().getMaxEntries() * 2);

        // 分类：长期 vs 短期
        List<Memory> longTerm = vectorResults.stream()
            .filter(m -> m.getType() != null && m.getType().isLongTerm())
            .limit(8)
            .toList();
        List<Memory> shortTerm = vectorResults.stream()
            .filter(m -> m.getType() != null && m.getType().isShortTerm())
            .limit(config.getPreload().getShortTermMaxEntries())
            .toList();

        // 合并 + token 控制
        List<Memory> combined = new ArrayList<>(longTerm);
        combined.addAll(shortTerm);

        // 硬截断
        int totalTokens = 0;
        List<Memory> result = new ArrayList<>();
        for (Memory m : combined) {
            int tokens = Tokenizer.estimateTokens(m.getContent());
            if (totalTokens + tokens > config.getPreload().getMaxTokens()) break;
            if (result.size() >= config.getPreload().getMaxEntries()) break;
            result.add(m);
            totalTokens += tokens;
        }

        // touch accessed
        if (!result.isEmpty()) {
            touchAccessed(result.stream().map(Memory::getId).toList());
        }

        return result;
    }

    public List<Memory> search(String userId, String scope, String query,
                               List<MemoryType> types, boolean includeArchived, int limit) {
        float[] queryVector = generateEmbedding(query);
        if (queryVector == null) return Collections.emptyList();

        List<MemoryType> effectiveTypes = types != null && !types.isEmpty() ? types : List.of(MemoryType.values());
        List<Memory> results = store.searchFiltered(userId, scope, queryVector, effectiveTypes, includeArchived, limit);

        if (!results.isEmpty()) {
            touchAccessed(results.stream().map(Memory::getId).toList());
        }
        return results;
    }

    public List<Map<String, Object>> searchSession(String userId, String query, String sessionId, int limit) {
        // session_search 走消息表，不在 agentrt_memory
        // 委托给现有的消息搜索能力
        // TODO: 实现消息表搜索
        return Collections.emptyList();
    }

    // ==================== 维护 ====================

    public void touchAccessed(List<Long> memoryIds) {
        if (memoryIds == null || memoryIds.isEmpty()) return;
        store.touchAccessed(memoryIds);
    }

    public int decayAndArchive() {
        // 长期衰减
        int longTermDecayed = store.batchDecay(
            "IDENTITY,PREFERENCE,PRACTICE,PROJECT_PORTRAIT", 0.001);
        // 短期衰减
        int shortTermDecayed = store.batchDecay("PROJECT_JOURNAL,PROJECT_LESSON", 0.01);
        // 归档
        int archived = store.archiveDecayed(
            config.getJobs().getMaintain().getArchiveConfidenceThreshold(),
            config.getJobs().getMaintain().getArchiveMinAgeDays());
        // 清理
        int deleted = store.deleteExpiredArchived(
            config.getJobs().getMaintain().getDeleteArchivedAgeDays());

        log.info("Maintain: decayed={}, archived={}, deleted={}",
            longTermDecayed + shortTermDecayed, archived, deleted);
        return longTermDecayed + shortTermDecayed + archived + deleted;
    }

    public int deduplicate(String userId, String scope) {
        // 简化：不做完整 pairwise，依赖写入时去重 + MaintainJob 补扫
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
        String[] sections = fullContent.split("(?=^## )", -1);
        StringBuilder sb = new StringBuilder();
        boolean found = false;
        for (String section : sections) {
            if (section.startsWith(marker)) {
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
```

- [ ] **Step 2: 验证编译并提交**

```bash
cd agt2java && mvn compile -pl . -q
git add agt2java/src/main/java/com/winning/ihs/agentrt/base/service/MemoryService.java
git commit -m "refactor(memory): rewrite MemoryService with new method set"
```

---

## Phase 4: LLM 工具

### Task 11: 创建 MemoryTools（3 个 LLM 工具）

**Files:**
- Create: `src/main/java/com/winning/ihs/agentrt/core/memory/tool/MemoryTools.java`

- [ ] **Step 1: 实现 3 个 @Tool 方法**

```java
package com.winning.ihs.agentrt.core.memory.tool;

import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.tools.mem.MemoryToolSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.*;
import java.util.stream.Collectors;

public class MemoryTools {
    private static final Logger log = LoggerFactory.getLogger(MemoryTools.class);

    private MemoryService svc() { return MemoryService.INSTANCE; }

    @Tool(name = "memory_write", description = "写入一条记忆。系统自动识别挂载范围。")
    public Map<String, Object> memoryWrite(
            @ToolParam(description = "记忆类型: IDENTITY, PREFERENCE, PRACTICE, PROJECT_PORTRAIT, PROJECT_JOURNAL, PROJECT_LESSON") String type,
            @ToolParam(description = "记忆内容，≤300字（PROJECT_PORTRAIT 除外）") String content,
            @ToolParam(description = "仅 PROJECT_PORTRAIT 时必填: 概况与架构, 技术栈与决策, 协作与流程, 进展与里程碑", required = false) String chapter) {
        if (!MemoryToolSupport.isEnabled()) return Map.of("code", 503, "message", "Memory disabled");
        log.info("=== Tool call: memory_write === type={}, chapter={}", type, chapter);
        try {
            MemoryType memType = MemoryType.fromString(type);
            if (memType == null) return Map.of("code", 400, "message", "Invalid type: " + type);
            if (memType == MemoryType.PROJECT_PORTRAIT && (chapter == null || chapter.isBlank())) {
                return Map.of("code", 400, "message", "chapter is required for PROJECT_PORTRAIT");
            }

            String userId = currentUserId();
            String scope = currentScope();
            Memory result = svc().write(userId, scope, memType, content, chapter);
            if (result == null) return Map.of("code", 409, "message", "Write blocked");
            return Map.of("code", 200, "success", true, "memoryId", result.getId());
        } catch (Exception e) {
            log.error("memory_write error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed: " + e.getMessage());
        }
    }

    @Tool(name = "memory_search", description = "搜索记忆库，返回相关记忆条目。")
    public Map<String, Object> memorySearch(
            @ToolParam(description = "搜索查询") String query,
            @ToolParam(description = "可选，限定搜索类型列表", required = false) List<String> types,
            @ToolParam(description = "是否包含已归档记忆", required = false) Boolean includeArchived,
            @ToolParam(description = "返回条数上限", required = false) Integer limit) {
        if (!MemoryToolSupport.isEnabled()) return Map.of("code", 503, "message", "Memory disabled");
        log.info("=== Tool call: memory_search === query={}", query);
        try {
            List<MemoryType> typeList = null;
            if (types != null && !types.isEmpty()) {
                typeList = types.stream().map(MemoryType::fromString).filter(Objects::nonNull).toList();
            }
            String userId = currentUserId();
            String scope = currentScope();
            List<Memory> results = svc().search(userId, scope, query, typeList,
                includeArchived != null && includeArchived, limit != null ? limit : 10);

            List<Map<String, Object>> items = results.stream().map(m -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", m.getId());
                item.put("type", m.getMemoryType());
                item.put("content", m.getContent());
                item.put("confidence", m.getConfidence());
                item.put("created_at", m.getCreatedAt());
                return item;
            }).toList();

            return Map.of("code", 200, "results", items, "total", items.size());
        } catch (Exception e) {
            log.error("memory_search error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed: " + e.getMessage());
        }
    }

    @Tool(name = "session_search", description = "搜索历史会话中的聊天消息原文。")
    public Map<String, Object> sessionSearch(
            @ToolParam(description = "搜索关键词或语义查询") String query,
            @ToolParam(description = "可选，限定搜索指定 session", required = false) String sessionId,
            @ToolParam(description = "返回条数上限", required = false) Integer limit) {
        if (!MemoryToolSupport.isEnabled()) return Map.of("code", 503, "message", "Memory disabled");
        log.info("=== Tool call: session_search === query={}", query);
        try {
            String userId = currentUserId();
            List<Map<String, Object>> results = svc().searchSession(userId, query, sessionId,
                limit != null ? limit : 10);
            return Map.of("code", 200, "results", results, "total", results.size());
        } catch (Exception e) {
            log.error("session_search error: {}", e.getMessage());
            return Map.of("code", 500, "message", "Failed: " + e.getMessage());
        }
    }

    // --- Prompt text for registration ---

    public static String promptWrite() {
        return "写入记忆：记录用户身份、偏好、惯例、项目画像、流水、教训。PROJECT_PORTRAIT 需指定 chapter。";
    }

    public static String promptSearch() {
        return "搜索记忆库：按语义查询记忆，可按类型过滤。";
    }

    public static String promptSessionSearch() {
        return "搜索会话原文：在历史聊天消息中查找相关内容。";
    }

    private String currentUserId() {
        // 复用现有的 userId 获取方式
        return com.winning.ihs.agentrt.core.RequestCtx.currentUserId();
    }

    private String currentScope() {
        // 从当前会话上下文解析
        return ""; // TODO: 从 TurnContext 获取
    }
}
```

- [ ] **Step 2: 验证编译并提交**

```bash
cd agt2java && mvn compile -pl . -q
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/tool/MemoryTools.java
git commit -m "feat(memory): add MemoryTools with 3 LLM tools"
```

### Task 12: 更新 ToolRegistry 注册

**Files:**
- Modify: `src/main/java/com/winning/ihs/agentrt/chat/core/ToolRegistry.java`

- [ ] **Step 1: 替换 registerMemoryTools 方法**

找到 `registerMemoryTools` 方法，替换为：

```java
private static void registerMemoryTools(List<ToolCallback> callbacks) {
    if (!MemoryToolSupport.isEnabled()) {
        log.info("Skip memory_* registration: memory.enabled=false");
        return;
    }
    ToolCallback[] tcs = ToolCallbacks.from(new MemoryTools());
    // memory_write
    callbacks.add(new CallbackInvoke(tcs[0], MemoryTools.promptWrite()));
    // memory_search
    callbacks.add(new CallbackInvoke(tcs[1], MemoryTools.promptSearch()));
    // session_search
    callbacks.add(new CallbackInvoke(tcs[2], MemoryTools.promptSessionSearch()));
}
```

- [ ] **Step 2: 更新 MemoryToolSupport 工具名列表**

修改 `src/main/java/com/winning/ihs/agentrt/tools/mem/MemoryToolSupport.java`：

```java
public static final Set<String> TOOL_NAMES = Set.of(
    "memory_write", "memory_search", "session_search"
);
```

- [ ] **Step 3: 验证编译并提交**

```bash
cd agt2java && mvn compile -pl . -q
git add agt2java/src/main/java/com/winning/ihs/agentrt/chat/core/ToolRegistry.java \
       agt2java/src/main/java/com/winning/ihs/agentrt/tools/mem/MemoryToolSupport.java
git commit -m "refactor(memory): update ToolRegistry for 3 new tools"
```

---

## Phase 5: Extractors + Job Handlers

### Task 13: 创建 JournalExtractor + LessonExtractor

**Files:**
- Create: `src/main/java/com/winning/ihs/agentrt/core/memory/extract/JournalExtractor.java`
- Create: `src/main/java/com/winning/ihs/agentrt/core/memory/extract/LessonExtractor.java`

- [ ] **Step 1: 实现 JournalExtractor**

```java
package com.winning.ihs.agentrt.core.memory.extract;

import com.winning.ihs.agentrt.base.model.Memory;
import com.winning.ihs.agentrt.core.memory.MemoryType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 项目流水抽取器 — LLM 驱动
 */
public class JournalExtractor {
    private static final Logger log = LoggerFactory.getLogger(JournalExtractor.class);

    private static final String PROMPT = """
        你是一个记忆抽取器。从以下对话片段中提取「项目流水」。
        格式要求：「%s：一句事实」，每条 ≤300 字。
        只记录有项目意义的决策、进展、技术变更。
        如果没有值得记录的流水，返回空数组。

        对话片段：
        %s

        返回 JSON：[{ "content": "..." }]
        """;

    public List<Map<String, String>> extract(String messages, int maxEntries) {
        String today = LocalDate.now().toString();
        String prompt = String.format(PROMPT, today, messages);
        try {
            // 调用 LLM（复用主模型）
            String response = callLlm(prompt);
            return parseJsonArray(response, maxEntries);
        } catch (Exception e) {
            log.warn("JournalExtractor failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private String callLlm(String prompt) {
        // TODO: 委托给现有的 LLM 调用基础设施
        return "[]";
    }

    private List<Map<String, String>> parseJsonArray(String json, int maxEntries) {
        // TODO: JSON 解析
        return Collections.emptyList();
    }
}
```

- [ ] **Step 2: 实现 LessonExtractor**

```java
package com.winning.ihs.agentrt.core.memory.extract;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 项目教训抽取器 — LLM 驱动
 */
public class LessonExtractor {
    private static final Logger log = LoggerFactory.getLogger(LessonExtractor.class);

    private static final String PROMPT = """
        你是一个记忆抽取器。从以下对话片段中提取「项目教训」。
        格式要求：「现象；原因；修正」，每条 ≤300 字。
        如果没有值得记录的教训，返回空数组。

        对话片段：
        %s

        返回 JSON：[{ "content": "..." }]
        """;

    public List<Map<String, String>> extract(String messages, int maxEntries) {
        String prompt = String.format(PROMPT, messages);
        try {
            String response = callLlm(prompt);
            return parseJsonArray(response, maxEntries);
        } catch (Exception e) {
            log.warn("LessonExtractor failed: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    private String callLlm(String prompt) {
        // TODO: 委托给现有的 LLM 调用基础设施
        return "[]";
    }

    private List<Map<String, String>> parseJsonArray(String json, int maxEntries) {
        // TODO: JSON 解析
        return Collections.emptyList();
    }
}
```

- [ ] **Step 3: 验证编译并提交**

```bash
cd agt2java && mvn compile -pl . -q
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/extract/
git commit -m "feat(memory): add JournalExtractor and LessonExtractor"
```

### Task 14: 创建 3 个 Job Handler

**Files:**
- Create: `src/main/java/com/winning/ihs/agentrt/core/memory/job/MemoryExtractJob.java`
- Create: `src/main/java/com/winning/ihs/agentrt/core/memory/job/MemoryConsolidateJob.java`
- Create: `src/main/java/com/winning/ihs/agentrt/core/memory/job/MemoryMaintainJob.java`

- [ ] **Step 1: 实现 MemoryExtractJob**

```java
package com.winning.ihs.agentrt.core.memory.job;

import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.memory.extract.JournalExtractor;
import com.winning.ihs.agentrt.core.memory.extract.LessonExtractor;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class MemoryExtractJob implements JobHandler {
    private static final Logger log = LoggerFactory.getLogger(MemoryExtractJob.class);

    @Override
    public String handlerName() { return "memory.extract"; }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        if (MemoryService.INSTANCE == null) return JobResult.fail("MemoryService not initialized");
        log.info("MemoryExtractJob started");
        try {
            // TODO: 扫描近期 session，增量抽取
            // 1. 查询 24h 内更新的 session（max 20）
            // 2. 对每个 session：检查 fingerprint → 读取增量消息 → 信号检测
            // 3. 并行调用 JournalExtractor + LessonExtractor
            // 4. 质量门控 + cap 检查
            // 5. MemoryService.batchWrite(entries)
            // 6. 更新 session.data.memoryExtract 状态
            return JobResult.success("MemoryExtractJob completed");
        } catch (Exception e) {
            log.error("MemoryExtractJob failed: {}", e.getMessage());
            return JobResult.fail(e.getMessage());
        }
    }
}
```

- [ ] **Step 2: 实现 MemoryConsolidateJob**

```java
package com.winning.ihs.agentrt.core.memory.job;

import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class MemoryConsolidateJob implements JobHandler {
    private static final Logger log = LoggerFactory.getLogger(MemoryConsolidateJob.class);

    @Override
    public String handlerName() { return "memory.consolidate"; }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        if (MemoryService.INSTANCE == null) return JobResult.fail("MemoryService not initialized");
        log.info("MemoryConsolidateJob started");
        try {
            // TODO: 按 user_id + workspace_scope 聚合短期记忆
            // 1. findDistinctWorkspaceGroups()
            // 2. 对每组：findActiveShortTerm() → 检查条数
            // 3. 获取/初始化画像
            // 4. 对 4 个章节逐一：检查主动写入保护 → 筛选相关短期 → LLM 合并
            // 5. updatePortraitChapter()
            // 6. 被合并的短期记忆 archiveById()
            return JobResult.success("MemoryConsolidateJob completed");
        } catch (Exception e) {
            log.error("MemoryConsolidateJob failed: {}", e.getMessage());
            return JobResult.fail(e.getMessage());
        }
    }
}
```

- [ ] **Step 3: 实现 MemoryMaintainJob**

```java
package com.winning.ihs.agentrt.core.memory.job;

import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class MemoryMaintainJob implements JobHandler {
    private static final Logger log = LoggerFactory.getLogger(MemoryMaintainJob.class);

    @Override
    public String handlerName() { return "memory.maintain"; }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        if (MemoryService.INSTANCE == null) return JobResult.fail("MemoryService not initialized");
        log.info("MemoryMaintainJob started");
        try {
            int affected = MemoryService.INSTANCE.decayAndArchive();
            // TODO: 补充去重和补 embedding
            return JobResult.success("MemoryMaintainJob completed: " + affected + " records affected");
        } catch (Exception e) {
            log.error("MemoryMaintainJob failed: {}", e.getMessage());
            return JobResult.fail(e.getMessage());
        }
    }
}
```

- [ ] **Step 4: 验证编译并提交**

```bash
cd agt2java && mvn compile -pl . -q
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/job/
git commit -m "feat(memory): add 3 Job handlers (extract, consolidate, maintain)"
```

---

## Phase 6: 集成 — TurnPromptBuilder + MainLoopRunner

### Task 15: 修改 TurnPromptBuilder

**Files:**
- Modify: `src/main/java/com/winning/ihs/agentrt/chat/loop/TurnPromptBuilder.java`

- [ ] **Step 1: 替换 loadMemoryPreload 方法**

找到 `loadMemoryPreload` 方法，替换为新的实现：

```java
private static String loadMemoryPreload(String sessionId, String baseline) {
    if (MemoryService.INSTANCE == null) return "";
    MemoryConfig cfg = AgentRTProp.INSTANCE.getMemory();
    if (!cfg.isEnabled() || !cfg.getPreload().isEnabled()) return "";

    String userId = RequestCtx.currentUserId();
    if (userId == null) return "";

    String scope = MemoryWorkspaceScope.resolve(
        SessionService.INSTANCE.getAgent(sessionId),
        SessionService.INSTANCE.getDirectory(sessionId));

    // Pin
    List<Memory> pins = MemoryService.INSTANCE.loadPin(userId);
    // 智能体/分身优先级过滤
    boolean hasIdentity = baselineContains(baseline, "identity", "身份", "角色");
    boolean hasPreference = baselineContains(baseline, "preference", "偏好", "风格");
    pins = pins.stream()
        .filter(m -> !(hasIdentity && "IDENTITY".equals(m.getMemoryType())))
        .filter(m -> !(hasPreference && "PREFERENCE".equals(m.getMemoryType())))
        .toList();

    // Preload
    String userQuery = extractLastUserQuery(sessionId);
    List<Memory> recalls = MemoryService.INSTANCE.loadForPreload(userId, scope, userQuery);

    return formatMemoryPreload(pins, recalls);
}

private static boolean baselineContains(String baseline, String... keywords) {
    if (baseline == null) return false;
    String lower = baseline.toLowerCase();
    for (String kw : keywords) {
        if (lower.contains(kw.toLowerCase())) return true;
    }
    return false;
}

private static String formatMemoryPreload(List<Memory> pins, List<Memory> recalls) {
    StringBuilder sb = new StringBuilder();
    sb.append("\n<memory_preload>\n");

    if (!pins.isEmpty()) {
        sb.append("  <pin>\n");
        for (Memory p : pins) {
            String tag = p.getMemoryType().toLowerCase();
            sb.append("    <").append(tag).append(">")
              .append(p.getContent())
              .append("</").append(tag).append(">\n");
        }
        sb.append("  </pin>\n");
    }

    if (!recalls.isEmpty()) {
        sb.append("  <recall>\n");
        for (Memory r : recalls) {
            String tag = r.getMemoryType().toLowerCase();
            sb.append("    <").append(tag).append(">")
              .append(r.getContent())
              .append("</").append(tag).append(">\n");
        }
        sb.append("  </recall>\n");
    }

    sb.append("</memory_preload>\n");
    return sb.toString();
}
```

- [ ] **Step 2: 更新 build() 方法中的调用**

在 `build()` 方法中 step==1 分支，将旧的 `loadMemoryPreload(sessionId)` 调用替换为 `loadMemoryPreload(sessionId, systemContent)` — 传入已构建的 baseline 内容用于智能体优先级检查。

- [ ] **Step 3: 验证编译并提交**

```bash
cd agt2java && mvn compile -pl . -q
git add agt2java/src/main/java/com/winning/ihs/agentrt/chat/loop/TurnPromptBuilder.java
git commit -m "refactor(memory): update TurnPromptBuilder with new preload + agent priority"
```

### Task 16: 清理 MainLoopRunner

**Files:**
- Modify: `src/main/java/com/winning/ihs/agentrt/chat/loop/MainLoopRunner.java`

- [ ] **Step 1: 删除 triggerMemoryExtraction 调用**

在 `cleanupSession()` 方法中，删除 `triggerMemoryExtraction(sessionId);` 调用行。

- [ ] **Step 2: 删除 triggerMemoryExtraction 方法**

删除 `triggerMemoryExtraction(String sessionId)` 整个静态方法。

- [ ] **Step 3: 删除 memoryFlushedSessions 引用**

如果 `MainLoopRunner` 中有 `memoryFlushedSessions` 的引用或 import，删除。

- [ ] **Step 4: 验证编译并提交**

```bash
cd agt2java && mvn compile -pl . -q
git add agt2java/src/main/java/com/winning/ihs/agentrt/chat/loop/MainLoopRunner.java
git commit -m "refactor(memory): remove session-end extraction and flush from MainLoopRunner"
```

---

## Phase 7: 删除旧代码

### Task 17: 删除不再需要的文件

- [ ] **Step 1: 删除存储层文件**

```bash
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/FileMemoryStore.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryFactory.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/IndexManager.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryAttachment.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MultimodalSearch.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/FileKeywordStrategy.java
```

- [ ] **Step 2: 删除写入路径文件**

```bash
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/DailySessionLogBuilder.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryMarkdown.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemorySource.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/ColdStorage.java
```

- [ ] **Step 3: 删除旧工具和域文件**

```bash
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryDomain.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryQuotaManager.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/StaleValidator.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryFacade.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryPreload.java
```

- [ ] **Step 4: 删除旧抽取/沉淀文件**

```bash
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryExtractor.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/memory/MemoryConsolidator.java
```

- [ ] **Step 5: 删除旧 Job Handler 和 Scheduler**

```bash
rm agt2java/src/main/java/com/winning/ihs/agentrt/job/execute/MemoryDailyJobHandler.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/job/execute/MemoryLongTermJobHandler.java
rm agt2java/src/main/java/com/winning/ihs/agentrt/core/shedule/MemoryRefreshScheduler.java
```

- [ ] **Step 6: 删除旧 MemoryTool**

```bash
rm agt2java/src/main/java/com/winning/ihs/agentrt/tools/mem/MemoryTool.java
```

- [ ] **Step 7: 修复编译错误**

删除文件后，搜索所有引用已删除类的代码并修复：
- `import` 语句清理
- `MemoryFactory.get()` 调用替换
- 旧 `MemoryType` 枚举值引用替换
- 旧 `JobService.runDaily()` / `runLongTerm()` 引用替换

Run: `cd agt2java && mvn compile -pl . 2>&1 | grep ERROR | head -20`

- [ ] **Step 8: Commit**

```bash
git add -A
git commit -m "refactor(memory): delete old memory files and fix references"
```

### Task 18: 清理 PromptState 和 CompactionConfig

**Files:**
- Modify: `src/main/java/com/winning/ihs/agentrt/chat/state/PromptState.java`
- Modify: `src/main/java/com/winning/ihs/agentrt/core/config/CompactionConfig.java`

- [ ] **Step 1: 删除 PromptState.memoryFlushedSessions**

在 `PromptState.java` 中删除 `memoryFlushedSessions` 字段及其相关方法。

- [ ] **Step 2: 删除 CompactionConfig 中 memoryFlush 配置**

在 `CompactionConfig.java` 中删除 `memoryFlush` 相关的内部类和字段。

- [ ] **Step 3: 验证编译并提交**

```bash
cd agt2java && mvn compile -pl . -q
git add -A
git commit -m "refactor(memory): remove memoryFlush from PromptState and CompactionConfig"
```

---

## Phase 8: 配置 + 全量编译

### Task 19: 更新 application.yml 配置

**Files:**
- Modify: `src/main/resources/application.yml`（添加 memory 配置块）

- [ ] **Step 1: 添加新 memory 配置**

在 `application.yml` 中添加（或替换现有的 `memory:` 块）：

```yaml
memory:
  enabled: false
  embedding:
    model: bge-m3
    dimension: 1024
    endpoint: http://localhost:8090/embedding
  preload:
    enabled: true
    onlyStep: 1
    maxEntries: 10
    maxTokens: 2000
    shortTermMaxEntries: 2
    shortTermMaxTokenRatio: 0.2
    includeArchived: false
  pin:
    identityMaxTokens: 300
    optionalPreferenceMaxTokens: 150
  write:
    maxContentLength: 300
    portraitMaxContentLength: 3000
    deduplicationThreshold: 0.95
  jobs:
    extract:
      enabled: true
      interval: 5m
      sessionWindow: 24h
      maxSessionsPerRun: 20
      journalCapPerSession: 2
      journalCapPerDay: 5
      lessonCapPerSession: 1
      lessonCapPerDay: 3
      extractionSimilarityThreshold: 0.9
    consolidate:
      enabled: true
      cron: "0 3 2 * * *"
      thresholdTrigger:
        minShortTermEntries: 10
        minIntervalHours: 12
      activeWriteProtectionDays: 7
      minEntriesToConsolidate: 3
      relevanceThreshold: 0.5
    maintain:
      enabled: true
      cron: "0 30 2 * * *"
      archiveConfidenceThreshold: 0.2
      archiveMinAgeDays: 90
      deleteArchivedAgeDays: 180
      deduplicationThreshold: 0.95
```

- [ ] **Step 2: Commit**

```bash
git add agt2java/src/main/resources/application.yml
git commit -m "feat(memory): add new memory config to application.yml"
```

### Task 20: 全量编译验证

- [ ] **Step 1: 全量编译**

Run: `cd agt2java && mvn clean compile -pl .`
Expected: BUILD SUCCESS

- [ ] **Step 2: 修复残余编译错误**

如有错误，逐一修复：
- 旧类型引用 → 新枚举值
- 旧方法签名 → 新接口
- 缺失 import → 补充

- [ ] **Step 3: 运行现有测试**

Run: `cd agt2java && mvn test -pl . 2>&1 | tail -20`

- [ ] **Step 4: 修复测试失败**

根据测试结果修复失败的测试用例。

- [ ] **Step 5: Final commit**

```bash
git add -A
git commit -m "fix(memory): resolve all compilation and test errors after refactor"
```
