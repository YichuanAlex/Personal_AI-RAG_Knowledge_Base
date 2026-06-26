---
name: agentrt-create-agent
description: >-
  在 dgspace agents 仓创建可被 agt2java 扫描注册的 Agent 定义（agent.md + bundle 资源）。
  适用于新建智能体、扩展 skills/tools/mcp/a2ui/jobs、或用户提到 dgspace agent、数字空间智能体、agent 定义时。
---

# 创建 dgspace Agent

在 **dgspace agents 仓** 下创建目录，agt2java 启动时由 `AgentService` + `AgentSpaceScanner` 自动扫描注册。

## 何时使用

- 用户要「新建一个 Agent / 智能体」
- 要为业务场景搭建 coordinator + skills 组合
- 要扩展 MCP、A2UI 表单、定时 Job、CLI 工具包

## 创建流程（按序执行）

```
- [ ] 1. 选定 agentId（目录名，小写+连字符，避开保留名）
- [ ] 2. 创建 agents/{agentId}/.agent/agent.md（或 {agentId}.md）
- [ ] 3. 按需添加 bundle 子目录（skills / mcp / a2ui / tools / jobs / knowledge）
- [ ] 4. agent.md frontmatter 声明策略（tools/skills/mcp/a2ui allow/deny）
- [ ] 5. 编写正文 system prompt（角色、边界、路由规则）
- [ ] 6. 重启 agt2java，浏览器新建会话验收
```

## 目录结构

```
dgspace/agents/{agentId}/
├── .agent/
│   ├── agent.md              # 主配置（推荐）或 {agentId}.md / coordinator.md
│   ├── skills/               # 可选：业务 Skill
│   │   └── {skill-name}/
│   │       ├── SKILL.md
│   │       └── references/   # 可选：规则、schema、模板
│   ├── mcp/
│   │   └── mcp.yaml          # 可选：本 Agent 专用 MCP 连接
│   ├── a2ui/                 # 可选：前端交互表单 JSON
│   ├── tools/                # 可选：CLI 工具包（tool.yaml）
│   ├── jobs/                 # 可选：定时任务 *.job.yaml
│   └── knowledge/            # 可选：知识库文件
└── ...                       # 业务数据、脚本等（非 bundle，agent 工作区根）
```

**解析规则**（`AgentSpaceScanner`）：

| 优先级 | 配置文件路径 | 运行时注册名 |
|--------|-------------|-------------|
| 1 | `.agent/{agentId}.md` | 文件名（不含 .md） |
| 2 | `.agent/agent.md` | **目录名** `{agentId}` |
| 3 | `.agent/*.md`（按字母序首个） | 文件名 |
| 4 | `{agentId}.md`（根目录，旧式） | 文件名 |

推荐统一用 `.agent/agent.md`，注册名 = 目录名。

**Bundle 合并**：运行时按 `system → agent-{id} → doppel` 优先级合并 skills/tools/mcp/a2ui（`BundleRootResolver`）。

## agent.md 最小模板

```yaml
---
description: 一句话说明 Agent 职责
display_name: 展示名
mode: primary          # primary | coordinator
model: wxp-dashscope/glm-5.1
steps: 16
tools:
  allow: ["*"]
  deny: []
  ask: []
skills:
  allow: ["*"]         # 或显式列出 skill 目录名
  deny: []
  ask: []
mcp:
  allow: ["*"]         # MCP server 名，与 mcp.yaml 键名一致
  deny: []
  ask: []
a2ui:
  allow: ["*"]         # 表单文件名（不含 .json）
  deny: []
  ask: []
---

你是 {角色名}。写清：职责、边界、输出规范、何时路由到哪个 Skill。
```

### 常用 frontmatter 字段

| 字段 | 说明 |
|------|------|
| `name` | 覆盖注册名（可选；默认见上表） |
| `description` | 列表展示描述 |
| `display_name` | UI 展示名 |
| `mode` | `primary`（单体）或 `coordinator`（编排者，可用 relay_queue） |
| `hidden` | `true` 时不在选择器展示 |
| `model` | `provider/modelId` 格式 |
| `steps` | 最大循环步数 |
| `temperature` / `topP` | 采样参数 |
| `appearance.avatar_url` | 头像路径（相对 `.agent/`） |
| `rest` / `dbs` / `jobs` | REST、数据库、Job 策略（allow/deny/ask） |

策略语义：`allow` 白名单、`deny` 黑名单、`ask` 需用户确认；支持 `*` 通配。

**保留名**（不可注册）：`build`, `plan`, `ask`, `explore`, `general`, `summary`, `compaction`, `title`

完整字段见 [reference.md](reference.md)。

## 架构模式（选一种）

### A. 单体 Agent（primary）

一个 agent.md 承载全部逻辑；skills 按场景拆分。

- 参考：`dgspace/agents/npcx/`
- `skills.allow: ["*"]` 或列出具体 skill
- coordinator 逻辑写在 agent.md 正文

### B. Coordinator + Skills（编排型）

agent.md 只做路由/状态机/用户交互；业务在 skills 完成。

- 参考：`dgspace/agents/mdtms/`
- agent.md 写状态机、路由表、A2UI 边界
- 每个 Skill 独立 `SKILL.md`，声明自己的 MCP/工具白名单与执行管线

### C. 隐藏编排者（coordinator）

`mode: coordinator` + `hidden: true`；禁大部分工具，用 `relay_queue` 点将。

- 参考：`dgspace/agents/stkhds/`

## Bundle 子资源速查

### Skill（`.agent/skills/{name}/SKILL.md`）

```yaml
---
name: my-skill          # 必须与目录名一致
description: 触发场景与能力一句话
---
# 正文：目标、输入、工具白名单、执行步骤、输出格式
```

目录名 = `name` = agent.md `skills.allow` 中的标识。

### MCP（`.agent/mcp/mcp.yaml`）

```yaml
mcp:
  my-server:
    type: remote
    enabled: true
    url: http://host:port/mcp
    toolTimeoutMs: 30000
```

`agent.md` 的 `mcp.allow` 填 **server 键名**（如 `my-server`），不是工具名。

### A2UI（`.agent/a2ui/{formId}.json`）

JSON 定义交互表单；`catalogMeta.keywords` 供检索。`a2ui.allow` 用文件名（可不含 `.json`）。

### CLI 工具（`.agent/tools/{pkg}/tool.yaml`）

`apiVersion: agentrt.tool/v1`，声明 `expose.prefix` 与 `tools[]`。暴露为 `{prefix}{code}` 内置工具。

### Job（`.agent/jobs/{name}.job.yaml`）

```yaml
apiVersion: agentrt.io/job/v1
kind: JobDefinition
metadata:
  name: my-job
spec:
  handler: noop
  enabled: true
  trigger:
    type: fixed_delay
    interval: 30m
```

## dgspace 配置

默认路径：`agentrt.dgspace.repo-root` → `{repo}/agents/`（见 `agentrt-default.properties`）。

本地 profile 示例：`agentrt.dgspace.repo-root=/path/to/dgspace`

扫描前提：`agentrt.dgspace.repos.agents.enabled=true`。

## 验收

1. 重启 agt2java（`./devctl.sh restart agt2java` 或等效）
2. 浏览器 `http://127.0.0.1:3700`，**新建会话**，选择新 Agent
3. 验证：Agent 出现在列表、display_name 正确、Skill/MCP 按策略可用
4. 可选单测：`AgentSpaceScannerTest`、`AgentServiceDgSpaceScanTest` 模式

改 bundle 后若 Skill 内容未刷新，重启 Runtime。

## 常见错误

| 现象 | 原因 |
|------|------|
| Agent 未出现 | 目录无有效 `.md`；`agents.enabled=false`；用了保留名 |
| 注册名不对 | 用了 `agent.md` 却期望文件名作注册名 |
| Skill 找不到 | `skills.allow` 未包含；目录名与 SKILL.md `name` 不一致 |
| MCP 不可用 | `mcp.yaml` server 名与 `mcp.allow` 不一致；服务未启动 |
| 多个 Agent 都叫 agent | 多个目录都用 `agent.md`——注册名取目录名，应无冲突 |

## 参考

- 完整字段与示例：[reference.md](reference.md)
- 真实样例：`dgspace/agents/mdtms/`（编排型）、`npcx/`（单体+skills）、`emrqc/`（工具包+skills）
- 解析源码：`AgentFileParser.java`、`AgentSpaceScanner.java`、`BundleRootResolver.java`
- Skill 格式：`agt2java/src/main/java/com/winning/ihs/agentrt/core/skills/SKILL.md`
