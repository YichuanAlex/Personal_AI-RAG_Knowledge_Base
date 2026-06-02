# MCP 设计 — 总体设计方案

> 版本：v1.1（2026-06-01）
> 状态：Phase 1 部分落地，Phase 2 待启动
> 对标：claude-code、hermes-agent、openclaw

---

## 1. 需求

### 1.1 核心目标

MCP（Model Context Protocol）是 AgentRT 连接外部数据与能力的主要通道。设计目标：

- **可扩展**：支持 Stdio / HTTP / SSE 多种传输，YAML + REST 动态配置
- **可发现**：工具数量大时不全量注入 LLM 上下文，采用三层路由（概要 → 搜索 → 调用）
- **可靠**：熔断、超时、重连，故障 server 快速失败而非拖垮主循环
- **安全**：凭证脱敏、注入检测、环境变量过滤、企业管控
- **可观测**：连接状态、调用指标、审计日志

用户期望：

- 少量 MCP 工具（< 30）时行为与现在一致：全量注入，LLM 直接选工具
- 大量 MCP 工具（如 tushare 200+）时上下文可控：仅注入 server 概要 + `mcp_search`
- 技能步骤声明具体 MCP 工具名时，可绕过搜索直接调用
- `mcp_status` 始终可用，展示连接状态与工具数量
- 与技能架构、多智能体 `McpPolicy` 权限策略一致

### 1.2 三层工具路由

**痛点**：MCP 工具全量扁平注入时，tushare 一个 Server 就有 200+ 工具，description 合计 40K+ tokens，LLM 选工具困难且成本爆炸。

**对标**：技能架构已有三层路由（分类注入 → `skill_search` → `skill(name)`），MCP 侧需对齐。

```
┌──────────────────────────────────────────────────────────┐
│  三层 MCP 工具路由                                         │
│                                                          │
│  Layer 1: 概要注入（System Prompt）                        │
│    MCP 工具总数 < THRESHOLD（默认 30）:                    │
│      → 全量注入所有 MCP 工具的 name + description          │
│      → 不注入 mcp_search / mcp_call                       │
│                                                          │
│    MCP 工具总数 ≥ THRESHOLD:                              │
│      → 仅注入 <mcp_servers> server 概要                   │
│      → 注入 mcp_search + mcp_call 工具描述                 │
│      → 每个 server 约 30 tokens（而非 200×200=40K）        │
│                                                          │
│  Layer 2: 语义搜索（mcp_search）                          │
│    LLM 不确定用哪个工具时：                                │
│    → mcp_search(query="查询A股日线行情", server="tushare") │
│    → 返回 top-K 匹配工具的 tool_key + description          │
│    → 不返回完整 inputSchema（节省 token）                  │
│                                                          │
│  Layer 3: 精确调用（mcp_call / 直接 call）                 │
│    LLM 确定工具后：                                       │
│    → 搜索模式：mcp_call(tool_key, arguments)               │
│    → 全量模式：直接 call 工具名（McpToolCallback）         │
│    → ToolInvoker.resolveMcpCallback() 动态回退兜底         │
│                                                          │
│  特殊场景：技能引用 MCP                                    │
│    SKILL.md 步骤声明 "Step1: 调用 consultation_get_by_id" │
│    → 技能加载后 LLM 已知工具名，可绕过 Layer 2              │
└──────────────────────────────────────────────────────────┘
```

**阈值配置**：

```yaml
agentrt:
  mcpSearchThreshold: 30   # 工具数 ≥ 30 时启用搜索模式
```

### 1.3 内置 MCP 工具语义

| 工具 | 注入条件 | 职责 |
|------|----------|------|
| `mcp_status` | 始终（有 MCP 配置时） | 连接状态视角：哪个 server 连上、多少工具 |
| `mcp_search` | 工具数 ≥ THRESHOLD | 工具发现视角：哪个工具能做这件事 |
| `mcp_call` | 工具数 ≥ THRESHOLD | 搜索模式下执行 MCP 工具的通用桥接 |

`mcp_search` 与 `mcp_status` 互补：前者发现工具，后者监控连接。

### 1.4 与技能 / 多智能体的关系

| 维度 | MCP | 技能 | 多智能体 |
|------|-----|------|----------|
| 发现机制 | `mcp_search` / 全量注入 | `skill_search` / 分类注入 | — |
| 权限控制 | `McpPolicy`（allow/deny/ask） | `AgentResourceAllow` | Agent 级 tools.allow |
| 依赖声明 | 技能 `requires_mcp` | SKILL.md metadata | — |
| 大输出保护 | `ToolResultStorage`（ToolInvoker 统一）✅ | read 工具截断 | 同 MCP |

---

## 2. 架构总览

### 2.1 当前调度链路

```
ToolRegistry (builtin: mcp_status, mcp_search, mcp_call)
       ↓
ToolResolver — 按 mcpSearchThreshold 决定全量注入 vs 搜索模式
       ↓
LLMLoopTurn → SystemPromptBuilder（skills/env；⚠️ MCP 概要尚未接入）
       ↓
ToolInvoker.invoke()
   ├─ 静态 ToolCallback（全量模式下的 McpToolCallback）
   ├─ mcp_search → McpSearchTool
   ├─ mcp_call → McpCallBridgeTool → McpClientService.callTool()
   └─ resolveMcpCallback() — 搜索模式下 LLM 直接写工具名时的动态回退

McpClientService（单例 INSTANCE）
   ├─ McpConnectionManager — connectLocal / connectRemote（Stdio/HTTP/SSE）
   ├─ McpReconnectManager — 指数退避重连
   ├─ McpCapabilityHub — aggregateTools / getToolCallbacks
   ├─ Map<String, McpCircuitBreaker> — per-server 熔断
   └─ callTool() — 统一熔断 + 超时入口

McpFacade / McpController — REST 管理面（YAML + 动态增删）
```

### 2.2 关键组件

| 组件 | 路径 | 职责 |
|------|------|------|
| `McpClientService` | `core/mcpsdk/McpClientService.java` | 连接生命周期、熔断、超时、callTool、server 概要 |
| `McpConnectionManager` | `core/mcpsdk/McpConnectionManager.java` | Stdio / HTTP / SSE 连接 |
| `McpCapabilityHub` | `core/mcpsdk/McpCapabilityHub.java` | 工具 / 提示 / 资源聚合 |
| `McpToolCallback` | `core/mcpsdk/McpToolCallback.java` | Spring AI 适配 + 熔断 + 超时 |
| `McpCircuitBreaker` | `core/mcpsdk/McpCircuitBreaker.java` | CLOSED / OPEN / HALF_OPEN 三态 |
| `McpReconnectManager` | `core/mcpsdk/McpReconnectManager.java` | 指数退避重连 |
| `McpSearchTool` | `tools/mcp/McpSearchTool.java` | 关键词 + 中文分词搜索 |
| `McpCallBridgeTool` | `tools/mcp/McpCallBridgeTool.java` | 搜索模式下 MCP 工具执行桥 |
| `McpStatusTool` | `tools/mcp/McpStatusTool.java` | 连接状态查询 |
| `ToolResolver` | `chat/core/ToolResolver.java` | 阈值路由：全量 vs 搜索模式 |
| `ToolInvoker` | `chat/handler/ToolInvoker.java` | MCP 动态 dispatch 回退 |
| `McpPolicy` | `core/agents/McpPolicy.java` | Agent 级 MCP 工具 allow/deny/ask |
| `McpFacade` | `core/mcpsdk/McpFacade.java` | REST API 封装 |
| `McpController` | `base/action/McpController.java` | HTTP 端点 |

### 2.3 连接与调用时序

```
McpToolCallback.call() / McpCallBridgeTool.call()
       ↓
McpClientService.callTool(server, tool, args)
       ├─ circuitBreaker.allowCall() → OPEN 则快速失败
       ├─ Future.get(toolTimeoutMs) → 超时触发重连评估
       ├─ 成功 → circuitBreaker.recordSuccess()
       └─ 失败 → circuitBreaker.recordFailure() + handleRuntimeDisconnect()
```

---

## 3. 参考实现对比

### 3.1 能力矩阵

| 维度 | AgentRT 现状 | claude-code | hermes-agent |
|------|-------------|-------------|--------------|
| 传输协议 | Stdio + HTTP + SSE | 8 种（含 WS/InProcess） | Stdio + HTTP + SSE |
| 工具发现 | ✅ 三层路由（部分） | 全量 + annotations | 预设 + CLI 勾选 |
| 连接管理 | 重连 + ✅ 熔断 | 状态机 + Elicitation | 熔断 + 401 去重 |
| 安全防护 | OAuth PKCE | 企业管控 + allowlist | 注入检测 + 凭证脱敏 |
| 大输出 | ✅ ToolResultStorage 落盘+预览 | 持久化到文件 | — |
| 可观测性 | statusMap + GlobalBus | 可扩展 | 可扩展 |

### 3.2 不需要对标的能力

基于 Java/Spring AI、内部临床数据服务场景，以下能力**暂不需要**：

- claude-code SSE-IDE / WS-IDE / SDK / claudeai-proxy — IDE 集成专用
- hermes Codex MCP 预设 — 不对接 Codex CLI
- hermes curses 交互式配置 — YAML + REST 够用
- openclaw ACP 协议 — 仅用 MCP
- claude-code 硬编码工具分类 allowlist — 依赖 annotations 更可持续

---

## 4. 差距分析

> 标注：✅ 已实现 · ⚠️ 部分实现 · ❌ 未实现

### P0 — 核心可用性（⚠️ 约 60% 完成）

#### 4.1 MCP 工具搜索（mcp_search）⚠️

**已实现**：

- `McpSearchTool`：关键词评分、中文分词、server 过滤、top-K、熔断 server 过滤
- `ToolResolver` 阈值分支：`< 30` 全量注入，`≥ 30` 保留 mcp_search + mcp_call
- `McpCallBridgeTool`：搜索模式下通过 `tool_key` 执行 MCP 工具
- `ToolInvoker.resolveMcpCallback()`：LLM 直接写工具名时的动态回退

**待收敛**：

- `McpClientService.buildServerSummary()` 已实现，**但未接入 `SystemPromptBuilder`**（Layer 1 概要注入缺失）
- `McpToolIndex` 倒排索引未做，搜索仍为 O(N) 遍历
- 设计原稿 Layer 3 为「直接 call 工具名」；实际采用 `mcp_call` 桥接（更可靠，需在文档中确认为正式方案）

**server 概要注入格式**（待接线）：

```
<mcp_servers>
mdt-clinical (remote): 5 tools — 临床数据查询（申请、患者、会诊等）
tushare (local): 200+ tools — A股金融数据（日线、指标、财务等）
</mcp_servers>

When you need MCP data, call mcp_search(query="your need") to find the right tool.
Then use mcp_call with the returned tool_key to invoke it.
```

#### 4.2 熔断器（Circuit Breaker）✅

- `McpCircuitBreaker`：threshold=3、cooldownMs=60000、三态状态机
- 集成于 `McpToolCallback.call()` 与 `McpClientService.callTool()`
- 配置：`mcp.{server}.circuit-breaker.threshold / cooldownMs`

#### 4.3 工具调用超时双重保护 ✅

- `McpToolCallback` / `McpClientService.callTool()` 使用 `Future.get(toolTimeoutMs)`
- `McpTimeoutException` + 超时触发重连评估
- 配置：`mcp.{server}.toolTimeoutMs`（默认 30s）

#### 4.4 工具调用结果大输出处理 ✅

**痛点**：大输出（如数据库全表查询）可能撑爆 LLM 上下文。

**已实现**（`ToolInvoker` + `core/storage/ToolResultStorage.java`，**无**独立 `McpResultProcessor`；MCP 经 `McpToolCallback` 返回字符串后走同一工具结果路径）：

```
策略（对齐 claude-code maybePersistLargeToolResult）：
  1. 输出 ≤ MAX_PERSIST_CHARS（50_000）→ 原样进入上下文
  2. 超过阈值 → 完整内容写入 .run/data/tool-output/{id}.txt
  3. 上下文注入结构化预览：约 2K 字符头尾 + 省略标记 + 文件路径 + Read 工具引导
  4. ToolPart metadata：persisted / outputPath / totalChars / totalLines
```

> 设计稿中的 `mcp.maxOutputChars: 25000` 与独立落盘类尚未落地；当前阈值为代码常量 `ToolResultStorage.MAX_PERSIST_CHARS`。

#### 4.5 凭证脱敏 ❌

**方案**（待实现 `McpSanitizer`）：

```
脱敏规则（替换为 [REDACTED]）：
  · 长随机字符串 [A-Za-z0-9]{32,}
  · Bearer Token / Basic Auth
  · URL 凭证参数 api_key|token|secret|password|key
  · Email（可选）

集成点：
  McpToolCallback 异常返回 / McpClientService 连接日志 / McpFacade API 响应
```

### P1 — 安全与管控（❌ 未启动）

#### 4.6 Prompt 注入检测 ❌

MCP Server 工具描述直接注入 LLM 上下文，恶意 Server 可通过 description 注入指令。

**方案**（`McpDescriptionScanner`）：

- 检测 10 种模式（ignore previous / disregard / override / system prompt / you are now 等）
- safe → 正常注册；suspicious → 附加警告；dangerous → 拒绝注册 + GlobalBus 事件
- 集成点：`McpCapabilityHub.getToolCallbacks()` 注册前扫描

#### 4.7 工具注解映射（MCP Annotations）❌

MCP 规范 annotations（readOnlyHint / destructiveHint / openWorldHint）当前被忽略。

**方案**：

- `McpToolCallback` 扩展 readOnly / destructive / openWorld 字段
- `McpPolicy` 利用注解：destructive → ASK 策略需确认
- `mcp_status` 输出扩展注解标签

#### 4.8 企业管控模式 ❌

**方案**（`McpGovernancePolicy`）：

```
配置优先级（从高到低）：
  1. enterprise  ← managed-mcp.json
  2. managed     ← plugin / 管理员注册
  3. dynamic     ← REST API 运行时注册
  4. application ← application.yml

策略：exclusive / allowlist / denylist（支持通配符）
```

#### 4.9 环境变量安全过滤 ❌

`McpConnectionManager.connectLocal()` 当前全量合并 `System.getenv()`，可能泄露 AWS_SECRET 等。

**方案**：白名单（PATH/HOME/LANG 等）+ blocklist（`*_PASSWORD` / `*_SECRET` / `*_KEY`）+ 配置 `allowedEnv`

### P2 — 运维与体验（❌ 基本未启动）

#### 4.10 工具调用指标与审计 ❌

**方案**（`McpMetrics`）：per server + per tool 的 callCount / successCount / latency / lastError；暴露于 `mcp_status` + `GET /mcpsvr/metrics` + GlobalBus `mcp.tool_called`

#### 4.11 连接状态机细化 ❌

当前 `statusMap<String, String>`；目标 `McpConnectionStatus` enum：CONNECTED / PENDING / FAILED / NEEDS_AUTH / DISABLED / CIRCUIT_OPEN

#### 4.12 工具动态发现通知 ⚠️

`toolsChangeConsumer` 已广播 `mcp.tools_changed` 事件；缺少 `refreshToolList()` / `replaceServerTools()` 实际刷新

#### 4.13 WebSocket 传输 ❌

部分 MCP Server（IDE 集成）需要 WebSocket；当前仅 Stdio / HTTP / SSE

### P3 — 高级特性（❌ 未启动）

| 项 | 说明 | 优先级 |
|----|------|--------|
| Elicitation | MCP URL 授权流 | 低（OAuth 已覆盖内部场景） |
| MCP Server 参数校验 | @Tool 方法 JSON Schema / Bean Validation | 中 |
| MCP 工具代理链 | agentrt-mcp-server 暴露已连接 MCP 的工具 | 低 |
| Sampling | MCP Server 请求 Client 生成 LLM 推理 | 低 |
| MCP Roots | roots/list 响应文件系统根路径 | 低 |

### P4 — 架构重构（随 P1/P2 同步）

#### 4.14 McpCapabilityHub 拆分 ❌

拆为 `McpCapabilityHub`（工具）+ `McpResourceAggregator` + `McpPromptAggregator` + `McpDiscoveryManager`

#### 4.15 McpClientRegistry 状态封装 ❌

将 `clientsMap` / `statusMap` / `breakerMap` 封装到 `ConcurrentHashMap` 驱动的 Registry，减少 synchronized 范围

---

## 5. 改进实施计划

### Phase 1：P0 核心可用性 — ⚠️ 进行中（约 60%）

```
序号  任务                              涉及文件                              状态
───  ────────────────────────────────  ────────────────────────────────────  ──────
1.1  mcp_search 工具搜索                McpSearchTool                          ✅
1.2  mcp_call 执行桥                    McpCallBridgeTool + ToolInvoker        ✅
1.3  ToolResolver 阈值路由              ToolResolver + AgentRTProp             ✅
1.4  熔断器                             McpCircuitBreaker                      ✅
1.5  工具调用超时                       McpToolCallback + McpTimeoutException  ✅
1.6  server 概要注入 System Prompt      SystemPromptBuilder + buildServerSummary ⚠️
1.7  大输出处理                         ToolResultStorage + ToolInvoker        ✅
1.8  凭证脱敏                           McpSanitizer                           ❌
1.9  McpToolIndex 倒排索引（可选）      McpToolIndex                           ❌
```

**Phase 1 剩余最高 ROI**：将 `buildServerSummary()` 接入 `SystemPromptBuilder`（或 `LLMLoopTurn`），补 `ToolResolver` 阈值分支测试。

### Phase 2：P1 安全与管控 — 待启动

```
序号  任务                              涉及文件                              状态
───  ────────────────────────────────  ────────────────────────────────────  ──────
2.1  Prompt 注入检测                    McpDescriptionScanner                  ❌
2.2  工具注解映射                       McpToolCallback + McpPolicy            ❌
2.3  企业管控                           McpGovernancePolicy                    ❌
2.4  环境变量安全过滤                   McpConnectionManager.connectLocal      ❌
```

### Phase 3：P2 运维与体验 — 待启动

```
序号  任务                              涉及文件                              状态
───  ────────────────────────────────  ────────────────────────────────────  ──────
3.1  工具调用指标                       McpMetrics + McpFacade                 ❌
3.2  连接状态机 enum                    McpConnectionStatus                    ❌
3.3  工具动态发现刷新                   McpClientService.refreshToolList       ⚠️
3.4  WebSocket 传输                     McpConnectionManager.connectWebSocket  ❌
```

### Phase 4：P3 高级特性 + 架构重构 — 待启动

Elicitation、参数校验、工具代理链、Sampling、Roots、`McpCapabilityHub` 拆分、`McpClientRegistry`

---

## 6. 测试策略

### 6.1 单元测试（不需要 LLM）

| 测试类 | 覆盖 | 状态 |
|--------|------|------|
| `McpSearchToolTest` | 搜索、分词、评分、熔断过滤、prompt | ✅ |
| `McpStatusToolTest` | 基本返回结构 | ✅ |
| `McpCircuitBreakerTest` | 三态状态机 | ✅ |
| `McpTimeoutExceptionTest` | 超时异常 | ✅ |
| `McpClientServiceAsyncInitTest` | 异步初始化 | ✅ |
| `McpConnectivityTest` | 连通性 | ✅ |
| `McpHeadersTest` | HTTP headers | ✅ |
| `McpOAuthBrowserTest` | OAuth | ✅ |
| `McpToolCoexistenceTest` | 工具共存 | ✅ |
| `McpControllerTest` | REST 路由 | ✅ |
| `McpClientServiceToolSchemaTest` | tool schema | ✅ |
| `DigitalSpaceMcpLoaderTest` | 数字空间 MCP 目录 | ✅ |
| `ToolResolverMcpThresholdTest` | 全量 vs 搜索模式分支 | ❌ 待补 |
| `McpCallBridgeToolTest` | tool_key 分发 | ❌ 待补 |
| `ToolResultStorageTest` | 大输出落盘+预览 | ✅ |
| `McpSanitizerTest` | 凭证脱敏 | ❌ 类未实现 |

### 6.2 集成 / E2E

手工验证：`docs/testcase/` 中有 `mcp_status` 批量测试记录。

建议补充 E2E 场景：

```bash
# 阈值切换：mock 29 vs 31 个 MCP 工具，验证 ToolResolver 注入差异
# 搜索模式：mcp_search → mcp_call 完整链路
# 熔断：连续 3 次失败 → OPEN → 冷却 → HALF_OPEN → CLOSED
# 超时：mock 挂起 server → toolTimeoutMs 触发
```

### 6.3 测试验证矩阵

```
测试场景                     Phase 1     Phase 2     Phase 3
──────────────────────────  ──────────  ──────────  ──────────
全量模式 < 30 工具注入          ✅
搜索模式 ≥ 30 仅 mcp_search     ✅
server 概要注入 System Prompt   ⚠️
mcp_search → mcp_call 链路      ✅
熔断器三态                      ✅
工具调用超时                    ✅
大输出落盘+预览注入             ✅
凭证脱敏                        ❌
Prompt 注入检测                 —           ❌
企业管控 exclusive              —           ❌
工具调用指标                    —           —           ❌
工具 list_changed 刷新          —           —           ⚠️
```

---

## 7. 关键设计决策

### Q1：为什么搜索模式用 `mcp_call` 桥接，而不是直接 call 工具名？

搜索模式下 MCP 工具不在 `ToolCallback` 列表中（避免 200+ 工具撑爆上下文）。LLM 无法直接 invoke 未注册的工具名。`mcp_call(tool_key, arguments)` 作为唯一执行入口，保证 Layer 2 → Layer 3 链路闭合。`ToolInvoker.resolveMcpCallback()` 作为兜底：LLM 若仍直接写工具名，动态查找并执行。

### Q2：为什么阈值默认 30？

与技能架构 `skill_search` 触发阈值对齐经验值：30 个工具的 description 约 6K tokens，仍在合理范围；超过则 token 成本与 LLM 选工具准确率显著下降。可通过 `agentrt.mcpSearchThreshold` 调整。

### Q3：为什么 `mcp_status` 始终注入而 `mcp_search` 按阈值？

连接状态在任何模式下都需要（server 是否可用、OAuth 是否完成）。搜索工具仅在工具数过多、无法全量注入时才需要，少量工具时全量注入更高效。

### Q4：为什么大输出优先落盘而非截断？

生产环境数据库查询、日志导出等场景输出可达 MB 级。截断丢失信息；落盘 + read 工具按需读取，与 claude-code `processMCPResult()` 策略一致。开发环境可关闭落盘仅截断。

### Q5：Agent 级 `McpPolicy` 与企业级 `McpGovernancePolicy` 的区别？

`McpPolicy`（已实现）：单个 Agent 的 MCP 工具 allow/deny/ask，运行时按 Agent 过滤。`McpGovernancePolicy`（待做）：部署级管控，exclusive 模式禁止用户自行添加 MCP Server，适用于企业生产环境。

### Q6：MCP 改进如何与技能架构联动？

- 技能 `metadata.requires_mcp`：加载时检查 MCP Server 可用性 → 依赖 `McpConnectionStatus` enum
- 技能步骤 MCP 工具调用：大输出 → `ToolInvoker` 统一 `ToolResultStorage`
- 技能 destructive MCP 工具：Agent 需确认 → 依赖 Annotations 映射
- 技能配置企业管控：exclusive 限制 MCP Server → 依赖 `McpGovernancePolicy`

### Q7：为什么不优先做 WebSocket 传输？

当前 MCP Server 均为 Stdio（本地 Python）或 HTTP/SSE（远程服务），无 WebSocket 刚需。WebSocket 主要用于 IDE 集成场景（claude-code ws-ide），AgentRT Client 不在 IDE 内运行。

---

## 8. 文件清单

```
文件                                          状态      说明
───────────────────────────────────────────  ────────  ──────────────────────────
McpClientService.java                         ✅        连接/熔断/超时/callTool
McpConnectionManager.java                     ✅        Stdio/HTTP/SSE
McpCapabilityHub.java                         ✅        工具/提示/资源聚合
McpToolCallback.java                          ✅        Spring AI 适配
McpCircuitBreaker.java                        ✅        熔断器三态
McpReconnectManager.java                      ✅        指数退避重连
McpSearchTool.java                            ✅        语义搜索
McpCallBridgeTool.java                        ✅        搜索模式执行桥
McpStatusTool.java                            ✅        连接状态
ToolResolver.java                             ✅        阈值路由
ToolInvoker.java                              ✅        MCP 动态 dispatch
McpPolicy.java                                ✅        Agent 级权限
McpFacade.java / McpController.java           ✅        REST 管理面
McpConfig.java                                ✅        配置绑定
AgentRTProp.java                              ✅        mcpSearchThreshold
buildServerSummary()                          ⚠️        已实现，未接入 Prompt
ToolResultStorage.java                        ✅        大输出落盘+预览（ToolInvoker）
McpSanitizer.java                             ❌        凭证脱敏
McpDescriptionScanner.java                    ❌        注入检测
McpGovernancePolicy.java                      ❌        企业管控
McpMetrics.java                               ❌        调用指标
McpConnectionStatus.java                      ❌        状态 enum
McpToolIndex.java                             ❌        倒排索引
```

---

## 9. 验收标准（Checklist）

1. **全量模式**：MCP 工具 < 30 时全量注入，无 mcp_search / mcp_call
2. **搜索模式**：MCP 工具 ≥ 30 时 System Prompt 含 `<mcp_servers>` 概要，仅暴露 mcp_search + mcp_call + mcp_status
3. **搜索链路**：`mcp_search(query)` → 返回 tool_key → `mcp_call(tool_key, args)` 成功执行
4. **技能 bypass**：技能步骤声明工具名时，LLM 可直接调用（全量模式）或经 mcp_call（搜索模式）
5. **熔断**：连续 3 次失败 → OPEN 快速失败 → 60s 冷却后 HALF_OPEN 探测
6. **超时**：toolTimeoutMs 内无响应 → 返回超时错误 + 触发重连评估
7. **大输出**：超过 50K 字符 → `ToolResultStorage` 落盘 + 头尾预览注入上下文（非简单截断）
8. **凭证脱敏**：错误信息中 API Key / Token 替换为 [REDACTED]
9. **注入检测**：恶意工具 description 被拒绝或标记警告
10. **企业管控**：exclusive 模式下用户配置 MCP Server 被忽略

---

## 10. 当前问题归类

| 现象 | 根因方向 | 阶段 |
|------|----------|------|
| 搜索模式下 LLM 不知道有哪些 MCP Server | `buildServerSummary()` 未接入 System Prompt | Phase 1 |
| 200+ 工具搜索慢 | O(N) 遍历，无倒排索引 | Phase 1（可选） |
| 大查询结果撑爆上下文 | 已通过 `ToolResultStorage` 落盘+预览缓解 | ✅ |
| 错误日志可能泄露凭证 | `McpSanitizer` 未实现 | Phase 1 |
| 恶意 MCP Server description 无扫描 | `McpDescriptionScanner` 未实现 | Phase 2 |
| Server 工具变更后不刷新 | `tools_changed` 仅广播，无 refresh | Phase 3 |

以上问题归一为：**P0 核心链路已通（搜索 + 熔断 + 超时 + 大输出落盘），Layer 1 概要注入与脱敏尚未闭环**，需在 Phase 1 收尾后再启动 P1 安全管控。

---

## 附录 A：配置参考

```yaml
agentrt:
  mcpSearchThreshold: 30

# 大输出落盘：ToolResultStorage.MAX_PERSIST_CHARS=50000（ToolInvoker 统一，无 mcp.maxOutputChars 配置项）

mcp:
  mdt-clinical:
    type: remote
    url: http://127.0.0.1:8091/mcp
    enabled: true
    summary: "临床数据查询（申请、患者、会诊等）"
    toolTimeoutMs: 30000
    circuit-breaker:
      threshold: 3
      cooldownMs: 60000

  tushare:
    type: local
    command: ["python", "tushare-mcp-server.py"]
    enabled: true
    summary: "A股金融数据（日线行情、财务指标、资金流向等）"
    allowedEnv: [NODE_PATH]
```

## 附录 B：mcp_search 工具定义

```json
{
  "name": "mcp_search",
  "description": "Search MCP tools by natural language query. Returns matching tool names, descriptions, and their server. Use mcp_call with the returned tool_key to actually invoke the tool.",
  "parameters": {
    "type": "object",
    "properties": {
      "query": { "type": "string", "description": "Natural language description of what you want to do" },
      "server": { "type": "string", "description": "Filter by MCP server name. Optional." },
      "top_k": { "type": "integer", "description": "Maximum results. Default: 10, Max: 30.", "default": 10 }
    },
    "required": ["query"]
  }
}
```

## 附录 C：搜索算法

```
McpSearchTool.execute(query, server, topK)

Step 1: 获取候选集
    → McpCapabilityHub.getToolInfoList()
    → server 非空 → 过滤该 server
    → AgentInfo McpPolicy 权限过滤

Step 2: 文本匹配评分
    · toolName 包含 query 关键词 → 权重 3.0
    · description 包含 → 权重 2.0
    · inputSchema property name/description → 权重 1.0
    · 中文：字级匹配

Step 3: 排序截断 → top-K（默认 10，上限 30）

Step 4: 返回 tool_key + description + server；末尾提示用 mcp_call 执行
```
