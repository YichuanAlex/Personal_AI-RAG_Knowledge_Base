# 数字空间 Runtime Bridge 设计（必做）

> **状态：** 设计定稿，待实现  
> **关联：** [数字空间功能 PRD](../../数字空间功能PRD.md) §6.13、[users v2 计划](../plans/2026-05-31-digital-space-users-v2.md)  
> **范围：** agent 运行时与 LLM 对话过程中读取数字空间**用户资料**；**不含** knowledge RAG。

---

## 1. 主要目的（重申）

用户在数字空间里上传的业务资料（pdf、docx、文件夹等），应在 **与智能体/分身对话时** 被 LLM 通过内置文件工具（`read` / `list` / `grep` / `glob`）**直接读取参考**。

**必须满足：**

| # | 要求 |
|---|------|
| 1 | 对话过程中可读当前选中对象数字空间内的**用户资料**（materials） |
| 2 | **分身隔离**：运行某分身时，只能读该分身目录下的资料，**不得**读到同用户其他分身或用户仓 `resource/` 下的文件 |
| 3 | 应用智能体运行时，只能读该 agent 在 `agents-repo/{agentDirId}/` 下的资料 |
| 4 | 结构化资源（skill/mcp/a2ui）继续走现有 `ResourceService` + manifest 策略，**本 spec 不重复** |
| 5 | **明确不做**：将数字空间用户资料接入 knowledge RAG / 向量检索（后续独立需求） |

**非目标（本阶段）：**

- 前端数字空间文件管理 API（可与 Runtime Bridge 并行，但非本 spec 核心）
- 会话产出写入数字空间资料仓
- 跨分身、跨用户资料聚合搜索
- `.agent/` 配置区对 LLM 暴露（仍仅运行时加载，不可通过 fs 工具读）

---

## 2. 与上一版「前端资源 API」的关系

| 层 | 职责 | 优先级 |
|----|------|--------|
| **Runtime Bridge（本 spec）** | 对话时 LLM 读 materials | **必做 P0** |
| 前端 `/digital-space/*` | 选中对象后浏览/上传资料 | P1（可并行） |

二者共用同一套 **SpaceRef → materialsRoot** 解析，避免前端与运行时路径不一致。

---

## 3. 空间模型与 materialsRoot

### 3.1 SpaceRef（运行时绑定）

每次 `prompt` / `mainLoop` 回合，根据 **effectiveAgent** 解析：

```text
SpaceRef
├── type: AGENT | AVATAR
├── runtimeId       # 会话 agent 名（应用 agent 名 或 manifest.instance_id）
├── materialsRoot   # 资料文件唯一可读根（绝对路径）
└── ownerUserId     # AVATAR 必填；AGENT 为空
```

### 3.2 materialsRoot 映射

| type | materialsRoot | 排除 |
|------|---------------|------|
| **AGENT** | `{repo_root}/agents/{agentDirId}/` | `.agent/`、`.git/`、`.gitkeep` |
| **AVATAR** | `{repo_root}/users/{user_code}/{avatarDir}/` | 同上；**不得**包含仓根 `resource/`、其他 `avatar-*` 目录 |

**avatarDir 与 runtimeId：**  
`runtimeId` = `manifest.instance_id`；`avatarDir` = Git 目录名（如 `avatar-{id}-repo`）。必须通过扫描 manifest **反查**，禁止假设二者相等。

**user_code：**  
`X-Agentrt-User-Id` → `DigitalSpaceUserResolver.resolveUserCode()`（`agentcc_users.user_code`）。

### 3.3 隔离保证（核心）

```text
用户 A 的分身 X 对话
  materialsRoot = users/{user_code_A}/{avatarDir_X}/
  PathGuard：任意 fs 工具路径 canonical 后 MUST startWith(materialsRoot)
  拒绝：users/{user_code_A}/{avatarDir_Y}/、users/{user_code_A}/resource/、users/{user_code_B}/**
```

应用智能体无「分身混淆」问题，但仍需 PathGuard 禁止读到其他 `{agentDirId}/` 目录。

---

## 4. Runtime Bridge 架构

```text
PromptService.prompt / mainLoop
  → resolveEffectiveAgent(sessionId, agentName)
  → DigitalSpaceRuntimeContext.resolve(agent, userId from RequestCtx)
       → SpaceRef { type, materialsRoot, runtimeId, avatarDir?, agentDirId? }
  → RequestCtx.setMaterialsRoot(materialsRoot)   // 请求级 ThreadLocal
  → SystemPromptBuilder 注入 <digital-space> 块
  → fs 工具（read/list/grep/glob）经 DigitalSpacePathGuard 校验

会话 cwd（Instance.directory）保持不变 = MDT/会话工作区
  → 临时产出、bash 默认仍在此
  → 用户资料读取显式走 materialsRoot，不混 cwd
```

**设计决策：双根模型**

- **cwd**：会话工作区（现有行为）
- **materialsRoot**：数字空间资料只读根（本 spec 新增）

相对路径或未传 path 的 `list/grep/glob`：**默认解析到 materialsRoot**，而非 cwd。  
`read` 同理：相对路径 → materialsRoot；绝对路径 → 必须在 materialsRoot 内。

---

## 5. 必做组件

| 组件 | 职责 |
|------|------|
| `DigitalSpaceRuntimeContext` | agent/avatar → SpaceRef；缓存 avatarDir 反查 |
| `DigitalSpacePathGuard` | canonicalize；拒绝 `..`、`.agent`、`.git`；断言 `startsWith(materialsRoot)` |
| `RequestCtx` 扩展 | `materialsRoot`、`spaceType`、`spaceRuntimeId`（ThreadLocal，prompt 入口设置） |
| `SystemPromptBuilder` | 注入 `<digital-space>`：`root`、`type`、`runtimeId`；可选顶层文件名列表（≤N 条，控 token） |
| fs 工具改造 | `ReadTool`、`ListTool`、`GrepTool`、`GlobTool` 调用 PathGuard |
| `PromptService` | prompt 入口调用 `DigitalSpaceRuntimeContext.resolve` 并写入 RequestCtx |

**可选（P0.1，非阻塞 P0）：**  
`POST /config/digital-space/sync?type=users` 在首次 avatar prompt 前 lazy pull，保证 checkout 最新。

---

## 6. System Prompt 注入（示例）

```xml
<digital-space>
  type: avatar
  runtime_id: nutrition_bot
  materials_root: /data/.../users/UC001/avatar-nut001-repo
  note: 用户业务资料在此目录。read/list/grep/glob 未指定绝对路径时以此目录为根。
        仅可读此目录下文件，不可访问其他分身或 resource/。
  files: [病例资料/, 宣教材料.pdf, ...]   <!-- 可选，最多 20 项，仅顶层 -->
</digital-space>
```

`<env> cwd:` 仍为 `Instance.directory()`，避免模型误以为 cwd 即资料仓。

---

## 7. fs 工具行为约定

| 工具 | 行为 |
|------|------|
| `read` | path 相对 → `materialsRoot + path`；绝对 → Guard 校验后在 materialsRoot 内读 |
| `list` | 默认目录 = materialsRoot（非 cwd） |
| `grep` / `glob` | 默认搜索根 = materialsRoot |
| `write` / `edit` / `multiedit` | **默认仍限制在 cwd**；本阶段**禁止**写入 materialsRoot（资料变更走前端/Git 同步，避免 LLM 误改用户上传文件） |
| `bash` | 不改变；不默认 cd 到 materialsRoot |

**权限：** 与现有 `PermissionGate` 对齐；资料读默认 **allow**（在 materialsRoot 内），写 **deny**。

---

## 8. Agent vs Avatar 运行时差异

| 维度 | 应用智能体 | 数字分身 |
|------|------------|----------|
| materialsRoot | `agents/{agentDirId}/` | `users/{user_code}/{avatarDir}/` |
| 需要 userId | 否 | 是（`X-Agentrt-User-Id`） |
| 隔离风险 | 跨 agent 目录 | **跨分身、跨 resource/** |
| workspace_scope（memory） | `agent:{agentDirId}` | avatar 绑定逻辑（已有） |
| 用户级 resource/ | 不适用 | **不可通过 fs 工具读**；仅 manifest 绑定的 skill/mcp 等走 ResourceService |

---

## 9. 不做 RAG 的边界

以下**不在**本 spec：

- 用户资料 pdf/doc 的切片、embedding、向量检索
- `resource/knowledge/` 或仓内任意目录的 RAG 工具
- 自动把 materials 索引进 memory 域

LLM 引用资料的方式：**按需调用 fs 工具读原文**（或用户消息里 @ 文件路径）。  
若单文件过大，沿用 `read` 的 offset/limit（或后续单独做「大文件摘要工具」，仍非 RAG）。

---

## 10. 验收标准

### 10.1 应用智能体

- [x] 选中 agent `coordinator`，对话中 `list` 无 path → 列出 `agents/{agentDirId}/` 下资料（不含 `.agent`）
- [x] `read` 该目录下 pdf/md 成功
- [x] `read` 其他 agent 目录或 `.agent/manifest` → 拒绝

### 10.2 数字分身（隔离）

- [x] 用户 U 的分身 A 对话：`list` 仅见 A 目录内容
- [x] 同一用户分身 B 目录下文件：`read` → 拒绝
- [x] `users/{user_code}/resource/` 下文件：`read` → 拒绝
- [ ] 换用户 U2 的同 instance_id 名（若存在）：仍只能读 U2 自己仓内对应分身目录

### 10.3 Prompt

- [x] system prompt 含 `<digital-space>` 且 `materials_root` 与 Guard 一致
- [x] `cwd` 仍为会话目录，与 materials_root 不同

### 10.4 回归

- [x] 非 digital_space 模式 / 无 materialsRoot 时：fs 工具回退现有 cwd 行为
- [ ] skill/mcp 加载不受 Runtime Bridge 影响

---

## 11. 实现顺序（必做项拆分）

| 步骤 | 内容 |
|------|------|
| **RB-1** | `DigitalSpacePathGuard` + 单元测试（越界、`.agent`、跨分身路径） |
| **RB-2** | `DigitalSpaceRuntimeContext`（agent + avatar SpaceRef，avatarDir 反查） |
| **RB-3** | `RequestCtx` + `PromptService` 绑定 materialsRoot |
| **RB-4** | fs 工具接入 Guard + 默认 list/grep 根 |
| **RB-5** | `SystemPromptBuilder` 注入 `<digital-space>` |
| **RB-6** | 集成测试：双分身同仓隔离场景 |

前端 `/digital-space/files` API 可与 RB-1～3 并行，**不阻塞** Runtime Bridge 验收。

---

## 12. 风险与约束

1. **checkout 缺失**：materialsRoot 目录不存在时，prompt 仍可进行，但 `<digital-space>` 标注 empty；`list` 返回空并提示同步。
2. **绝对路径泄露**：Guard 必须 canonical；禁止 `../` 逃出 materialsRoot。
3. **chatmsg 不可改**：路径与提示语义由 Java 侧保证；前端只需传 `agent` + `X-Agentrt-User-Id`。
4. **写保护**：LLM 不可写 materialsRoot，避免与 Git 用户资料冲突。
