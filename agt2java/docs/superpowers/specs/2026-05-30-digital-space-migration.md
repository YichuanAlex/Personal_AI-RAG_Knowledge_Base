# 数字空间配置迁移说明

> 对应实现：`DigitalSpaceLegacyBridge`、PRD [`数字空间功能PRD.md`](../../数字空间功能PRD.md) §13–§14。

## 1. 配置与目录对照（旧 → 新）

| 旧配置 / 路径 | 新配置 / 路径 |
|---------------|---------------|
| `bundles[0].git.url` / `branch` | `digital_space.repos.agents.url` / `branch` |
| `bundles[0].path`（本地 bundle 目录） | `digital_space.repos.agents` checkout：`{repo_root}/agents/` |
| `avatar.repo_base_url` | `digital_space.repos.users.base_url` |
| `avatar-{userId}-bundle.git`（旧 URL 约定） | `{base}/user-{userId}-repo.git`（`url_template` 默认） |
| `avatar.cache_dir`（如 `.run/avatar-bundles/{userId}`） | `{repo_root}/users/{userId}/`（per-user checkout） |
| `avatar.cache_ttl` / `max_cached_users` / `pull_interval` | `digital_space.sync.*` |
| `avatar.auth` | `digital_space.auth` |
| Agent：`agents-repo/agents/{agentId}/` 或根目录 `xxx.md` | `agents-repo/{agentId}/.agent/{agentId}.md` |
| System：`system-repo/system/` | `system-repo/` 根目录资源目录 |
| Avatar：`instance/{id}/avatar.yaml` | `user-{userId}-repo/{avatarDir}/.agent/{avatarDir}.md` |
| 用户仓：`users-repo/users/{userId}/` | 独立 `user-{userId}-repo` checkout 于 `users/{userId}/` |

### `repo_root` 推断（仅 legacy `avatar.cache_dir`）

| `cache_dir` 示例 | 推断的 `digital_space.repo_root` |
|------------------|----------------------------------|
| `.run/avatar-bundles` | `.run/avatar-spaces/repos` |
| `{deployment}/.run/avatar-bundles` | `{deployment}/.run/avatar-spaces/repos` |
| `{root}/avatar-bundles`（直接位于部署根下） | `avatar-spaces/repos`（相对 deployment 根） |

运行时未配置 `digital_space` 时，`DigitalSpaceLegacyBridge.apply()` 在启动阶段自动填充上述映射（见 `BundleLifecycleConfig`）。

---

## 2. 本地 checkout 初始化示例

假设部署根为 `/data/agentcc`，`repo_root` 为 `avatar-spaces/repos`：

```bash
export DEPLOY_ROOT=/data/agentcc
export REPO_ROOT="${DEPLOY_ROOT}/avatar-spaces/repos"

mkdir -p "${REPO_ROOT}/system" "${REPO_ROOT}/agents" "${REPO_ROOT}/users"

cd "${REPO_ROOT}/system"
git clone http://git.example/admin/system-repo.git .

cd "${REPO_ROOT}/agents"
git clone http://git.example/admin/agents-repo.git .

# 按用户克隆（示例 userId=zhangsan）
mkdir -p "${REPO_ROOT}/users/zhangsan"
cd "${REPO_ROOT}/users/zhangsan"
git clone http://git.example/admin/user-zhangsan-repo.git .
```

开发环境（`deployment.rootDir: .run`）完整路径示例：

```text
.run/avatar-spaces/repos/
  system/
  agents/
  users/
    {userId}/
```

---

## 3. Agent 配置迁移步骤

1. 在 `application*.yml` 增加 `digital_space` 段（或保留 `bundles`，由桥接填充 `repos.agents`）。
2. 将各 agent 目录从 `agents-repo/agents/{agentId}/` 迁到 `agents-repo/{agentId}/`（若存在旧套娃路径）。
3. 将根目录 `{agentId}.md` 移到 `{agentId}/.agent/{agentId}.md`。
4. 重启 agentrt，确认 `AgentService` 能从 `agents/{agentId}/.agent/{agentId}.md` 加载（短期仍兼容根目录 `xxx.md`）。
5. 调用 `POST /agentrt/config/digital-space/sync?type=agents` 验证 Git pull。

---

## 4. Avatar 配置迁移步骤

1. 配置 `digital_space.repos.users`（`base_url`、`url_template`、`branch`、`local`）与 `digital_space.auth`。
2. 将 `avatar.cache_dir` 下 per-user clone 迁到 `{repo_root}/users/{userId}/`（或重新 clone `user-{userId}-repo`）。
3. 将 `instance/{avatarId}/avatar.yaml` 转为 `{avatarDir}/.agent/{avatarDir}.md`（front matter + prompt body）。
4. 分身普通文件放入 `user-{userId}-repo/{avatarDir}/`；用户级 skill/mcp/tool 等放在用户仓库根目录对应目录。
5. 重启后验证分身列表与 `POST /agentrt/config/digital-space/sync?type=users&userId=...`。

旧配置仅保留 `avatar` 段时，桥接会映射 `users` / `sync` / `auth` / `repo_root`，服务应能启动并走 `DigitalSpaceSyncService`。

---

## 5. 验收清单（对齐 PRD §14）

### 14.1 数字空间页面（平台 / AgentCC）

- [ ] 能展示应用智能体与数字分身列表
- [ ] 选择应用智能体后展示 `agents-repo/{agentId}/` 下普通文件（不展示 `.agent`）
- [ ] 选择数字分身后展示 `user-{userId}-repo/{avatarDir}/` 下普通文件（不展示 `.agent`）
- [ ] 分身页不展示用户仓库根目录 `skills/`、`tools/`、`mcp/` 等个人资源目录
- [ ] 上传、新建文件夹、重命名、移动、删除、下载、详情可交互
- [ ] 页面无会话上传/产出/风险文件/审计/策略配额等旧模型内容

### 14.2 Agent 同步（agentrt + 平台）

- [ ] 每个 agent 在 `agents-repo/{agentId}/` 下独立目录
- [ ] 保存/发布后配置写入 `agents-repo/{agentId}/.agent/xxx.md`
- [ ] `.agent/` 下仅 agent 主配置 `xxx.md`；根目录 `xxx.md` 不再新增
- [ ] 普通文件不被发布动作覆盖

### 14.3 System 同步

- [ ] tool、mcp、skill、知识库、a2ui 发布到 `system-repo` 根目录对应资源目录
- [ ] `system-repo` 不再额外套 `system/` 目录
- [ ] `system-repo` 不写入 agent 私有配置或分身配置

### 14.4 Avatar 同步

- [ ] 每用户一个独立 Git 仓库（`user-{userId}-repo`）
- [ ] 用户级资源在用户仓库根目录对应目录
- [ ] 分身普通文件在 `user-{userId}-repo/{avatarDir}/`
- [ ] 分身配置在 `user-{userId}-repo/{avatarDir}/.agent/xxx.md`
- [ ] 分身绑定的 skill/mcp/tool 引用不散落在用户仓库根目录

### 14.5 Git 安全

- [ ] 普通文件操作无法写入 `.agent` 和 `.git`
- [ ] 同一仓库并发写入有锁
- [ ] 无变更不产生空 commit
- [ ] 同步失败返回明确错误，不吞失败状态

### agentrt 运行时（本仓库改造范围）

- [ ] `application-lxl.yml`（或等价环境）以 `digital_space.repo_root` 为唯一 checkout 根配置点
- [ ] `DigitalSpacePathResolver.agentsRepo()` = `{repo_root}/agents`
- [ ] `DigitalSpacePathResolver.userRepo(userId)` = `{repo_root}/users/{userId}`
- [ ] Agent 从 `agents/{agentId}/.agent/{agentId}.md` 加载（含 legacy fallback）
- [ ] Avatar 从 `users/{userId}/{avatarDir}/.agent/{avatarDir}.md` 加载（含 `avatar.yaml` fallback）
- [ ] `POST /config/digital-space/sync?type=agents` 成功
- [ ] 删除 `digital_space` 段、仅保留 `bundles` + `avatar` 时服务仍能启动（`DigitalSpaceLegacyBridge`）

---

## 6. 参考

- 实施计划：[`plans/2026-05-30-digital-space-config.md`](../plans/2026-05-30-digital-space-config.md)
- PRD：[`数字空间功能PRD.md`](../../数字空间功能PRD.md)
