# 技能与实体创建 — 实施方案

## 目标

在 AgentRT 中实现：
1. **资源类创建**（skill / job / a2ui / rest / dbs / mcp / ont）— 会话内 AI 走工具创建，写入**自己** `.agent`
2. **实体类创建**（agent / avatar）— 由内置 `BuildAgent`（构建智能体）专属技能创建，可访问整个 `dgspace`

## 核心矛盾与解法

`DgSpacePathGuard` 把 `.agent` 设为禁入段（`FORBIDDEN_SEGMENTS = {.agent, .git, .gitkeep}`），会话内 AI 用文件工具无法读写 `.agent`。解法：

- **内置全访问智能体**（build/plan/ask）打 `fullAccess` 标记 → guard 放行，可访问整个 dgspace
- **普通智能体/分身** → guard 限定到自己 `.agent`；通过 `agent_fs` / `bundle_resource` 工具 + `SystemWriteScope` 临时挂载来写自己 `.agent`
- **`agent_create` / `avatar_create` 技能**只挂到 `BuildAgent`（classpath 内置技能），普通智能体看不到

## 权限模型

- 不再有"管理智能体"角色
- 两个维度：
  - **护栏范围**：`AgentInfo.fullAccess` — 内置 build/plan/ask = true；dgspace 智能体/分身 = false
  - **可见性 = 权限**：`hidden` 控制用户能否看到智能体，能看到即可用

## 智能体分类

| 类别 | 例子 | fullAccess | 能创建什么 |
|------|------|-----------|-----------|
| 内置全访问 | BuildAgent | true | agent / avatar（挂 agent_create/avatar_create 技能 + write 工具） |
| 内置只读探索 | PlanAgent / AskAgent | true（读放行） | 无（无 write 工具，写不了） |
| dgspace 智能体/分身 | mdtms / npcx / 各 avatar | false | 自己 `.agent` 下的资源（skill/job/a2ui/...） |

> PlanAgent/AskAgent 的 `fullAccess` 只让 guard 放行"读 .agent"（探索时能看 agent 配置）；写仍受各自 tools 策略约束（它们 deny write/edit）。

## 技能 / 工具分布

| 位置 | 内容 | 谁能用 |
|------|------|--------|
| classpath `resources/skills/` | `agent_create` / `avatar_create` SKILL.md（`metadata.agents:[build]`） | 只 BuildAgent（`RuntimeAssetsLoader.rootsFor` 识别后追加 BuiltinSkillsBundleRef） |
| `dgspace/system/skills/` | `skill_create` / `a2ui_create` / `rest_create` / `dbs_create` / `job_create` / `mcp_create` / `tool_create` | 所有智能体（工具护栏限定到自己 .agent） |
| `agt2java/.../tools/agent/` | `AgentCreateTool` / `AvatarCreateTool`（实体）+ `AgentFsTool`（通用 fs）+ `SkillCreateTool`/`A2uiCreateTool`/`RestCreateTool`/`DbsCreateTool`/`JobCreateTool`/`McpCreateTool`/`ToolCreateTool`（各资源）@Tool | 实体工具校验 build+fullAccess；资源工具由 SystemWriteScope 限定到自己 .agent |
| agt2java 后端 | `SystemWriteScope` + `BundleAssetCreateToolBase` | 所有普通 dgspace 智能体/分身；fullAccess 内置智能体不适用 |
| agt2java 后端 | `AgentCreateService` / `AvatarCreateService` | 由 BuildAgent 的 agent_create/avatar_create 工具调用 |

## 落地改动清单

### A. 内置管理技能挂载（只 BuildAgent 可见）
1. `src/main/resources/skills/agent_create/SKILL.md`（frontmatter `metadata.agents: [build]` 白名单）
2. `src/main/resources/skills/avatar_create/SKILL.md`（同上）
3. `BuiltinSkillsBundleRef`：从 classpath `/skills` 解压到临时目录，作为只读 bundle
4. `RuntimeAssetsLoader.rootsFor(agent)` 识别 build（fullAccess=true），追加内置管理技能 BundleRef（priority=100）
5. 靠 `SkillFmt.filterByAgent` 的 `agents` 白名单过滤，只 build 可见

> 注：资源创建技能（job/dbs/a2ui/skill 本身）放 `dgspace/system/skills`，由所有智能体共享，护栏限定到自己 .agent（见 D）。

### B. guard 按调用方身份分流
1. `AgentInfo` 增加 `fullAccess` 字段 + getter/setter
2. `AgentInfoBuilder` 增加 `fullAccess` builder 方法 + build() 设置
3. `BuildAgent` / `PlanAgent` / `AskAgent` 设 `fullAccess(true)`
4. `FsPathHelper` 读 `ContextHolder.getAgentName()` → 查 `AgentInfo.fullAccess`；是 → guard 放行（跳过禁入段，根放宽到 dgspace repo root）；否 → 原逻辑

### C. agent_fs + 各资源创建工具（普通智能体创建自己资源）
1. `SystemWriteScope`（`asset/space`）— 从 `ContextHolder` 解析当前调用方 .agent 根（普通智能体 `agents/{id}/.agent`，分身 `doppel/{user}/{avatar}/.agent`），限定可写子目录为 `BundleAssetType` 的 8 个资源目录；fullAccess 内置智能体返回 null
2. `AgentFsTool`（`agent_fs`）@Tool：operation = read/write/edit/list/mkdir/remove/reload，路径经 `SystemWriteScope.resolve` 校验绕过 guard 的 .agent 禁入段
3. `BundleAssetCreateToolBase`（抽象基类）— scope 校验、原子写、reload、结果构造等公共能力
4. 按资源类型拆成独立工具（每个一个 @Tool，跟 D 技能一一对应）：
   - `SkillCreateTool`（`skill_create`）— 生成 `skills/{id}/SKILL.md`
   - `A2uiCreateTool`（`a2ui_create`）— 写 `a2ui/{id}.json`
   - `RestCreateTool`（`rest_create`）— 写 `rest/{code}/partition.yaml`
   - `DbsCreateTool`（`dbs_create`）— 在 `dbs/db_connection.yaml` 的 `datasources:` 下追加数据源
   - `JobCreateTool`（`job_create`）— 在 `jobs/jobs.json` 的 jobs 数组追加任务（jackson 解析重写，自动生成 id/时间戳）
   - `McpCreateTool`（`mcp_create`）— 在 `mcp/mcp.yaml` 的 `mcp:` 下追加服务条目
   - `ToolCreateTool`（`tool_create`）— 写 `tools/{name}/tool.yaml`
5. 全部注册到 `ToolRegistry.registerAgentTools`

### D. system/skills 资源创建技能（教 AI 怎么用 C）
按资源类型拆成独立小技能，每个一个 SKILL.md，所有智能体可见（无 agents 白名单）：
1. `dgspace/system/skills/skill_create/SKILL.md` — 创建技能
2. `dgspace/system/skills/a2ui_create/SKILL.md` — 创建 a2ui 表单
3. `dgspace/system/skills/rest_create/SKILL.md` — 创建 rest 分区
4. `dgspace/system/skills/dbs_create/SKILL.md` — 创建 dbs 数据源/领域文档
5. `dgspace/system/skills/job_create/SKILL.md` — 创建定时任务
6. `dgspace/system/skills/mcp_create/SKILL.md` — 创建 MCP 服务配置
7. `dgspace/system/skills/tool_create/SKILL.md` — 创建自定义工具

### E. agent_create / avatar_create（BuildAgent 专属）
1. `AgentCreateService` / `AvatarCreateService`（Java）：校验 agent.md、staging+原子写、reload
2. `agent_create` / `avatar_create` @Tool，只在 BuildAgent 注册

### F. reload 路由
1. `DgspaceService.reload()` 已全量覆盖：`invalidateAll()`（BundleService + RuntimeAssetsLoader + SkillService 缓存）+ `reloadAgents` + `reloadAvatars` + `GroupRegistry.reload`，覆盖 skill/a2ui/rest/dbs/jobs/mcp/tools/knowledge 全部资源类型
2. `bundle_resource` 创建后自动调 `DgspaceService.reload()`
3. `agent_fs` 加 `operation=reload` — AI 增量改文件后手动触发一次全量热加载（避免每次 write 都 reload 的开销）
4. D 技能文档指导「一批写完后调一次 agent_fs reload」

## 实现顺序

1. **B + A**（基础设施：guard 分流 + 内置技能挂载）— 先打通"BuildAgent 能加载内置技能 + 全访问"
2. **E**（agent_create/avatar_create 服务+工具）— BuildAgent 核心能力，端到端验证
3. **C**（agent_fs/bundle_resource 工具）— 普通智能体资源创建能力
4. **D**（system/skills 资源创建技能）— 教 AI 用 C
5. **F**（reload 路由）— 让创建的资源即时生效

## 关键文件索引

- `agt2java/.../core/gurad/DgSpacePathGuard.java` — 禁入段 guard
- `agt2java/.../tools/file/FsPathHelper.java` — 文件工具路径解析入口（guard 调用点）
- `agt2java/.../tools/base/ContextHolder.java` — `getAgentName()` ThreadLocal
- `agt2java/.../asset/agent/AgentInfo.java` / `AgentInfoBuilder.java` — 智能体配置
- `agt2java/.../asset/builtin/{BuildAgent,PlanAgent,AskAgent}.java` — 内置智能体定义
- `agt2java/.../asset/bundle/RuntimeAssetsLoader.java` — `rootsFor(agent)` 技能加载入口
- `agt2java/.../asset/bundle/BundleRootResolver.java` — bundle 根解析
- `agt2java/.../asset/bundle/BundleRef.java` — bundle 根引用
- `agt2java/.../core/skills/SkillService.java` — 技能服务（`invalidateCache`）
