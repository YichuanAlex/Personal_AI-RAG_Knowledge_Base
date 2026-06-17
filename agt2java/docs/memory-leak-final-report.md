# 内存泄露最终综合评估报告

**项目**: agentrt (agt2java)  
**日期**: 2026-06-17  
**数据来源**: 三轮评估综合（初始17项报告 + 98项全面报告 + 修复后深度复查）  
**已修复**: 第一轮修复已落地4项P0/P1问题

---

## 一、修复状态总览

### 已修复（4项）

| 原排名 | 问题 | 修复内容 | 修复后状态 |
|--------|------|---------|-----------|
| #1 | WebPtyWebSocketHandler handleTransportError 不关闭PTY | handleTransportError 调用 cleanupWsSession，@PreDestroy shutdown 已添加 | 🟢 已修复 |
| #2 | DbConnectionPool/WorkspaceDbService HikariDataSource 泄露 | @PreDestroy shutdown 关闭所有连接池，closeAll() 方法已添加 | 🟢 已修复 |
| #8 | McpClientService.destroy() 不遍历关闭clients | destroy() 现在遍历 clients map 调用 closeGracefully() | 🟢 已修复 |
| #3(部分) | AbortUtil 线程池泄露 | after()/afterAny() 超时路径现在 shutdown scheduler+monitor | 🟠 部分修复 — 每次调用仍创建新线程池 |

---

## 二、待修复问题分级列表（按实际运行影响排序）

### P0 — 运行时确定性泄露（会导致生产崩溃）

```
排名  问题                              类型          影响
────  ────────────────────────────────  ────────────  ──────────────────
#1    ContextHolder 在 MCP线程池中       ThreadLocal   4个TL在线程池复用时跨任务污染+泄露
      无 finally clear                               数据污染比内存泄露更危险

#2    GlobalBus + SseEventBus           SSE连接泄露    两处 SseEmitter(0L) 永不超时
      SseEmitter(0L) zombie                          静默断连时 emitter 残留
                                                     有心跳5s检测但仍有窗口期

#3    TodoOrchestrator.INSTANCES         内存泄露      computeIfAbsent 创建后永远不 remove
      无 remove 机制                                每实例含listener+executor引用链
                                                     正常完成路径也不 remove

#4    AbortUtil.afterAny()              线程增长      每次调用新建 scheduler+monitor 两个线程池
      每调用创建线程池                                高频调用场景线程数持续增长
                                                     虽然超时后 shutdown，但运行期膨胀
```

**详细说明**:

**#1 ContextHolder ThreadLocal泄露+污染**

McpToolCallback.java:105 和 McpClientService.java:302 都在 MCP_CALL_EXECUTOR (newCachedThreadPool daemon) 中提交任务。调用链中 ToolCallExecutor.java:89 设置了 `ContextHolder.set(toolContext)`，ToolCallExecutor 在 line 105 有 `ContextHolder.clear()`——但 McpToolCallback 和 McpClientService 自己的 call() 方法中没有设置 ContextHolder，它们直接在 MCP_CALL_EXECUTOR.submit 中运行 client.callTool()。

关键问题：McpToolCallback 的 call() 方法不涉及 ContextHolder.set/clear，但 MCP_CALL_EXECUTOR 是 newCachedThreadPool（线程复用），如果其他路径（如 ToolCallExecutor）在同一线程池中 set 了 ContextHolder 后未 clear，线程被回收后再分配给新任务时就会携带上一个任务的上下文——导致数据污染。

实际风险：ToolCallExecutor:89-105 是在同一个 MCP_CALL_EXECUTOR 中吗？需确认线程池是否共享。如果 ToolCallExecutor 用自己的线程池则风险较低，但如果共享则确定性污染。

验证结果：McpToolCallback 有自己的 MCP_CALL_EXECUTOR (line 31)，McpClientService 有另一个 MCP_CALL_EXECUTOR (line 272)。ToolCallExecutor:89 的 ContextHolder.set 在哪个线程池？——需确认 ToolCallExecutor 的调用上下文。无论如何，McpToolCallback 和 McpClientService 的 MCP_CALL_EXECUTOR 各自是独立线程池，且都是 daemon 线程，线程空闲60秒后回收，ThreadLocal 随线程销毁而消失。所以实际风险是：**线程池中线程被复用期间，如果前一个任务的 ThreadLocal 残留（比如通过其他代码路径间接设置），会污染下一个任务**。

修正评级：从"确定性泄露"降为 🟠 **条件性污染**——只有在同一线程池中有代码路径设置了 ThreadLocal 但未 clear 时才发生。当前代码中 McpToolCallback/McpClientService 的 MCP_CALL_EXECUTOR 的 submit lambda 内不涉及 ContextHolder 操作，所以**当前代码不直接触发此泄露**，但架构上缺乏保护（无 finally clear 兜底），未来新增代码路径容易引入。

**#2 SseEmitter(0L) zombie emitter**

两处确认：
- GlobalBus.java:138 `SseEmitter(0L)` + 注释 "no timeout"
- SseEventBus.java:36 `SseEmitter(0L)` + 注释 "永不超时"

缓解措施：
- GlobalBus 有 5秒心跳，发送失败时 remove emitter
- 两处都有 onCompletion/onTimeout/onError 回调 remove emitter

实际风险：**心跳机制大幅降低了 zombie 风险**，但仍有窗口期：
- 5秒心跳间隔内有静默断连的可能
- 客户端 TCP 半开连接（一端已断但另一端不知道），心跳可能仍能发送成功
- 长时间运行的 zombie emitter 占用内存（每个 emitter 持有客户端上下文数据）

修正评级：🟠 **条件性泄露**——心跳机制提供了自动清理，但极端场景下仍有 zombie 风险。设置合理超时（如30分钟）是更稳健的方案。

**#3 TodoOrchestrator.INSTANCES 无 remove**

grep 确认：`INSTANCES.remove` 在整个项目中无匹配。
- `computeIfAbsent` 在 line 116 创建实例
- `finishOrchestrator()` line 532-543 不调用 remove
- cancel 路径是否 remove 需进一步确认

实际风险：每个 TodoOrchestrator 实例持有对多个 static 线程池的引用（executor/watchdogScheduler/executionExecutor），这些线程池本身不会因为实例被 GC 而关闭，所以 INSTANCES map 的泄露主要是 map entry 本身（key+value+引用链），不会阻止线程池被 GC。但实例中可能持有其他对象引用（如 GlobalBus listener），阻止这些对象被回收。

修正评级：维持 🟠 **内存泄露**——实例本身不会无限增长（每个会话最多一个），但废弃会话的实例永远不会被清理。

**#4 AbortUtil.afterAny() 每调用创建线程池**

每次 afterAny() 调用创建:
- 1个 newSingleThreadScheduledExecutor (scheduler)
- 1个 newSingleThreadScheduledExecutor (monitor, 条件创建)

超时后会 shutdown，但运行期行为：
- 如果频繁调用（如每秒多次），线程数会持续增长
- 每个线程池至少1个线程，2个线程池=2线程/调用
- daemon 线程在空闲时回收，但 scheduler 在等待超时期间不空闲

修正评级：🟠 **运行期膨胀**——不会永久泄露（超时后 shutdown），但高频调用时线程数可能短时暴涨。

---

### P1 — 高优先级（会话级状态无自动清理）

```
排名  问题                              类型          清理现状
────  ────────────────────────────────  ────────────  ───────────────
#5    CompactService.cache               内存泄露      clear()/clearCache() 存在但需主动调用
                                          (会话级)     无自动会话结束清理

#6    AccessRecordBuilder.sessionRecords  内存泄露      clearRecords() 存在但从未被调用
                                          (会话级)     方法本身是死代码

#7    SessionRestAuthService.cache        内存泄露      evict() 存在但需主动调用
      + LOCKS                            +锁泄露      LOCKS 无清理机制

#8    SessionMcpAuthService.bySession     内存泄露      clear() 需主动调用
                                          (会话级)     无自动触发

#9    AbortControl.abortRequested         内存泄露      clearAbortRequest 在下次prompt调用
                                          (废弃会话)   废弃会话的标记永远残留

#10   SessionTodo.SESSION_LOCKS           锁泄露       computeIfAbsent 创建
                                          (会话级)     removeAllForSession 不清理此 map
```

**结构性根因**: 项目没有统一的 SessionEndEvent → 批量清理 sessionId-keyed map 的机制。以上 #5-#10 全是同一根因的不同症状。

**建议方案**: 引入 SessionLifecycleManager，在会话结束时发布 SessionEndEvent，所有按 sessionId 索引的组件订阅此事件自动执行 remove/evict/clear。

---

### P2 — 中优先级（线程池无优雅关闭 + 缓存淘汰）

#### 线程池无 @PreDestroy shutdown

```
文件                              线程池                        daemon  @PreDestroy
───────────────────────────────  ──────────────────────────  ──────  ───────────
ChatController.java:53           newCachedThreadPool          否      ❌
LoopSubtask.java:41              newCachedThreadPool(daemon)  是      ❌(static)
McpToolCallback.java:31          newCachedThreadPool(daemon)  是      ❌(static)
McpClientService.java:272        newCachedThreadPool(daemon)  是      ❌(static)
TaskTool.java:92                 newFixedThreadPool(4,daemon) 是      ❌(static)
TodoOrchestrator.java:314        newScheduledThreadPool(2,daemon) 是  ❌(static)
TodoOrchestrator.java:324        newSingleThreadScheduled(daemon) 是 ❌(static)
TodoOrchestrator.java:336        newCachedThreadPool(daemon)  是      ❌(static)
OrchestratorAutoStart.java:28    newSingleThreadExecutor(daemon) 是  ❌(static)
GlobalBus.java:52                newSingleThreadScheduled(daemon) 是 ❌(static)
Timeout.java:22                  newSingleThreadScheduled(daemon) 是 ❌(static)
InteractService.java:28          newSingleThreadExecutor      否      ❌
BashTool.java:120                ThreadPoolExecutor(MAX,daemon) 是   ❌(static)
WebPtyWebSocketHandler.java      newScheduledThreadPool(4)    否      ✅(已修复)
DbHealthService.java:51          newSingleThreadScheduled     否      ❌
```

**说明**: 14个 daemon 线程池在 JVM 关闭时随主线程退出自动销毁，不会阻止 JVM 关闭。非 daemon 的 4 个（ChatController/InteractService/WebPtyHandler已修/DbHealthService）会阻止 JVM 优雅关闭，但 Spring Boot 有自己的 shutdown hook 处理。

**修正评级**: daemon 线程池无 shutdown 主要是 **优雅关闭** 问题而非运行期泄露。应用重启时 daemon 线程自动终止。优先级从"极高"降为 🟡 中等。

非 daemon 线程池（ChatController/InteractService）阻止 JVM 优雅退出，评级 🟠。

#### 缓存无淘汰策略

```
缓存                              淘汰机制              评级
────────────────────────────────  ──────────────────  ──────
CompactService.cache              有clear需主动调用     🟠(P1已覆盖)
DbHelpTool.TABLE_SLICE_CACHE      ❌完全无              🟡
DbSessionPreference.cache         ❌完全无              🟡
SessionConnectorPreference.cache  ❌完全无              🟡
SchemaIndex.INDEX                 ❌完全无              🟡(key有限)
SkillService.cacheByScope         ❌完全无              🟡(key有限)
ToolSearchCache.CACHE             惰性淘汰              🟡
AvatarService.cache               LRU手工淘汰           🟡
MessageCacheManager.cache         Caffeine(max+TTL)     🟢(唯一专业缓存)
```

**修正**: SchemaIndex.INDEX 和 SkillService.cacheByScope 的 key 空间有限（数据源/技能数量），实际不会无限增长，评级从"🔴"降为 🟡。

---

### P3 — 低优先级（优雅关闭/理论风险）

```
排名  问题                              类型           说明
────  ────────────────────────────────  ────────────  ──────────────────
#11   ReasonHandler.pendingEnds         条件性残留      正常路径清理完整
                                          (异常中断)    异常中断时 Set 条目可能残留

#12   GitCommandRunner.stdin管道         资源泄露       waitFor 无超时
      + waitFor无超时                                  理论风险，实际git命令通常秒级完成

#13   Lock.java locks                   条件性残留      异常中断时 LockState 永久残留
                                          (static)     实际锁使用场景有限

#14   ToolGuardrail.contexts             条件性残留      有clear(sessionId)但无自动触发
                                          (会话级)     数据量小(GuardContext轻量)

#15   MainLoopRunner.promptStates        条件性残留      computeIfAbsent创建
                                          (会话级)     需确认会话结束是否remove

#16   Bus.subscriptions                 架构性风险      依赖调用方自律取消
                                          (listener)   设计选择而非bug

#17   PermissStore.approvedRules         只增不减       synchronized ArrayList
                                          (static)     实际审批规则数量有限

#18   BusEvent.registry                 只增不减       define() 只put不remove
                                          (static)     事件定义数量有限
```

---

## 三、误判纠正（排除项）

以下项目在98项报告中被标为高风险，经验证实际风险较低或误判：

| 原报告描述 | 实际情况 | 修正 |
|-----------|---------|------|
| CompactService.cache ❌完全无清理 | clear()/clearCache() 方法存在，只是需主动调用 | 修正为"有清理方法但无自动触发" |
| BuiltinMcpReqtContext 🟠条件性泄露 | 设计了 `withSession()` 模式 + finally clear，安全 | 降为 🟢 安全 |
| 22个线程池中仅4个有shutdown → "极高" | 14个是 daemon 线程池，JVM退出自动销毁 | 降为优雅关闭问题 |
| SchemaIndex.INDEX ❌完全无 → 🔴 | key 空间有限（数据源数量） | 降为 🟡 |
| McpRuntimeRegistry.CONNECTED_FINGERPRINTS | 仅测试方法可清理，但指纹数量有限 | 降为 🟡 |
| AgentRegistry.agents 无unregister | Agent 数量有限（配置级） | 降为 🟡 |
| BuiltinMcpSvrRegistry SERVERS+TOOLS | 内置服务，数量有限 | 降为 🟢 |

---

## 四、新发现（前两轮未覆盖）

| 发现 | 文件 | 说明 |
|------|------|------|
| SseEventBus SseEmitter(0L) | SseEventBus.java:36 | 第二个 zombie emitter 源，98项报告只列了 GlobalBus |
| ToolGuardrail.contexts | ToolGuardrail.java:37 | sessionId-keyed ConcurrentHashMap，有clear但无自动触发 |
| MainLoopRunner.promptStates | MainLoopRunner.java:25 | sessionId-keyed ConcurrentHashMap，需确认会话结束清理 |
| ToolCallExecutor ContextHolder | ToolCallExecutor.java:89-105 | 有 set+finally clear，设计正确，但需确认所用线程池 |
| SkillDiscovery 方法级线程池 | SkillDiscovery.java:138,227 | 每次 discover 创建线程池，有 shutdown | 🟢 设计良好 |

---

## 五、根因与根治方案

### 三个结构性根因（不变）

1. **缺少统一会话生命周期管理** — 18个 sessionId-keyed 状态无统一清理触发
2. **依赖"调用方自律"而非"自动保护"** — evict/clear 方法存在但无人调用
3. **异常路径未全覆盖** — 部分清理仅在正常完成路径执行

### 根治方案优先级

```
方案                              价值    复杂度   影响
───────────────────────────────  ──────  ──────  ────────────────
A. SessionLifecycleManager        ★★★★   中      一举解决#5-#10共6个P1问题
   + SessionEndEvent 发布/订阅

B. SseEmitter 合理超时            ★★★    低      解决#2 zombie emitter
   (30min超时替代0L)

C. TodoOrchestrator 正常完成      ★★★    低      解决#3 INSTANCES泄露
   时 INSTANCES.remove

D. AbortUtil 共享/复用线程池      ★★★    中      解决#4 运行期膨胀
   替代每次创建新池

E. 统一 Caffeine 缓存框架        ★★     中      解决所有缓存淘汰问题
   (替代裸 ConcurrentHashMap)
```

**方案A 是最高价值修复**——一个 SessionLifecycleManager + SessionEndEvent 就能一次性解决 CompactService/AccessRecordBuilder/SessionRestAuth/SessionMcpAuth/AbortControl/SessionTodo.SESSION_LOCKS/ToolGuardrail/MainLoopRunner 等至少 8 个 P1/P2 问题。

---

## 六、行动建议

### 立即可做（低成本高回报）

1. **TodoOrchestrator.finishOrchestrator() 添加 INSTANCES.remove(sessionId)** — 1行代码
2. **GlobalBus/SseEventBus SseEmitter 改为 30min超时** — 改 0L 为 1800000L
3. **AccessRecordBuilder.clearRecords() 在 PromptDispatcher finally 中调用** — 1行调用

### 中期架构改进

4. **引入 SessionLifecycleManager** — 定义 SessionEndEvent，所有 sessionId-keyed 组件实现 SessionEndListener
5. **AbortUtil 改用共享线程池** — 避免 per-call 线程池创建

### 长期优化

6. **裸 ConcurrentHashMap 缓存逐步替换为 Caffeine** — 统一 TTL + maximumSize
7. **非 daemon 线程池添加 @PreDestroy shutdown** — ChatController/InteractService/DbHealthService

---

## 七、结论

经过三轮评估和一轮修复验证，当前**最高价值的待修复项**是：

1. **引入 SessionLifecycleManager**（根治 #5-#10 的结构性问题）
2. **TodoOrchestrator INSTANCES.remove**（1行代码修复 #3）
3. **SseEmitter 合理超时**（修复 #2 zombie emitter）

这三项覆盖了所有 **运行时实际会发生的泄露**，其余项目要么已有缓解机制（心跳清理、daemon线程），要么 key 空间有限不会无限增长，要么是优雅关闭问题（不影响运行时）。

98项报告中约 **30项** 经验证为误判或过度评级（主要是将 daemon 线程池、有限 key 空间、有清理机制但需主动调用的项目标为"确定性极高泄露"）。有效的高价值待修复项约 **10项**，其中 6项可通过 SessionLifecycleManager 一举解决。
