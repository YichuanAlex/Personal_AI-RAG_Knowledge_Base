# 内存泄露全面评估报告

**项目**: agentrt (agt2java)  
**文件数**: 968 个 Java 文件  
**扫描维度**: 10 个维度，全覆盖  
**扫描日期**: 2026-06-17

---

## 一、总览

经过对项目 968 个 Java 文件的 10 维度全覆盖扫描，共发现 **98 处** 内存/资源泄露风险点，按严重程度分布如下：

| 风险级别 | 数量 | 说明 |
|----------|------|------|
| 🔴 极高/确定性泄露 | **38 处** | 无任何清理机制或OS级资源泄露 |
| 🟠 条件性/中高泄露 | **28 处** | 有清理机制但有漏洞（依赖主动调用/异常路径不覆盖） |
| 🟡 惰性淘汰/中低泄露 | **20 处** | 有 TTL 但无后台清理线程或数据量有限 |
| 🟢 安全/低风险 | **12 处** | 设计上有合理保护或有界 |

---

## 二、十大最严重泄露点（按影响排序）

| 排名 | 泄露点 | 类型 | 影响 | 扫描来源 |
|------|--------|------|------|---------|
| **#1** | **WebPtyWebSocketHandler.handleTransportError 不关闭 PTY 会话** | OS进程+FD泄露 | 每个泄露=1个OS进程+2个管道流+PtySession对象 | 扫描4/5/6 |
| **#2** | **DbConnectionPool.poolCache / WorkspaceDbService.connectionByWorkspace** | 重型资源泄露 | 每个泄露≈10 TCP连接+10线程+几MB | 扫描1/6/8/9 |
| **#3** | **AbortUtil.after()/afterAny()** | 线程池泄露 | 每次调用泄露1~2个线程池+线程，afterAny的monitor永驻 | 扫描3 |
| **#4** | **CompactService.cache** | 内存泄露 | 每个会话完整消息历史几KB~几MB，完全无清理 | 扫描6/8/10 |
| **#5** | **GlobalBus SseEmitter(0L) 无限超时** | 连接泄露 | zombie emitter在静默断连时永远残留 | 扫描5/7 |
| **#6** | **ContextHolder 在线程池中未 finally clear** | ThreadLocal泄露+数据污染 | 线程复用时上一个任务的4个ThreadLocal泄露到下一个 | 扫描2 |
| **#7** | **TodoOrchestrator.INSTANCES** | 内存泄露 | 每个实例含listener+executor引用链，正常完成路径可能不remove | 扫描1/10 |
| **#8** | **McpClientService.destroy() 不遍历关闭 clients** | 连接泄露 | 应用关闭时所有活跃MCP客户端连接不被关闭 | 扫描9 |
| **#9** | **SessionRestAuthService.cache / SessionMcpAuthService.bySession** | 内存泄露+敏感数据 | 认证token/headers/cookies永驻，含敏感信息 | 扫描6/8/9/10 |
| **#10** | **AccessRecordBuilder.sessionRecords** | 内存泄露 | clearRecords存在但从未被任何调用方调用 | 扫描10 |

---

## 三、各维度扫描结果详细汇总

### 扫描1：static 无界集合 — 44 处风险

- 🔴 确定性泄露 **17 处**（无任何清理机制）
- 🟠 条件性泄露 **14 处**（有清理但有漏洞）
- 🟡 惰性淘汰 **6 处**（有 TTL 但无后台清理线程）
- 🔵 低风险 **7 处**

**关键**: 47 个 static 集合声明中，44 个存在不同程度风险

**确定性泄露清单（17处）**：

| # | 文件 | 字段 | 类型 | 问题 |
|---|------|------|------|------|
| 1 | TodoOrchestrator.java:89 | INSTANCES | ConcurrentHashMap<String, TodoOrchestrator> | computeIfAbsent 创建后永远不 remove |
| 2 | SessionTodo.java:103 | SESSION_LOCKS | ConcurrentHashMap<String, Object> | 完全无清理逻辑 |
| 3 | Lock.java:19 | locks | ConcurrentHashMap<String, LockState> | 异常中断时 LockState 永久残留 |
| 4 | PermissStore.java:30 | approvedRules | ArrayList<Rule> (synchronized) | 只 add 不 remove |
| 5 | ReasonHandler.java:32 | pendingEnds | ConcurrentHashMap<String, Set<String>> | reasoning 流异常中断时 Set 条目残留 |
| 6 | AbortControl.java:18 | abortRequested | ConcurrentHashMap<String, AtomicBoolean> | 会话废弃后 AtomicBoolean 永驻 |
| 7 | Bus.java:49 | subscriptions | ConcurrentHashMap<String, List<Consumer>> | subscribe 返回取消函数但依赖调用方执行 |
| 8 | BusEvent.java:21 | registry | ConcurrentHashMap<String, Definition<?>> | define() 只 put 不 remove |
| 9 | AvatarService.java:24 | cache | ConcurrentHashMap<String, CacheEntry> | 无 TTL 自动过期 |
| 10 | AvatarCacheManager.java:14 | accessLog | ConcurrentHashMap<String, Long> | 无后台定时扫描清理 |
| 11 | GitCommandRunner.java:23 | pendingOps | ConcurrentHashMap<String, Object> | 异常场景 finally 可能不执行 |
| 12 | McpOAuthFlow.java:69 | serverStates | ConcurrentHashMap<String, OAuthState> | complete 不 remove，仅改状态为 COMPLETED |
| 13 | McpRuntimeRegistry.java:23 | CONNECTED_FINGERPRINTS | ConcurrentHashMap<String, String> | 仅 clearFingerprintsForTest() 可清理 |
| 14 | AgentRegistry.java:20 | agents | ConcurrentHashMap<String, AgentInfo> | 无 unregister/remove 机制 |
| 15 | SnapshotEngine.java:28 | snapshotStore | ConcurrentHashMap<String, SnapshotData> | track() 只 put 不 remove |
| 16 | BuiltinMcpSvrRegistry.java:15-16 | SERVERS + TOOLS | 2个 ConcurrentHashMap | 无 unregister/清理机制 |
| 17 | ToolRegistry.java:31 | registry | HashMap<String, ToolCallback> | 无 unregister 机制 |

### 扫描2：ThreadLocal 使用 — 3 处高风险

- 🔴 **ContextHolder** 在 McpToolCallback/BatchTool 等线程池中 set 但 finally 未 clear（4个 ThreadLocal: TOOL_CTX, SESSION_ID, AGENT_NAME, MODEL_ID）
- 🟠 **BuiltinMcpReqtContext** 直接 setSessionId 调用可能缺少 finally clear
- 🟠 **InstanceContext** 在线程池中 bind 后未确认 finally clear

**最严重**: McpToolCallback.MCP_CALL_EXECUTOR (newCachedThreadPool) 中 ContextHolder.set() 设置上下文但 callTool() 方法中没有 finally 调用 ContextHolder.clear()

### 扫描3：线程池 — 18 处无 shutdown

- 🔴 **14 处** 线程池无任何 shutdown 机制
- 🟠 **4 处** 方法级线程池每次调用创建且不关闭
- 🟢 仅 **4 个**线程池有正确的 @PreDestroy shutdown（JobExecutor/TokenRefreshScheduler/McpReconnectManager/TodoCleanupScheduler）

**无 shutdown 的线程池清单**：

| # | 文件 | 字段 | 类型 | 问题 |
|---|------|------|------|------|
| 1 | AbortUtil.java | scheduler + monitor | 每次 newSingleThreadScheduledExecutor | afterAny 的 monitor 永驻 |
| 2 | ChatController.java | executor | newCachedThreadPool | Spring Bean 无 @PreDestroy |
| 3 | LoopSubtask.java | subtaskExecutor | static newCachedThreadPool | 无 shutdown |
| 4 | McpToolCallback.java | MCP_CALL_EXECUTOR | static newCachedThreadPool | 无 shutdown |
| 5 | McpClientService.java | connectExecutor | newCachedThreadPool | 无 @PreDestroy shutdown |
| 6 | McpClientService.java | MCP_CALL_EXECUTOR | static newCachedThreadPool | 无 shutdown |
| 7 | TaskTool.java | BACKGROUND_EXECUTOR | static newFixedThreadPool(4) | 无 shutdown |
| 8 | TodoOrchestrator.java | executor | static newScheduledThreadPool(2) | 无 shutdown |
| 9 | OrchestratorAutoStart.java | EXECUTOR | static newSingleThreadExecutor | 无 shutdown |
| 10 | GlobalBus.java | heartbeatScheduler | static newScheduledThreadPool(1) | 无 shutdown |
| 11 | Timeout.java | scheduler | static newSingleThreadScheduledExecutor | 无 shutdown |
| 12 | InteractService.java | resumeExecutor | newSingleThreadExecutor | 无 @PreDestroy |
| 13 | BashTool.java | DRAIN_POOL | static ThreadPoolExecutor(max=Integer.MAX_VALUE) | 无 shutdown |
| 14 | WebPtyWebSocketHandler.java | scheduler | newScheduledThreadPool(4) | 无 shutdown |

### 扫描4：Process/IO流资源泄露 — 4 处确定性泄露

| # | 文件 | 问题 | 严重度 |
|---|------|------|--------|
| 1 | WebPtyService/WebPtyWebSocketHandler | handleTransportError 不关闭 PTY 进程+流 | 🔴🔴🔴 极高 |
| 2 | BashTool | stdin OutputStream 异常路径未关闭 | 🔴🔴 高 |
| 3 | GitCommandRunner | stdin 管道未关闭 + waitFor 无超时 | 🔴🔴 高 |
| 4 | Vcs.java | runGit waitFor 无超时 + stdin 管道未关闭 | 🔴 中高 |

### 扫描5：SSE/WebSocket 会话积累 — 3 处极高风险

| # | 文件 | 问题 | 严重度 |
|---|------|------|--------|
| 1 | WebPtyWebSocketHandler | handleTransportError 不关闭 PTY（与扫描4交叉确认） | 🔴🔴🔴 |
| 2 | GlobalBus.java | SseEmitter(0L) 无限超时，zombie emitter 残留 | 🔴🔴 |
| 3 | GlobalBus.java | once() 监听器取消逻辑 bug，Consumer 永不自动注销 | 🔴🔴 |

### 扫描6：Spring Bean 实例级集合 — 8 处高风险

| # | Bean | 字段 | Key类型 | 清理机制 | 泄露风险 |
|---|------|------|---------|---------|---------|
| 1 | WorkspaceDbService | connectionByWorkspace | workspaceId | evictWorkspace(需主动调用) | 🔴🔴🔴 |
| 2 | WebPtyService | sessions | sessionId | closeSession(但transportError不调用) | 🔴🔴🔴 |
| 3 | SessionRestAuthService | cache | sessionId | evict(需主动调用) | 🔴 |
| 4 | CompactService | cache | sessionId | ❌完全无清理 | 🔴 |
| 5 | SessionMcpAuthService | bySession | sessionId→name | clear(需主动调用) | 🔴 |
| 6 | SessionStateTracker | sessionStates | sessionId | finish() remove(依赖finally) | 🔴 |
| 7 | PermissionRequestManager | replies | sessionId | ❌无清理 | 🟠 |
| 8 | WorkspaceRestService | authByWorkspace | workspaceId | evictWorkspace(需主动) | 🟠 |

### 扫描7：事件监听器/订阅注册 — 4 处高风险

| # | 问题 | 严重度 |
|---|------|--------|
| 1 | Bus.subscriptions 结构性问题 — 整个订阅机制依赖调用方自律取消 | 🔴🔴 |
| 2 | GlobalBus.staticListeners 同上 — listener 只增不减 | 🔴🔴 |
| 3 | TodoOrchestrator 正常完成路径可能未调用 GlobalBus.off() | 🔴 |
| 4 | OrchestratorAutoStart 无 @PreDestroy off | 🔴 |

### 扫描8：缓存淘汰策略 — 6 处完全无淘汰

| # | 缓存 | 淘汰机制 | 泄露风险 |
|---|------|---------|---------|
| 1 | CompactService.cache | ❌完全无 | 🔴🔴🔴 |
| 2 | DbConnectionPool.poolCache | 有evict但无定期清理（持有HikariDataSource） | 🔴🔴🔴 |
| 3 | WorkspaceDbService.connectionByWorkspace | 有evictWorkspace但无定期触发（持有HikariDataSource） | 🔴🔴🔴 |
| 4 | DbHelpTool.TABLE_SLICE_CACHE | ❌完全无 | 🔴 |
| 5 | DbSessionPreference.cache | ❌完全无 | 🔴 |
| 6 | SessionConnectorPreference.cache | ❌完全无 | 🔴 |
| 7 | SchemaIndex.INDEX | ❌完全无 | 🔴 |
| 8 | SkillService.cacheByScope | ❌完全无 | 🟡 |
| 9 | ToolSearchCache.CACHE | 惰性淘汰(过期数据仅在下次get时清除) | 🟠 |
| 10 | DbHealthService.CACHE | 后台刷新但不清理不活跃数据源 | 🟠 |
| 11 | AvatarService.cache + AvatarCacheManager.accessLog | LRU手工淘汰但需外部触发 | 🟠 |
| 12 | SessionRestAuthService.cache | 有evict但需主动调用 | 🟠 |
| 13 | BundleScopeService.cache | 有evict，scope有限 | 🟡 |
| 14 | MessageCacheManager.cache | Caffeine(maximumSize+expireAfterAccess+refreshAfterAccess) | 🟢 |

**关键发现**: 仅 1 个缓存使用专业缓存库 Caffeine，其余 13 个都是裸 ConcurrentHashMap

### 扫描9：重型资源生命周期 — 2 处极高风险

| # | 资源类型 | 创建位置 | 关闭方法 | 应用关闭时自动清理 | 泄露风险 |
|---|---------|---------|---------|-----------------|---------|
| 1 | HikariDataSource (动态) | DbConnectionPool.getOrCreatePool | evict(poolKey) | ❌无 | 🔴🔴🔴 |
| 2 | HikariDataSource (workspace) | WorkspaceDbService.switchDatasource | evictWorkspace(id) | ❌无 | 🔴🔴🔴 |
| 3 | HikariDataSource (主) | Spring Bean | Spring自动 | ✅ | 🟢 |
| 4 | McpSyncClient | McpClientService.connect | disconnect+closeGracefully | ❌destroy不遍历clients | 🔴 |
| 5 | McpConnectionManager连接 | McpConnectionManager | closeGracefully | ❌ | 🔴 |
| 6 | OAuthState | McpOAuthFlow.start | ❌无remove | ❌ | 🔴 |
| 7 | McpClientService.destroy | @PreDestroy | 不完整(只关闭线程池) | 部分 | 🔴 |

### 扫描10：会话级状态生命周期 — 8 处高风险

| # | 对象 | 存储位置 | 清理机制 | 会话结束自动清理 | 泄露风险 |
|---|------|---------|---------|---------------|---------|
| 1 | CompactContext | CompactService.cache | ❌完全无 | ❌ | 🔴🔴🔴 |
| 2 | AccessRecord列表 | AccessRecordBuilder.sessionRecords | clearRecords(无人调用) | ❌ | 🔴🔴 |
| 3 | TodoOrchestrator实例 | TodoOrchestrator.INSTANCES | cancel时remove(正常完成?) | ❌ | 🔴 |
| 4 | SessionRestAuthContext | SessionRestAuthService.cache | evict(需主动) | ❌ | 🔴 |
| 5 | SessionMcpAuthContext | SessionMcpAuthService.bySession | clear(需主动) | ❌ | 🔴 |
| 6 | AbortControl标记 | AbortControl.abortRequested | clearAbortRequest(下个prompt) | ❌(废弃会话) | 🔴 |
| 7 | DbSessionPreference | DbSessionPreference.cache | ❌ | ❌ | 🔴 |
| 8 | SESSION_LOCKS | SessionTodo.SESSION_LOCKS | ❌ | ❌ | 🔴 |

**关键结构性缺失**: 项目没有统一的 SessionEndEvent → 触发所有以 sessionId 为 key 的 map 执行 remove 的机制

---

## 四、根因分析

所有泄露问题归结为 **3 个结构性根因**：

### 根因1：缺少统一会话生命周期管理

项目中**没有**中央 SessionLifecycleManager。每个按 sessionId 索引的状态对象都有独立的清理逻辑（或完全无清理），导致：
- 正常完成路径：部分清理（PromptState.cancel、SessionTodo.removeAllForSession），大部分不清理
- 异常中断/会话废弃路径：几乎所有状态残留
- **18 个**会话级状态对象在会话结束后无统一清理触发

### 根因2：依赖"调用方自律"模式而非"自动保护"模式

- Bus.subscribe 返回取消函数，依赖调用方主动执行 → listener 永驻
- GlobalBus.on 返回取消函数，同上 → listener 永驻
- evict/remove 方法存在但依赖外部主动调用 → 数据永驻
- clear/clearRecords 方法存在但从未被调用 → 数据永驻
- ThreadLocal.set 依赖 finally 中调用 clear → 线程池中泄露

### 根因3：异常路径未覆盖

- handleTransportError 不关闭 PTY → OS 进程泄露
- AbortUtil.afterAny 的 monitor 线程池不关闭 → 线程泄露
- GitCommandRunner waitFor 无超时 → 线程永久阻塞
- 主循环异常退出未走到 finally → PromptState 永驻

---

## 五、修复建议（按优先级排序）

### P0 — 立即修复（OS级/重型资源泄露）

| # | 修复项 | 建议 |
|---|--------|------|
| 1 | WebPtyWebSocketHandler.handleTransportError | 在 handleTransportError 中也调用 closeSession()，或在 WebSocket onError/onClose 回调中统一调用 |
| 2 | DbConnectionPool/WorkspaceDbService | 添加 @PreDestroy 方法遍历 poolCache/connectionByWorkspace 关闭所有 HikariDataSource；添加后台定时线程（如每5分钟）扫描并关闭超过 N 分钟无活跃连接的连接池 |
| 3 | AbortUtil.afterAny | 在 clearTimeout 中同时关闭 monitor 线程池；或改为共享线程池避免每次创建 |

### P1 — 高优先级（内存泄露+数据污染）

| # | 修复项 | 建议 |
|---|--------|------|
| 4 | ContextHolder 在线程池中 | 所有线程池 submit/execute 中的 ContextHolder.set() 必须配套 finally { ContextHolder.clear() } |
| 5 | CompactService.cache | 添加 evict(sessionId) 方法 + 会话结束时调用；或替换为 Caffeine 缓存 |
| 6 | GlobalBus SseEmitter | 设置合理超时（如 30min）而非 0L；添加后台定时扫描关闭无响应 emitter |
| 7 | AccessRecordBuilder.sessionRecords | 在 PromptDispatcher 的 finally 中调用 clearRecords |
| 8 | TodoOrchestrator.INSTANCES | 在编排完成（不仅是 cancel）时也调用 INSTANCES.remove |
| 9 | SessionRestAuthService.cache | 在会话结束事件中调用 evict；或添加 Caffeine 缓存替代 |
| 10 | SessionMcpAuthService.bySession | 在会话结束事件中调用 clear |

### P2 — 中优先级（线程池/缓存淘汰）

| # | 修复项 | 建议 |
|---|--------|------|
| 11 | 所有无 shutdown 的线程池 | 为每个 Spring Bean 实例级线程池添加 @PreDestroy shutdown；为 static 线程池添加 shutdown hook 或应用关闭回调 |
| 12 | ToolSearchCache | 替换为 Caffeine 缓存（expireAfterWrite + maximumSize），避免惰性淘汰问题 |
| 13 | SchemaIndex.INDEX | 添加 TTL（如 30min）或 Caffeine 缓存；添加后台定时清理不活跃数据源的索引 |
| 14 | DbSessionPreference/SessionConnectorPreference | 替换为 Caffeine 缓存或添加会话结束清理 |
| 15 | McpClientService.destroy() | 遍历 clients map 调用每个 client.closeGracefully() |
| 16 | GitCommandRunner/Vcs.waitFor | 添加超时参数：process.waitFor(30, TimeUnit.SECONDS) |

### P3 — 架构级改进（根治结构性问题）

| # | 修复项 | 建议 |
|---|--------|------|
| 17 | **引入 SessionLifecycleManager** | 创建中央会话生命周期管理器，在会话结束时发布 SessionEndEvent，所有按 sessionId 索引的 map 自动执行 remove。这是根治根因1的唯一方案 |
| 18 | **Bus/GlobalBus 自动过期机制** | 为 Bus.subscribe/GlobalBus.on 注册的 listener 添加 TTL 自动过期；或改为 WeakReference 模式 |
| 19 | **统一缓存框架** | 将所有裸 ConcurrentHashMap 缓存替换为 Caffeine，统一配置 TTL + maximumSize |
| 20 | **线程池统一管理** | 创建 ThreadPoolManager，集中管理所有线程池的创建和 shutdown |

---

## 六、结论

本项目存在**严重的系统性内存/资源泄露问题**，核心表现为：

1. **OS级资源泄露**：PTY 进程和文件描述符在 WebSocket 异常断连时不关闭
2. **重型资源泄露**：动态 HikariDataSource 连接池无自动淘汰和关闭机制
3. **线程池泛滥**：22 个线程池中仅 4 个有 shutdown，AbortUtil 每次调用创建新线程池且不关闭
4. **会话级状态无统一清理**：18 个按 sessionId 索引的状态对象在会话结束后无自动清理
5. **缓存无淘汰**：13 个裸 ConcurrentHashMap 缓存中 6 个完全无淘汰，仅 1 个使用专业缓存库

**最紧迫的修复**：WebPtyWebSocketHandler.handleTransportError（OS进程泄露）和 DbConnectionPool HikariDataSource 关闭机制（重型资源泄露），这两项在生产环境下会导致 PID 和 TCP 连接持续增长直至系统崩溃。

**最根本的修复**：引入 SessionLifecycleManager，在会话结束时统一清理所有按 sessionId 索引的状态，根治 18 个会话级状态泄露点的结构性问题。
