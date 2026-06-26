# REST 资源设计方案

> 版本：v1 · 日期：2026-06-25 · 状态：现行  
> 适用范围：`dgspace/system/rest` 及 agent / avatar 层 `rest/` 覆盖；运行时由 `agt2java` 的 `rest.loader` / `tools.rest` 包消费。  
> 关联：[数字空间.md](./数字空间.md) · [工具发现.md](./工具发现.md) · [对接标准.md](./对接标准.md) · [权限设计.md](./权限设计.md)

---

## 1. 定位与目标

**REST 资源** 是数字空间 `system` Bundle 中的 **Akso / Winex 微服务 API Catalog**：从 Consul 注册的 Spring Boot 服务同步 Swagger，离线化为分区目录 + JSON catalog，供 LLM 通过联邦工具发现调用院内 REST 接口。

设计目标：

| 目标 | 说明 |
|------|------|
| 离线 Catalog | Git 管理分区与 operation 元数据，启动不依赖 Swagger 实时可用 |
| 渐进式披露 | 10 万级 operation 不全量注册；`tool_search` 检索 + `rest_help` 按需详情 |
| 分区可调用 | 直连 endpoint 或会话 gateway 前缀两种调用路径 |
| 与 MCP/CLI 并列 | 统一 `tool_search` 入口，族级 invoke/help/status 桥接 |

---

## 2. 在数字空间中的位置

```text
{repo_root}/dgspace/
└── system/
    └── rest/
        ├── partitions-index.yaml     # 全部分区索引（Consul 发现摘要）
        ├── sync-index.json         # Swagger 同步结果摘要
        ├── connectors.json         # UI 测试环境连接器（登录 URL、组织上下文）
        ├── winning-winex-outpatient-aaio/
        │   ├── partition.yaml      # 分区元数据
        │   ├── winning-winex-finance.catalog.json
        │   └── …
        └── …（31 个部署分区目录）
```

各作用域可覆盖：`agents/{id}/.agent/rest/`、`doppel/.../rest/`（合并规则同 [数字空间.md](./数字空间.md)）。

运行时根路径解析：`RestResourcePaths.restRoot()` → `{repo}/system/rest`。

---

## 3. 规模概览（当前 system 仓）

| 指标 | 数量 | 来源 |
|------|------|------|
| 部署分区（partition） | 31 | `partitions-index.yaml` / 目录数 |
| Swagger Catalog 文件 | 89 | `*.catalog.json` |
| Consul 服务名 | 277 | `partitions-index.yaml` |
| 索引 operation 估算 | ~101,006 | `finder/rest.yaml`（L2 检索词典） |
| winex-scripts 短语 | 2,013 | RestLexiconGenerator 生成 |

分区按 Winex 产品线划分，例如：

- `winning-winex-outpatient-aaio` — 门诊（费用、就诊、执行等 12 个 consul 服务）
- `winning-winex-ipt-pbc` — 住院核心
- `winning-winex-ipt-emr-pbc` — 住院 EMR
- `winning-winex-finance-inp-aaio` — 住院费用
- `winning-winex-person-basic-aaio` — 人员主数据
- `winning-winex-integration-pbc` — 集成/FHIR
- `winning-winex-pacs-aaio` — PACS 影像
- …

---

## 4. 目录与文件规范

### 4.1 `partitions-index.yaml`

全局分区清单，apiVersion `agentrt.rest-partitions/v1`：

```yaml
apiVersion: agentrt.rest-partitions/v1
consul:
  datacenter: dc1
  totalConsulServiceNames: 277
  totalDeployPartitions: 31
partitions:
  - code: winning-winex-outpatient-aaio
    regFrom: winning-winex-outpatient-aaio
    instanceSerials: [62, 173, …]
    consulServiceCount: 12
    configFile: rest/winning-winex-outpatient-aaio/partition.yaml
    enabled: false
    summary: ""
```

| 字段 | 说明 |
|------|------|
| `code` | 分区唯一标识，与目录名一致 |
| `regFrom` | Consul 注册来源（通常同 code） |
| `instanceSerials` | 关联实例序列号 |
| `consulServiceCount` | 该分区下微服务数量 |
| `enabled` | 分区级开关（catalog 加载与 callable 策略相关） |

### 4.2 `partition.yaml`（单分区）

apiVersion `agentrt.rest-partition/v1`，示例：

```yaml
apiVersion: agentrt.rest-partition/v1
code: winning-winex-outpatient-aaio
regFrom: winning-winex-outpatient-aaio
instanceSerials: [62, 173, 1015278, 1042004, 1044457]
gatewayPrefix: "/outpat-finance"
gatewayPrefixes:
  - /outpat-finance
  - /outpatient-mdm-api/outpat-finance
  - /outpat-encounter
  - …
swaggerPath: /v2/api-docs
summary: ""
enabled: false
consulServices:
  - winning-amts-finance-account
  - winning-winex-outpatient-aaio
  - …
```

| 字段 | 说明 |
|------|------|
| `gatewayPrefix` / `gatewayPrefixes` | 经统一网关调用时的 URL 前缀；会话登录后可拼接 `loginUrl + prefix + path` |
| `endpoint` | 可选直连 host:port（`RestEndpoint`）；与 gateway 二选一或并存 |
| `consulServices` | 同步 Swagger 时的 Consul 服务名列表 |
| `swaggerPath` | 默认 `/v2/api-docs` |
| `enabled` | 分区是否启用（当前仓内多为 `false`，仍可通过 gateway 在会话中 callable） |

**可调用判定**（`RestPartition`）：

- `hasEndpoint()` — 有有效直连 endpoint。
- `isCallableInSession()` — 有 gatewayPrefix，会话 REST 鉴权通过后可用。

### 4.3 `*.catalog.json`（Swagger 离线化）

每个 Consul 服务（或 swagger group）一个 catalog 文件，由 `RestSwaggerCatalogSync` 从 `/v2/api-docs` 拉取并裁剪。

```json
{
  "catalogVersion": 2,
  "swagger": "2.0",
  "pathCount": 97,
  "operationCount": 97,
  "tags": [ { "name": "账户", "description": "…" } ],
  "operations": [
    {
      "path": "/api/v1/amts_finance_account/account/query/by_biz_role_id",
      "method": "POST",
      "operationId": "3120-0002-01",
      "summary": "3120-0002-01:账户信息查询",
      "tags": ["账户"],
      "parameters": [ … ],
      "requestBody": { … },
      "canonicalKey": "…"
    }
  ]
}
```

加载逻辑：`RestCatalogLoader.loadCatalogFile()` → `RestOperation` 列表；`tool_key` 格式：

```text
{partitionCode}__{group}__{operationId}
```

其中 `group` = 文件名去掉 `.catalog.json`（如 `winning-winex-finance`）。

### 4.4 `connectors.json`

UI 与 REST 鉴权用的测试环境连接器，apiVersion `agentrt.rest-connectors/v1`：

```json
{
  "apiVersion": "agentrt.rest-connectors/v1",
  "connectors": [
    {
      "id": "hubin-105",
      "name": "湖滨测试 105",
      "loginUrl": "http://172.16.7.105",
      "username": "…",
      "currentOrgId": "993798",
      "hospitalSoid": "991827",
      "hospitalAreaId": "993798"
    }
  ]
}
```

消费方：`RestConnectorCatalog`（前台连接器下拉 + 自动登录上下文）。

### 4.5 `sync-index.json`

Swagger 同步任务结果摘要（apiVersion `agentrt.rest-swagger-sync/v1`）：各分区 `status`、`groups`、`catalogCount`、`errors`，便于 CI 与运维核对。

### 4.6 L2 检索词典 `finder/rest.yaml`

由 `RestLexiconGenerator` 从 `dgspace/system/rest` + `winex-scripts` 自动生成，供 `tool_search(family=rest)` 的中文短语 → operation  token 映射：

```yaml
domain: rest
version: 2
generatedOperations: 101006
phraseCount: 2013
phrases:
  "查询业务单元": "business_unit app_clinical_mdm inpatient …"
```

重新生成：

```bash
mvn exec:java -Dexec.mainClass=...RestLexiconGenerator \
  -Dexec.args="../dgspace/system/rest src/main/resources/finder/rest.yaml"
```

---

## 5. 运行时架构

### 5.1 加载链路

```text
启动 @PostConstruct
    RestToolService.reload()
        → RestPartitionLoader.loadAll() 读各 partition.yaml
        → RestAssetsLoader（Bundle 扫描 rest/ 目录）

按需 / 后台预热
    RestCatalogLoader.loadPartitionFromPath()
        → 解析 *.catalog.json → RestOperation
        → operationByKey、searchIndexByPartition

联邦搜索
    tool_search(query, family=rest)
        → RestPartitionSearchIndex + finder/rest.yaml 短语
        → 返回 tool_key 列表

调用
    rest_call(tool_key, arguments)
        → 参数按 Swagger location 分流：path / query / header / body
        → HTTP 经 endpoint 或 session gateway
```

核心类：

| 类 | 职责 |
|----|------|
| `RestToolService` | 分区与 operation 运行时、搜索、HTTP 调用 |
| `RestAssetsLoader` | Bundle `rest/` 扫描 → `RestSlice` |
| `RestCatalogLoader` | catalog.json → `RestOperation` |
| `RestPartitionLoader` | partition.yaml → `RestPartition` |
| `RestConnectorCatalog` | connectors.json → UI 配置 |
| `RestCatalogSyncService` | Consul → Swagger → catalog 同步 |

### 5.2 工具体系

联邦发现以 **`tool_search` 为唯一 LLM 可见搜索入口**（已移除独立 `rest_search`）。REST 族桥接工具：

| 工具 | 职责 | 典型时机 |
|------|------|----------|
| `tool_search` | 跨 REST/MCP/CLI 联邦检索，返回 `tool_key` | 不确定调哪个 API |
| `rest_status` | 分区数、可调用 endpoint、索引 operation 数、搜索模式 | 问「有哪些微服务/API」 |
| `rest_help` | 按 `tool_key` 返回 method、path、参数提示、exampleArguments | `tool_search` 之后、调用之前 |
| `rest_call` | 执行 HTTP REST，`arguments` 为 JSON | 参数已明确 |

**推荐工作流**（与 [工具发现.md](./工具发现.md) §2.3 一致）：

```text
tool_search(query="查询科室", family=rest)
    → rest_help(tool_key="gateway-winex-base__…__…")
    → rest_call(tool_key=…, arguments={…})
```

**搜索模式阈值**：当索引 operation 数 ≥ `agentrt.rest.search-threshold`（默认 20）时进入 search 模式，不全量暴露 `@Tool` 回调。

### 5.3 鉴权与会话网关

配置前缀 `agentrt.rest.auth.*`：

| 配置 | 说明 |
|------|------|
| `auth.enabled` | REST 鉴权总开关 |
| `auth.ingress.*` | 从浏览器 Cookie/Header 透传 `access_token`、`X-Winex-User-Code` 等 |
| `auth.auto-login` | 是否用 connector 凭证自动登录 |
| `default-headers.w-flow` / `x-debug` | 默认 Winex 流程头 |

会话内 callable 分区：`SessionRestAuthGate` + gatewayPrefix + loginUrl。

**重要约束**（`rest_call` prompt）：科室/医生等主数据查询应优先使用 **gateway-winex-base** 分区 `tool_key`，避免直连内网 IP 分区。

### 5.4 Swagger 同步

| 配置 | 默认 | 说明 |
|------|------|------|
| `agentrt.rest.sync.enabled` | false | 是否启用定时同步 |
| `agentrt.rest.sync.on-startup` | false | 启动时同步 |
| `agentrt.rest.sync.discover-partitions` | true | 从 Consul 发现新分区 |
| `agentrt.rest.sync.interval-minutes` | 360 | 同步间隔 |
| `agentrt.rest.consul.host/port` | 127.0.0.1:8500 | Consul 地址 |
| `agentrt.rest.sync.use-forward` | false | 经 ssh 隧道转发同步 |

实现：`RestSwaggerCatalogSync` → 写入 `dgspace/system/rest/{partition}/*.catalog.json` 并更新 `sync-index.json`。

### 5.5 熔断与超时

| 配置 | 默认 | 说明 |
|------|------|------|
| `call-timeout-ms` | 30000 | 单次 HTTP 超时 |
| `circuit-breaker-threshold` | 3 | 连续失败次数 |
| `circuit-breaker-cooldown-ms` | 60000 | 熔断冷却 |

---

## 6. 配置总览

`agentrt-default.properties` 节选：

```properties
agentrt.rest.enabled=false
agentrt.rest.search-threshold=20
agentrt.rest.call-timeout-ms=30000
agentrt.rest.max-partitions-in-prompt=30
agentrt.rest.consul.enabled=true
agentrt.rest.consul.host=127.0.0.1
agentrt.rest.consul.port=8500
agentrt.rest.consul.datacenter=winex-dc1
agentrt.rest.sync.enabled=false
agentrt.rest.auth.enabled=false
```

启用 REST 能力：设置 `agentrt.rest.enabled=true`，并确保 `dgspace/system/rest` 目录存在且分区 catalog 已同步。

---

## 7. 权限与 Policy

Agent / manifest / seat.yaml 中：

```yaml
rest:
  allow: ["*"]           # 或按 partition / tool_key 前缀白名单
  deny: []
  ask: []
```

运行时校验：`AgentResourceAllow.isCallableTool(agent, tool_key)` 在 `rest_call` 前拦截。

Policy 字段与 skills、mcp、dbs 并列（见 [数字空间.md](./数字空间.md) §6）。

---

## 8. 与 DB / MCP 的协作

| 场景 | REST | DB |
|------|------|-----|
| 查科室/医生 | `tool_search` → `rest_call`（主数据 API） | 一般不直接查表 |
| 统计报表 | 优先业务 REST | `db_schema` → `db_query` |
| 写操作 | `rest_call` POST/PUT | **不支持**（db_query 只读） |

语义重叠时（如「查患者」），联邦 `tool_search` 会同时召回 REST 与 MCP 结果；模型需根据 `tool_key` 前缀选择族别。

---

## 9. 维护指南

### 9.1 新增 / 更新 API Catalog

1. 确保 Consul 可发现目标 `consulServices`。
2. 运行 Swagger 同步（或 CI 任务）生成分区目录与 `*.catalog.json`。
3. 更新 `partitions-index.yaml`（若为新分区）。
4. 重新生成 `finder/rest.yaml` 短语词典。
5. 重启 agt2java 或触发 `RestToolService.reload()`；用 `rest_status` 核对 operation 数。

### 9.2 新增测试环境

在 `connectors.json` 增加 connector；前台选择后写入会话 REST 上下文。

### 9.3 Agent 层裁剪

在 `agents/{id}/.agent/rest/` 放置精简 `partition.yaml` + catalog，或通过 policy `rest.allow` 限制可调分区。

---

## 10. 关键代码索引

| 模块 | 路径 |
|------|------|
| 路径解析 | `rest/loader/RestResourcePaths.java` |
| 分区模型 | `rest/model/RestPartition.java` |
| 运行时服务 | `rest/loader/RestToolService.java` |
| Bundle 扫描 | `asset/bundle/RestAssetsLoader.java` |
| 同步 | `rest/sync/RestSwaggerCatalogSync.java` |
| 桥接工具 | `tools/rest/RestStatusTool` / `RestHelpTool` / `RestCallBridgeTool` |
| 联邦搜索 | `tools/srch/ToolSearchTool.java` |
| Prompt | `chat/prompt/RestPromptBuilder.java` |
| 连接器 | `rest/loader/RestConnectorCatalog.java` |

---

## 11. 文档索引

| 文档 | 说明 |
|------|------|
| **本文 · Rest.md** | REST Catalog 目录、格式与运行时 |
| [工具发现.md](./工具发现.md) | 联邦 tool_search 与三族桥接 |
| [数字空间.md](./数字空间.md) | Bundle / rest 扫描管线 |
| [对接标准.md](./对接标准.md) | Bundle 资源类型约定 |
