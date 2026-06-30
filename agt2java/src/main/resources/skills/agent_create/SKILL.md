---
name: agent_create
description: "创建新的数字空间智能体（agent）。在 dgspace/agents/{id}/ 下生成 .agent/agent.md 及资源骨架目录，并触发热加载使新智能体即时可见。仅 BuildAgent 可用。"
metadata:
  category: management
  priority: 5
  agents: [build]
---

# 创建智能体（agent_create）

## 何时使用

用户要求「创建一个新智能体 / 新 agent / 新增数字空间智能体 / 加一个 xxx 智能体」时使用本技能。

## 前置约束

- 仅 BuildAgent（fullAccess）可调用对应工具
- 新智能体 `agentId` 不得在保留名内：`build`、`plan`、`ask`、`explore`、`general`、`summary`、`compaction`、`title`
- 新智能体 `agentId` 不得与 `dgspace/agents/` 下已有目录重名
- `agentId` 命名规则：小写字母 / 数字 / 中划线，长度 1–32，禁用空格与路径分隔符

## 调用 agent_create 工具

必填参数：
- `agentId`：智能体目录名（如 `clin-review`）
- `displayName`：UI 显示名称（如「临床复核」）
- `description`：一句话描述
- `mode`：`primary`（主智能体，进全局下拉）/ `subagent`（子智能体）/ `coordinator`（群组主持，不进下拉）
- `prompt`：系统提示词（定义该智能体的职责与硬约束）

可选参数（缺省时由后端给保守默认）：
- `tools` / `mcp` / `skills` / `a2ui` / `rest` / `dbs` / `jobs`：各资源的 `allow` / `deny` / `ask` 策略列表
- `hidden`：是否在 UI 隐藏（默认 false）
- `maxDepth`：子智能体最大嵌套深度（null=无限制，0=不可再委派）

## 工具行为

`agent_create` 工具内部会：
1. 校验 `agentId` 合法性与重名（含保留名）
2. 在 `dgspace/agents/{agentId}/.agent/` 下用 staging 目录 + 原子 `Files.move` 写入 `agent.md`（YAML frontmatter + 正文）
3. 创建空骨架子目录：`skills/`、`a2ui/`、`rest/`、`dbs/`、`jobs/`、`mcp/`、`cli/`
4. 触发 `DgspaceService.reload()` → `RuntimeAssetsLoader.invalidateAll()` + `SkillService.invalidateCache()`，使新智能体即时注册可见

## 输出与后续

工具返回新智能体的目录绝对路径与注册结果。告知用户：切换到该智能体即可使用；如需挂载技能 / a2ui / job 等资源，可在该智能体会话内用 `bundle_resource` 工具创建（写入其自身 `.agent`）。

## 注意事项

- 不要直接用 `write` 工具手写 `agent.md`——必须走 `agent_create` 工具，由后端校验格式并原子提交
- `dgspace/agents/` 下用户可见智能体应使用 `mode: primary`；`subagent` 不会出现在会话下拉（内置 explore/general 才是 subagent）
- 若模型误传 `subagent`，后端会规范为 `primary`（`coordinator` 除外）
- `agent.md` 是 22KB 级复杂 YAML，字段繁多；工具会按传入参数生成合规 frontmatter，不要让 AI 自行拼装完整文件
- 创建失败时工具会回滚 staging 目录，不会留下半成品
