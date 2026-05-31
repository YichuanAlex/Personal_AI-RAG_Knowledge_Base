# 数字空间 Users 分身 v2 改造计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or executing-plans。任务用 `- [ ]` 跟踪。

**Goal:** 对齐新版用户仓 `user-{username}-repo` 约定：username 建库、个人资源迁入 `resource/`、分身策略迁入 `.agent/manifest.yaml`，agentrt 能正确 clone/扫描/加载分身与资源。

**Architecture:** 新增 `DigitalSpaceUserResolver` 统一「请求 userId → username → 本地路径 / Git URL」；扩展 `DigitalSpacePathResolver` 与 `ResourceService` 支持 `resource/` 前缀；重写 `AvatarSpaceScanner` + `AvatarConfigLoader` 以 `manifest.yaml` 为主配置，`.agent/{SOUL,IDENTITY,USER}.md` 组 prompt。保留旧路径 fallback，便于本地未迁移仓仍可读。

**Tech Stack:** Java 17、Spring Boot、SnakeYAML、现有 digital_space / ResourceService / AvatarService 栈。

**参考样本仓:** `http://172.17.1.56:3000/admin/user-tester_user-repo`（已 clone 验证）

---

## 0. 已确认决策（2026-05-31）

| # | 议题 | **结论** |
|---|------|----------|
| 1 | 本地 checkout / Git 路径键 | **`username`**（`users/{username}/`，URL `user-{username}-repo.git`） |
| 2 | 分身运行时 agent 名 | **`manifest.instance_id`**（UI 用 `display_name`） |
| 3 | 用户 MCP 来源 vs 策略 | **连接定义**走 `resource/mcp/mcp.yaml`（现为空占位，后续填内容）；**`manifest.yaml` 的 `mcp.*` 仅为权限策略**（allow/deny/ask，引用已注册 MCP 名） |

**请求头不变：** 仍用 `X-Agentrt-User-Id`（内部 id）→ DB 查 `username` → 拼 URL / 本地路径。memory 域仍用 userId。

**MCP 运行时两层模型：**

```text
resource/mcp/mcp.yaml          → 注册连接（DigitalSpaceMcpLoader 扩展，user 优先级=1）
manifest.yaml → mcp.allow/...  → 策略过滤（PermissionGate / AgentInfo.mcp，已有逻辑）
system/mcp/{id}/connection.*   → 公共 MCP（priority=0；与用户仓同名时 user 覆盖）
```

`mcp.yaml` 为空 `{}` 时：不新增 user 级 MCP 连接，manifest 仍可引用 system 已注册 MCP（如 `mdt-clinical`）。

---

## 1. 样本仓结构（现状）

```text
user-tester_user-repo/
  .avatar-health          # { userId, publishedInstanceCount, ... }
  resource/               # ★ 用户级公共资源（新）
    .resource-health.yaml
    skills/{skillId}/SKILL.md
    mcp/mcp.yaml
    a2ui/*.json
  avatar-{instanceId}-repo/   # ★ 分身目录（新命名）
    .agent/
      manifest.yaml       # ★ 工具/技能/MCP/A2UI 策略 + 模型 + 元数据
      SOUL.md
      IDENTITY.md
      USER.md
      appearance.md
      ... (BOOT/TOOLS/MEMORY 等，不参与策略解析)
```

`manifest.yaml` 示例字段：`instance_id`、`instance_name`、`display_name`、`tools/skills/mcp/a2ui`、`knowledge_bindings`、`appearance`、`voice`。

---

## 2. 与当前 agentrt 实现的差异

| 维度 | 当前实现 | 新约定 | 影响 |
|------|----------|--------|------|
| Git URL | `{base}/user-{userId}-repo.git` | `{base}/user-{username}-repo.git` | `DigitalSpaceUsersRepoConfig.resolveUrl` |
| 本地 checkout | `{repo_root}/users/{userId}/` | 建议 `{repo_root}/users/{username}/` | `DigitalSpacePathResolver.userRepo` |
| 请求身份 | `X-Agentrt-User-Id` → 内部 id | 仍需 id 鉴权，但建库用 **username** | 需 DB 查 `agentrt_user.username` |
| 用户资源 | 仓根 `skills/`、`mcp/`、`a2ui/` | 仓根 `resource/skills/` 等 | `ResourceService.scanRepoRoot` |
| 扫描排除 | 根级 resource 目录名 | 还需排除 `resource` 目录本身 | `DigitalSpacePathResolver.HIDDEN_DIRS` |
| 分身目录 | 任意 `{avatarDir}/`，跳过 skills/mcp 等 | `avatar-{instanceId}-repo/`，跳过 `resource/` | `AvatarSpaceScanner` |
| 分身配置 | `.agent/{avatarDir}.md` 或任意 `.md` | **`.agent/manifest.yaml`**（纯 YAML） | `AvatarConfigLoader` |
| 分身 prompt | `personality/soul.md` 或整篇 md body | `.agent/SOUL.md` + `IDENTITY.md` + `USER.md` | `AvatarPromptComposer` |
| 运行时 agent 名 | 目录名 / md 文件名 | **`manifest.instance_id`** | `AgentService.listAgents` / `getAvatar` |
| 用户 MCP | `mcp/{id}/connection.yaml` | **`resource/mcp/mcp.yaml` 注册连接** + manifest 策略 | `DigitalSpaceMcpLoader` 扩展 |

---

## 3. 推荐方案（单路径 + legacy fallback）

### 3.1 用户标识与路径

```
X-Agentrt-User-Id (内部 id)
    → UserMapper 查 username（查不到则 fallback：若 id 本身像 username 则直接用）
    → Git URL: user-{username}-repo.git
    → 本地: {repo_root}/users/{username}/
    → 内存/DB memory 仍用 userId（不改 memory 域）
```

配置变更：

```yaml
digital_space:
  repos:
    users:
      url_template: "{base}/user-{username}-repo.git"   # 新增占位符
      local_key: username   # 可选，默认 username；legacy 可设 userId
```

### 3.2 资源扫描

`ResourceService.scanRepoRoot` 逻辑：

1. 若存在 `{repo}/resource/`，以其为资源根；
2. 否则 fallback `{repo}/` 根目录（兼容旧仓）；
3. system 仓不变（仍根目录 `skills/`、`mcp/`）。

### 3.4 用户 MCP：`resource/mcp/mcp.yaml`

**职责分离（已确认）：**

| 文件 | 职责 |
|------|------|
| `resource/mcp/mcp.yaml` | MCP **连接/catalog**（后续填入 server 定义；当前 `mcp: {}` 占位） |
| `{avatar}/.agent/manifest.yaml` → `mcp:` | **权限策略**（allow/deny/ask），不定义 connection |

**解析约定（实现 Task 5）：**

```yaml
# resource/mcp/mcp.yaml — 预期形态（与 system 单目录 connection 字段对齐）
mcp:
  mdt-clinical:
    type: remote
    url: http://127.0.0.1:8091/mcp
    enabled: true
  my-private-mcp:
    type: remote
    url: ...
```

- 顶层 key `mcp` 下每个 entry → 一个 `McpConfig`，注册名 = key。
- 空 map `{}`：跳过注册，不报错。
- 仍支持 `resource/mcp/{id}/connection.yaml` 作为 **补充**（与 system 目录扫描一致），与 `mcp.yaml` 合并；同名 user 层优先。
- 注册后走现有 `ResourceService.registerNewMcps` + `AgentInfo.mcp` 策略过滤。

### 3.5 分身加载

扫描顺序（每个用户仓）：

1. 列举顶层目录，跳过 `.git`、`resource`、`.agent` 等；
2. 若 `{dir}/.agent/manifest.yaml` 存在 → 分身条目；
3. legacy：`{dir}/.agent/*.md` 或 `instance/{id}/avatar.yaml`。

加载流程：

1. `AvatarManifestLoader.load(manifest.yaml)` → tools/skills/mcp/a2ui/model/appearance；
2. `AvatarPromptComposer.loadFromDotAgent(dir/.agent/)` → SOUL/IDENTITY/USER；
3. `AgentInfo.name = manifest.instance_id`（字符串）；
4. `__avatar.instanceId = instance_id`，`workspace_root = avatar 目录`。

---

## 4. 文件改动清单

| 文件 | 动作 |
|------|------|
| `core/digitalspace/DigitalSpaceUserResolver.java` | **新建** userId→username、localDirKey |
| `core/config/DigitalSpaceUsersRepoConfig.java` | `resolveUrl(userId)` 内调 resolver；支持 `{username}` |
| `core/config/ExtendedConfigBinder.java` | 绑定 `local_key`、`url_template` |
| `core/digitalspace/DigitalSpacePathResolver.java` | `userRepo` 用 username；`USER_RESOURCE_ROOT=resource`；HIDDEN 加 `resource` |
| `core/digitalspace/DigitalSpaceSyncService.java` | ensure/pull 传 resolver 解析后的 local key |
| `core/avatar/AvatarBundleManager.java` | getLocalPath / ensureUserBundle 走 resolver |
| `core/bundle/BundlePullScheduler.java` | listCachedUsers 按 username 目录列 |
| `core/resource/ResourceService.java` | `resolveResourceRoot(repoRoot)` |
| `core/digitalspace/AvatarSpaceScanner.java` | manifest.yaml 优先；识别 `avatar-*-repo` |
| `core/avatar/AvatarManifestLoader.java` | **新建** 解析 manifest.yaml → AgentInfo 策略字段 |
| `core/avatar/AvatarConfigLoader.java` | 接入 manifest 路径；保留 legacy |
| `core/avatar/AvatarPromptComposer.java` | 支持 `.agent/SOUL.md` 等 |
| `core/avatar/AvatarService.java` | getAvatar 支持 instance_id 与目录名双 lookup |
| `core/resource/DigitalSpaceMcpLoader.java` | 扩展：解析 `resource/mcp/mcp.yaml` catalog |
| `base/mapper/UserMapper.java` | 可选 `getById` 若尚无 |
| `application.yml` | 更新 `url_template` |
| `docs/数字空间功能PRD.md` | §3.3 / §4 增补 v2 结构（实施时） |
| `docs/superpowers/specs/2026-05-30-digital-space-migration.md` | 增补 users v2 迁移说明 |

### 测试（新建/扩展）

| 测试类 | 覆盖 |
|--------|------|
| `DigitalSpaceUserResolverTest` | id→username、URL 模板、local 路径 |
| `ResourceServiceUserResourceRootTest` | `resource/` 下 skill 扫描 |
| `AvatarSpaceScannerManifestTest` | manifest.yaml + avatar-*-repo 目录 |
| `AvatarManifestLoaderTest` | tools/mcp/skills 策略解析 |
| `AvatarPromptComposerDotAgentTest` | SOUL/IDENTITY/USER 组合 |
| `AvatarMcpCatalogLoaderTest` | 空/非空 `mcp.yaml` 注册 |
| 集成 | 用 `@TempDir` 模拟 tester_user 仓结构 end-to-end |

---

## 5. 分 Task 实施顺序

### Task 1 — 用户标识与 Git 路径

- [ ] 新建 `DigitalSpaceUserResolver`（依赖 `UserMapper.getById` / `getByUsername`）
- [ ] `DigitalSpaceUsersRepoConfig.resolveUrl` 支持 `{username}`，默认模板改为 `user-{username}-repo.git`
- [ ] `DigitalSpacePathResolver.userRepo(props, userId)` 内部 resolve 为 `users/{username}/`
- [ ] `DigitalSpaceSyncService` / `AvatarBundleManager` 全链路改用 resolver
- [ ] 测试 + 更新 `application.yml`

**验收:** `ensureRepo(USERS, userId)` 在 `users/tester_user/` checkout，URL 含 `user-tester_user-repo`。

### Task 2 — `resource/` 资源根

- [ ] `DigitalSpacePathResolver.userResourceRoot(userRepo)` → `userRepo/resource`（存在则用，否则 userRepo）
- [ ] `ResourceService.scanRepoRoot` 对用户仓调用 `userResourceRoot`
- [ ] `isHiddenOrResourceDir` 增加 `resource`，避免 Avatar 扫描误判
- [ ] 测试：样本 `resource/skills/.../SKILL.md` 被 SkillService 加载

**验收:** 用户仓 skill 从 `resource/skills` 出现，`scanAll` 日志计数正确。

### Task 3 — 分身 `manifest.yaml`

- [ ] `AvatarSpaceScanner`：优先 `manifest.yaml`；跳过 `resource`；legacy fallback
- [ ] 新建 `AvatarManifestLoader`（复用 AvatarConfigLoader 内 policy 解析逻辑）
- [ ] `AvatarConfigLoader.loadFromManifest(entry, userId)`
- [ ] `AgentInfo.name = instance_id`；display_name 来自 manifest
- [ ] 测试：样本仓加载 2 个分身，策略字段与 manifest 一致

**验收:** `GET /agent` 带 `X-Agentrt-User-Id` 列出分身，`name=1779368195637612`，display_name=患者随访分身。

### Task 4 — Prompt 与人格文件

- [ ] `AvatarPromptComposer.loadFromDotAgent(Path dotAgentDir)` 读 SOUL/IDENTITY/USER
- [ ] manifest 无 prompt 字段时由组合 md 生成 `AgentInfo.prompt`
- [ ] 测试 + 对话抽检 system prompt 含人格段落

### Task 5 — MCP catalog + A2UI

- [ ] `DigitalSpaceMcpLoader.scanUserMcpRoot(resourceRoot)`：
  - 读 `mcp/mcp.yaml` 顶层 `mcp:` map → 逐项 `toMcpConfig`
  - 保留 `mcp/{id}/connection.yaml` 子目录扫描
  - 空 catalog 无操作
- [ ] `ResourceService.scanRepoRoot` 对用户 resource 根调用上述逻辑
- [ ] A2UI：`resource/a2ui/*.json` 扁平文件 — 扩展 `ResourceScanner.scanA2uiRoots`
- [ ] 验证：manifest `mcp.ask.mdt-clinical` + system 已注册 MCP → 工具可用；user `mcp.yaml` 填入后额外连接

**验收:** user 仓仅 manifest 策略时引用 system MCP；填入 `mcp.yaml` 后 user 私有 MCP 可 connect，策略仍由 manifest 控制。

### Task 6 — 联调验收

- [ ] `git_enabled: false` + 手动 clone `user-tester_user-repo` 到 `users/tester_user/`
- [ ] chatmsg 传 `VITE_AGENTRT_USER_ID` 对应 DB 用户，验证分身下拉 + skill + MCP 策略
- [ ] `./devctl.sh restart agt2java` + 浏览器新建会话

---

## 6. 已关闭的待确认项

以上 §0 三项均已确认。其余约定：

- **Header：** 保持 `X-Agentrt-User-Id` = 内部 id，服务端查 username。
- **分身目录名：** 以存在 `.agent/manifest.yaml` 为准，不硬编码 `avatar-*-repo` 后缀。
- **旧目录迁移：** `users/{userId}/` → `users/{username}/` 需一次性迁移或 symlink（Task 6 文档说明）。

---

## 7. 与「上面修改」的关系

| 已有改动 | 本计划关系 |
|----------|------------|
| P5 ResourceService 三层扫描 | 扩展 user 层资源根为 `resource/` |
| `git_enabled: false` | 不变；本地放 `users/tester_user/` 即可 |
| agent `coordinator.md` 命名 | 仅 agents-repo；与用户仓无关 |
| memory userId 域 | **不改**；仍用内部 userId |

---

## 8. 预估工作量

| Task | 规模 |
|------|------|
| Task 1 用户路径 | 0.5d |
| Task 2 resource 根 | 0.25d |
| Task 3 manifest | 0.5d |
| Task 4 prompt | 0.25d |
| Task 5 MCP/A2UI | 0.25d（视确认项） |
| Task 6 联调 | 0.5d |
| **合计** | **~2d** |
