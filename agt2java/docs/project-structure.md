# AgentRT Java 项目结构说明

> 生成日期：2026-05-31 | 源码总量：606 个 Java 文件

---

## 1. 项目基本信息

| 属性 | 值 |
|------|------|
| 项目名称 | `agentrt` — AI Agent Runtime |
| groupId | `com.winning.ihs` |
| 版本 | `0.1.0-SNAPSHOT` |
| Java 版本 | 17 |
| 描述 | AI Agent Runtime — Spring Boot (Spring AI + MyBatis + MCP Server) |
| 服务端口 | 5600 |
| TS 对照 | `/Users/admin/Documents/github/wxp-ont/ihs_mdt/agentrt/backend` |

---

## 2. 技术栈

| 分类 | 技术/版本 |
|------|------|
| 基础框架 | Spring Boot 3.4.5 |
| AI 框架 | Spring AI 1.1.6（OpenAI 兼容 + MCP Server WebMVC STATELESS） |
| ORM | JPA/Hibernate（DDL 自动建表） + MyBatis 3.0.4（查询） |
| 数据库 | PostgreSQL（localhost:5434/agserver） |
| WebSocket | Spring Boot WebSocket（WebPTY） |
| 校验 | Spring Boot Validation |
| 文档 | SpringDoc OpenAPI 2.8.8（/agentrt/doc） |
| 配置解析 | SnakeYAML（agentrt.yaml） |
| 代码简化 | Lombok |
| 默认模型 | DashScope 兼容端点 / glm-5.1（thinking 模式） |

---

## 3. 顶级包结构与模块划分

```
com.winning.ihs.agentrt/
├── app/          (1 文件)   启动入口
├── base/         (127 文件)  REST 控制器、服务层、数据模型、Mapper、DTO、工具类
├── chat/         (110 文件)  推理主循环、Compaction 管线、流式分发、Prompt 组装
├── core/         (280 文件)  核心业务：Agent/Memory/MCP/配置/数字空间/Skills/Provider
├── msg/          (14 文件)   消息转换、Schema、Token 计量、错误类型
├── sess/         (25 文件)   会话生命周期：内容管理、流程控制、分享、状态追踪
├── tools/        (49 文件)   内置工具实现
```

| 包 | 文件数 | 职责概述 |
|---|--------|----------|
| `app` | 1 | 启动入口 `AgentRTApplication` |
| `base` | 127 | REST 控制器、服务层、数据模型、Mapper、DTO、WebPTY |
| `chat` | 110 | 推理主循环（MainLoop）、Compaction 5 级管线、流式分发、Prompt 组装 |
| `core` | 280 | 核心业务：Agent 定义、Memory 存取、MCP SDK、配置绑定、数字空间、Avatar、Skills、Provider |
| `msg` | 14 | 消息转换、Schema、Token 计量、错误类型 |
| `sess` | 25 | 会话生命周期：内容管理、流程控制（回滚/重试/压缩）、分享、状态追踪 |
| `tools` | 49 | 内置工具实现：文件操作、Shell、数据库查询、LSP、MCP 调用、交互式表单 |

---

## 4. 推理主循环（chat 模块）

### 请求生命周期

```
HTTP Request → ChatController.prompt()
  → PromptService.prompt()
    → resolveEffectiveAgent() → AvatarSessionBinder.bindIfNeeded()
    → MessageCreate.createUserMessage()
    → MainLoopRunner.mainLoop()
      → 获取互斥锁（排队等待 queueTimeout）
      → while(true) 循环：
        → 检查 abort 标记
        → 解析 lastUser / lastAssistant / lastFinished
        → 已有完整回复 → 检查 agent 匹配 → 退出
        → 创建 assistant 消息
        → ResolveTools + ResolvePromptParts 组装 Prompt
        → SessionProcessor.process()
          → while(true) 循环：
            → ChatModel.stream(prompt)
            → StreamDispatch.dispatch() → 逐块解析 reasoning/text/toolCall
            → hasToolCalls → ToolCallExecutor.executeToolCalls()
              → 逐个执行：ToolCallHandler → ToolResultHandler
              → suspend 检测 → 交互类工具返回 __suspend
            → POST_CHECK 溢出检测 → CompactBridge.runPipeline()
            → PTL 错误 → L5 紧急降级
            → Plan nudge → PlanTurnGuard
            → end-turn → AfterLoopHandler.run()
        → Memory flush
        → 广播 prompt.complete/prompt.error SSE
```

Interact 恢复链路：`ResumeWorker → mainLoopPublic`

### 子模块详解

| 子包 | 文件数 | 关键类 | 核心职责 |
|------|--------|--------|----------|
| `compact` | 24 | CompactService, L0-L5 各级 Handler | 5 级压缩管线（详见 §8） |
| `core` | 5 | PromptService, ToolRegistry | Prompt 门面与工具注册 |
| `dispatch` | 18 | PromptShell, ShellRunner, CommandRegistry | 命令/Shell 分发层 |
| `handler` | 25 | StreamDispatch, ToolInvoker, ToolResultHandler, RetryHandler, PermissionGate | 流式响应分发与工具执行 |
| `input` | 10 | RunMainTurnInput, ShellInput, CompactionTaskInput | 入口参数封装 |
| `loop` | 14 | MainLoopRunner, SessionProcessor, ToolCallExecutor, AgentResolver, PlanTurnGuard | 主循环引擎与核心流程 |
| `resolve` | 10 | SystemPrompt, ResolveTools, ResolvePromptParts | Prompt 组装 |
| `state` | 4 | PromptState, SseEventEmitter, ProcessorContext | 状态管理 |

---

## 5. 核心业务（core 模块，21 子包）

### 5.1 智能体定义（agents，27 文件）

| 类 | 核心职责 |
|---|----------|
| **AgentInfo** | 智能体完整配置 Schema：name, displayName, prompt, model, steps, temperature, skills/tools/mcp/a2ui 四维权限策略 |
| **PlanAgent** | Plan 模式智能体：只规划不执行，强制 todo_add 收束，允许 read/glob/grep/code_search/websearch，禁止 edit/write/bash/task |
| **ExploreAgent** | 探索智能体 |
| **GeneralAgent** | 通用智能体 |
| **AgentStateBuilder** | 智能体状态构建器 |
| **AgentResourceAllow** | 智能体资源权限评估 |
| **AgentInfoBuilder** | Builder 模式构建 AgentInfo |

### 5.2 记忆系统（memory，33 文件）

| 类 | 核心职责 |
|---|----------|
| **MemoryFacade** | 记忆门面（对应 TS Memory.ts）：get/write/append/remove/search/listPaths/preload/archiveSession/consolidate/migrateDirectory/searchTeam |
| **PgMemoryStore** | PostgreSQL 记忆存储：CRUD + PgVector 向量搜索 |
| **FileMemoryStore** | 文件系统记忆存储：本地目录读写 |
| **MemoryFactory** | 存储工厂：根据配置选择 Pg 或 File |
| **HybridSearchPipeline** | 混合搜索管线：BM25 + PgVector + FileKeyword 三策略融合 |
| **SmartPreload** | 智能预加载：用户查询 → 自动检索相关记忆注入上下文 |
| **MemoryExtractor** | 会话记忆提取器：从对话中提取事实/偏好/决策 |
| **MemoryConsolidator** | 记忆整合器：聚类+精炼+降权（低价值降到 0.15 由冷存储接管） |
| **MemoryQuotaManager** | 记忆配额管理 |
| **DailySessionLogBuilder** | 每日会话日志构建器 |
| **StaleValidator** | 过期校验 |
| **ConfidenceCalculator** | 置信度计算 |
| **IndexManager** | 向量索引管理 |
| **ContentScanner** | 内容安全扫描 |

### 5.3 MCP SDK（mcpsdk，20 文件）

| 类 | 核心职责 |
|---|----------|
| **McpClientService** | MCP 连接管理核心：初始化/连接/断开/添加/移除 MCP 服务端，含重连管理、熔断器、超时保护（专用线程池） |
| **McpCapabilityHub** | 能力中枢：聚合所有已连接客户端的 tools/prompts/resources，跳过非 connected 状态 |
| **McpToolCallback** | Spring AI ToolCallback 包装：将 MCP 工具注册到 AI 模型工具列表 |
| **McpCircuitBreaker** | 熔断器：连续失败时阻断调用，恢复窗口后半开试探 |
| **McpSchemas** | Schema 转换适配 |
| **McpTimeoutException** | MCP 超时异常 |
| **McpConnectionManager** | 底层连接操作：本地（stdio）/远程（HTTP）连接 |
| **McpReconnectManager** | 重连管理：定时重试、退避策略 |

### 5.4 Provider/模型管理（provider，19 文件）

| 类 | 核心职责 |
|---|----------|
| **ChatModelFactory** | ChatModel 工厂：为不同 Provider 创建 OpenAI 兼容 ChatModel，含 URL 解析、API Key 环境变量 fallback、Thinking 模式支持 |
| **EnableThinkingFilter** | WebClient 过滤器：注入 thinking 参数到请求 JSON，支持 Extended Thinking 模型 |
| **LoggingChatModel** | ChatModel 日志包装 |
| **LoggingInterceptor** | HTTP 日志拦截器 |
| **ProviderAuthManager** | Provider 认证管理 |

### 5.5 配置系统（config，30 文件）

| 类 | 核心职责 |
|---|----------|
| **AgentRTProp** | 配置总入口（静态单例）：server/datasources/memory/compaction/stability/provider/mcp/agent/permission/digitalSpace 等全量配置字段 |
| **YamlBinder** | YAML 配置绑定器：解析 agentrt.yaml + application.yml + 环境变量 → AgentRTProp |
| **MemoryConfig** | 记忆配置：embedding/citations/preload/rerank/daily/longTerm 定时参数 |
| **CompactionConfig** | 压缩配置：5 级阈值 + 恢复 + 质量校验参数 |
| **DigitalSpaceConfig** | 数字空间配置：repo_root/repos/sync/auth |
| **McpConfig** | MCP 配置：type/command/url/headers/retry |
| **ProviderConfig** | Provider 配置：models/options/baseURL/apiKey |
| **PermissionConfig** | 权限配置：read/edit/bash/web/ext_dir 的 allow/deny/ask 策略 |

### 5.6 数字空间（digitalspace）

| 类 | 核心职责 |
|---|----------|
| **DigitalSpacePathResolver** | 路径解析：repoRoot → systemRepo → agentsRepo → userRepo 的层级映射 |
| **DigitalSpacePathGuard** | Runtime Bridge：资料路径边界校验（禁 `.agent`、跨分身） |
| **DigitalSpaceSpaceRef** | 运行时空间引用（materialsRoot、type、runtimeId） |
| **DigitalSpaceRuntimeContext** | agent/avatar → SpaceRef |
| **DigitalSpaceRuntimeBinder** | Prompt/MainLoop 绑定 RequestCtx |
| **DigitalSpaceMaterialsLister** | materialsRoot 顶层文件摘要（system prompt） |
| **DigitalSpaceSyncService** | Git 同步服务：pull/clone 用户仓库 |
| **DigitalSpaceLegacyBridge** | Legacy 兼容桥 |
| **DigitalSpaceUserResolver** | 用户 ID → user_code → 本地目录名 |
| **AvatarSpaceScanner** | 用户 Avatar 空间扫描 |
| **AgentSpaceScanner** | Agent 空间扫描 |

### 5.7 Avatar/数字分身（avatar，9 文件）

| 类 | 核心职责 |
|---|----------|
| **AvatarService** | Avatar L1 缓存与加载：get/list/sync/invalidate/evict，ConcurrentHashMap 缓存 |
| **AvatarConfigLoader** | 从 manifest.yaml + .agent/*.md 加载智能体定义 |
| **AvatarPromptComposer** | 组合 Avatar 系统提示词 |
| **AvatarBundleManager** | Bundle 管理：ensureUserBundle/pullRepo/removeRepo |
| **AvatarSessionBinder** | 会话-Avatar 绑定 |
| **AvatarCacheManager** | 缓存管理：访问计数、过期淘汰 |
| **GitCommandRunner** | Git 命令执行器 |

### 5.8 Skills（skills，16 文件）

| 类 | 核心职责 |
|---|----------|
| **SkillService** | 技能发现与管理：扫描 6 类来源(Bundle/项目级/全局/向上遍历/配置路径/远程URL)，缓存+去重 |
| **SkillFileParser** | 技能文件解析：从 SKILL.md 提取元数据 |
| **SkillScanner** | 技能目录扫描器 |
| **SlashSkillRegistry** | 斜杠命令注册表 |
| **SkillDiscovery** | 远程技能发现：pull index.json |
| **SkillUtils** | 技能辅助工具 |

### 5.9 交互系统（interact，10 文件）

| 类 | 核心职责 |
|---|----------|
| **PgInteractStore** | PostgreSQL 交互存储：create/update/get/listBySession/listPending/remove |
| **PlanResumeHandler** | Plan 模式恢复处理器 |
| **InteractRequest** | 交互请求模型：requestID/sessionID/type/surfaceId/payload/toolContext/status |

### 5.10 其他 core 子模块

| 子模块 | 文件数 | 核心职责 |
|--------|--------|----------|
| `acproto` | 21 | Agent-C 通信协议层 |
| `project` | 21 | ProjectSchema/StorageInitializer/Instance 上下文 |
| `permiss` | 15 | 权限策略评估 |
| `format` | 14 | 输出格式化（Markdown/Chart 等） |
| `resource` | 5 | ResourceService/ResourceScanner：数字空间资源发现与 MCP 动态加载 |
| `bundle` | 7 | BundleHotReloader/GitBundleSyncer/PullScheduler |
| `storage` | 2 | ToolResultStorage/RunDirResolver |
| `patch` | 4 | 补丁工具 |
| `webpty` | 6 | Web 终端 |
| `agt2ui` | 6 | A2UI 模板 |
| `agtjob` | 6 | 定时任务 |
| `plugin` | 2 | 插件框架 |

---

## 6. 内置工具（tools 模块）

| 子包 | 文件数 | 工具类 | 功能说明 |
|------|--------|--------|----------|
| `agent` | 11 | PlanEnterTool, PlanExitTool, TaskTool, BatchTool, SkillTool, TodoAddTool, TodoGetTool, TodoUpdateTool | Agent 生命周期与任务管理 |
| `fs` | 9 | ReadTool, WriteTool, EditTool, MultiEditTool, ApplyPatchTool, GlobTool, GrepTool, ListTool | 文件系统操作 |
| `interact` | 5 | AskQuestionTool, AwaitSurfaceTool, DisplaySurfaceTool, A2uiTemplateInfoTool | 交互式表单/确认 |
| `db` | 3 | DbQueryTool, DbConfigLoader, DbConnectionPool | 数据库直查 |
| `mcp` | 3 | McpSearchTool, McpCallBridgeTool, McpStatusTool | MCP 工具搜索与桥接调用 |
| `net` | 3 | NetTool, WebSearchTool, CodeSearchTool | 网络搜索与代码搜索 |
| `lsp` | 2 | LspTool, LspClient | LSP 语言服务器协议 |
| `mem` | 1 | MemoryTool | 记忆读写搜索 |
| `shell` | 1 | BashTool | Shell 命令执行 |
| `base` | 11 | ToolRegistry, ToolGuardrail, ContextHolder, CallbackInvoke, ToolResult | 工具注册与权限守卫 |

---

## 7. 会话管理（sess 模块）

| 子包 | 文件数 | 关键类 | 核心职责 |
|------|--------|--------|----------|
| `content` | 11 | SessionTodo, PlanTransitionStore, TodoExecutionTracker, SessionHeaderService, DiffParser, SummaryStats | 会话内容管理：待办跟踪、Plan 状态转换、标题生成 |
| `flow` | 11 | SessionCompaction, SessionRevert, SessionRetry, SummaryGenerator, TokenEstimator | 流程控制：压缩触发、回滚、重试、摘要生成 |
| `share` | 4 | ShareSync, ShareStore, ShareRoutes, ShareFacade | 会话分享：同步、存储、路由 |
| `state` | 4 | SessionContext, SessionStatus, SessionStateTracker, Preset | 状态追踪：线程本地上下文、会话生命周期 |

---

## 8. 消息与协议（msg 模块）

| 子包 | 文件数 | 关键类 | 核心职责 |
|------|--------|--------|----------|
| `core` | 6 | ChatMessage, ChatMsgType, MsgPartType, MessageBuilder, MessageCreate, MsgPartBuilder | 消息核心模型：类型枚举、构建器 |
| `convert` | 1 | MessageConverter | 消息转换：ChatMessage → Spring AI Message |
| `schema` | 1 | MessageSchema | 消息 Schema 定义 |
| `token` | 2 | TokenUsage, CacheTokens | Token 计量 |
| `error` | 3 | MessageError, AuthError, AbortedError | 错误类型 |
| `part` | 1 | ToolState | 工具状态跟踪 |

---

## 9. 基础设施（base 模块）

| 子包 | 关键类 | 核心职责 |
|------|--------|----------|
| `action` | ChatController, SessionController, AgentController, MemoryController, InteractController, McpController, WebPtyController, A2uiTemplateController 等（约 20 个） | REST 控制器层 |
| `service` | SessionService, AgentService, MessageService, MemoryService, PermissionService, ShareService, ProviderService, WebPtyService 等 | 业务服务层 |
| `mapper` | SessionMapper, MessageMapper, MemoryMapper, TodoMapper, ProjectMapper 等 | MyBatis Mapper |
| `model` | Session, Memory, User, MessageInfo, MessagePart, Todo, Permission, Share 等 | JPA Entity + DTO |
| `agtdto` | PromptRequest, SessionCreateRequest, MemoryWriteRequest 等 | 请求 DTO |
| `jpa` | Char19TimestampConverter | JPA 类型转换器 |
| `mybatis` | Char19TimestampTypeHandler, VectorTypeHandler | MyBatis 类型处理器 |
| `server` | RequestCtx, RequestCtxFilter | 请求上下文过滤器 |
| `store` | SessionRowMapper | MyBatis 行映射器 |
| `utils` | GlobalBus, Bus, AgentRtTime, Color, Keybind | 全局事件总线、时间工具 |

---

## 10. Compaction 5 级压缩管线

| 级别 | 类名 | 触发条件 | 消耗 LLM | 核心机制 |
|------|------|----------|----------|----------|
| L0 | L0TokenEstimatorV2 | 每轮入口 | 否 | Token 估算与预算 |
| L1 | L1ToolBudgetHandler | 单工具结果>30% 窗口 | 否 | 工具结果预算截断 |
| L2 | L2SnipCompact | 工具结果占消息≥30%/50% | 否 | 逐条软裁剪/硬清除 |
| L3 | L3MicroCompact | 时间≥60min 或 compactable≥5 | 否 | 时间+计数双重触发微压缩 |
| L4 | L4AutoCompactHandler | 溢出检测+L3 不足 | 是（1次） | LLM 摘要压缩，含熔断器 |
| L5 | L5PtlEmergencyHandler | L4 熔断或 PTL 错误 | 否 | 紧急降级：折叠+PTL 重试 |

溢出检测入口：
- 入口 A（PRE_CHECK）：Turn 开始前，模型窗口 × 80%
- 入口 B（POST_CHECK）：工具执行后，模型窗口 × 85%
- 入口 C（PTL_ERROR）：400 Bad Request 等 PTL 类错误

---

## 11. 配置要点

| 配置项 | 值 |
|--------|------|
| 数据库 | PostgreSQL `agserver`（localhost:5434），JPA ddl-auto=update |
| MCP Server | STATELESS 协议，端点 `/mcp` |
| API 文档 | `/agentrt/openapi.json`，Swagger `/agentrt/doc` |
| 默认模型 | wxp-dashscope/glm-5.1 |
| Embedding | BGE-M3（172.16.0.81:28033） |
| Compaction | 5 级溢出检测与自动压缩（L0-L5），含熔断器与紧急降级 |
| Memory | Hybrid Search（BM25+PgVector），daily/longTerm 定时提取与整合 |
| 数字空间 | Git 仓库同步（system/agents/users 三层 Repo） |
| 稳定性超时 | fetch_timeout=300s, stream_chunk_timeout=120s, queue_timeout=300s |
| 权限策略 | bash deny 高危命令（passwd/rm/sudo 等），其余 allow 全部 |