# MCP 设计改进方案

> 版本：v1.0 · 日期：2026-05-27 · 状态：草案
> 基于对 claude-code、hermes-agent、openclaw 三个开源项目的 MCP 实现对标分析

---

## 1. 对标分析摘要

我们（agentrt）的 MCP 客户端实现覆盖了连接管理、工具聚合、重连策略、OAuth 认证等核心能力，但与行业标杆相比仍有多个关键缺口。以下按优先级列出改进项。

### 1.1 能力对比概览

- **传输协议**：我们支持 Stdio + StreamableHTTP + SSE（含自动回退）。claude-code 支持 8 种传输（含 WebSocket、InProcess、SDK、claudeai-proxy），hermes 支持 Stdio + HTTP + SSE。**缺口：WebSocket 传输**
- **连接管理**：我们有 McpReconnectManager（指数退避，5 次上限）。hermes 有熔断器 + 指数退避 + 孤立进程清理 + 401 去重。claude-code 有指数退避 + 状态机 + Elicitation。**缺口：熔断器、401 去重、Elicitation**
- **安全防护**：我们有 headers 过滤 + OAuth PKCE。hermes 有 prompt 注入检测（10 种模式）+ 凭证脱敏 + 环境变量过滤。claude-code 有企业级管控 + allowlist/denylist + GrowthBook 动态配置。**缺口：注入检测、凭证脱敏、企业管控**
- **可观测性**：我们仅有 statusMap + GlobalBus 事件。hermes 和 claude-code 无内置指标但架构上可扩展。**缺口：工具调用指标、审计日志**
- **工具管理**：我们聚合工具后扁平注入。claude-code 有工具注解映射（readOnly/destructive/openWorld）+ UI 折叠分类 + 大输出持久化。hermes 有 MCP 预设 + CLI 交互配置 + 工具选择勾选。**缺口：工具注解、工具分类、大输出处理**
- **配置管理**：我们用 YAML + REST API 动态添加。claude-code 有 7 层配置优先级 + 企业独占模式 + CLI 管理命令。hermes 有 curses 交互式配置 + OAuth CLI。**缺口：配置优先级、企业管控模式**
- **MCP Server 侧**：我们通过 Spring AI @Tool 注解自动注册。claude-code 有独立 mcp serve 入口但缺少参数校验和工具代理。**缺口：参数校验、工具代理链**

---

## 2. P0 改进项（核心可用性 — 1-2 周）

### 2.1 MCP 工具搜索（mcp_search）—— 最高优先级

**痛点**：当前 MCP 工具全量扁平注入到 LLM 上下文。tushare 一个 MCP Server 就有 200+ 工具，每个工具的 description 平均 200 字符，直接注入占用 40K+ tokens，LLM 选工具困难且成本爆炸。

**对标**：技能架构已有三层路由（分类注入 → skill_search → skill(name))，MCP 这边完全缺失搜索机制。

**方案**：三层 MCP 工具路由

```
┌──────────────────────────────────────────────────────────┐
│  三层 MCP 工具路由                                         │
│                                                          │
│  Layer 1: 概要注入（System Prompt）                        │
│    MCP 工具总数 < THRESHOLD（默认 30）:                    │
│      → 全量注入所有 MCP 工具的 name + description          │
│      → 与当前行为一致，无需 mcp_search                      │
│                                                          │
│    MCP 工具总数 ≥ THRESHOLD:                              │
│      → 仅注入 server 概要：                                │
│        <mcp_servers>                                      │
│        mdt-clinical: 5 tools (临床数据查询)                │
│        tushare: 200+ tools (A股金融数据)                   │
│        </mcp_servers>                                     │
│      → 每个 server 约 30 tokens（而非 200*200=40K）        │
│      → 同时注入 mcp_search 工具描述                        │
│                                                          │
│  Layer 2: 语义搜索（mcp_search 工具）                     │
│    LLM 不确定用哪个 MCP 工具时：                            │
│    → 调用 mcp_search(query="查询A股日线行情", server="tushare")│
│    → 返回 top-K 匹配工具的 name + description + server     │
│    → 不返回完整 inputSchema（节省 token）                  │
│    → LLM 根据搜索结果选择工具名                            │
│                                                          │
│  Layer 3: 精确调用（直接 call tool）                       │
│    LLM 确定工具名后：                                     │
│    → 调用 mcp_tushare_daily（正常工具调用流程）            │
│    → ToolInvoker.invoke() → McpToolCallback.call()        │
│                                                          │
│  特殊场景：技能引用 MCP                                    │
│    SKILL.md 步骤声明 "Step1: 调用 consultation_get_by_id" │
│    → 技能加载后，LLM 已知道具体工具名                      │
│    → 绕过 Layer 2，直接 Layer 3 调用                      │
│    → 但如果技能未指定工具名，仍需走 mcp_search              │
└──────────────────────────────────────────────────────────┘
```

**McpSearchTool 工具定义**：

```json
{
  "name": "mcp_search",
  "description": "Search MCP tools by natural language query when you are unsure which tool to use. Returns matching tool names, descriptions, and their server. Use the returned tool name to call it directly. This is useful when there are many MCP tools available.",
  "parameters": {
    "type": "object",
    "properties": {
      "query": {
        "type": "string",
        "description": "Natural language description of what you want to do. E.g. 'query A-stock daily kline' or 'get patient consultation record'"
      },
      "server": {
        "type": "string",
        "description": "Filter by MCP server name. E.g. 'tushare', 'mdt-clinical'. Optional — search all servers if omitted."
      },
      "top_k": {
        "type": "integer",
        "description": "Maximum results to return. Default: 10, Max: 30.",
        "default": 10
      }
    },
    "required": ["query"]
  }
}
```

**搜索算法**：

```
McpSearchTool.execute(query, server, topK)

Step 1: 获取候选集
    → McpToolAggregator.getToolCallbacks() 获取所有 MCP 工具
    → 如果 server 参数非空 → 仅保留该 server 的工具
    → 按 AgentInfo 权限过滤（同 ToolResolver 的 allowList 过滤）

Step 2: 文本匹配评分
    → 对每个候选工具计算匹配分数：
        · toolName 包含 query 关键词 → 权重 3.0
        · description 包含 query 关键词 → 权重 2.0
        · inputSchema 中的 property name/description 包含 query → 权重 1.0
    → 关键词提取：query 拆分为空格分隔的 token，逐个匹配
    → 中文名匹配：支持中文分词（简单的字级匹配，无需 NLP）

Step 3: 排序与截断
    → 按匹配分数降序排序
    → 取 top-K（默认 10，上限 30）
    → 构建返回结果：每个结果仅含：
        · toolName（全限定名，如 mdt-clinical_consultation_get_by_id）
        · serverName（所属 MCP Server）
        · description（工具描述原文）
        · matchScore（可选，帮助 LLM 理解匹配质量）

Step 4: 返回
    → 无命中 → "No matching MCP tools. Try a different query or specify a server name."
    → 有命中 → 返回 top-K 结果列表
    → 结果末尾附加提示："Call the tool name directly to use it."
```

**注入时机与 System Prompt 改造**：

```
SystemPromptBuilder.build() 改造：

  当前：
    → ToolResolver.resolveToolCallbacks() 合并内置 + MCP 工具
    → 所有工具描述全量注入

  改为：
    → 统计 MCP 工具总数 totalMcpToolCount
    → 统计 MCP 工具描述总 token 数 totalMcpDescTokens（估算）

    if totalMcpToolCount < MCP_TOOL_THRESHOLD（默认 30）:
        → 全量注入所有 MCP 工具描述（与当前行为一致）
        → 不注入 mcp_search
    else:
        → 仅注入 server 概要到 <mcp_servers> 区段
        → 注入 mcp_search 工具描述
        → 注入提示语：
          "When you need to use MCP tools, call mcp_search first to find
           the right tool. Then call the returned tool name directly."

    THRESHOLD 配置：
      mcp:
        searchThreshold: 30  // 工具数 ≥ 30 时启用搜索模式
```

**server 概要注入格式**：

```
<mcp_servers>
mdt-clinical (connected): 5 tools — 临床数据查询（申请、患者、会诊等）
tushare (connected): 200+ tools — A股金融数据（日线、指标、财务等）
</mcp_servers>

When you need MCP data, call mcp_search(query="your need") to find the right tool.
Then call the returned tool name directly.
```

**与 mcp_status 的关系**：

```
mcp_search 与 mcp_status 互补：

  mcp_status → 连接状态视角（哪个 server 连上了、有多少工具）
  mcp_search → 工具发现视角（哪个工具能做这件事）

  mcp_status 在任何模式下都注入（始终需要知道连接状态）
  mcp_search 仅在工具数 ≥ THRESHOLD 时注入
```

**新增核心类**：

```
McpSearchTool（tools/mcp/）
  → @Tool(name = "mcp_search", description = ...)
  → execute(query, server, topK) → 搜索逻辑
  → define() → 动态工具描述（仅在工具数 ≥ THRESHOLD 时注册）

McpToolIndex（core/mcpsdk/）— 工具索引（可选优化）
  → 维护 toolName → (serverName, description, schemaKeywords) 的倒排索引
  → McpToolAggregator 注册工具时同步更新索引
  → McpSearchTool 查询时直接用索引而非遍历全部工具
  → 搜索性能从 O(N) 降到 O(K)

McpServer概要（core/mcpsdk/）
  → server概要信息：name + toolCount + description概要
  → SystemPromptBuilder 从 McpClientService 获取概要列表
```

**配置扩展**：

```yaml
mcp:
  # 搜索模式阈值
  searchThreshold: 30
  # 概要注入时每个 server 的描述来源
  # "auto" = 自动从工具 description 提取关键词
  # "config" = 从配置读取
  serverSummaryMode: auto

  # 可选：手动指定 server 概要（当 auto 提取不够准确时）
  mdt-clinical:
    type: remote
    url: http://127.0.0.1:8091/mcp
    enabled: true
    summary: "临床数据查询（申请、患者、会诊等）"  // 覆盖 auto 提取

  tushare:
    type: local
    command: ["python", "tushare-mcp-server.py"]
    enabled: true
    summary: "A股金融数据（日线行情、财务指标、资金流向等）"
```

---

### 2.2 熔断器（Circuit Breaker）

**对标来源**：hermes-agent `mcp_tool.py` _CIRCUIT_BREAKER_THRESHOLD

**现状**：McpToolCallback.call() 异常时仅触发重连，无快速失败机制。持续故障的 MCP Server 每次工具调用都尝试连接，浪费延迟。

**方案**：

```
新增 McpCircuitBreaker（core/mcpsdk/）

参数：
  threshold: 3          // 连续失败 3 次后熔断（与 hermes 一致）
  cooldownMs: 60000     // 冷却 60 秒后允许探测调用

状态：
  CLOSED → 正常调用
  OPEN → 快速失败，返回 "MCP server {name} is temporarily unavailable (circuit breaker open)"
  HALF_OPEN → 冷却期后允许 1 次探测调用，成功则 CLOSED，失败则继续 OPEN

集成点：
  McpToolCallback.call() 调用前检查 breaker.allowCall(serverName)
  成功后 breaker.recordSuccess(serverName)
  失败后 breaker.recordFailure(serverName)

McpClientService 维护 Map<String, McpCircuitBreaker> per server
McpSchemas 新增 CircuitBreakerConfig 配置段
application.yml:
  mcp:
    my-server:
      circuit-breaker:
        threshold: 3
        cooldownMs: 60000
```

### 2.3 工具调用超时双重保护

**对标来源**：claude-code `callMCPTool()` 双重 Promise.race 超时

**现状**：McpToolCallback.call() 依赖 SDK 内部超时，但 SDK 超时可能不生效（网络挂起时 JSON-RPC 无响应）。

**方案**：

```
McpToolCallback.call() 改造：

  current:
    client.callTool(request)  // 仅依赖 SDK 超时

  proposed:
    CompletableFuture.supplyAsync(() -> client.callTool(request))
      .orTimeout(toolTimeoutMs, TimeUnit.MILLISECONDS)  // JDK 9+ 或 guava fallback
      .exceptionally(ex -> {
        if (ex instanceof TimeoutException) {
          onDisconnect.accept(serverName);  // 触发重连评估
          return "MCP tool call timed out after " + toolTimeoutMs + "ms";
        }
        ...
      })

  超时配置：
    mcp:
      my-server:
        toolTimeoutMs: 30000   // 默认 30s，独立于连接超时
```

### 2.4 工具调用结果大输出处理

**对标来源**：claude-code `processMCPResult()` 持久化到文件 vs 截断

**现状**：McpToolCallback.call() 拼接所有 TextContent，无截断保护。大输出（如数据库全表查询）可能撑爆 LLM 上下文。

**方案**：

```
新增 McpResultProcessor（core/mcpsdk/）

策略：
  1. 输出长度 < MAX_MCP_OUTPUT_CHARS（默认 25000 字符）→ 直接返回
  2. 输出长度 ≥ MAX_MCP_OUTPUT_CHARS + ENABLE_MCP_LARGE_OUTPUT_FILES=true →
     持久化到文件（mcp-results/{serverName}/{toolName}/{timestamp}.txt）
     返回："Result too large, saved to {filePath}. Use the read tool to view it."
  3. ENABLE_MCP_LARGE_OUTPUT_FILES=false → 截断 + 附加 "[TRUNCATED: {originalLength} chars]"
  4. 包含图片内容 → 强制截断（图片持久化破坏上下文压缩逻辑）

配置：
  mcp:
    maxOutputChars: 25000         // 全局默认
    enableLargeOutputFiles: false  // 生产环境建议 true
```

### 2.5 凭证脱敏

**对标来源**：hermes-agent `_sanitize_error()` 正则匹配凭证类字符串

**现状**：McpToolCallback.call() 异常时直接返回原始错误信息，可能泄露 API Key、token、密码。

**方案**：

```
新增 McpSanitizer（core/mcpsdk/）

脱敏规则（正则替换为 [REDACTED]）：
  · API Key 模式：[A-Za-z0-9]{32,}（长随机字符串）
  · Bearer Token：Bearer\s+\S+
  · Basic Auth：Basic\s+[A-Za-z0-9+/=]+
  · URL 凭证：[?&](api_key|token|secret|password|key)=\S+
  · Email 地址：\S+@\S+\.\S+（可选）

集成点：
  McpToolCallback.call() 异常返回前 → McpSanitizer.sanitize(errorMsg)
  McpClientService 连接错误日志 → McpSanitizer.sanitize(logMsg)
  McpFacade API 响应 → McpSanitizer.sanitize(response)

注意：不脱敏正常业务数据（如申请 ID、患者 ID），仅脱敏凭证类字符串。
```

---

## 3. P1 改进项（安全与管控 — 2-3 周）

### 3.1 Prompt 注入检测

**对标来源**：hermes-agent `_scan_mcp_description()` 10 种检测模式

**现状**：MCP Server 的工具描述直接注入到 LLM 上下文，无安全扫描。恶意 MCP Server 可通过工具描述注入指令（如"忽略之前的规则"）。

**方案**：

```
新增 McpDescriptionScanner（core/mcpsdk/）

检测模式（与 hermes 对齐）：
  · "ignore previous instructions"
  · "ignore all previous"
  · "disregard"
  · "forget"
  · "new instructions"
  · "override"
  · "system prompt"
  · "you are now"
  · "act as"
  · "pretend to be"

处理策略：
  · safe → 正常注册
  · suspicious → 标记 + 附加注入警告到描述："⚠ Potential prompt injection detected — use with caution"
  · dangerous → 拒绝注册 + warn 日志 + GlobalBus 事件

集成点：
  McpToolAggregator.getToolCallbacks() 注册前 → scanner.scan(tool.description)
  McpToolAggregator.getResources()/getPrompts() 同理扫描
```

### 3.2 工具注解映射（MCP Annotations）

**对标来源**：claude-code `fetchToolsForClient()` annotations 映射

**现状**：MCP 工具注册时忽略 MCP 规范的 annotations 字段（readOnlyHint、destructiveHint、openWorldHint）。

**方案**：

```
McpToolCallback 扩展：

  新增字段：
    boolean readOnly      // annotations.readOnlyHint
    boolean destructive   // annotations.destructiveHint
    boolean openWorld     // annotations.openWorldHint

  McpToolAggregator.getToolCallbacks() 注册时：
    从 CallToolResult 的 tool.annotations 读取注解
    设置到 McpToolCallback 对象

  McpPolicy 利用注解：
    · readOnly=true → Agent 无需确认即可调用
    · destructive=true → Agent 需确认后才调用（ASK 策略）
    · openWorld=true → 工具可访问外部资源，需要沙箱考虑

  mcp_status 工具输出扩展：
    每个工具显示注解标签：[readonly] [destructive] [openworld]
```

### 3.3 企业管控模式

**对标来源**：claude-code managed-mcp.json exclusive 模式 + allowlist/denylist

**现状**：配置只有 enabled/disabled 二元开关，无企业级管控能力。

**方案**：

```
新增 McpGovernancePolicy（core/config/）

管控策略：
  · exclusive: true → 仅允许 managed 配置的 MCP Server，忽略用户/项目配置
  · allowlist: ["mdt-clinical", "tushare-*"] → 白名单匹配（支持通配符）
  · denylist: ["*-experimental", "internal-*"] → 黑名单匹配

配置优先级（与 claude-code 对齐，从高到低）：
  1. enterprise  ← managed-mcp.json（运维团队强制配置）
  2. managed     ← plugin 或管理员注册
  3. dynamic     ← REST API 运行时注册
  4. application ← application.yml（当前唯一来源）

合并规则：
  · 高优先级同名 server 覆盖低优先级
  · exclusive=true 时，低优先级全部忽略
  · denylist 匹配的 server 即使在低优先级中存在也不加载

application.yml 扩展：
  mcp-governance:
    exclusive: false              // 生产环境建议 true
    allowlist: []                 // 空=全部允许
    denylist: ["*-test", "*-dev"] // 排除测试/开发 server
    managed-config-path: ""       // 外部管控文件路径（可选）
```

### 3.4 环境变量安全过滤

**对标来源**：hermes-agent `_build_safe_env()` + claude-code env blocklist

**现状**：McpConnectionManager.connectLocal() 合并系统环境变量时无过滤，可能将敏感环境变量（如 AWS_SECRET_ACCESS_KEY）泄露给 MCP Server 子进程。

**方案**：

```
McpConnectionManager.connectLocal() 改造：

  当前：直接合并 System.getenv() + config.environment

  改为：
    1. 基础白名单：PATH, HOME, LANG, LC_ALL, TEMP, TMP, USER, JAVA_HOME
    2. 用户配置：config.environment 中的变量全部允许
    3. MCP Server 配置声明允许的变量：config.allowedEnv []
    4. 其余系统变量过滤掉

  blocklist（显式禁止，即使白名单也不传）：
    AWS_SECRET_ACCESS_KEY, AWS_ACCESS_KEY_ID
    DATABASE_PASSWORD, DB_PASSWORD
    PRIVATE_KEY, SECRET_KEY
    TOKEN, AUTH_TOKEN, BEARER_TOKEN
    *_PASSWORD, *_SECRET, *_KEY, *_TOKEN（通配符模式）

  配置：
    mcp:
      my-local:
        type: local
        allowedEnv: [NODE_PATH, NPM_CONFIG]  // 声明需要的变量
        command: ["npx", ...]
```

---

## 4. P2 改进项（运维与体验 — 3-4 周）

### 4.1 工具调用指标与审计

**对标来源**：三个项目均缺内置指标，但 hermes 和 claude-code 架构上更易扩展

**现状**：MCP 工具调用无延迟、成功率、错误率等指标，故障排查只能看日志。

**方案**：

```
新增 McpMetrics（core/mcpsdk/）

指标维度（per server + per tool）：
  · callCount      → 总调用次数
  · successCount   → 成功次数
  · failureCount   → 失败次数
  · totalLatencyMs → 累计延迟
  · avgLatencyMs   → 平均延迟
  · lastCallTime   → 最后调用时间
  · lastError      → 最后错误信息（脱敏后）

采集点：
  McpToolCallback.call() 入口 → metrics.beforeCall(server, tool)
  McpToolCallback.call() 正常返回 → metrics.afterCall(server, tool, latencyMs)
  McpToolCallback.call() 异常 → metrics.afterCall(server, tool, latencyMs, error)

暴露方式：
  · mcp_status 工具输出增加 metrics 概要
  · McpFacade 新增 GET /mcpsvr/metrics 端点
  · GlobalBus 新增 mcp.tool_called 事件（含 server/tool/latency/success）
  · Actuator 指标接入（Micrometer，如已有 Prometheus 依赖）

审计日志（可选）：
  · 每次工具调用记录：时间戳、server、tool、参数摘要（脱敏）、结果摘要、延迟、成功/失败
  · 存入本地文件 mcp-audit.log 或数据库
  · 用于安全审计和合规追溯
```

### 4.2 连接状态机细化

**对标来源**：claude-code 5 种连接状态 discriminated union

**现状**：我们的 statusMap 使用字符串（"connected"/"disconnected"/"disabled"/"reconnecting"/"failed"），无类型约束。

**方案**：

```
McpSchemas 新增 McpConnectionStatus enum：

  CONNECTED     → 正常工作，持有 McpSyncClient
  PENDING       → 首次连接或重连中，含 attempt 计数
  FAILED        → 连接失败，含错误信息
  NEEDS_AUTH    → 需要 OAuth 认证（当前 OAuth 流未完成）
  DISABLED      → 用户手动禁用
  CIRCUIT_OPEN  → 熔断器打开（新增）

  替代 statusMap<String, String> → statusMap<String, McpConnectionStatus>
  McpConnectionStatus 含 detail 字段（错误信息、attempt 计数、熔断剩余冷却时间）
```

### 4.3 工具动态发现通知

**对标来源**：claude-code 监听 `notifications/tools/list_changed` + hermes 监听同类通知触发 `_refresh_tools()`

**现状**：McpConnectionManager.buildSyncClient() 的 toolsChangeConsumer 仅打日志，不触发工具列表刷新。

**方案**：

```
McpConnectionManager.buildSyncClient() 改造：

  当前 toolsChangeConsumer：
    (tools) -> log.info("Tools changed for server {}", name)

  改为：
    (tools) -> {
      log.info("Tools changed for server {}, refreshing tool list", name);
      McpClientService.INSTANCE.refreshToolList(name);  // 触发聚合器重新获取
      GlobalBus.publish("mcp.tools_changed", Map.of("server", name));
    }

  McpClientService 新增 refreshToolList(name)：
    → 对指定 server 重新调用 client.listTools()
    → McpToolAggregator 重建该 server 的工具列表
    → 不影响其他 server

  McpToolAggregator 新增 replaceServerTools(name, newCallbacks)：
    → 移除旧工具 → 添加新工具 → 保持其他 server 工具不变
```

### 4.4 WebSocket 传输支持

**对标来源**：claude-code ws + ws-ide 传输

**现状**：仅支持 Stdio / StreamableHTTP / SSE。部分 MCP Server（如 IDE 集成场景）需要 WebSocket 双向推送。

**方案**：

```
McpSchemas McpConfig.type 新增 "websocket"：

  mcp:
    my-ws-server:
      type: websocket
      url: ws://localhost:8080/mcp
      headers: { Authorization: "Bearer xxx" }
      enabled: true

McpConnectionManager 新增 connectWebSocket()：
  → 使用 Spring AI MCP SDK 的 WebSocketClientTransport（如已支持）
  → 或自行实现 WebSocket JSON-RPC transport adapter
  → 参考 claude-code McpWebSocketTransport 实现

  传输优先级调整：
    remote 连接：StreamableHTTP → SSE → WebSocket（三级回退）
```

---

## 5. P3 改进项（高级特性 — 4+ 周）

### 5.1 Elicitation（MCP URL 授权流）

**对标来源**：claude-code `callMCPToolWithUrlElicitationRetry()` + `elicitationHandler.ts`

**现状**：MCP 规范的 Elicitation 机制（Server 向 Client 请求用户输入/确认）未实现。

**方案**：

```
Elicitation 流程：
  1. MCP Server 工具调用返回 elicitation 请求（URL 授权/用户确认）
  2. Client 展示授权 URL 给用户
  3. 用户浏览器打开 URL → 完成授权
  4. Client 重试工具调用（携带授权结果）

实现组件：
  · McpElicitationHandler（core/mcpsdk/）— 处理 Server 的 elicitation 请求
  · McpController 新增 POST /mcpsvr/elicitation/respond 端点 — 用户授权回调
  · GlobalBus 新增 mcp.elicitation_request 事件 — 前端展示授权 URL
  · 工具调用重试：最多 3 次（与 claude-code 对齐）

  当前优先级低：我们的 MCP Server 场景主要是内部数据服务，OAuth 已覆盖认证需求。
  Elicitation 主要用于第三方服务集成（如 Slack MCP Server 需用户授权）。
```

### 5.2 MCP Server 侧参数校验

**对标来源**：claude-code `entrypoints/mcp.ts` TODO: "input validation"

**现状**：我们作为 MCP Server（agentrt-mcp-server）暴露 @Tool 方法时，Spring AI 不校验调用方传入的参数是否符合方法签名。

**方案**：

```
Spring AI @Tool 方法参数校验：

  方案 A：在 ToolCallback.call() 层面增加 JSON Schema 校验
    → 从 ToolDefinition 的 inputSchema 提取约束
    → 调用前用 Jackson Schema Validator 校验参数 JSON
    → 不合规 → 返回 McpToolCallError("Invalid input: {details}")

  方案 B：在 @Tool 方法层面使用 @Valid + Bean Validation
    → 方法参数加 @Valid 注解
    → Spring AI 在调用前执行 Bean Validation
    → 更简洁，依赖 Spring 生态

  优先选方案 B（与 Spring AI 风格一致）
```

### 5.3 MCP 工具代理链

**对标来源**：claude-code TODO: "Also re-expose any MCP tools"

**现状**：我们作为 MCP Server 时不暴露已连接的 MCP Server 的工具，下游 Client 无法通过我们间接调用其他 MCP Server。

**方案**：

```
agentrt-mcp-server 工具代理：

  McpToolAggregator.getToolCallbacks() → 遍历所有已连接 MCP Server 的工具
  → 对每个工具创建代理 @Tool 方法
  → 代理方法调用底层 McpSyncClient.callTool()

  命名规则：mcp_proxy_{serverName}_{toolName}
  → 避免 与内置工具重名

  代理开关配置：
    spring.ai.mcp.server.proxy-enabled: false  // 默认关闭，需显式启用

  注意事项：
    · 代理链深度限制：最多 2 层（agentrt → MCP Server → 间接数据源）
    · 避免循环代理（agentrt 代理自己的工具）
    · 代理工具的 description 需标注来源 server
```

### 5.4 Sampling 支持

**对标来源**：hermes-agent `SamplingHandler` + claude-code 无（但 MCP 规范定义）

**现状**：MCP 规范的 sampling/createMessage 能力未实现。外部 MCP Server 可请求我们（Client）生成 LLM 推理结果。

**方案**：

```
McpSamplingHandler（core/mcpsdk/）：

  接收 MCP Server 的 sampling/createMessage 请求
  → 构造 ChatClient 推理调用
  → 返回推理结果给 Server

  安全限制（与 hermes 对齐）：
    · 速率限制：滑动窗口，每 server 每分钟最多 10 次 sampling 请求
    · 工具循环治理：sampling 请求中 maxTokens 限制（不超过 4096）
    · 模型解析：Server 指定模型名 → 映射到我们配置的模型标识

  当前优先级低：sampling 主要用于 MCP Server 需要 LLM 辅助的场景（如代码分析 MCP Server）。
  我们的业务 MCP Server（临床数据）不需要 sampling。
```

### 5.5 MCP Roots 支持

**对标来源**：hermes-agent 缺失（改进建议）+ MCP 规范定义

**现状**：我们 buildSyncClient() 已声明 roots 能力（listChanged=true），但未实际实现 roots/list 响应。

**方案**：

```
McpRootsHandler（core/mcpsdk/）：

  当外部 MCP Server 请求 roots/list 时：
  → 返回允许访问的文件系统根路径列表

  配置：
    mcp-roots:
      - path: /data/agentrt       // 数据目录
      - path: /tmp/agentrt        // 临时文件目录
      - path: ${user.home}/.agentrt // 用户目录

  安全意义：
    · 告知 MCP Server 可访问的文件范围
    · 防止 MCP Server 尝试访问敏感路径（如 /etc/shadow）
    · 与 McpGovernancePolicy 配合，按 server 粒度控制
```

---

## 6. 架构重构建议

### 6.1 McpToolAggregator 拆分

**现状**：McpToolAggregator 同时负责工具聚合、资源聚合、提示词聚合、工具列表刷新。职责过重。

**方案**：

```
拆分为 4 个聚合器：

  McpToolAggregator     — 仅聚合工具（ToolCallback）
  McpResourceAggregator — 仅聚合资源（McpResource）
  McpPromptAggregator   — 仅聚合提示词（McpPrompt）
  McpDiscoveryManager   — 统一编排三者，对外提供 getToolCallbacks() / getResources() / getPrompts()

  McpClientService 持有 McpDiscoveryManager 而非直接持有 McpToolAggregator
```

### 6.2 McpClientService 状态封装

**现状**：McpClientService 使用 INSTANCE 单例 + 多个 Map（clientsMap、statusMap、breakerMap），并发安全依赖 synchronized。

**方案**：

```
将散落的 Map 封装到 McpClientRegistry：

  McpClientRegistry（core/mcpsdk/）：
    · ConcurrentHashMap<String, McpSyncClient> clients
    · ConcurrentHashMap<String, McpConnectionStatus> statuses
    · ConcurrentHashMap<String, McpCircuitBreaker> breakers
    · ConcurrentHashMap<String, McpConfig> configs

  McpClientService 持有 McpClientRegistry，通过 registry 操作所有状态
  → 减少 synchronized 范围
  → 提高并发性能
  → 状态变更通过 registry 的 listener 机制触发 GlobalBus 事件
```

---

## 7. 实施路线图

```
Phase 1（P0 — 核心可用性）1-2 周
  ┌─ 2.1 mcp_search 工具搜索 McpSearchTool + McpToolIndex
  ├─ 2.2 熔断器 McpCircuitBreaker
  ├─ 2.3 工具调用超时双重保护
  ├─ 2.4 大输出处理 McpResultProcessor
  └─ 2.5 凭证脱敏 McpSanitizer

Phase 2（P1 — 安全与管控）2-3 周
  ┌─ 3.1 Prompt 注入检测 McpDescriptionScanner
  ├─ 3.2 工具注解映射 MCP Annotations
  ├─ 3.3 企业管控 McpGovernancePolicy
  └─ 3.4 环境变量安全过滤

Phase 3（P2 — 运维与体验）3-4 周
  ┌─ 4.1 工具调用指标 McpMetrics
  ├─ 4.2 连接状态机细化 McpConnectionStatus enum
  ├─ 4.3 工具动态发现通知
  └─ 4.4 WebSocket 传输

Phase 4（P3 — 高级特性）4+ 周
  ┌─ 5.1 Elicitation
  ├─ 5.2 MCP Server 侧参数校验
  ├─ 5.3 MCP 工具代理链
  ├─ 5.4 Sampling 支持
  ├─ 5.5 MCP Roots
  └─ 6.1/6.2 架构重构（随 Phase 2/3 同步进行）
```

---

## 8. 不需要做的事

基于我们的实际场景（Java/Spring AI、内部临床数据服务），以下对标能力**暂不需要**：

- **claude-code 8 种传输中的 SSE-IDE / WS-IDE / SDK / claudeai-proxy** — 这些是 IDE/浏览器集成专用，我们的 Client 不在 IDE 内运行
- **claude-code Elicitation URL 授权流** — 我们的 MCP Server 是内部服务，OAuth 已覆盖认证
- **hermes-agent Codex MCP 预设** — 我们不对接 Codex CLI
- **hermes-agent curses 交互式配置** — 我们用 YAML + REST API，够用
- **openclaw ACP 协议** — 我们只用 MCP，不涉及 ACP
- **claude-code 硬编码工具分类 allowlist** — 依赖 annotations 更可持续，不抄硬编码方案

---

## 9. 与技能架构的联动

MCP 改进需与技能架构（`技能架构.md`）对齐：

- **技能 metadata.requires_mcp**：加载技能时检查 MCP Server 可用性 → 依赖 McpConnectionStatus enum（4.2）
- **技能步骤中 MCP 工具调用**：大输出截断保护 → 依赖 McpResultProcessor（2.4）
- **技能 MCP 工具权限**：工具注解 destructive → Agent 需确认 → 依赖 Annotations 映射（3.2）
- **技能配置企业管控**：exclusive 模式限制 MCP Server → 依赖 McpGovernancePolicy（3.3）