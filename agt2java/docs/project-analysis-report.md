# agentrt 项目分析总结报告

> 生成时间：2026-05-31 | 基于 src 目录梳理、pom.xml 依赖分析、docs 文档内容审查、17 个核心 Java 类深入阅读

---

## 一、项目概览

| 属性 | 值 |
|------|------|
| 项目名称 | `agentrt` — AI Agent Runtime |
| groupId | `com.winning.ihs` |
| 版本 | `0.1.0-SNAPSHOT` |
| Java 版本 | 17 |
| 服务端口 | 5600 |
| 数据库 | PostgreSQL（localhost:5434/agserver） |
| 默认模型 | DashScope 兼容端点 / glm-5.1（thinking 模式） |
| Java 文件总数 | 606 |
| 数据库表 | 19 张 |

**技术栈特征**：Spring Boot 3.4.5 + Spring AI 1.1.6 构建；JPA/Hibernate 负责 DDL 自动建表与演进，MyBatis 负责业务查询；双 ORM 分工明确。

---

## 二、pom.xml 核心依赖

| 依赖 | 版本 | 用途 |
|------|------|------|
| Spring Boot Starter Parent | 3.4.5 | 基础框架 |
| Spring Boot Starter Web | — | HTTP API |
| Spring Boot Starter WebSocket | — | WebPTY 终端 |
| Spring Boot Starter Validation | — | 参数校验 |
| Spring AI MCP Server WebMVC | 1.1.6 (BOM) | MCP Server（STATELESS 协议） |
| Spring AI OpenAI | 1.1.6 | 兼容 DashScope 等 LLM |
| Spring Boot Starter Data JPA | — | DDL 自动建表（查询走 MyBatis） |
| MyBatis Spring Boot Starter | 3.0.4 | 业务查询 ORM |
| PostgreSQL | — | 数据库驱动 |
| SnakeYAML | — | 解析 agentrt.yaml 配置 |
| SpringDoc OpenAPI | 2.8.8 | API 文档（/agentrt/doc） |
| Lombok | — | 代码简化 |

---

## 三、src 目录结构

顶级包 `com.winning.ihs.agentrt` 下共 7 个子包：

```
com.winning.ihs.agentrt/
├── app/          (1 文件)    启动入口 AgentRTApplication
├── base/         (127 文件)  REST 控制器、服务层、数据模型、Mapper、DTO、WebPTY
├── chat/         (110 文件)  推理主循环、Compaction 5 级管线、流式分发、Prompt 组装
├── core/         (280 文件)  核心业务：Agent/Memory/MCP/配置/数字空间/Skills/Provider
├── msg/          (14 文件)   消息转换、Schema、Token 计量、错误类型
├── sess/         (25 文件)   会话生命周期：内容管理、流程控制、分享、状态追踪
├── tools/        (49 文件)   内置工具实现
```

### chat 模块子包

| 子包 | 文件数 | 核心职责 |
|------|--------|----------|
| `compact` | 24 | 5 级压缩管线 |
| `core` | 5 | PromptService 门面与工具注册 |
| `dispatch` | 18 | 命令/Shell 分发层 |
| `handler` | 25 | 流式响应分发与工具执行 |
| `input` | 10 | 入口参数封装 |
| `loop` | 14 | 主循环引擎与核心流程 |
| `resolve` | 10 | Prompt 组装 |
| `state` | 4 | 状态管理 |

### core 模块子包（21 个）

| 子包 | 文件数 | 核心职责 |
|------|--------|----------|
| `agents` | 27 | 智能体定义（PlanAgent/GeneralAgent/ExploreAgent 等） |
| `memory` | 33 | 记忆系统（Pg/File 双存储、混合搜索、智能预加载） |
| `mcpsdk` | 20 | MCP SDK（连接管理、熔断器、能力聚合） |
| `provider` | 19 | ChatModel 工厂与 Thinking 模式支持 |
| `config` | 30 | 全量配置绑定（YAML→Prop） |
| `digitalspace` | 7 | 数字空间路径解析与 Git 同步 |
| `avatar` | 9 | 数字分身缓存与 Bundle 管理 |
| `skills` | 16 | 技能发现与加载（6 类来源） |
| `interact` | 10 | 人机交互（suspend/resume 机制） |
| `acproto` | 21 | Agent-C 通信协议 |
| `project` | 21 | ProjectSchema 与实例上下文 |
| `permiss` | 15 | 权限策略评估 |
| `format` | 14 | 输出格式化（Markdown/Chart） |
| 其他 | ~50 | resource/bundle/storage/patch/webpty/agt2ui/agtjob/plugin |

### tools 模块（10 子包）

| 子包 | 核心工具 |
|------|----------|
| `agent` | PlanEnter/PlanExit/Task/Batch/Skill/TodoAdd/TodoGet/TodoUpdate |
| `fs` | Read/Write/Edit/MultiEdit/ApplyPatch/Glob/Grep/List |
| `interact` | AskQuestion/AwaitSurface/DisplaySurface/A2uiTemplateInfo |
| `db` | DbQuery/DbConfigLoader/DbConnectionPool |
| `mcp` | McpSearch/McpCallBridge/McpStatus |
| `net` | Net/WebSearch/CodeSearch |
| `lsp` | LspTool/LspClient |
| `mem` | MemoryTool |
| `shell` | BashTool |
| `base` | ToolRegistry/ToolGuardrail（注册与权限守卫） |

---

## 四、docs 文档内容

文档分为 7 大板块：

| 板块 | 目录/文件 | 内容 |
|------|-----------|------|
| **架构说明** | `architecture/`（12 文件） | 推理循环、内置工具、MCP、Interact、Skills、Memory、RAG、Compaction、Plan 模式、Agent 定义 |
| **数据库表** | `db_tables/`（20 YAML + SQL） | 19 张表的 YAML Schema 定义 + 迁移脚本 |
| **设计方案** | `设计方案/`（21 MD） | 整体架构、推理循环、压缩方案、权限设计、规划模式、技能架构等设计文档 |
| **系统架构** | `系统架构/`（16 HTML） | 可视化架构图（整体架构、推理循环、记忆系统、调度引擎等） |
| **测试用例** | `testcase/` | 基础工具测试、回归测试记录与脚本 |
| **报告/PPT** | `reprot_ppt/` | 一/二/三季度汇报材料 |
| **数字空间** | `设计方案/数字空间.md`、`数字空间开发计划.md` | 三仓约定与 agentrt 改造计划 |

---

## 五、整体架构与核心功能

### 5.1 请求生命周期（推理主循环）

```
HTTP Request → ChatController.prompt()
  → PromptService → AvatarSessionBinder → MainLoopRunner.mainLoop()
    → while(true): 解析消息状态 → 创建 assistant → 组装 Prompt
      → SessionProcessor.process() → ChatModel.stream()
        → StreamDispatch (SSE 逐块推送)
        → ToolCallExecutor (工具执行)
          → 内置工具 / MCP 工具 / Skill 加载 / 交互式 Suspend
        → Compaction 管线（溢出检测）
        → AfterLoopHandler → 下一轮或结束
```

Interact 恢复：`ResumeWorker → mainLoopPublic`

### 5.2 五大核心子系统

1. **推理循环**（chat 模块）：互斥锁排队、abort 中止、SSE 流式输出、Plan nudge
2. **记忆系统**（core/memory）：Pg/File 双存储、BM25+PgVector 混合搜索、SmartPreload、定时归档与整合
3. **MCP SDK**（core/mcpsdk）：远程/本地 MCP Server 连接、熔断器、重连退避、能力动态聚合
4. **人机交互**（core/interact）：Suspend-Resume 机制、A2UI 表单运行时纠偏、Plan 模式恢复
5. **上下文压缩**（chat/compact + sess/flow）：L0-L5 五层渐进压缩、双路径存储（原始 vs LLM 上下文）

### 5.3 配置体系

`agentrt.yaml` + `application.yml` + 环境变量 → `YamlBinder` → `AgentRTProp`（静态单例），覆盖 server/datasources/memory/compaction/stability/provider/mcp/agent/permission/digitalSpace 全量配置。

### 5.4 智能体与 Skills

- **Agent 定义**：AgentInfo Schema（name/displayName/prompt/model/steps/temperature + skills/tools/mcp/a2ui 四维权限策略）
- **Plan 智能体**：只规划不执行，强制 todo_add 收束
- **Skills 发现**：6 类来源（Bundle/项目/全局/向上遍历/配置路径/远程 URL），缓存+去重
- **Avatar/数字分身**：L1 缓存、Bundle 管理、Git 同步

### 5.5 数字空间

多级路径映射：`repoRoot → systemRepo → agentsRepo → userRepo`，支持 Git 同步与 Legacy 兼容。

---

## 六、核心源代码审查 — 关键业务逻辑

### 6.1 推理主循环（MainLoopRunner + SessionProcessor）

**核心链路**：
```
ChatController.prompt_async → PromptService.promptInternal
  → resolveEffectiveAgent → AvatarSessionBinder
  → MessageCreate.createUserMessage → MainLoopRunner.mainLoop
    → while(true): scanMessageState → 分支(subtask/compaction/overflow/normal)
      → LLMLoopTurn.runMainTurn → SessionProcessor.process
        → ChatModel.stream(Flux) → StreamDispatch(SSE)
        → ToolCallExecutor(批量执行 + dedup + suspend检测)
        → POST_CHECK overflow → CompactBridge(L1~L5)
        → PTL error → L5 紧急降级
        → Plan nudge → PlanTurnGuard
      → AfterLoopHandler → next turn or exit
```

**关键机制**：
- **互斥锁**：`PromptStateEntry.busy(AtomicBoolean)` + `synchronized(stateEntry).wait(queueTimeoutMs)` — 同 session 同时只跑一个 loop
- **中止**：`ConcurrentHashMap<String, AtomicBoolean> abortRequested` + 级联子会话
- **suspend**：白名单工具（ask_question/plan_enter/plan_exit/await_surface/display_surface）返回 `__suspend:true` → MainLoop break → ResumeWorker 恢复

### 6.2 MCP 连接管理

**核心机制**：
- **熔断器**：per-server `McpCircuitBreaker`，连续失败阻断调用，恢复窗口后半开试探
- **超时保护**：`MCP_CALL_EXECUTOR(newCachedThreadPool)` + `Future.get(timeoutMs)`
- **重连管理**：`McpReconnectManager` 定时重试 + 退避策略
- **能力聚合**：`McpCapabilityHub` 聚合所有 connected 客户端的 tools/prompts/resources

### 6.3 记忆系统

**双存储架构**：PgMemoryStore（PostgreSQL） + FileMemoryStore（本地文件）
**混合搜索**：HybridSearchPipeline = BM25Strategy + PgVectorStrategy，向量失败不阻断文本搜索
**智能预加载**：用户查询 → 自动检索相关记忆注入上下文

### 6.4 配置体系

**加载链路**：`AgentRTProp` 静态初始化 → `YamlBinder.bind()` → SnakeYAML 解析 application.yml + profile → 17 个子绑定器分域填充
**Profile 优先级**：System Property > Env > YAML 默认值

---

## 七、潜在问题与改进点

### 🔴 高优先级问题（4 个）

#### P1. 线程池无界增长风险
- **位置**：`ChatController.executor = Executors.newCachedThreadPool()`、`McpClientService.MCP_CALL_EXECUTOR = Executors.newCachedThreadPool()`
- **问题**：无上限，高并发时线程数失控
- **改进**：替换为 `ThreadPoolExecutor` with 明确的 `maxPoolSize` + `queueCapacity`，参考 `AgentRTProp.stability` 配置

#### P2. ToolRegistry 线程安全问题
- **位置**：`ToolRegistry.registry` 使用 `HashMap`（非线程安全）
- **问题**：`register/ids/all/tools` 均为 static 方法可被并发调用
- **改进**：改为 `ConcurrentHashMap<String, ToolCallback>`，或加 `synchronized` 保护写操作

#### P3. 工具权限过滤未实现
- **位置**：`ToolRegistry.tools(modelID, agentName)` 当前直接返回全部工具
- **问题**：注释称"When fully integrated"但至今未实现；PlanAgent 理论上可通过 ToolRegistry 获取 edit/write/bash 等被 deny 的工具
- **改进**：实现 `AgentResourceAllow.actionForTool(agent, toolName)` 过滤逻辑，按 AgentInfo.tools.policy 的 allow/deny/ask 策略裁剪

#### P4. Todo 持久化 delete+insert 模式
- **位置**：`SessionTodo.writeTodoToDb` 先 `deleteBySession` 再逐条 `insert`
- **问题**：并发场景下可能丢失中间状态更新
- **改进**：新增 `updateStatusById(sessionID, todoId, status)` 单行 UPDATE，新建用 INSERT，状态变更用 UPDATE（docs/architecture/plan.md 已有完整方案）

### 🟡 中优先级问题（5 个）

#### P5. YAML Profile 合并为浅合并
- **位置**：`YamlBinder.bind()` 中 `root.putAll(profileRoot)`
- **问题**：浅合并 — 若 profile 只覆盖嵌套 Map 的部分键，其余键会丢失
- **改进**：实现递归深合并（deepMerge），保留 base 配置中未被 profile 覆盖的嵌套键

#### P6. PgInteractStore 使用原始 JDBC
- **位置**：`PgInteractStore` 直接 `MapperHolder.INSTANCE.getDataSource().getConnection()`
- **问题**：绕过了连接池管理和事务边界，与项目 MyBatis/JPA 双 ORM 分工模式不一致
- **改进**：迁移为 MyBatis Mapper（InteractMapper），或使用 JPA Repository，统一 ORM 路径

#### P7. Memory search() 全表扫描 + contains()
- **位置**：`PgMemoryStore.search()` 先 `listByDirectory` 拉全表，再 Java 层 `content.toLowerCase().contains(query)` 过滤
- **问题**：数据量大时性能极差，且不支持 relevance ranking
- **改进**：使用 PostgreSQL `ILIKE` 或 `ts_vector` 全文搜索，或直接走 `hybridSearch()` 方法（已有 BM25+PgVector）

#### P8. SSE emitter 失败即移除策略
- **位置**：`GlobalBus.broadcastSse()` 在任何 `emitter.send()` 异常时立即 `staticEmitters.remove(clientId)`
- **问题**：瞬态网络抖动会导致客户端被永久断开
- **改进**：引入失败计数器，连续 N 次失败后才移除；或保留最后一次成功时间，超时窗口内不移除

#### P9. MainLoopRunner memoryFlushedSessions 内存泄漏
- **位置**：`ConcurrentHashMap.newKeySet()` 记录已执行 memory flush 的 session，但从未清除条目
- **问题**：长时间运行后 Set 会无限增长
- **改进**：session 结束时从 Set 中移除对应 sessionId，或改用带 TTL 的缓存（如 Caffeine）

### 🟢 低优先级 / 设计观察（6 个）

#### P10. StreamDispatch 使用 Flux.toStream() 阻塞消费
- **位置**：`StreamDispatch.dispatch()` 中 `flux.toStream().forEach()`
- **观察**：将 Reactive Flux 转为阻塞 Stream — 失去了 Reactive 的非阻塞优势；但当前架构整体是同步阻塞模式，这是设计选择而非 bug

#### P11. McpClientService.addClient 直接修改 AgentRTProp
- **位置**：`AgentRTProp.INSTANCE.getMcp().put(name, mcpConfig)` — `getMcp()` 返回 `LinkedHashMap`（非线程安全）
- **观察**：动态添加 MCP 在运行时是低频操作，风险可控但不够严谨

#### P12. 中止检测使用 100ms 轮询
- **位置**：`StreamDispatch` 中 `Flux.interval(Duration.ofMillis(100)).filter(isAbortRequested)`
- **观察**：可改为在关键节点直接检查 abort flag，减少轮询开销

#### P13. TodoExecutionTracker 仍存在于代码中
- **位置**：`ChatController.executeTodoAsync()` 调用 `TodoExecutionTracker.onBatchExecuteStart(sessionID)`
- **观察**：`docs/architecture/plan.md` 明确要求移除，说明前端驱动编排改造尚未落地

#### P14. PlanAgent MCP deny-all 策略
- **位置**：`PlanAgent` 中 `McpPolicy.builder().deny(Map.of("*", List.of("*")))`
- **观察**：规划阶段可能需要查询临床数据才能做出合理规划；可考虑改为 allow 指定查询类工具

#### P15. 配置无热更新能力
- **位置**：`AgentRTProp` 是静态单例，`YamlBinder.bind()` 仅在类加载时执行一次
- **观察**：修改配置必须重启服务；可引入 `YamlBinder.rebind()` + 文件变更监听，支持运行时刷新非基础设施配置

---

## 八、问题严重度汇总

| 编号 | 问题 | 严重度(1低~5高) |
|------|------|------|
| P1 | 线程池无界增长 | 5 |
| P2 | ToolRegistry 线程安全 | 5 |
| P3 | 工具权限过滤缺失 | 5 |
| P4 | Todo 持久化 delete+insert | 4 |
| P5 | YAML Profile 浅合并 | 3 |
| P6 | PgInteractStore 原始 JDBC | 3 |
| P7 | Memory search 全表扫描 | 3 |
| P8 | SSE emitter 失败即移除 | 3 |
| P9 | memoryFlushedSessions 内存泄漏 | 3 |
| P10 | StreamDispatch 阻塞消费 | 2 |
| P11 | addClient 直接修改 Prop | 2 |
| P12 | 中止检测 100ms 轮询 | 1 |
| P13 | TodoExecutionTracker 残留 | 2 |
| P14 | PlanAgent MCP deny-all | 1 |
| P15 | 配置无热更新 | 1 |

---

## 九、审查结论与建议

项目架构设计整体成熟，推理主循环、压缩管线、记忆系统、MCP SDK、人机交互等核心子系统逻辑清晰、分层合理。

**最紧迫的 3 个问题**：线程池无界增长（P1）、ToolRegistry 线程安全（P2）和工具权限过滤缺失（P3），均可在高并发或特定 Agent 场景下导致服务不稳定或安全风险。

**建议优先级排序**：
1. **立即修复** P1~P3（线程池限界、ConcurrentHashMap、权限过滤实现）
2. **短期推进** P4（Todo 持久化改造，plan.md 已有完整方案）
3. **中期优化** P5~P9（YAML 深合并、JDBC 统一、搜索性能、SSE 容错、内存泄漏）
4. **长期观察** P10~P15（架构模式选择、代码清理、策略调整、热更新）

---

*报告结束*