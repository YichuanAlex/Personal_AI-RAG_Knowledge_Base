# 压缩存储架构改造 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将压缩结果从原始消息分离到独立存储（agentrt_compact 表 + CompactContextService），确保前端滚动不受压缩影响，LLM 通过拼接路径读取压缩上下文。

**Architecture:** 双路径模型——前端读取原始消息（MessageService），LLM 读取压缩上下文+新消息拼接（CompactContextService）。压缩管道输出写入 agentrt_compact 表而非替换原始消息。内存优先写入（ConcurrentHashMap），DB 异步写入。

**Tech Stack:** Java / Spring Boot / MyBatis @Mapper / ConcurrentHashMap / GlobalBus SSE

---

## 文件结构

### 新建文件

- `base/model/CompactContextRow.java` — agentrt_compact 表的行模型（MyBatis 映射）
- `base/mapper/CompactMapper.java` — agentrt_compact 表的 MyBatis Mapper（@Insert/@Update/@Select/@Delete）
- `chat/compact/CompactContext.java` — 压缩上下文数据结构（compactMessages + lastOriginalMsgId + layer + tokenCount + compactAt）
- `chat/compact/CompactContextService.java` — 门面类（内存缓存 + getLLMMessages 拼接 + save 双写 + loadFromDb + clear）
- `chat/compact/CompactContextPersistence.java` — DB 持久化（CompactMapper 调用 + JSON 序列化/反序列化）
- `docs/db_tables/agentrt_compact.yaml` — 建表文档

### 修改文件

- `base/mapper/MapperHolder.java` — 注册 CompactMapper
- `chat/loop/CompactBridge.java` — runPipeline() 写入路径改为 CompactContextService.save()，SSE 事件改为 session.compact.created
- `chat/loop/MainLoopRunner.java` — scanMessageState() 读取路径改为 CompactContextService.getLLMMessages()，replacer 改为 CompactContextService.save()
- `chat/loop/MessageReplacer.java` — 接口签名调整（或新增 CompactSaver 接口）

---

### Task 1: 建表文档 + DB Row 模型 + Mapper

**Files:**
- Create: `docs/db_tables/agentrt_compact.yaml`
- Create: `base/model/CompactContextRow.java`
- Create: `base/mapper/CompactMapper.java`
- Modify: `base/mapper/MapperHolder.java:25` — 增加 `@Autowired public CompactMapper compactMapper;`

- [ ] **Step 1: 创建 agentrt_compact.yaml 建表文档**

```yaml
description: "压缩上下文表。每个会话一行，存储压缩管道输出的消息列表 JSON 及元数据。重新压缩时 UPDATE 覆盖旧数据。"
table: agentrt_compact

columns:
  - name: session_id
    type: TEXT
    primary_key: true
    desc: "所属会话 ID，引用 agentrt_session.id"
  - name: compact_data
    type: TEXT
    not_null: true
    desc: "压缩消息列表 JSON（PipelineResult.resultMessages 序列化）"
  - name: last_covered_msg_id
    type: TEXT
    desc: "管道输出中最后一条原始消息 ID（LLM 拼接用）"
  - name: layer
    type: INTEGER
    not_null: true
    desc: "达到的压缩层数（1~5）"
  - name: token_count
    type: INTEGER
    not_null: true
    desc: "压缩后估算 token 数"
  - name: compact_at
    type: CHAR(19)
    not_null: true
    desc: "压缩时间戳（Unix 毫秒）"
  - name: created_at
    type: CHAR(19)
    not_null: true
    desc: "首次创建时间"
  - name: updated_at
    type: CHAR(19)
    not_null: true
    desc: "最近更新时间"

references:
  - column: session_id
    ref_table: agentrt_session
    ref_column: id

indexes: []

init: null
```

- [ ] **Step 2: 创建 CompactContextRow.java 行模型**

```java
package com.winning.ihs.agentrt.base.model;

/**
 * agentrt_compact 表行模型 — 每个会话一行压缩上下文。
 */
public class CompactContextRow {
    private String sessionId;
    private String compactData;       // JSON
    private String lastCoveredMsgId;
    private int layer;
    private int tokenCount;
    private String compactAt;         // CHAR(19) 时间戳
    private String createdAt;
    private String updatedAt;

    // getters / setters — 标准 POJO 格式
    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getCompactData() { return compactData; }
    public void setCompactData(String compactData) { this.compactData = compactData; }
    public String getLastCoveredMsgId() { return lastCoveredMsgId; }
    public void setLastCoveredMsgId(String lastCoveredMsgId) { this.lastCoveredMsgId = lastCoveredMsgId; }
    public int getLayer() { return layer; }
    public void setLayer(int layer) { this.layer = layer; }
    public int getTokenCount() { return tokenCount; }
    public void setTokenCount(int tokenCount) { this.tokenCount = tokenCount; }
    public String getCompactAt() { return compactAt; }
    public void setCompactAt(String compactAt) { this.compactAt = compactAt; }
    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
    public String getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
}
```

- [ ] **Step 3: 创建 CompactMapper.java**

```java
package com.winning.ihs.agentrt.base.mapper;

import com.winning.ihs.agentrt.base.model.Compact;
import org.apache.ibatis.annotations.*;

/**
 * agentrt_compact 表持久化 — 每会话一行压缩上下文。
 */
@Mapper
public interface CompactMapper {

    String CHAR19 = "com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler";

    @Insert("INSERT INTO agentrt_compact (session_id, compact_data, last_covered_msg_id, " +
            "layer, token_count, compact_at, created_at, updated_at) " +
            "VALUES (#{sessionId}, #{compactData}, #{lastCoveredMsgId}, " +
            "#{layer}, #{tokenCount}, #{compactAt, typeHandler=" + CHAR19 + "}, " +
            "#{createdAt, typeHandler=" + CHAR19 + "}, #{updatedAt, typeHandler=" + CHAR19 + "})")
    void insertRow(Compact row);

    @Update("UPDATE agentrt_compact SET compact_data = #{compactData}, " +
            "last_covered_msg_id = #{lastCoveredMsgId}, layer = #{layer}, " +
            "token_count = #{tokenCount}, compact_at = #{compactAt, typeHandler=" + CHAR19 + "}, " +
            "updated_at = #{updatedAt, typeHandler=" + CHAR19 + "} " +
            "WHERE session_id = #{sessionId}")
    void updateRow(Compact row);

    @Select("SELECT session_id AS sessionId, compact_data AS compactData, " +
            "last_covered_msg_id AS lastCoveredMsgId, layer, token_count AS tokenCount, " +
            "compact_at AS compactAt, created_at AS createdAt, updated_at AS updatedAt " +
            "FROM agentrt_compact WHERE session_id = #{sessionId}")
    @Results({
            @Result(property = "compactAt", column = "compactAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "createdAt", column = "createdAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class),
            @Result(property = "updatedAt", column = "updatedAt", typeHandler = com.winning.ihs.agentrt.base.mybatis.Char19TimestampTypeHandler.class)
    })
    Compact selectBySessionId(@Param("sessionId") String sessionId);

    @Delete("DELETE FROM agentrt_compact WHERE session_id = #{sessionId}")
    void deleteBySessionId(@Param("sessionId") String sessionId);
}
```

- [ ] **Step 4: 在 MapperHolder 注册 CompactMapper**

在 `MapperHolder.java` 中增加：

```java
@Autowired public CompactMapper compactMapper;
```

- [ ] **Step 5: 执行建表 SQL**

通过后端日志或手动执行建表 SQL：

```sql
CREATE TABLE IF NOT EXISTS agentrt_compact (
    session_id   TEXT PRIMARY KEY,
    compact_data TEXT NOT NULL,
    last_covered_msg_id TEXT,
    layer        INTEGER NOT NULL,
    token_count  INTEGER NOT NULL,
    compact_at   CHAR(19) NOT NULL,
    created_at   CHAR(19) NOT NULL,
    updated_at   CHAR(19) NOT NULL
);
```

由于项目使用 `ddl-auto: update`，启动后端可能自动建表。但 MyBatis 不管理 JPA entity，需手动建表。执行：

```bash
bash /Users/admin/Documents/agentrt/agentrt/.devctl/devctl.sh restart agt2java
```

然后检查表是否存在（通过 H2/SQLite 控制台或日志确认）。

- [ ] **Step 6: 验证 Mapper 可用**

重启后端后查看日志，确认 MyBatis 正确扫描到 `CompactMapper`，无报错。

```bash
bash /Users/admin/Documents/agentrt/agentrt/.devctl/devctl.sh logs agt2java 2>&1 | grep -i "CompactMapper\|agentrt_compact"
```

- [ ] **Step 7: Commit**

```bash
git add docs/db_tables/agentrt_compact.yaml \
        agt2java/src/main/java/com/winning/ihs/agentrt/base/model/CompactContextRow.java \
        agt2java/src/main/java/com/winning/ihs/agentrt/base/mapper/CompactMapper.java \
        agt2java/src/main/java/com/winning/ihs/agentrt/base/mapper/MapperHolder.java
git commit -m "feat: add agentrt_compact table, CompactContextRow model and CompactMapper"
```

---

### Task 2: CompactContext 数据结构 + CompactContextPersistence

**Files:**
- Create: `chat/compact/CompactContext.java`
- Create: `chat/compact/CompactContextPersistence.java`

- [ ] **Step 1: 创建 CompactContext.java**

```java
package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.msg.core.ChatMessage;
import com.winning.ihs.agentrt.msg.core.ChatMsgType;

import java.util.ArrayList;
import java.util.List;

/**
 * 压缩上下文 — 内存中的压缩结果数据结构。
 * <p>
 * 存储：管道输出的压缩消息列表 + 元数据。
 * 用途：CompactContextService 内部缓存，LLM 拼接路径。
 */
public class CompactContext {

    /** 管道输出的压缩消息列表（摘要 + 尾部保护消息） */
    private List<ChatMessage> compactMessages;

    /** 管道输出中最后一条原始消息的 ID（LLM 拼接起点） */
    private String lastOriginalMsgId;

    /** 达到的压缩层数（1~5） */
    private int layer;

    /** 压缩后估算 token 数 */
    private int tokenCount;

    /** 压缩时间戳（毫秒） */
    private long compactAt;

    public CompactContext() {}

    public CompactContext(List<ChatMessage> compactMessages, String lastOriginalMsgId,
                         int layer, int tokenCount, long compactAt) {
        this.compactMessages = compactMessages;
        this.lastOriginalMsgId = lastOriginalMsgId;
        this.layer = layer;
        this.tokenCount = tokenCount;
        this.compactAt = compactAt;
    }

    /**
     * 从 PipelineResult 构造 CompactContext。
     * lastOriginalMsgId 取 resultMessages 中最后一个非 COMPACT 类型消息的 ID。
     */
    public static CompactContext fromPipelineResult(PipelineResult result) {
        List<ChatMessage> msgs = result.getResultMessages();
        String lastOriginalId = findLastOriginalMsgId(msgs);

        return new CompactContext(
                msgs,
                lastOriginalId,
                result.getLayerReached(),
                result.getTotalTokensSaved() > 0 ? estimateTokenCount(msgs) : 0,
                System.currentTimeMillis()
        );
    }

    /**
     * 在管道输出消息列表中，找最后一个非 COMPACT/SYSTEM 类型消息的 ID。
     * COMPACT 和 SYSTEM 类型是压缩生成的摘要消息，不是原始消息。
     * 如果全是压缩消息（极端情况），取最后一条的 ID。
     */
    private static String findLastOriginalMsgId(List<ChatMessage> msgs) {
        if (msgs == null || msgs.isEmpty()) return null;

        // 从尾部往前找，优先找 USER/ASSISTANT 类型
        for (int i = msgs.size() - 1; i >= 0; i--) {
            ChatMessage msg = msgs.get(i);
            if (msg.getInfo() == null) continue;
            ChatMsgType type = msg.getInfo().getMessageType();
            if (type == ChatMsgType.USER || type == ChatMsgType.ASSISTANT) {
                return msg.getInfo().getId();
            }
        }
        // 兜底：取最后一条消息的 ID（可能是 SYSTEM/COMPACT 类型）
        ChatMessage last = msgs.get(msgs.size() - 1);
        return last.getInfo() != null ? last.getInfo().getId() : null;
    }

    /** 粗略估算消息列表 token 数 */
    private static int estimateTokenCount(List<ChatMessage> msgs) {
        return L0TokenEstimatorV2.estimateTokens(msgs);
    }

    // ===== getters / setters =====

    public List<ChatMessage> getCompactMessages() { return compactMessages; }
    public void setCompactMessages(List<ChatMessage> compactMessages) { this.compactMessages = compactMessages; }
    public String getLastOriginalMsgId() { return lastOriginalMsgId; }
    public void setLastOriginalMsgId(String lastOriginalMsgId) { this.lastOriginalMsgId = lastOriginalMsgId; }
    public int getLayer() { return layer; }
    public void setLayer(int layer) { this.layer = layer; }
    public int getTokenCount() { return tokenCount; }
    public void setTokenCount(int tokenCount) { this.tokenCount = tokenCount; }
    public long getCompactAt() { return compactAt; }
    public void setCompactAt(long compactAt) { this.compactAt = compactAt; }
}
```

- [ ] **Step 2: 创建 CompactContextPersistence.java**

```java
package com.winning.ihs.agentrt.chat.compact;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.Compact;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * 压缩上下文 DB 持久化 — 将 CompactContext 写入 agentrt_compact 表。
 * <p>
 * 写入策略：
 * - save: INSERT or UPDATE（先查是否已存在行，再决定 insert/update）
 * - saveAsync: 异步写入（不阻塞主循环）
 * - load: 从 DB 加载并反序列化回 CompactContext
 * - delete: 删除会话的压缩上下文行
 */
public class CompactContextPersistence {

    private static final Logger log = LoggerFactory.getLogger(CompactContextPersistence.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    /** 同步保存：写入 DB（INSERT or UPDATE） */
    public void save(String sessionId, CompactContext ctx) {
        try {
            Compact existing = MapperHolder.INSTANCE.compactMapper.selectBySessionId(sessionId);
            Compact row = toRow(sessionId, ctx);

            if (existing != null) {
                MapperHolder.INSTANCE.compactMapper.updateRow(row);
                log.debug("[CompactPersist] UPDATE: session={}", sessionId);
            } else {
                MapperHolder.INSTANCE.compactMapper.insertRow(row);
                log.debug("[CompactPersist] INSERT: session={}", sessionId);
            }
        } catch (Exception e) {
            log.warn("[CompactPersist] DB 写入失败（不影响运行）: session={}, error={}", sessionId, e.getMessage());
            // DB 写入失败不阻塞——内存数据仍有效
        }
    }

    /** 异步保存：不阻塞主推理循环 */
    public CompletableFuture<Void> saveAsync(String sessionId, CompactContext ctx) {
        return CompletableFuture.runAsync(() -> save(sessionId, ctx));
    }

    /** 从 DB 加载：反序列化 compact_data JSON → CompactContext */
    public CompactContext load(String sessionId) {
        try {
            Compact row = MapperHolder.INSTANCE.compactMapper.selectBySessionId(sessionId);
            if (row == null) return null;

            List<ChatMessage> msgs = JSON.readValue(row.getCompactData(),
                    JSON.getTypeFactory().constructCollectionType(List.class, ChatMessage.class));

            return new CompactContext(msgs, row.getLastCoveredMsgId(),
                    row.getLayer(), row.getTokenCount(),
                    Long.parseLong(row.getCompactAt()));
        } catch (Exception e) {
            log.warn("[CompactPersist] DB 加载失败: session={}, error={}", sessionId, e.getMessage());
            return null;
        }
    }

    /** 删除会话的压缩上下文行 */
    public void delete(String sessionId) {
        try {
            MapperHolder.INSTANCE.compactMapper.deleteBySessionId(sessionId);
        } catch (Exception e) {
            log.warn("[CompactPersist] DB 删除失败: session={}, error={}", sessionId, e.getMessage());
        }
    }

    /** CompactContext → CompactContextRow 转换 */
    private Compact toRow(String sessionId, CompactContext ctx) {
        try {
            String compactJson = JSON.writeValueAsString(ctx.getCompactMessages());
            String now = String.valueOf(System.currentTimeMillis());

            Compact row = new Compact();
            row.setSessionId(sessionId);
            row.setCompactData(compactJson);
            row.setLastCoveredMsgId(ctx.getLastOriginalMsgId());
            row.setLayer(ctx.getLayer());
            row.setTokenCount(ctx.getTokenCount());
            row.setCompactAt(now);
            row.setCreatedAt(now);
            row.setUpdatedAt(now);
            return row;
        } catch (Exception e) {
            log.error("[CompactPersist] JSON 序列化失败: session={}", sessionId, e);
            throw new RuntimeException("CompactContext serialization failed", e);
        }
    }
}
```

- [ ] **Step 3: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/chat/compact/CompactContext.java \
        agt2java/src/main/java/com/winning/ihs/agentrt/chat/compact/CompactContextPersistence.java
git commit -m "feat: add CompactContext data structure and CompactContextPersistence"
```

---

### Task 3: CompactContextService 门面类

**Files:**
- Create: `chat/compact/CompactContextService.java`

- [ ] **Step 1: 创建 CompactContextService.java**

```java
package com.winning.ihs.agentrt.chat.compact;

import com.winning.ihs.agentrt.base.service.MessageService;
import com.winning.ihs.agentrt.msg.core.ChatMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 压缩上下文管理门面 — 内存缓存 + DB 持久化 + LLM 拼接路径。
 * <p>
 * 核心方法：
 * - getLLMMessages(): 拼接 compactMessages + 新原始消息（LLM 读取路径）
 * - save(): 压缩完成后保存（内存立即 + DB 异步）
 * - loadFromDb(): 会话恢复时从 DB 加载到内存
 * - clear(): 清除（会话删除时）
 */
@Service
public class CompactContextService {

    public CompactContextService() {
        INSTANCE = this;
    }

    public static volatile CompactContextService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(CompactContextService.class);

    /** 内存缓存：sessionId → CompactContext */
    private final ConcurrentHashMap<String, CompactContext> cache = new ConcurrentHashMap<>();

    /** DB 持久化 */
    private final CompactPersistence persistence = new CompactPersistence();

    // ===== LLM 读取路径 =====

    /**
     * 获取 LLM 可见的消息列表。
     * <p>
     * 拼接逻辑：
     * 1. 如果无压缩上下文 → 返回原始消息（和之前一样）
     * 2. 如果有压缩上下文 → compactMessages + 原始消息中 ID > lastOriginalMsgId 的部分
     *
     * @param sessionId 会话 ID
     * @return LLM 可见的消息列表
     */
    public List<ChatMessage> getLLMMessages(String sessionId) {
        CompactContext ctx = cache.get(sessionId);

        if (ctx == null) {
            // 无压缩，直接用原始消息
            return new ArrayList<>(MessageService.INSTANCE.getMessages(sessionId));
        }

        List<ChatMessage> originals = MessageService.INSTANCE.getMessages(sessionId);
        List<ChatMessage> result = new ArrayList<>(ctx.getCompactMessages());

        // 拼接：原始消息中 ID > lastOriginalMsgId 的部分
        String lastId = ctx.getLastOriginalMsgId();
        if (lastId != null) {
            for (ChatMessage msg : originals) {
                if (msg.getInfo() != null
                        && msg.getInfo().getId() != null
                        && msg.getInfo().getId().compareTo(lastId) > 0) {
                    result.add(msg);
                }
            }
        } else {
            // 极端兜底：lastOriginalMsgId 为空时追加所有原始消息
            result.addAll(originals);
        }

        log.debug("[CompactCtx] LLM 拼接: session={}, compact={}msgs, new={}msgs, total={}msgs",
                sessionId, ctx.getCompactMessages().size(),
                result.size() - ctx.getCompactMessages().size(), result.size());

        return result;
    }

    // ===== 压缩完成后保存 =====

    /**
     * 保存压缩结果 — 内存立即写入 + DB 异步写入。
     * <p>
     * 内存写入保证 LLM 下一 Turn 立即可用；
     * DB 异步写入不阻塞主循环，失败也不影响运行。
     *
     * @param sessionId    会话 ID
     * @param pipelineResult 管道执行结果
     */
    public void save(String sessionId, PipelineResult pipelineResult) {
        if (pipelineResult == null || pipelineResult.getResultMessages() == null) {
            log.warn("[CompactCtx] 管道结果为空，跳过保存: session={}", sessionId);
            return;
        }

        CompactContext ctx = CompactContext.fromPipelineResult(pipelineResult);

        // 立即写入内存（LLM 下一 Turn 需要零延迟读取）
        cache.put(sessionId, ctx);

        // 异步写入 DB（不阻塞主循环）
        persistence.saveAsync(sessionId, ctx);

        log.info("[CompactCtx] 保存完成: session={}, layer={}, compact={}msgs, lastOriginalId={}, tokens={}",
                sessionId, ctx.getLayer(), ctx.getCompactMessages().size(),
                ctx.getLastOriginalMsgId(), ctx.getTokenCount());
    }

    // ===== 会话恢复 =====

    /**
     * 从 DB 加载压缩上下文到内存。
     * <p>
     * 用于：服务重启后恢复、会话冷启动。
     */
    public void loadFromDb(String sessionId) {
        CompactContext ctx = persistence.load(sessionId);
        if (ctx != null) {
            cache.put(sessionId, ctx);
            log.info("[CompactCtx] DB 加载完成: session={}, layer={}, msgs={}",
                    sessionId, ctx.getLayer(), ctx.getCompactMessages().size());
        }
    }

    // ===== 清除 =====

    /**
     * 清除会话的压缩上下文（内存 + DB）。
     * <p>
     * 用于：会话删除、reset 命令。
     */
    public void clear(String sessionId) {
        cache.remove(sessionId);
        persistence.delete(sessionId);
        log.info("[CompactCtx] 清除完成: session={}", sessionId);
    }

    /**
     * 仅清除内存缓存（DB 保留）。
     * <p>
     * 用于：会话结束但需保留历史。
     */
    public void clearCache(String sessionId) {
        cache.remove(sessionId);
    }

    /**
     * 是否有压缩上下文。
     */
    public boolean hasCompact(String sessionId) {
        return cache.containsKey(sessionId);
    }
}
```

- [ ] **Step 2: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/chat/compact/CompactContextService.java
git commit -m "feat: add CompactContextService (LLM read path + dual-write save)"
```

---

### Task 4: 改造 MainLoopRunner — LLM 读取路径 + 写入路径

**Files:**
- Modify: `chat/loop/MainLoopRunner.java:207` — scanMessageState() 读取路径
- Modify: `chat/loop/MainLoopRunner.java:322-325,358,364-367,404` — replacer 改为 CompactContextService.save()

- [ ] **Step 1: 改造 scanMessageState() — LLM 读取路径**

将 `MainLoopRunner.java` 中 `scanMessageState()` 的 `MessageService.INSTANCE.getMessages()` 替换为 `CompactContextService.INSTANCE.getLLMMessages()`：

原始代码（行 207）：
```java
state.msgs = new ArrayList<>(MessageService.INSTANCE.getMessages(state.sessionId));
```

改为：
```java
state.msgs = CompactContextService.INSTANCE.getLLMMessages(state.sessionId);
```

这样所有依赖 `state.msgs` 的后续逻辑（溢出检测、prompt 构建等）都自动使用 LLM 可见的拼接路径。

- [ ] **Step 2: 改造 runCompactionBranch() — 写入路径**

原始代码（行 322-325）：
```java
PipelineResult pr = CompactBridge.INSTANCE.runPipeline(state.sessionId,
        MessageService.INSTANCE.getMessages(state.sessionId), state.modelId,
        EntryPoint.PRE_CHECK,
        (sid, newMsgs) -> MessageService.INSTANCE.replaceMessages(sid, newMsgs));
```

改为：
```java
PipelineResult pr = CompactBridge.INSTANCE.runPipeline(state.sessionId,
        CompactContextService.INSTANCE.getLLMMessages(state.sessionId), state.modelId,
        EntryPoint.PRE_CHECK,
        null);  // replacer 不再需要，CompactBridge 内部调用 CompactContextService.save()
```

注意：runPipeline 的参数签名需要调整（去掉 replacer 参数或改为可选）。这需要同步修改 CompactBridge.runPipeline() 签名。

- [ ] **Step 3: 改造 runNormalTurnBranch() — POST_CHECK 压缩写入**

原始代码（行 364-367）：
```java
PipelineResult pr = CompactBridge.INSTANCE.runPipeline(state.sessionId,
        MessageService.INSTANCE.getMessages(state.sessionId), state.modelId,
        EntryPoint.POST_CHECK,
        (sid, newMsgs) -> MessageService.INSTANCE.replaceMessages(sid, newMsgs));
```

改为：
```java
PipelineResult pr = CompactBridge.INSTANCE.runPipeline(state.sessionId,
        CompactContextService.INSTANCE.getLLMMessages(state.sessionId), state.modelId,
        EntryPoint.POST_CHECK,
        null);
```

- [ ] **Step 4: 改造 resolveFinalResult() — postLoopPrune 写入**

原始代码（行 404）：
```java
CompactBridge.INSTANCE.postLoopPrune(sessionId,
        MessageService.INSTANCE.getMessages(sessionId),
        (sid, newMsgs) -> MessageService.INSTANCE.replaceMessages(sid, newMsgs));
```

改为：
```java
CompactBridge.INSTANCE.postLoopPrune(sessionId,
        CompactContextService.INSTANCE.getLLMMessages(sessionId),
        null);
```

注意：postLoopPrune 当前不使用 replacer（内部委托 SessionCompaction.prune），所以传 null 不影响功能。

- [ ] **Step 5: 移除 runNormalTurnBranch() 中的 turnInput.replacer 设置**

原始代码（行 358）：
```java
turnInput.replacer = (sid, newMsgs) -> MessageService.INSTANCE.replaceMessages(sid, newMsgs);
```

这行需要去掉或改为 null，因为 Turn 内部的压缩（如果有的话）也应该走 CompactContextService。

查看 `LLMLoopTurn` 是否使用 `replacer`——如果 Turn 内部不压缩，这行可以去掉；如果需要，改为调用 CompactContextService。

- [ ] **Step 6: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/chat/loop/MainLoopRunner.java
git commit -m "feat: switch MainLoopRunner to CompactContextService read/write paths"
```

---

### Task 5: 改造 CompactBridge — 写入路径 + SSE 事件

**Files:**
- Modify: `chat/loop/CompactBridge.java:89-135` — runPipeline() 写入改为 CompactContextService.save()
- Modify: `chat/loop/CompactBridge.java:211-261` — SSE 事件改为 session.compact.created
- Modify: `chat/loop/MessageReplacer.java` — 可能需要调整为可选参数

- [ ] **Step 1: 改造 runPipeline() 签名和内部逻辑**

runPipeline 方法改造要点：

1. 去掉 `MessageReplacer replacer` 参数（改为可选或去掉）
2. 管道执行后调用 `CompactContextService.INSTANCE.save()` 而非 `replacer.replace()`
3. 广播 `session.compact.created` SSE 事件而非 `message.removed/message.updated`

原始签名：
```java
public PipelineResult runPipeline(String sessionId, List<ChatMessage> msgs,
                                   String modelId, EntryPoint entryPoint,
                                   MessageReplacer replacer)
```

改为：
```java
public PipelineResult runPipeline(String sessionId, List<ChatMessage> msgs,
                                   String modelId, EntryPoint entryPoint)
```

runPipeline 内部改造（行 113-123）：

原始：
```java
List<ChatMessage> newMessages = result.getResultMessages();
newMessages = ensureUserMessagePreserved(newMessages, msgs);
List<ChatMessage> oldMessages = new ArrayList<>(msgs);
replacer.replace(sessionId, newMessages);
broadcastReplacementEvents(sessionId, oldMessages, newMessages);
```

改为：
```java
// 管道输出直接保存到 CompactContextService（不替换原始消息）
result = ensureUserMessagePreservedInResult(result, msgs);
CompactContextService.INSTANCE.save(sessionId, result);
broadcastCompactCreatedEvent(sessionId, result);
```

注意 `ensureUserMessagePreserved` 方法需要适配——之前它修改 List<ChatMessage>，现在需要修改 PipelineResult 的 resultMessages。由于 PipelineResult 的字段是 final，有两种选择：
- A：在 save() 之前修正 resultMessages（重新构造 PipelineResult）
- B：在 CompactContext.fromPipelineResult() 内部处理

选择 B 更简洁——让 `CompactContext.fromPipelineResult()` 在内部调用 `ensureUserMessagePreserved`。

但 ensureUserMessagePreserved 是 CompactBridge 的私有方法。更好的方案：把这个逻辑移入 CompactContext.fromPipelineResult() 或作为一个 static 工具方法。

实际做法：保留 ensureUserMessagePreserved 在 CompactBridge，在 save 前调用，然后用修正后的消息列表重新构造 result：

```java
List<ChatMessage> fixedMessages = ensureUserMessagePreserved(result.getResultMessages(), msgs);
CompactContext fixedCtx = CompactContext.fromPipelineResult(result, fixedMessages);
CompactContextService.INSTANCE.save(sessionId, fixedCtx);
```

需要给 CompactContext.fromPipelineResult 加一个接受自定义消息列表的重载版本：

```java
public static CompactContext fromPipelineResult(PipelineResult result, List<ChatMessage> overrideMessages) {
    String lastOriginalId = findLastOriginalMsgId(overrideMessages);
    return new CompactContext(overrideMessages, lastOriginalId,
            result.getLayerReached(), estimateTokenCount(overrideMessages),
            System.currentTimeMillis());
}
```

- [ ] **Step 2: 改造 broadcastReplacementEvents → broadcastCompactCreatedEvent**

删除 `broadcastReplacementEvents` 方法（行 211-261），替换为简洁的 `broadcastCompactCreatedEvent`：

```java
/**
 * 广播压缩上下文创建事件 — 通知前端 LLM 可见上下文已更新。
 * <p>
 * 前端不需要知道哪些消息被"移除"——原始消息始终完整保留。
 * 前端监听此事件后可选择性地显示"上下文已压缩"提示。
 */
private void broadcastCompactCreatedEvent(String sessionId, PipelineResult result) {
    try {
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("type", "session.compact.created");

        Map<String, Object> props = new LinkedHashMap<>();
        props.put("sessionID", sessionId);
        props.put("layerReached", result.getLayerReached());
        props.put("tokensSaved", result.getTotalTokensSaved());
        props.put("compactMsgCount", result.getResultMessages().size());
        event.put("properties", props);

        GlobalBus.INSTANCE.broadcast("session.compact.created", event);
    } catch (Exception e) {
        log.warn("[Bridge] SSE 广播失败: session={}, error={}", sessionId, e.getMessage());
    }
}
```

- [ ] **Step 3: 更新 postLoopPrune 适配**

postLoopPrune 当前签名接受 `MessageReplacer replacer`。去掉 replacer 参数：

```java
public void postLoopPrune(String sessionId, List<ChatMessage> msgs)
```

内部逻辑不变（仍委托 SessionCompaction.prune）。

- [ ] **Step 4: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/chat/loop/CompactBridge.java
git commit -m "feat: refactor CompactBridge to use CompactContextService + session.compact.created SSE"
```

---

### Task 6: 会话恢复 + 清理逻辑 — 确保生命周期完整

**Files:**
- Modify: 会话创建/恢复相关代码 — 加载 CompactContext
- Modify: 会话删除/reset 相关代码 — 清除 CompactContext

- [ ] **Step 1: 找到会话创建/恢复入口**

搜索 SessionProcessor 或类似类中创建/恢复会话的位置，在恢复会话消息时同步加载 CompactContext：

```java
// 在会话恢复消息到缓存后，加载压缩上下文
CompactContextService.INSTANCE.loadFromDb(sessionId);
```

- [ ] **Step 2: 找到会话删除/reset 入口**

搜索 `deleteMessagesBySession` 或 `/reset` 命令处理的位置，增加清除 CompactContext：

```java
CompactContextService.INSTANCE.clear(sessionId);
```

- [ ] **Step 3: 找到 SessionCompaction 降级路径**

当 `usePipeline=false` 时，旧系统的压缩仍然调用 `MessageService.replaceMessages()`。这是降级兼容的预期行为——旧系统下原始消息确实会被替换。新系统下不替换。

确认 `MainLoopRunner` 中 `usePipeline=false` 分支不走 CompactContextService：

```java
if (!config.isUsePipeline()) {
    // 旧系统：走 SessionCompaction + MessageService.replaceMessages()
    // 不使用 CompactContextService
}
```

- [ ] **Step 4: Commit**

```bash
git add <修改的文件>
git commit -m "feat: integrate CompactContextService into session lifecycle (load/clear)"
```

---

### Task 7: 编译验证 + 集成测试

- [ ] **Step 1: 编译验证**

```bash
cd /Users/admin/Documents/agentrt/agentrt/agt2java
mvn compile -q
```

确保无编译错误。

- [ ] **Step 2: 重启后端**

```bash
bash /Users/admin/Documents/agentrt/agentrt/.devctl/devctl.sh restart agt2java
```

- [ ] **Step 3: 前端基本验证**

1. 浏览器打开 `http://localhost:3700`
2. 新建会话，发送几条消息
3. 确认正常交互（无压缩触发时不走 CompactContextService）
4. 发送长消息触发压缩（需配置调整或选择小窗口模型如 qwen-max）
5. 查看后端日志确认压缩走新路径：

```bash
bash /Users/admin/Documents/agentrt/agentrt/.devctl/devctl.sh logs agt2java 2>&1 | grep -E "CompactCtx|CompactBridge|CompactPersist"
```

- [ ] **Step 4: 前端滚动验证（核心）**

压缩触发后：
1. 在前端向上滚动 → 确认能看到原始消息（不被压缩移除）
2. 继续发送新消息 → 确认 LLM 正常回复且理解上下文
3. 刷新页面 → 确认消息列表完整加载

- [ ] **Step 5: DB 数据验证**

检查 agentrt_compact 表有数据：

```bash
# 通过 H2 控制台或其他方式查询
# 确认有 session_id 对应的行，compact_data 不为空
```

- [ ] **Step 6: Commit 验证结果（如有修复）**

---

## 开发优先级总结

1. **Task 1** — 建表 + Mapper（基础设施，其他任务依赖）
2. **Task 2** — CompactContext + Persistence（数据层）
3. **Task 3** — CompactContextService（核心门面）
4. **Task 4** — MainLoopRunner 改造（读取+写入路径切换）
5. **Task 5** — CompactBridge 改造（写入+SSE）
6. **Task 6** — 会话生命周期集成
7. **Task 7** — 编译+集成测试

Task 1-3 是纯新增代码，可以并行开发。Task 4-5 是改造代码，必须在 Task 3 之后执行。Task 6 依赖 Task 3。Task 7 是最终验证。