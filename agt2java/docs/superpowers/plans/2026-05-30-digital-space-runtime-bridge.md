# 数字空间 Runtime Bridge 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development（推荐）或 superpowers:executing-plans。步骤用 `- [ ]` 跟踪。

**Goal:** 对话过程中 LLM 可通过 fs 工具读取当前 agent/分身数字空间内的**用户资料**，且分身之间、分身与 `resource/` 严格隔离；**不做** knowledge RAG。

**Architecture:** 双根模型——`Instance.directory()` 仍为会话 cwd；新增 `materialsRoot`（ThreadLocal via `RequestCtx`）。`PromptService` 入口解析 `SpaceRef`，`SystemPromptBuilder` 注入 `<digital-space>`；`read/list/grep/glob` 经 `DigitalSpacePathGuard` 限定在 `materialsRoot` 内只读；`write/edit` 仍仅允许 cwd。

**Tech Stack:** Java 17、Spring Boot、JUnit 5、AssertJ、现有 `digitalspace` / `AvatarHelper` / `AgentService` 栈。

**设计 spec：** [`specs/2026-05-30-digital-space-runtime-bridge.md`](../specs/2026-05-30-digital-space-runtime-bridge.md)

---

## 0. 文件结构（实施前锁定）

| 文件 | 职责 |
|------|------|
| `core/digitalspace/DigitalSpaceSpaceRef.java` | **新建** — 运行时空间引用 record（type、materialsRoot、runtimeId、agentDirId、avatarDir、ownerUserId） |
| `core/digitalspace/DigitalSpacePathGuard.java` | **新建** — 路径 canonicalize、禁 `.agent`/`.git`、断言 under materialsRoot |
| `core/digitalspace/DigitalSpaceRuntimeContext.java` | **新建** — `AgentInfo` + userId → `Optional<SpaceRef>` |
| `core/digitalspace/DigitalSpaceMaterialsLister.java` | **新建** — 列出 materialsRoot 顶层条目（供 prompt，最多 20 项，跳过隐藏目录） |
| `base/server/RequestCtx.java` | **修改** — 持有 `SpaceRef`；静态 getter |
| `chat/core/PromptService.java` | **修改** — prompt 入口 bind SpaceRef |
| `chat/core/SystemPromptBuilder.java` | **修改** — 注入 `<digital-space>` |
| `tools/fs/ReadTool.java` | **修改** — PathGuard 解析读路径 |
| `tools/fs/ListTool.java` | **修改** — 默认 list 根 = materialsRoot |
| `tools/fs/GrepTool.java` | **修改** — 默认搜索根 = materialsRoot |
| `tools/fs/GlobTool.java` | **修改** — 默认 glob 根 = materialsRoot |
| `tools/fs/WriteTool.java` | **修改** — 拒绝写入 materialsRoot（仅 cwd） |
| `test/.../DigitalSpacePathGuardTest.java` | **新建** |
| `test/.../DigitalSpaceRuntimeContextTest.java` | **新建** |
| `test/.../DigitalSpaceRuntimeBridgeIntegrationTest.java` | **新建** — 双分身隔离 |

**不改动：** `ResourceService`、RAG、knowledge 工具、chatmsg、`FileController`（会话工作区）。

---

## Task 1: SpaceRef + PathGuard

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/core/digitalspace/DigitalSpaceSpaceRef.java`
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/core/digitalspace/DigitalSpacePathGuard.java`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/core/digitalspace/DigitalSpacePathGuardTest.java`

- [ ] **Step 1: 写失败测试**

```java
// DigitalSpacePathGuardTest.java
@Test
void resolvesRelativePathUnderMaterialsRoot(@TempDir Path root) throws Exception {
    Files.writeString(root.resolve("病例.md"), "content");
    Path resolved = DigitalSpacePathGuard.resolveReadPath("病例.md", root);
    assertThat(resolved).isEqualTo(root.resolve("病例.md").toAbsolutePath().normalize());
}

@Test
void rejectsPathEscapingMaterialsRoot(@TempDir Path root) {
    Path other = root.getParent().resolve("other/secret.txt");
    assertThatThrownBy(() -> DigitalSpacePathGuard.resolveReadPath("../other/secret.txt", root))
            .isInstanceOf(DigitalSpacePathGuard.ForbiddenPathException.class);
}

@Test
void rejectsDotAgentPath(@TempDir Path root) {
    Files.createDirectories(root.resolve(".agent"));
    Files.writeString(root.resolve(".agent/manifest.yaml"), "x: 1");
    assertThatThrownBy(() -> DigitalSpacePathGuard.resolveReadPath(".agent/manifest.yaml", root))
            .isInstanceOf(DigitalSpacePathGuard.ForbiddenPathException.class);
}

@Test
void rejectsSiblingAvatarPath(@TempDir Path usersRoot) throws Exception {
    Path avatarA = usersRoot.resolve("avatar-a-repo");
    Path avatarB = usersRoot.resolve("avatar-b-repo");
    Files.createDirectories(avatarA);
    Files.createDirectories(avatarB);
    Files.writeString(avatarB.resolve("secret.pdf"), "b");
    assertThatThrownBy(() ->
            DigitalSpacePathGuard.resolveReadPath(avatarB.resolve("secret.pdf").toString(), avatarA))
            .isInstanceOf(DigitalSpacePathGuard.ForbiddenPathException.class);
}
```

- [ ] **Step 2: 运行测试确认 FAIL**

```bash
cd agt2java && mvn -Dtest=DigitalSpacePathGuardTest test
```

Expected: 编译失败（类不存在）

- [ ] **Step 3: 实现 SpaceRef + PathGuard**

```java
// DigitalSpaceSpaceRef.java
public record DigitalSpaceSpaceRef(
        SpaceType type,
        String runtimeId,
        Path materialsRoot,
        String agentDirId,
        String avatarDir,
        String ownerUserId
) {
    public enum SpaceType { AGENT, AVATAR }
}

// DigitalSpacePathGuard.java
public final class DigitalSpacePathGuard {
    public static final class ForbiddenPathException extends RuntimeException {
        public ForbiddenPathException(String message) { super(message); }
    }

    private static final Set<String> FORBIDDEN_SEGMENTS =
            Set.of(".agent", ".git", ".gitkeep");

    public static Path resolveReadPath(String userPath, Path materialsRoot) {
        if (materialsRoot == null) {
            throw new ForbiddenPathException("materialsRoot not set");
        }
        Path root = materialsRoot.toAbsolutePath().normalize();
        Path candidate = (userPath == null || userPath.isBlank())
                ? root
                : Path.of(userPath).isAbsolute()
                    ? Path.of(userPath).toAbsolutePath().normalize()
                    : root.resolve(userPath).toAbsolutePath().normalize();
        assertUnderRoot(candidate, root);
        assertNoForbiddenSegment(root.relativize(candidate));
        return candidate;
    }

    public static void assertUnderRoot(Path candidate, Path root) {
        if (!candidate.startsWith(root)) {
            throw new ForbiddenPathException("Path outside digital space: " + candidate);
        }
    }

    static void assertNoForbiddenSegment(Path relative) {
        for (Path part : relative) {
            if (FORBIDDEN_SEGMENTS.contains(part.toString())) {
                throw new ForbiddenPathException("Forbidden segment: " + part);
            }
        }
    }

    /** write 工具：禁止 targeting materialsRoot */
    public static Path resolveWritePath(String userPath, Path cwd, Path materialsRoot) {
        Path resolved = Path.of(userPath).isAbsolute()
                ? Path.of(userPath).toAbsolutePath().normalize()
                : Path.of(cwd, userPath).toAbsolutePath().normalize();
        if (materialsRoot != null) {
            Path root = materialsRoot.toAbsolutePath().normalize();
            if (resolved.startsWith(root)) {
                throw new ForbiddenPathException("Write to digital space materials is not allowed");
            }
        }
        return resolved;
    }
}
```

- [ ] **Step 4: 运行测试 PASS**

```bash
cd agt2java && mvn -Dtest=DigitalSpacePathGuardTest test
```

- [ ] **Step 5: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/digitalspace/DigitalSpaceSpaceRef.java \
        agt2java/src/main/java/com/winning/ihs/agentrt/core/digitalspace/DigitalSpacePathGuard.java \
        agt2java/src/test/java/com/winning/ihs/agentrt/core/digitalspace/DigitalSpacePathGuardTest.java
git commit -m "feat: 数字空间 PathGuard 与 SpaceRef 基础类型"
```

---

## Task 2: DigitalSpaceRuntimeContext

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/core/digitalspace/DigitalSpaceRuntimeContext.java`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/core/digitalspace/DigitalSpaceRuntimeContextTest.java`

- [ ] **Step 1: 写失败测试（@TempDir 模拟 agents / users 仓）**

```java
@Test
void resolvesAgentSpaceFromWorkspaceRootOption(@TempDir Path repoRoot) throws Exception {
    AgentRTProp props = AgentRTProp.INSTANCE;
    String oldRoot = props.getRootDir();
    props.setRootDir(repoRoot.toString());
    props.getDigitalSpace().setRepoRoot("dspace");
    props.getDeployment().setMode("standalone");

    Path agentsRoot = repoRoot.resolve("dspace/agents");
    Path agentDir = agentsRoot.resolve("coordinator");
    Files.createDirectories(agentDir.resolve(".agent"));
    Files.writeString(agentDir.resolve(".agent/coordinator.md"), "---\n---\n");
    Files.writeString(agentDir.resolve("资料.pdf"), "pdf");

    Map<String, Object> opts = new LinkedHashMap<>();
    opts.put("workspace_root", agentDir.toString());
    opts.put(MemoryWorkspaceScope.OPTION_DIGITAL_SPACE_AGENT_ID, "coordinator");
    AgentInfo agent = AgentInfo.builder().name("coordinator").options(opts).build();

    Optional<DigitalSpaceSpaceRef> ref = DigitalSpaceRuntimeContext.resolve(agent, null);
    assertThat(ref).isPresent();
    assertThat(ref.get().type()).isEqualTo(DigitalSpaceSpaceRef.SpaceType.AGENT);
    assertThat(ref.get().materialsRoot()).isEqualTo(agentDir.toAbsolutePath().normalize());

    props.setRootDir(oldRoot);
}

@Test
void resolvesAvatarSpaceFromAvatarMeta(@TempDir Path repoRoot) throws Exception {
    Path userRepo = repoRoot.resolve("dspace/users/UC001");
    Path avatarDir = userRepo.resolve("avatar-a-repo");
    Files.createDirectories(avatarDir.resolve(".agent"));
    Files.writeString(avatarDir.resolve(".agent/manifest.yaml"), """
        instance_id: nutrition_bot
        display_name: 营养助手
        """);
    Files.writeString(avatarDir.resolve("宣教.pdf"), "x");

    Map<String, Object> avatarMeta = Map.of(
            "userId", "user-1",
            "instanceId", "nutrition_bot",
            "avatarDir", "avatar-a-repo",
            "workspace_root", avatarDir.toString());
    Map<String, Object> opts = Map.of("__avatar", avatarMeta);
    AgentInfo agent = AgentInfo.builder().name("nutrition_bot").options(opts).build();

    Optional<DigitalSpaceSpaceRef> ref = DigitalSpaceRuntimeContext.resolve(agent, "user-1");
    assertThat(ref).isPresent();
    assertThat(ref.get().type()).isEqualTo(DigitalSpaceSpaceRef.SpaceType.AVATAR);
    assertThat(ref.get().materialsRoot()).isEqualTo(avatarDir.toAbsolutePath().normalize());
    assertThat(ref.get().avatarDir()).isEqualTo("avatar-a-repo");
}

@Test
void returnsEmptyWhenDigitalSpaceNotConfigured() {
    AgentRTProp props = AgentRTProp.INSTANCE;
    boolean configured = props.getDigitalSpace().isConfigured();
    // 临时清空 repo_root 测 fallback
    String old = props.getDigitalSpace().getRepoRoot();
    props.getDigitalSpace().setRepoRoot("");
    AgentInfo agent = AgentInfo.builder().name("x").build();
    assertThat(DigitalSpaceRuntimeContext.resolve(agent, null)).isEmpty();
    props.getDigitalSpace().setRepoRoot(old);
}
```

- [ ] **Step 2: 运行 FAIL**

```bash
cd agt2java && mvn -Dtest=DigitalSpaceRuntimeContextTest test
```

- [ ] **Step 3: 实现 RuntimeContext**

解析规则：

1. `!AgentRTProp.INSTANCE.getDigitalSpace().isConfigured()` → `Optional.empty()`
2. `AvatarHelper.isAvatar(agent)` → 读 `__avatar.workspace_root`、`avatarDir`、`instanceId`；校验 `ownerUserId` 与 `RequestCtx.userId` 一致（不一致 → empty 或 Forbidden，测试用一致场景）
3. 否则应用 agent → 读 `options.workspace_root`；若无则用 `DigitalSpacePathResolver.agentsRepo()` + `digital_space_agent_id` 或 `agent.getName()` 拼 `agentDir`
4. `materialsRoot` = `Path.of(workspace_root).normalize()`（必须存在或允许不存在目录——目录不存在仍返回 ref，list 为空）

```java
public final class DigitalSpaceRuntimeContext {
    public static Optional<DigitalSpaceSpaceRef> resolve(AgentInfo agent, String userId) {
        if (agent == null || !AgentRTProp.INSTANCE.getDigitalSpace().isConfigured()) {
            return Optional.empty();
        }
        if (AvatarHelper.isAvatar(agent)) {
            return resolveAvatar(agent, userId);
        }
        return resolveAgent(agent);
    }
    // resolveAvatar / resolveAgent 私有方法见 spec §3.2
}
```

- [ ] **Step 4: 测试 PASS**

```bash
cd agt2java && mvn -Dtest=DigitalSpaceRuntimeContextTest test
```

- [ ] **Step 5: Commit**

```bash
git commit -m "feat: DigitalSpaceRuntimeContext 解析 agent/avatar materialsRoot"
```

---

## Task 3: RequestCtx + PromptService 绑定

**Files:**
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/base/server/RequestCtx.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/chat/core/PromptService.java`
- Test: `agt2java/src/test/java/com/winning/ihs/agentrt/chat/core/PromptServiceRuntimeBridgeTest.java`（新建，轻量）

- [ ] **Step 1: 扩展 RequestCtx**

```java
// 字段
private DigitalSpaceSpaceRef digitalSpaceRef;

public static void setDigitalSpaceRef(DigitalSpaceSpaceRef ref) { ... }
public static DigitalSpaceSpaceRef currentDigitalSpaceRef() { ... }
public static Path currentMaterialsRoot() {
    DigitalSpaceSpaceRef ref = currentDigitalSpaceRef();
    return ref != null ? ref.materialsRoot() : null;
}
```

- [ ] **Step 2: PromptService.promptInternal 绑定**

在 `resolveEffectiveAgent` 与 `RequestCtx.setWorkspaceScope` 之后插入：

```java
DigitalSpaceRuntimeContext.resolve(resolvedAgent, RequestCtx.currentUserId())
        .ifPresentOrElse(
                ref -> RequestCtx.setDigitalSpaceRef(ref),
                () -> RequestCtx.setDigitalSpaceRef(null));
```

- [ ] **Step 3: 写测试**

```java
@Test
void promptInternalBindsDigitalSpaceRef() {
    // mock AgentService + 构造带 workspace_root 的 AgentInfo
    // 调用 promptInternal 后断言 RequestCtx.currentMaterialsRoot() 非 null
}
```

- [ ] **Step 4: 运行相关测试**

```bash
cd agt2java && mvn -Dtest=PromptServiceRuntimeBridgeTest,DigitalSpaceRuntimeContextTest test
```

- [ ] **Step 5: Commit**

```bash
git commit -m "feat: PromptService 绑定数字空间 materialsRoot 到 RequestCtx"
```

---

## Task 4: SystemPromptBuilder 注入 `<digital-space>`

**Files:**
- Create: `agt2java/src/main/java/com/winning/ihs/agentrt/core/digitalspace/DigitalSpaceMaterialsLister.java`
- Modify: `agt2java/src/main/java/com/winning/ihs/agentrt/chat/core/SystemPromptBuilder.java`
- Test: `agt2java/src/test/java/com/winning/ihs/agentrt/chat/core/SystemPromptBuilderDigitalSpaceTest.java`

- [ ] **Step 1: MaterialsLister 测试 + 实现**

```java
// 跳过 .agent .git .gitkeep；最多 20 项；目录名加 /
public static List<String> listTopLevel(Path materialsRoot) { ... }
```

- [ ] **Step 2: SystemPromptBuilder 在 </env> 后追加**

```java
private static String buildDigitalSpaceBlock() {
    DigitalSpaceSpaceRef ref = RequestCtx.currentDigitalSpaceRef();
    if (ref == null) return "";
    List<String> files = DigitalSpaceMaterialsLister.listTopLevel(ref.materialsRoot());
    StringBuilder sb = new StringBuilder("\n\n<digital-space>\n");
    sb.append("  type: ").append(ref.type().name().toLowerCase()).append("\n");
    sb.append("  runtime_id: ").append(ref.runtimeId()).append("\n");
    sb.append("  materials_root: ").append(ref.materialsRoot()).append("\n");
    sb.append("  note: 用户业务资料在此目录。read/list/grep/glob 未指定路径时以此目录为根。\n");
    if (files.isEmpty()) {
        sb.append("  files: []\n");
    } else {
        sb.append("  files: ").append(files).append("\n");
    }
    sb.append("</digital-space>");
    return sb.toString();
}
```

- [ ] **Step 3: 断言 build 含 materials_root 且 cwd 仍在 `<env>`**

```bash
cd agt2java && mvn -Dtest=SystemPromptBuilderDigitalSpaceTest test
```

- [ ] **Step 4: Commit**

```bash
git commit -m "feat: system prompt 注入 digital-space 资料根与文件摘要"
```

---

## Task 5: fs 读工具接入 PathGuard

**Files:**
- Modify: `ReadTool.java`, `ListTool.java`, `GrepTool.java`, `GlobTool.java`
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/tools/fs/DigitalSpaceFsToolsTest.java`

- [ ] **Step 1: 抽取共享 helper（可选内联于各 Tool）**

```java
// 每个 read/list/grep/glob 工具顶部
private static Path resolveFsRoot(String userPath) {
    Path materialsRoot = RequestCtx.currentMaterialsRoot();
    if (materialsRoot != null) {
        return DigitalSpacePathGuard.resolveReadPath(
                userPath == null || userPath.isBlank() ? "" : userPath,
                materialsRoot);
    }
    // fallback 现有行为
    if (userPath == null || userPath.isBlank()) {
        return Path.of(Instance.directory());
    }
    return Path.of(userPath);
}
```

- [ ] **Step 2: ReadTool.read 改用 resolveFsRoot(path)**

- [ ] **Step 3: ListTool 默认目录 = materialsRoot（非 cwd）**

- [ ] **Step 4: GrepTool / GlobTool 同步**

- [ ] **Step 5: 集成测试**

```java
@Test
void listUsesMaterialsRootWhenBound(@TempDir Path root) {
    Path materials = root.resolve("avatar-a");
    Files.createDirectories(materials);
    Files.writeString(materials.resolve("a.txt"), "1");
    RequestCtx.setDigitalSpaceRef(new DigitalSpaceSpaceRef(
            SpaceType.AVATAR, "bot-a", materials, null, "avatar-a", "u1"));
    Map<String, Object> result = ListTool.INSTANCE.list(null);
    assertThat(result.get("files")).asList().extracting("name").contains("a.txt");
    RequestCtx.clear();
}
```

```bash
cd agt2java && mvn -Dtest=DigitalSpaceFsToolsTest test
```

- [ ] **Step 6: Commit**

```bash
git commit -m "feat: fs 读工具默认使用数字空间 materialsRoot"
```

---

## Task 6: write 工具写保护

**Files:**
- Modify: `WriteTool.java`, `EditTool.java`（若 write 路径独立则一并改）
- Test: 在 `DigitalSpaceFsToolsTest` 追加

- [ ] **Step 1: write 路径经 `DigitalSpacePathGuard.resolveWritePath`**

```java
@Test
void writeRejectsMaterialsRoot() {
    Path materials = ...;
    RequestCtx.setDigitalSpaceRef(...);
    Map<String, Object> result = WriteTool.INSTANCE.write(materials.resolve("x.txt").toString(), "bad");
    assertThat(result).containsKey("error");
}
```

- [ ] **Step 2: 运行 PASS + Commit**

```bash
git commit -m "fix: 禁止 LLM write 写入数字空间资料目录"
```

---

## Task 7: 双分身隔离集成测试

**Files:**
- Create: `agt2java/src/test/java/com/winning/ihs/agentrt/core/digitalspace/DigitalSpaceRuntimeBridgeIntegrationTest.java`

- [ ] **Step 1: 搭建同用户双分身仓**

```text
users/UC001/
  avatar-a-repo/宣教A.pdf
  avatar-b-repo/宣教B.pdf
  resource/skills/x/SKILL.md   # 不应被任一 avatar list 到
```

- [ ] **Step 2: 绑定 avatar A，list 仅见 A；read B 路径失败；read resource 失败**

- [ ] **Step 3: 绑定 agent coordinator，list 见 agent 资料；读其他 agent 目录失败**

```bash
cd agt2java && mvn -Dtest=DigitalSpaceRuntimeBridgeIntegrationTest,DigitalSpacePathGuardTest,DigitalSpaceRuntimeContextTest,DigitalSpaceFsToolsTest test
```

- [ ] **Step 4: Commit**

```bash
git commit -m "test: 数字空间 Runtime Bridge 分身隔离集成测试"
```

---

## Task 8: 文档与验收

**Files:**
- Modify: `agt2java/docs/superpowers/specs/2026-05-30-digital-space-runtime-bridge.md` — 勾选 §10 验收项
- Modify: `agt2java/docs/project-structure.md` — 补充 Runtime Bridge 三文件

- [ ] **Step 1: 更新 spec 验收清单**

- [ ] **Step 2: 本地验收（agentrt-verify skill）**

```bash
./devctl.sh restart agt2java
# 浏览器新建会话：选应用 agent → 对话让模型 list 资料目录
# 选数字分身 → 确认只见本分身文件；换分身验证隔离
```

- [ ] **Step 3: Commit**

```bash
git commit -m "docs: Runtime Bridge 验收清单与 project-structure 更新"
```

---

## Spec 覆盖自检

| Spec 要求 | 对应 Task |
|-----------|-----------|
| 对话读用户资料 | Task 5 read/list/grep/glob |
| 分身隔离 | Task 1 PathGuard + Task 7 集成测试 |
| agent 仅读本 agent 目录 | Task 2 + Task 7 |
| 双根 cwd / materialsRoot | Task 3 + Task 5 fallback |
| System prompt 注入 | Task 4 |
| 不做 RAG | 无 Task（明确排除） |
| write 禁止写 materials | Task 6 |
| 非 digital_space fallback cwd | Task 5 resolveFsRoot fallback |
| `.agent` 不可读 | Task 1 ForbiddenPathException |

---

## 风险提醒

1. **ResumeWorker 重入**：`mainLoopPublic` 也需绑定 SpaceRef（在 `MainLoopRunner` 入口复用与 PromptService 相同逻辑，Task 3 一并覆盖）。
2. **avatar userId 缺失**：无 `X-Agentrt-User-Id` 时分身 SpaceRef 为空，行为回退 cwd——与现网一致。
3. **目录不存在**：仍注入 `<digital-space>` 且 `files: []`，不阻断对话。

---

## 执行选项

Plan 已保存至 `agt2java/docs/superpowers/plans/2026-05-30-digital-space-runtime-bridge.md`。

**1. Subagent-Driven（推荐）** — 每 Task 派生子 agent，Task 间人工/自动 review  

**2. Inline Execution** — 本会话按 Task 1→8 顺序实现，Task 3/7 后做 checkpoint
