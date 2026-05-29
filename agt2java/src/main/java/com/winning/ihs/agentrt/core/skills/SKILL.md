---
name: SKILL.md-format-standard
description: SKILL.md 文件格式标准参考文档 — 定义 YAML frontmatter 顶层字段与 metadata 扩展字段的完整规范
metadata:
  category: reference
  trigger: /skill-ref
  tags:
    - standard
    - format
    - frontmatter
    - metadata
    - reference
  priority: 1
  model: null
  model_fallback: null
  model_capability: []
  requires_mcp: []
  requires_skill: []
  system_prompt: "本文件是格式参考文档，仅供开发者查阅，不提供运行时技能功能。"
  hidden: true
  agents: []
  version: "1.0"
---

## 本文档 metadata 字段用途

以下是本文档 frontmatter 中 metadata 的 13 个扩展字段及其用途说明：

- **category** — 技能分类标签。此处设为 `reference` 表示本文档属于参考类资料，不参与业务执行。Loader 通过 `fmtByCategory` 按分类分组展示，搜索时按分类加权评分。
- **trigger** — Slash 命令别名。注册到 `SlashSkillRegistry` 后，用户可在对话中输入 `/skill-ref` 直接加载本文档，无需通过 SkillTool 搜索。
- **tags** — 标签列表。供 `SkillSearchTool` 做语义搜索时参考，标签匹配时评分权重为 2.5。本文档标签覆盖 `standard`、`format`、`frontmatter`、`metadata`、`reference`，确保格式相关的搜索能找到本文档。
- **priority** — 搜索优先级（1~100，越小越高）。此处设为 `1`（最高），确保开发者在搜索格式相关的技能时本文档排在最前面。
- **model** — 推荐模型 ID，如 `claude-sonnet`。`null` 表示不限模型。Phase 1 仅做提示注入，Phase 2 将实现运行时模型切换。
- **model_fallback** — 备选模型 ID。当 `model` 指定的模型不可用时降级使用。降级链：`model → model_fallback → 当前模型 + 警告`。任何情况都不阻塞执行。
- **model_capability** — 模型能力要求列表，如 `["code", "vision", "long-context"]`。供 LLM 判断当前模型是否满足技能需求，不强制校验。
- **requires_mcp** — 建议可用的 MCP 服务列表（可选增强提示，非入口门槛）。声明后在调用 SkillTool 时可获得 MCP 可用性状态（available/missing），帮助 LLM 判断是否需要启用相关 MCP 服务。
- **requires_skill** — 建议前置加载的技能列表（可选增强提示，非入口门槛）。声明后 LLM 可获得依赖技能的可用性提示（含 description），帮助判断是否需要先加载其他技能。
- **system_prompt** — 技能专属的系统提示片段。当此技能对当前代理可见时自动注入到 LLM 系统提示中（始终生效）。与正文 `content`（SkillTool 调用时注入，按需）的区别：`system_prompt` 在系统提示构建阶段即注入。本文档的 `system_prompt` 提示 LLM 本文档仅做格式参考，不提供运行时功能。
- **hidden** — 是否在系统提示中隐藏此技能。设为 `true` 后不会出现在 `<available_skills>` 输出中，但仍可通过 SkillTool 精确名称加载。格式参考文档不需要 LLM 自动发现，故隐藏。
- **agents** — 允许使用此技能的代理名称列表。空列表表示所有代理可用。用于 `SkillFmt.filterByAgent()` 过滤。
- **version** — 技能版本号，仅做标识，不影响运行时行为。必须加引号写成 `"1.0"` 避免 YAML 将 `1.0` 解析为浮点数。

# SKILL.md 文件格式标准

本文件是 AgentRT 项目中 SKILL.md 的格式参考标准，供技能开发者编写 SKILL.md 时使用。
自身 metadata 展示了全部 13 个扩展字段的声明格式（含 null/空列表/布尔值/多行字符串的 YAML 写法）。

## 一、基本结构

SKILL.md 由两部分组成：

1. **YAML frontmatter** — `---` 包围的元数据块
2. **正文内容** — Markdown 格式的技能指令正文

frontmatter 与正文之间不可有额外空行或分隔符。

最小结构示例：

```yaml
---
name: my-skill
description: 简短描述技能用途
---

技能正文内容...
```

## 二、顶层字段（agentskills.io 标准）

顶层字段遵循 agentskills.io 官方规范，只有 **name** 和 **description**：

- **name** (string, 必须) — 技能唯一标识，必须与所在目录名一致
- **description** (string, 必须) — 一句话描述技能用途，用于 LLM 搜索和展示

## 三、metadata 扩展字段（AgentRT 自定义）

所有自定义扩展字段统一放在 `metadata` 键内，**不要**放在顶层。

完整 metadata 字段清单（共 13 个），按功能分组：

### 3.1 分类与触发

- **category** (string, 默认 null)
  技能分类标签，如 `clinical`、`devops`、`reference`。无分类时归入 `uncategorized`。
  YAML 写法：`category: clinical` 或 `category: null`

- **trigger** (string, 默认 null)
  Slash 命令触发别名，如 `/mdt`。注册到 SlashSkillRegistry 后用户可通过 `/mdt` 直接调用。
  若与已有 trigger 冲突，解析时会产生 warn 日志。
  YAML 写法：`trigger: /mdt` 或 `trigger: null`

- **tags** (list[string], 默认 [])
  技能标签列表，用于 SkillSearchTool 语义搜索评分（权重 2.5）。
  YAML 写法：`tags: [clinical, mdt]` 或多行列表格式

- **priority** (int, 默认 10)
  优先级 1~100，数值越小优先级越高。影响搜索评分加权。
  常用值：1=关键、5=高、10=中、50=低、100=最低。
  YAML 写法：`priority: 5`

### 3.2 模型路由

- **model** (string, 默认 null)
  推荐使用的模型 ID，如 `claude-sonnet`、`deepseek-chat`。null 表示不限模型。
  Phase 1 仅做提示注入（XML `<model_hint>`），Phase 2 将实现运行时模型切换。
  YAML 写法：`model: claude-sonnet` 或 `model: null`

- **model_fallback** (string, 默认 null)
  模型不可用时的备选模型 ID。降级链：`model → model_fallback → 当前模型 + 警告`。
  任何情况都不阻塞执行。
  YAML 写法：`model_fallback: deepseek-chat` 或 `model_fallback: null`

- **model_capability** (list[string], 默认 [])
  模型能力要求列表，如 `["code", "vision", "long-context"]`。
  供 LLM 判断当前模型是否满足技能需求，不强制校验。
  YAML 写法：`model_capability: [code, vision]` 或多行列表格式

### 3.3 依赖声明

- **requires_mcp** (list[string], 默认 [])
  建议可用的 MCP 服务列表，如 `["chrome-devtools", "searxng"]`。
  **重要：这是可选增强提示，不是入口门槛。** 不声明时 LLM 自由调用 MCP 工具，
  声明后 LLM 在调用 SkillTool 时可获得 MCP 可用性状态信息（available/missing）。
  YAML 写法：`requires_mcp: [chrome-devtools, searxng]`

- **requires_skill** (list[string], 默认 [])
  建议前置加载的技能列表，如 `["agentrt-devctl", "agentrt-verify"]`。
  **重要：这是可选增强提示，不是入口门槛。** 不声明时 LLM 自行判断是否需要前置技能，
  声明后 LLM 在调用 SkillTool 时可获得依赖技能的可用性提示（含 description）。
  YAML 写法：`requires_skill: [agentrt-devctl]`

### 3.4 系统提示注入

- **system_prompt** (string, 默认 null)
  技能专属的系统提示片段，当此技能对当前代理可见时，自动注入到 LLM 系统提示中。
  适用于需要"始终生效"的指令性内容，如安全约束、格式规范、行为偏好等。
  与技能 `content`（正文）的区别：`content` 仅在 SkillTool 调用时注入（按需），`system_prompt` 在系统提示构建时即注入（始终）。
  **重要：这是可选字段。** 不声明时系统提示不包含任何技能专属片段，LLM 仅看到 fmtVerbose() 中的 name/description 等元数据。
  YAML 写法：`system_prompt: "始终使用 JSON 格式输出"` 或多行块格式：
  ```yaml
  system_prompt: |
    临床技能安全约束：
    1. 不得猜测患者诊断结果
    2. 所有用药建议必须注明来源
    3. 涉及患者隐私时必须提醒脱敏处理
  ```

### 3.5 可见性与授权

- **hidden** (bool, 默认 false)
  是否在系统提示中隐藏此技能。隐藏后不会出现在 `<available_skills>` 输出中，
  但仍可通过 SkillTool 精确名称加载。适用于内部工具或调试技能。
  YAML 写法：`hidden: true` 或 `hidden: false`

- **agents** (list[string], 默认 [])
  允许使用此技能的代理名称列表。空列表表示所有代理可用。
  用于 SkillFmt.filterByAgent() 过滤。
  YAML 写法：`agents: [MDT-Agent, clinical-agent]` 或 `agents: []`

- **version** (string, 默认 null)
  技能版本号，如 `"1.0"`、`"2.1-beta"`。当前仅做标识，不影响运行时行为。
  YAML 写法注意：数字型版本号必须加引号避免 YAML 自动类型转换，如 `version: "1.0"`（不是 `version: 1.0`）

## 四、降级兼容策略

SkillFileParser 解析 metadata 的三种情况：

1. **metadata 键存在且值是 Map** → 从 metadata 内提取全部 13 个扩展字段
2. **metadata 键不存在** → 从顶层降级读取 `hidden`、`agents`、`category`（其余用默认值）
3. **metadata 存在时** → 顶层 `hidden`/`agents`/`category` **不读取**（metadata 内优先）

降级格式示例（旧写法，仍然可解析）：

```yaml
---
name: legacy-skill
description: 旧格式技能，metadata 放在顶层
category: clinical
hidden: false
agents:
  - MDT-Agent
---

正文内容...
```

此格式只会解析 category/hidden/agents，其余 10 个字段使用默认值。
**推荐新写法：全部扩展字段放在 metadata 内。**

## 五、完整示例

### 5.1 简单格式（当前项目常用）

适用于大多数技能，只需 name + description：

```yaml
---
name: agentrt-devctl
description: 启停 AgentRT 服务、查端口、看日志
---

# agentrt-devctl

## 使用方式

执行以下命令管理 AgentRT 服务...
```

### 5.2 带分类与触动的中等格式

适用于需要 slash 命令和分类的技能：

```yaml
---
name: mdt-admission
description: MDT 多学科会诊入院评估技能
metadata:
  category: clinical
  trigger: /mdt
  tags:
    - clinical
    - mdt
    - admission
  priority: 5
  agents:
    - MDT-Agent
    - clinical-agent
---

# MDT 入院评估

## 会诊流程

1. 读取患者基本信息...
```

### 5.3 完整格式（全部 metadata 字段）

适用于需要模型路由、依赖声明、系统提示注入等高级特性的技能：

```yaml
---
name: clinical-report-gen
description: 临床报告生成技能，需要 Vision 模型能力与 Chrome 浏览器
metadata:
  category: clinical
  trigger: /report
  tags:
    - clinical
    - report
    - pdf
  priority: 3
  model: claude-sonnet
  model_fallback: deepseek-chat
  model_capability:
    - code
    - vision
  requires_mcp:
    - chrome-devtools
    - searxng
  requires_skill:
    - agentrt-devctl
  system_prompt: |
    临床报告安全约束：
    1. 所有诊断建议必须注明依据来源
    2. 涉及患者隐私信息时提醒脱敏处理
    3. 不得在报告中猜测未经检查确认的症状
  hidden: false
  agents:
    - clinical-agent
    - report-agent
  version: "1.0"
---

# 临床报告生成

## 步骤

1. 使用 chrome-devtools 抓取报告模板...
2. 调用 agentrt-devctl 确认服务状态...
```

### 5.4 最小声明格式（仅声明有空值的字段）

展示 null/空列表/布尔默认值在 YAML 中的写法（即本文件自身的 metadata）：

```yaml
---
name: minimal-metadata-demo
description: 展示全部字段默认值声明的写法
metadata:
  category: null
  trigger: null
  tags: []
  priority: 10
  model: null
  model_fallback: null
  model_capability: []
  requires_mcp: []
  requires_skill: []
  system_prompt: null
  hidden: false
  agents: []
  version: null
---

正文内容...
```

实际编写时，**只声明需要非默认值的字段**，默认值字段可省略不写。
省略的字段由 SkillMetadata.Builder 自动填充默认值。

## 六、命名约束

- `name` 必须与 SKILL.md 所在目录名一致（如 `agentrt-devctl/SKILL.md` → name 为 `agentrt-devctl`）
- `name` 使用小写字母、数字、连字符（`-`），不使用下划线或空格
- 若 name 与目录名不一致，解析器抛出 `NameMismatchError`

## 七、字段 YAML 键名映射

metadata 内 YAML 键名与 Java SkillMetadata 字段名的对应关系。
下划线键名（YAML 惯例）→ 驼峰字段名（Java 惯例），其余一致：

- `category` → `category`
- `trigger` → `trigger`
- `tags` → `tags`
- `priority` → `priority`
- `model` → `model`
- `model_fallback` → `modelFallback`（YAML 下划线，Java 驼峰）
- `model_capability` → `modelCapability`（YAML 下划线，Java 驼峰）
- `requires_mcp` → `requiresMcp`（YAML 下划线，Java 驼峰）
- `requires_skill` → `requiresSkill`（YAML 下划线，Java 驼峰）
- `system_prompt` → `systemPrompt`（YAML 下划线，Java 驼峰）
- `hidden` → `hidden`
- `agents` → `agents`
- `version` → `version`

有下划线转换的 5 个键：`model_fallback`、`model_capability`、`requires_mcp`、`requires_skill`、`system_prompt`。
其余 8 个键 YAML 与 Java 命名完全一致。

## 八、YAML 类型注意事项

- **version** 必须加引号写成字符串 `"1.0"`，否则 YAML 会将 `1.0` 解析为浮点数 1.0（等效于整数 1），丢失 `.0`
- **hidden** 是布尔值，写 `true`/`false`，不要写 `"true"`/`"false"`（加引号变成字符串）
- **priority** 是整数，写 `priority: 5`，不要加引号
- **列表字段** 空值写 `[]`，有值用多行列表或行内 `[a, b]` 格式
- **字符串字段** 空值写 `null`，有值直接写或加引号（含特殊字符时必须加引号）

## 九、运行时消费方现状

| 字段 | 解析 | 运行时消费 | 说明 |
|------|------|------------|------|
| category | 已解析 | fmtByCategory 分组、搜索评分 bonus | 完整消费 |
| trigger | 已解析 | SlashSkillRegistry 命令注册 | 缺冲突检测测试 |
| tags | 已解析 | SkillSearchTool 搜索评分（权重 2.5） | 完整消费 |
| priority | 已解析 | SkillSearchTool 评分加权 | 完整消费 |
| model | 已解析 | **仅声明，未消费** | Phase 1 规划：提示注入 |
| model_fallback | 已解析 | **仅声明，未消费** | Phase 1 规划：提示注入 |
| model_capability | 已解析 | **仅声明，未消费** | Phase 1 规划：提示注入 |
| requires_mcp | 已解析 | **仅声明，未消费** | Phase B 规划：依赖声明注入 |
| requires_skill | 已解析 | **仅声明，未消费** | Phase B 规划：依赖声明注入 |
| system_prompt | 已解析 | **仅声明，未消费** | Phase D 规划：系统提示注入 |
| hidden | 已解析 | fmtVerbose/filterByAgent 过滤 | 完整消费 |
| agents | 已解析 | filterByAgent 代理过滤 | 完整消费 |
| version | 已解析 | **仅标识，未消费** | 保留字段 |