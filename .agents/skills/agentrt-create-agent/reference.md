# Agent 创建参考

## agent.md frontmatter 完整参考

解析器：`agt2java/.../asset/agent/AgentFileParser.java`

### 身份与展示

| 字段 | 类型 | 说明 |
|------|------|------|
| `name` | string | 运行时注册名；省略时由配置文件路径推断 |
| `description` | string | 描述；缺省为 `{name} agent` |
| `display_name` | string | UI 展示名 |
| `mode` | string | `primary`（默认）或 `coordinator` |
| `hidden` | boolean | 隐藏于 Agent 选择器 |
| `variant` | string | 变体标识 |
| `color` | string | UI 颜色 |

### 模型参数

| 字段 | 类型 | 说明 |
|------|------|------|
| `model` | string | `providerID/modelID`，如 `wxp-dashscope/glm-5.1` |
| `steps` | int | 主循环最大步数 |
| `temperature` | number | 温度 |
| `topP` | number | Top-p 采样 |

### 资源策略（结构相同）

以下段均支持 `allow` / `deny` / `ask` 列表，支持 `*` 通配：

- `tools` — 内置工具（read、grep、skill、mcp_call、relay_queue 等）
- `skills` — Skill 目录名
- `mcp` — MCP server 名（`mcp.yaml` 顶层键）
- `a2ui` — A2UI 表单 id（JSON 文件名）
- `rest` — REST catalog 分区
- `dbs` — 数据库 scope
- `jobs` — Job 定义名

`ask` 列表中的资源调用前需用户确认。

### 外观

```yaml
appearance:
  avatar_url: .agent/person/avatar.svg   # 或 avatarUrl
```

路径相对于 agent 的 `.agent/` 目录。

### 正文（prompt body）

`---` frontmatter 之后的 Markdown 全部作为 system prompt 注入。

建议结构：

1. **角色定位** — 一句话 + 不做什么
2. **输出规范** — 语言、格式、静默原则
3. **核心边界** — 工具/MCP/写入限制
4. **路由规则** — 何时加载哪个 Skill（编排型必备）
5. **状态机** — 有生命周期时写转换矩阵（可选）

---

## 配置文件命名决策树

```
agents/{agentId}/
  .agent/{agentId}.md     → 注册名 = {agentId}（若文件名与目录名相同）
  .agent/coordinator.md   → 注册名 = coordinator
  .agent/agent.md         → 注册名 = {agentId}（目录名）✅ 推荐
  .agent/other.md         → 注册名 = other（仅一个 md 时）
  {agentId}.md（根）       → 旧式 fallback
```

同一目录只应有一个有效主配置。

---

## Skill 规范摘要

解析器：`SkillFileParser.java`；格式标准：`core/skills/SKILL.md`

### 必须

- 路径：`.agent/skills/{skill-name}/SKILL.md`
- frontmatter `name` **必须等于** 目录名 `{skill-name}`
- `description` 必填（用于 Skill 搜索）

### 可选 metadata（放在 `metadata:` 下）

| 字段 | 用途 |
|------|------|
| `trigger` | Slash 命令，如 `/mdt` |
| `tags` | 搜索标签 |
| `priority` | 搜索权重（越小越高） |
| `requires_mcp` | 建议 MCP server 列表 |
| `requires_skill` | 建议前置 Skill |
| `hidden` | 不出现在 available_skills |
| `agents` | 限定可用 Agent 名；空=全部 |

### Skill 正文建议

- **目标** — 单次调用的产出
- **输入** — 必需/可选上下文
- **工具白名单** — 允许调用的 MCP/工具
- **执行管线** — 分步流程
- **输出格式** — 成功/阻断模板
- **边界** — 不写什么状态、不调什么接口

---

## MCP 配置

### 方式一：`.agent/mcp/mcp.yaml`（Agent 专用）

```yaml
mcp:
  server-id:
    type: remote          # local | remote
    enabled: true
    url: http://host:port/mcp
    timeout: 30000
    toolTimeoutMs: 60000
    environment:          # 可选：凭据/配置
      KEY: value
```

### 方式二：`.agent/mcp/{server-id}/connection.yaml`

与 `mcp.yaml` 单条目等效，适合多文件管理。

### agent.md 关联

```yaml
mcp:
  allow: ["server-id"]
  deny: []
  ask: []
```

- `allow: ["*"]` — 允许所有已注册 MCP
- server 名与 `mcp.yaml` 键名一致
- 系统级 MCP 在 `dgspace/system/mcp/mcp.yaml`，Agent 级覆盖/补充

---

## A2UI 表单

路径：`.agent/a2ui/{formId}.json`

最小结构：

```json
{
  "surfaceId": "my_surface",
  "catalogMeta": {
    "description": "表单用途",
    "keywords": ["关键词1", "关键词2"],
    "stage": "optional-stage",
    "mode": "blocking"
  },
  "components": [ ... ]
}
```

agent.md 策略：

```yaml
a2ui:
  allow: ["my_surface", "1.资格审核单"]
  deny: []
```

调用：`get_a2ui_template_info` → `await_surface(surfaceId, formId, data)`。

---

## CLI 工具包

路径：`.agent/tools/{package}/tool.yaml`

```yaml
apiVersion: agentrt.tool/v1
kind: cli-package
package: mypkg
display_name: 我的工具包
expose:
  prefix: mypkg_
tools:
  - code: do_thing
    display_name: 做某事
    permission: R
    input_schema:
      type: object
      properties:
        input: { type: string }
```

运行时工具名：`{prefix}{code}` → `mypkg_do_thing`。

参考：`dgspace/agents/emrqc/.agent/tools/emrqc/tool.yaml`

---

## Job 定义

路径：`.agent/jobs/{name}.job.yaml`

```yaml
apiVersion: agentrt.io/job/v1
kind: JobDefinition
metadata:
  name: heartbeat-check
  displayName: 心跳检测
  description: 定期空跑验证调度链路
spec:
  handler: noop              # 或业务 handler
  enabled: true
  trigger:
    type: fixed_delay        # cron | fixed_delay
    interval: 30m
  route:
    strategy: any
    timeoutSeconds: 120
    maxRetries: 0
  misfireStrategy: IGNORE
  blockStrategy: SERIAL
```

agent.md 可用 `jobs.allow/deny` 限制可触发的 Job。

---

## 三种参考 Agent 对比

| 维度 | mdtms | npcx | stkhds |
|------|-------|------|--------|
| 模式 | coordinator 路由 | primary 研究 | hidden coordinator |
| Skills | 5 个业务 Skill | 6+ 金融 Skill | deny 全部 |
| MCP | mdt-clinical | tdx + tushare | 无 |
| A2UI | 11 个表单 | 全开 | 全禁 |
| 特点 | 状态机 + Skill 隔离 | 数据驱动研判 | relay_queue 多席 |

---

## 工作区与记忆

扫描注册时自动设置：

- `options.workspace_root` → `agents/{agentId}/` 绝对路径
- `options.dgspace_agent_id` → `{agentId}`

Agent 的文件读写默认在此目录；bundle 资源在 `.agent/` 下只读加载。

---

## 开发检查清单

### 结构

- [ ] `agents/{agentId}/.agent/agent.md` 存在
- [ ] agentId 不在保留名列表
- [ ] 目录名与期望注册名一致（使用 agent.md 时）

### 策略一致性

- [ ] `skills.allow` 列出的名称与 skills 目录名一致
- [ ] `mcp.allow` 与 `mcp.yaml` server 键一致
- [ ] `a2ui.allow` 与 JSON 文件对应
- [ ] `tools.deny` 禁用了不需要的高风险工具（bash、write 等）

### Skill 质量

- [ ] 每个 SKILL.md 的 `name` = 目录名
- [ ] description 含触发词
- [ ] 正文有明确边界与输出格式

### 运行验证

- [ ] `agentrt.dgspace.repo-root` 指向正确 dgspace
- [ ] 重启后 `listAgents` 含新 Agent
- [ ] 浏览器新建会话端到端测试
