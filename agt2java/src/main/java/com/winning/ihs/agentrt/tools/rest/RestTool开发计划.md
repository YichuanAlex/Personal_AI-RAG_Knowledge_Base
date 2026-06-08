# RestTool 开发计划 — Akso 微服务 REST 调用工具

> 版本：v0.1（2026-06-08）  
> 状态：待评审 · 未开始实现  
> 对标：MCP 三层路由（`McpSearchTool` / `McpCallBridgeTool`）、CLI 桥接（`CliToolService` / `cli_search` / `cli_tool`）

---

## 1. 背景与目标

### 1.1 业务现状

| 维度 | 规模 | 设计约束 |
|------|------|----------|
| 微服务 | 30+ | 必须按 **服务分区（Partition）** 组织，禁止单一扁平工具池 |
| REST 接口 | 几千（OpenAPI/Swagger） | **Catalog 可存全量**，**LLM 可见集必须强裁剪** |
| 基础设施 | Consul 注册 + API Gateway + Springfox `/v2/api-docs` | 调用统一经 Gateway，透传 JWT / 租户 / trace |
| Agent 运行时 | AgentRT `ToolResolver` 已支持 MCP、CLI 双系列 | RestTool 作为 **第三动态工具系列**，模式对齐 MCP/CLI |

### 1.2 核心目标

- **可发现**：30+ 微服务、几百已发布 RestTool 时，LLM 上下文可控（分区概要 → 列表 → 搜索 → 调用）
- **可治理**：Catalog 全量同步 ≠ 全部暴露；发布审批 + Agent `RestPolicy` + Skill `requires_rest`
- **可执行**：经 Gateway 调用 Akso 微服务，复用现有鉴权与多租户头
- **可演进**：与 agentcc Tool 资产（`access_type=API`）未来可对齐，命名统一为 **Rest**（不用 Api）

### 1.3 与非 Rest 工具的边界

| 类型 | 典型场景 | 执行方式 | 原则 |
|------|----------|----------|------|
| 内置工具 | 文件、Shell、通用 HTTP | JVM `@Tool` | `webfetch` 无 schema/无服务发现，**不替代 RestTool** |
| **RestTool** | Akso 存量微服务（30+ / 几千 REST） | Gateway + OpenAPI schema | **本计划范围** |
| MCP 工具 | 专为 Agent 设计的能力 Server、第三方 MCP | `McpClientService` | 新域优先 MCP；**不与 Rest 双注册同一能力** |
| CLI 工具 | Bundle 脚本、邮件/TFS 等 | 子进程 `*-cli` | 办公/DevOps 辅助，不接 HIS 写库 |

---

## 2. 规模假设与分层模型

### 2.1 三层数据模型

```
RestOperation（全量，几千）
    ← Consul + Swagger 自动同步，不进 LLM
         ↓ 策展 / 发布
RestTool（已发布，目标 150～400）
    ← 人工审核、标签、@AgentRestTool、Skill 引用
         ↓ Agent RestPolicy + Scope
Visible RestTools（单 Agent 可见，0～80）
    ← ToolResolver 注入或 rest_search 搜索空间
```

### 2.2 数量目标

| 层级 | 建议上限 | 说明 |
|------|----------|------|
| RestOperation | 全量（几千） | 仅 Catalog / 运维 / 影响分析 |
| 已发布 RestTool | 150～400（≈10%～15%） | 跨 30+ 分区聚合 |
| 单 Agent Scope | 20～80 | `allowedPartitions` + allow/deny |
| Prompt 全量注入 | ≤ `restSearchThreshold`（默认 20） | 超过则仅桥 + 分区概要 |

---

## 3. 架构总览

### 3.1 运行时链路

```
ToolRegistry（内置桥：rest_status / rest_list_services / rest_search / rest_help / rest_call）
       ↓
ToolResolver — 按 restSearchThreshold + Agent Scope 决定全量注入 vs 搜索模式
       ↓
LLMLoopTurn → SystemPromptBuilder（<rest_partitions> 概要，待 Phase 2 接入）
       ↓
ToolInvoker.invoke()
   ├─ 全量模式：RestToolCallback（静态注册）
   ├─ rest_search → RestSearchTool
   ├─ rest_help  → RestHelpTool（按需 schema）
   ├─ rest_call  → RestCallBridgeTool → RestToolService.callTool()
   └─ resolveRestCallback() — 搜索模式下 LLM 直接写 tool_key 时的动态回退

RestToolService（单例 INSTANCE）
   ├─ RestCatalogSync      — Consul Watch + Swagger 拉取 → RestOperation
   ├─ RestPublishStore     — 策展 / 发布 RestTool 快照
   ├─ RestCatalogHub       — 聚合已发布 RestTool → ToolCallback / RestToolInfo
   ├─ RestSearchIndex      — 倒排索引（Phase 2+ 可选向量）
   ├─ RestHttpExecutor     — Gateway HTTP 调用
   ├─ RestContextPropagator — JWT / tenant / trace
   └─ RestCircuitBreaker   — per-partition 熔断（对齐 MCP）
```

### 3.2 五级发现路由（Rest 特有：`rest_list_services`）

```
┌──────────────────────────────────────────────────────────────────┐
│  RestTool 五级路由（30+ 微服务 / 几千 REST 场景）                    │
│                                                                  │
│  L0  rest_status                                                 │
│      → Catalog 分区数、已发布 RestTool 数、当前 Agent Scope、Gateway 状态 │
│                                                                  │
│  L1  rest_list_services(domain?, keyword?)                       │
│      → 30+ 微服务摘要：partition、简介、已发布工具数、常用 tag        │
│      → 强制 LLM 先选域，避免在全局几千条里盲搜                       │
│                                                                  │
│  L2  rest_search(query, service?, tag?, top_k?)                  │
│      → 仅在「已发布 RestTool ∩ 当前 Scope」内搜索                   │
│      → 返回 tool_key + description + 必填参数名（不含完整 schema）    │
│                                                                  │
│  L3  rest_help(tool_key)  [Phase 2，可选但推荐]                    │
│      → 按需拉完整 inputSchema、示例、注意事项                       │
│                                                                  │
│  L4  rest_call(tool_key, arguments)                              │
│      → RestHttpExecutor 经 Gateway 执行                            │
│      → 全量模式：也可直接 call RestToolCallback                     │
│                                                                  │
│  特殊：Skill requires_rest                                       │
│      → 技能声明的 tool_key 绕过 L1/L2，直接注入可见集                 │
└──────────────────────────────────────────────────────────────────┘
```

### 3.3 与 MCP / CLI 桥接工具对照

| 系列 | 状态 | 搜索 | 分区列表 | 帮助 | 执行 |
|------|------|------|----------|------|------|
| MCP | `mcp_status` | `mcp_search` | — | — | `mcp_call` |
| CLI | — | `cli_search` | — | `cli_tool mode=help` | `cli_tool mode=run` |
| **Rest** | `rest_status` | `rest_search` | **`rest_list_services`** | **`rest_help`** | **`rest_call`** |

---

## 4. 代码目录规划

### 4.1 本目录 `tools/rest/`（内置桥 + 文档）

```
tools/rest/
├── RestTool开发计划.md          ← 本文档
├── RestStatusTool.java          Phase 1
├── RestListServicesTool.java    Phase 1
├── RestSearchTool.java          Phase 1
├── RestHelpTool.java            Phase 2
├── RestCallBridgeTool.java      Phase 1
└── rest-bridge.yaml             Phase 1（桥工具描述 / 策略说明，可选）
```

### 4.2 核心实现 `core/resttool/`（新建包）

```
core/resttool/
├── RestToolService.java           生命周期、callTool、Scope 解析
├── RestCatalogHub.java            聚合 RestTool → ToolCallback
├── RestToolCallback.java          Spring AI 适配
├── RestToolInfo.java              tool_key / partition / schema 元数据
├── RestCatalogSync.java           Consul + Swagger → RestOperation
├── RestPublishStore.java          发布快照（Phase 1：YAML/JSON 文件；Phase 3：DB）
├── RestSearchIndex.java           倒排索引
├── RestHttpExecutor.java          Gateway 调用
├── RestContextPropagator.java     Akso 上下文头
├── RestCircuitBreaker.java        熔断（复用 MCP 模式或独立实现）
├── RestPolicy.java                Agent 级 allow/deny/ask
└── model/
    ├── RestOperation.java         全量 OpenAPI 操作
    ├── RestPartition.java         微服务分区描述
    └── RestInvocationSpec.java    method / path / gateway 路由（不暴露给 LLM）
```

### 4.3 配置与集成点

```
core/config/
├── RestConfig.java                rest-catalog.yaml 绑定
└── AgentRTProp.java               + restSearchThreshold、restMaxPartitionsInPrompt

core/agents/
└── AgentResourceAllow.java        + REST_BUILTIN_BRIDGE_TOOLS 豁免集

chat/core/
├── ToolRegistry.java              注册 Rest 桥工具
└── ToolResolver.java              Rest 阈值分支 + Scope 过滤

chat/handler/
└── ToolInvoker.java               + resolveRestCallback()

base/action/
└── RestController.java            Phase 3 管理面（发布、同步、metrics）
```

---

## 5. 配置参考（草案）

```yaml
agentrt:
  restSearchThreshold: 20          # Scope 内 RestTool ≥ 20 → 搜索模式
  restMaxPartitionsInPrompt: 5     # System Prompt 最多列几个分区概要

rest:
  enabled: true
  gatewayBaseUrl: https://gw.example.com
  defaultTimeoutMs: 30000
  catalog:
    type: file                       # Phase 0/1：file；Phase 2：consul+swagger
    publishPath: config/rest-published.yaml
    syncInterval: 5m
  circuit-breaker:
    threshold: 3
    cooldownMs: 60000
  partitions:
    - code: clinical-order
      consulServiceName: clinical-order
      gatewayPrefix: /clinical-order
      swaggerPath: /v2/api-docs
      summary: 医嘱创建、查询、作废
    # ... 30+ 分区逐步补齐
```

### 5.1 已发布 RestTool 快照示例（Phase 0 手工）

```yaml
apiVersion: agentrt.rest-publish/v1
tools:
  - toolKey: clinical-order__getById
    partition: clinical-order
    operationId: getById
    method: GET
    path: /orders/{id}
    description: 按 ID 查询医嘱详情
    inputSchema:
      type: object
      required: [id]
      properties:
        id: { type: string, description: 医嘱 ID }
    published: true
    tags: [read, clinical]
```

### 5.2 tool_key 命名规范

```
{partitionCode}__{operationId}

示例：
  clinical-order__createOrder
  patient-info__getDemographics
```

---

## 6. 分阶段实施计划

### Phase 0 — 手工验证（1～2 周）

**目标**：2 个微服务分区、各 3～5 个 RestTool，打通 `rest_call` + Gateway。

| # | 任务 | 产出 | 依赖 |
|---|------|------|------|
| 0.1 | 定义 `RestToolInfo` / `RestInvocationSpec` 模型 | `core/resttool/model/*` | — |
| 0.2 | `RestPublishStore` 读 YAML 快照 | 手工 `rest-published.yaml` | 0.1 |
| 0.3 | `RestHttpExecutor` + `RestContextPropagator` | 经 Gateway 调通 1 个 GET | Akso Gateway 环境 |
| 0.4 | `RestToolService.callTool()` | 统一入口 + 超时 | 0.2, 0.3 |
| 0.5 | `RestCallBridgeTool` | `rest_call(tool_key, arguments)` | 0.4 |
| 0.6 | `ToolRegistry` 注册 `rest_call` | 最小可调用 | 0.5 |
| 0.7 | 集成测试（无 LLM） | 1 个 REST 调用 E2E | 0.6 |

**Phase 0 不包含**：Consul 自动发现、rest_search、ToolResolver 阈值分支。

---

### Phase 1 — 发现桥 + Resolver 集成（2～3 周）

**目标**：10 个分区、~50 已发布 RestTool；`rest_list_services` + `rest_search` + 双模式注入。

| # | 任务 | 产出 | 参考实现 |
|---|------|------|----------|
| 1.1 | `RestCatalogHub` + `RestToolCallback` | 全量模式静态 ToolCallback | `McpCapabilityHub` |
| 1.2 | `RestSearchTool` | 关键词 + 中文分词 + partition 过滤 | `McpSearchTool` |
| 1.3 | `RestListServicesTool` | 30+ 分区摘要列表 | **Rest 新增** |
| 1.4 | `RestStatusTool` | 分区/工具/Scope 状态 | `McpStatusTool` |
| 1.5 | `AgentResourceAllow.REST_BUILTIN_BRIDGE_TOOLS` | 桥工具豁免 | 现有 MCP/CLI 模式 |
| 1.6 | `ToolResolver` Rest 分支 | 阈值全量 vs 搜索模式 | `ToolResolver` MCP/CLI 段 |
| 1.7 | `ToolInvoker.resolveRestCallback()` | 搜索模式动态回退 | `resolveMcpCallback()` |
| 1.8 | `AgentRTProp.restSearchThreshold` | 默认 20 | `mcpSearchThreshold` |
| 1.9 | 单元测试 | `RestSearchToolTest`、`ToolResolverRestThresholdTest` | MCP 测试类 |

**验收**：
- Scope 内 RestTool < 20：全量注入，无 `rest_search`
- Scope 内 ≥ 20：仅 `rest_status` + `rest_list_services` + `rest_search` + `rest_call`
- `rest_list_services` → `rest_search(service=...)` → `rest_call` 链路通

---

### Phase 2 — Catalog 自动同步 + 索引（3～4 周）

**目标**：30+ 分区 OpenAPI 自动同步；倒排索引；`rest_help`；Prompt 分区概要。

| # | 任务 | 产出 | 说明 |
|---|------|------|------|
| 2.1 | `RestCatalogSync` | Consul 发现 + 拉 `/v2/api-docs` | 对齐 Akso Springfox 2.x |
| 2.2 | Springfox2 → OpenAPI3 转换 | `RestOperation` 几千条入库/缓存 | 仅 Catalog，不自动发布 |
| 2.3 | `RestSearchIndex` | 倒排索引，search P95 < 100ms | 仅搜已发布 RestTool |
| 2.4 | `RestHelpTool` | 按需完整 inputSchema | 降低 search 结果 token |
| 2.5 | `buildPartitionSummary()` → SystemPromptBuilder | `<rest_partitions>` 注入 | 对齐 MCP `buildServerSummary` 待办 |
| 2.6 | OpenAPI 变更检测 | partition schema hash 对比 | 变更告警，不自动发布 |
| 2.7 | `RestCircuitBreaker` | per-partition 熔断 | 对齐 `McpCircuitBreaker` |
| 2.8 | 大输出 | 复用 `ToolResultStorage` | 与 MCP 共用 ToolInvoker 路径 |

**验收**：
- 30+ 分区 Swagger 定时同步，RestOperation 全量可查
- 已发布 ~50～100 RestTool，`rest_search` 带 `service=` 过滤准确
- 单次 Rest 响应 > 50K 字符落盘 + 预览

---

### Phase 3 — 治理与资产平台（4～6 周）

**目标**：发布审批、RestPolicy、复合 RestTool、管理面 REST API。

| # | 任务 | 产出 |
|---|------|------|
| 3.1 | `RestPolicy` | Agent 级 `rest.allow` / `rest.deny` / partition 通配 |
| 3.2 | Skill `requires_rest` | 技能 metadata 声明 tool_key，加载时注入 |
| 3.3 | 复合 RestTool | 单 tool_key 编排多 RestOperation |
| 3.4 | `RestController` 管理面 | 发布/下线/同步触发/metrics |
| 3.5 | agentcc 对齐 | Rest 资产与 `access_type=API` 字段映射（设计对齐，实现可分期） |
| 3.6 | 审计日志 | tool_key、partition、用户、耗时、Gateway 路由 |
| 3.7 | Akso `@AgentRestTool` 注解（可选） | 微服务侧标记可发布接口 |

**验收**：
- Plan Agent 不可调用 Rest 桥（与 MCP/CLI 一致）
- 写操作 RestTool 可走 ASK 确认策略
- 管理面可查看各 partition 发布率（RestTool / RestOperation）

---

### Phase 4 — 体验与规模化（可选）

| # | 任务 | 说明 |
|---|------|------|
| 4.1 | 向量语义搜索 | 「查患者最近医嘱」类 query |
| 4.2 | 独立 `rest-catalog-svc` | Catalog 同步与 AgentRT 解耦 |
| 4.3 | 热度加权 | 常用 RestTool 提高 search rank |
| 4.4 | 对外 MCP 出口 | 同一 Catalog 快照导出 MCP（仅外部 Agent 需要时） |

---

## 7. 策展规则（RestOperation → RestTool）

几千 REST **禁止**默认全部发布。建议满足 **≥2 条** 才进入 RestTool：

| # | 规则 | 说明 |
|---|------|------|
| 1 | 显式标记 | `@AgentRestTool` 或 Swagger tag 白名单 |
| 2 | 人工发布 | agentcc / `RestController` 审核 |
| 3 | Skill 引用 | `requires_rest` 声明 |
| 4 | 读优先 | GET/查询类优先于写操作 |
| 5 | 排除框架 | actuator、注册、swagger、内部运维 API |

**默认 exclude 模式**：
- `*__delete*`, `*__internal*`, `*/actuator/*`
- `ServiceJsonController` 类注册/注销接口

---

## 8. 测试策略

### 8.1 单元测试（不需要 LLM）

| 测试类 | 覆盖 | Phase |
|--------|------|-------|
| `RestSearchToolTest` | 分词、partition 过滤、top-K | 1 |
| `RestListServicesToolTest` | 分区列表、keyword 过滤 | 1 |
| `ToolResolverRestThresholdTest` | 全量 vs 搜索模式分支 | 1 |
| `RestCallBridgeToolTest` | tool_key 分发、参数 JSON | 0 |
| `RestHttpExecutorTest` | Mock Gateway、头透传 | 0 |
| `RestPublishStoreTest` | YAML 快照加载 | 0 |
| `RestSearchIndexTest` | 倒排命中、性能 | 2 |
| `RestPolicyTest` | allow/deny/ask | 3 |

### 8.2 集成 / E2E

```bash
# Phase 0：手工 YAML + rest_call → Gateway → 微服务
# Phase 1：rest_list_services → rest_search → rest_call 全链路
# Phase 2：Consul 变更 → Catalog 刷新 → 已发布 RestTool 不变（除非人工发布）
# 熔断：连续 3 次 5xx → OPEN → 冷却 → HALF_OPEN
```

### 8.3 验证矩阵

```
场景                              Phase 0   Phase 1   Phase 2   Phase 3
────────────────────────────────  ────────  ────────  ────────  ────────
rest_call 经 Gateway 调通           ✅
rest_list_services 分区导航          —         ✅
rest_search → rest_call 链路        —         ✅
ToolResolver 阈值切换               —         ✅
30+ 分区 Swagger 同步               —         —         ✅
rest_help 按需 schema               —         —         ✅
RestPolicy / Skill requires_rest    —         —         —         ✅
复合 RestTool                       —         —         —         ✅
```

---

## 9. 关键设计决策

### Q1：为什么叫 RestTool 不叫 ApiTool？

- 与 HTTP REST 语义一致；agentcc 侧 `access_type=API` 可在集成层映射，AgentRT 对外统一 Rest 命名
- 工具桥：`rest_search` / `rest_call`，与 `mcp_*` / `cli_*` 对称

### Q2：为什么必须 `rest_list_services`？

30+ 微服务 × 几百 RestTool，单一扁平 `rest_search` 噪声大、难选对。L1 强制「先选分区再搜」，与技能分类注入思路一致。

### Q3：为什么 Catalog 全量但不全发布？

几千 OpenAPI operation 中大量 CRUD 重复、内部接口、低质量 description，全发布会导致 LLM 选工具失败率上升、权限面过大。Catalog 服务运维与 Agent 工具面解耦。

### Q4：Rest 与 MCP 如何分工？

| 场景 | 选型 |
|------|------|
| Akso 存量 30+ 微服务 | RestTool |
| 新建设 Agent 原生能力域 | MCP Server |
| 同一业务能力 | **只选一种**，不双注册 |

### Q5：restSearchThreshold 为什么默认 20 而不是 30？

RestTool description 通常比 MCP 更长（含业务字段名）；30+ 分区概要已占 Prompt。20 是 MCP/CLI 阈值的保守折中，可通过 `agentrt.restSearchThreshold` 调整。

### Q6：独立 rest-catalog-svc 是否必须？

Phase 0～2 可嵌入 AgentRT。当 30+ 分区同步耗 CPU、或与 Akso 团队独立运维时再拆（Phase 4）。

---

## 10. 风险与待决事项

| 风险 | 影响 | 缓解 |
|------|------|------|
| Springfox 2.x schema 质量参差 | LLM 参数填错 | `rest_help` + 复合 RestTool + 人工 curation |
| Swagger 生产访问控制 | Catalog 同步失败 | 服务账号 / 内网激活 token（Akso `SwaggerAccessServiceImpl`） |
| 多租户服务名前缀 | 路由错误 | partition 配置显式 `consulServiceName` |
| 写操作误调用 | 数据风险 | RestPolicy ASK + 默认只发布读接口 |
| 与 agentcc 双轨维护 | 资产不一致 | Phase 3 统一发布流 |

**待评审决策**：

1. Phase 0 是否在 AgentRT 内嵌 Akso Consul 客户端，还是纯 YAML 手工配置先行？
2. `RestPolicy` 独立配置块 vs 复用 `AgentInfo.tools.allow` 前缀 `rest:*`？
3. 复合 RestTool 是否在 Phase 1 预留模型，实现放 Phase 3？

---

## 11. 文件清单（计划新增）

```
状态      文件                                              Phase
──────    ──────────────────────────────────────────────  ──────
❌        core/resttool/RestToolService.java               0
❌        core/resttool/RestHttpExecutor.java              0
❌        core/resttool/RestPublishStore.java              0
❌        tools/rest/RestCallBridgeTool.java               0
❌        tools/rest/RestSearchTool.java                   1
❌        tools/rest/RestListServicesTool.java             1
❌        tools/rest/RestStatusTool.java                   1
❌        tools/rest/RestHelpTool.java                     2
❌        core/resttool/RestCatalogSync.java               2
❌        core/resttool/RestSearchIndex.java               2
❌        core/resttool/RestPolicy.java                    3
❌        base/action/RestController.java                  3
⚠️        chat/core/ToolResolver.java（Rest 分支）          1
⚠️        chat/handler/ToolInvoker.java（resolveRest）      1
⚠️        core/agents/AgentResourceAllow.java              1
⚠️        core/config/AgentRTProp.java                       1
✅        tools/rest/RestTool开发计划.md                     —
```

---

## 12. 验收标准（Checklist）

1. **全量模式**：Agent Scope 内 RestTool < `restSearchThreshold` 时全量注入，无 `rest_search` / `rest_list_services`
2. **搜索模式**：≥ 阈值时 Prompt 含 `<rest_partitions>` 概要（Phase 2），暴露 Rest 桥工具
3. **分区导航**：`rest_list_services` 返回 30+ 分区中 Scope 可见的子集
4. **搜索链路**：`rest_search(query, service=...)` → `rest_call(tool_key, args)` 成功
5. **Gateway 执行**：所有 Rest 调用经 Gateway，JWT/租户/trace 透传
6. **动态回退**：搜索模式下 LLM 直接写 tool_key 时 `resolveRestCallback()` 可执行
7. **大输出**：超过 50K 字符走 `ToolResultStorage` 落盘
8. **Plan Agent**：不可使用 Rest 桥工具
9. **策展**：几千 RestOperation 仅 ~10%～15% 发布为 RestTool
10. **Skill bypass**：`requires_rest` 声明的 tool_key 可跳过搜索直接可见

---

## 13. 参考文档

| 文档 | 路径 |
|------|------|
| MCP 设计 | `docs/设计方案/MCP设计.md` |
| CLI 工具设计 | `docs/设计方案/CLI工具.md` |
| 工具架构 | `docs/设计方案/工具设计.md` |
| ToolResolver 实现 | `chat/core/ToolResolver.java` |
| MCP 搜索参考 | `tools/mcp/McpSearchTool.java` |
| agentcc Tool 模型 | `agentcc/docs/项目架构与AI资产管理文档.md` §4.3 |

---

*文档维护：RestTool 各 Phase 启动/完成时更新 §6 状态与 §11 文件清单。*
