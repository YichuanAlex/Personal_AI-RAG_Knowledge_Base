# 数字空间路径配置改造 实施计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 将 agentrt 的 bundles / avatar 分散路径配置，收敛为 PRD 约定的 `digital_space.repo_root` 三类 Git checkout（system / agents / users），并改造 Agent / Avatar 加载与 Git 同步逻辑。

**Architecture:** 新增 `DigitalSpaceConfig` + `DigitalSpacePathResolver` 统一派生本地路径；`DigitalSpaceSyncService` 替代 `GitBundleSyncer` + `AvatarBundleManager`；`AgentService` / `AvatarConfigLoader` 改读 `{agentId}/.agent/{agentId}.md` 与 `{avatarDir}/.agent/{avatarDir}.md`；过渡期保留旧 `bundles` / `avatar` 配置的自动映射与读取 fallback。

**Tech Stack:** Java 17 / Spring Boot 3.4 / SnakeYAML / JGit shell（现有 `GitCommandRunner`）/ JUnit 5

**Spec:** [`agt2java/docs/数字空间功能PRD.md`](../../数字空间功能PRD.md)

---

## 文件结构

### 新建文件

| 文件 | 职责 |
|------|------|
| `core/config/DigitalSpaceConfig.java` | 数字空间 YAML 配置 POJO（repo_root、repos、sync、auth） |
| `core/config/DigitalSpaceRepoConfig.java` | 单仓库配置（url、branch、local、enabled） |
| `core/config/DigitalSpaceUsersRepoConfig.java` | 用户仓配置（base_url、url_template、branch、local） |
| `core/config/DigitalSpaceSyncConfig.java` | 同步策略（pull_interval、cache_ttl、max_cached_users） |
| `core/digitalspace/DigitalSpacePathResolver.java` | 路径派生（类比 `RunDirResolver`） |
| `core/digitalspace/DigitalSpaceRepoType.java` | 枚举：SYSTEM / AGENTS / USERS |
| `core/digitalspace/DigitalSpaceSyncService.java` | 统一 clone / pull / per-repo lock |
| `core/digitalspace/DigitalSpaceLegacyBridge.java` | 旧 bundles/avatar 配置 → digital_space 映射 |
| `core/digitalspace/DigitalSpacePathGuard.java` | 路径安全校验（禁止 `..`、`.git`、`.agent` 文件操作） |
| `core/digitalspace/AgentSpaceScanner.java` | 扫描 agents-repo 下各 agent 目录 |
| `core/digitalspace/AvatarSpaceScanner.java` | 扫描 user-repo 下各 avatar 目录 |
| `test/.../DigitalSpacePathResolverTest.java` | 路径派生单元测试 |
| `test/.../DigitalSpaceLegacyBridgeTest.java` | 旧配置映射测试 |
| `test/.../AgentSpaceScannerTest.java` | agent 目录扫描测试 |
| `test/.../AvatarSpaceScannerTest.java` | avatar 目录扫描测试 |
| `docs/db_tables/migrate_digital_space.sql` | 可选：本地 checkout 目录结构初始化说明（非 DB 表） |

### 修改文件

| 文件 | 改动 |
|------|------|
| `core/config/AgentRTProp.java` | 新增 `digitalSpace` 字段与 getter |
| `core/config/ProviderAgentBinder.java` 或 `ExtendedConfigBinder.java` | 绑定 `digital_space` YAML 段 |
| `core/config/ExtendedConfigBinder.java` | 绑定后调用 `DigitalSpaceLegacyBridge.apply()` |
| `resources/application-lxl.yml` | 新增 `digital_space` 段；旧段标注 deprecated |
| `base/service/AgentService.java` | 改扫 agents-repo；保留 bundle fallback |
| `core/avatar/AvatarConfigLoader.java` | 改扫 user-repo avatar 目录；保留 instance fallback |
| `core/avatar/AvatarBundleManager.java` | 委托 `DigitalSpaceSyncService`（或标记 @Deprecated） |
| `core/avatar/AvatarService.java` | 使用新路径与 scanner |
| `core/bundle/GitBundleSyncer.java` | 委托 `DigitalSpaceSyncService`（或标记 @Deprecated） |
| `core/bundle/BundleLoader.java` | path 改从 `DigitalSpacePathResolver.agentsRepo()` 解析 |
| `core/bundle/BundlePullScheduler.java` | tick 改调 `DigitalSpaceSyncService` |
| `base/action/ConfigController.java` | 新增 `/config/digital-space/sync`；旧接口保留 |
| `core/bundle/BundleLifecycleConfig.java` | 启动时 ensure system/agents checkout |

---

## 阶段概览

```
P1 配置 + 路径解析          Task 1–2
P2 Git 同步统一             Task 3
P3 Agent 加载改造           Task 4
P4 Avatar 加载改造          Task 5
P5 调度 + API 集成          Task 6
P6 兼容桥 + 验收文档        Task 7
```

---

### Task 1: DigitalSpace 配置模型与 YAML 绑定

**Files:**
- Create: `core/config/DigitalSpaceConfig.java`
- Create: `core/config/DigitalSpaceRepoConfig.java`
- Create: `core/config/DigitalSpaceUsersRepoConfig.java`
- Create: `core/config/DigitalSpaceSyncConfig.java`
- Modify: `core/config/AgentRTProp.java`
- Modify: `core/config/ExtendedConfigBinder.java`（或 `ProviderAgentBinder.java`）

- [ ] **Step 1: 创建 DigitalSpaceRepoConfig.java**

```java
package com.winning.ihs.agentrt.core.config;

public class DigitalSpaceRepoConfig {
    private boolean enabled = true;
    private String url;
    private String branch = "main";
    private String local; // 相对 repo_root 的子目录名

    public boolean isConfigured() {
        return enabled && url != null && !url.isBlank();
    }
    // getters/setters
}
```

- [ ] **Step 2: 创建 DigitalSpaceUsersRepoConfig.java**

```java
package com.winning.ihs.agentrt.core.config;

public class DigitalSpaceUsersRepoConfig {
    private boolean enabled = true;
    private String baseUrl;
    private String urlTemplate = "{base}/user-{userId}-repo.git";
    private String branch = "main";
    private String local = "users";

    public boolean isConfigured() {
        return enabled && baseUrl != null && !baseUrl.isBlank();
    }

    public String resolveUrl(String userId) {
        String base = baseUrl.replaceAll("/$", "");
        return urlTemplate
                .replace("{base}", base)
                .replace("{userId}", userId);
    }
    // getters/setters
}
```

- [ ] **Step 3: 创建 DigitalSpaceConfig.java**

```java
package com.winning.ihs.agentrt.core.config;

public class DigitalSpaceConfig {
    private String repoRoot = "avatar-spaces/repos";
    private DigitalSpaceSyncConfig sync = new DigitalSpaceSyncConfig();
    private DigitalSpaceRepoConfig system = new DigitalSpaceRepoConfig();
    private DigitalSpaceRepoConfig agents = new DigitalSpaceRepoConfig();
    private DigitalSpaceUsersRepoConfig users = new DigitalSpaceUsersRepoConfig();
    private AvatarAuthConfig auth;

    public boolean isConfigured() {
        return agents.isConfigured() || users.isConfigured() || system.isConfigured();
    }
    // getters/setters
}
```

- [ ] **Step 4: AgentRTProp 增加字段**

在 `AgentRTProp.java` 增加：

```java
private DigitalSpaceConfig digitalSpace = new DigitalSpaceConfig();

public DigitalSpaceConfig getDigitalSpace() { return digitalSpace; }
public void setDigitalSpace(DigitalSpaceConfig digitalSpace) { this.digitalSpace = digitalSpace; }
```

- [ ] **Step 5: ExtendedConfigBinder 绑定 digital_space 段**

在 `ExtendedConfigBinder` 新增 `bindDigitalSpace(AgentRTProp props, Map<String, Object> root)`：

```java
static void bindDigitalSpace(AgentRTProp props, Map<String, Object> root) {
    if (root == null) return;
    Map<String, Object> map = (Map<String, Object>) root.get("digital_space");
    if (map == null) map = (Map<String, Object>) root.get("digitalSpace");
    if (map == null) return;

    DigitalSpaceConfig cfg = props.getDigitalSpace();
    if (map.get("repo_root") instanceof String s) cfg.setRepoRoot(s);
    else if (map.get("repoRoot") instanceof String s) cfg.setRepoRoot(s);

    // sync、repos.system/agents/users、auth — 兼容 snake_case / camelCase
    bindRepoConfig(map, "system", cfg.getSystem());
    bindRepoConfig(map, "agents", cfg.getAgents());
    bindUsersRepoConfig(map, cfg.getUsers());
    cfg.setAuth(parseAuthFromMap(map));
}
```

在 `YamlBinder.bind()` 末尾调用 `bindDigitalSpace(props, root)`。

- [ ] **Step 6: 更新 application-lxl.yml**

```yaml
digital_space:
  repo_root: avatar-spaces/repos
  sync:
    pull_interval: 300
    cache_ttl: 3600
    max_cached_users: 500
  repos:
    system:
      enabled: true
      url: "http://172.17.1.56:3000/admin/system-repo.git"
      branch: main
      local: system
    agents:
      enabled: true
      url: "http://172.17.1.56:3000/admin/agents-repo.git"
      branch: main
      local: agents
    users:
      enabled: true
      base_url: "http://172.17.1.56:3000/admin"
      url_template: "{base}/user-{userId}-repo.git"
      branch: main
      local: users
  auth:
    type: basic
    username: admin
    password: winning123
```

- [ ] **Step 7: 编译验证**

Run: `cd agt2java && mvn -q -DskipTests compile`
Expected: BUILD SUCCESS

- [ ] **Step 8: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/config/DigitalSpace*.java
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/config/AgentRTProp.java
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/config/ExtendedConfigBinder.java
git add agt2java/src/main/resources/application-lxl.yml
git commit -m "feat: 新增 digital_space 配置模型与 YAML 绑定"
```

---

### Task 2: DigitalSpacePathResolver 与单元测试

**Files:**
- Create: `core/digitalspace/DigitalSpacePathResolver.java`
- Create: `core/digitalspace/DigitalSpaceRepoType.java`
- Create: `test/java/.../DigitalSpacePathResolverTest.java`

- [ ] **Step 1: 写失败测试 DigitalSpacePathResolverTest**

```java
package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DigitalSpaceConfig;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.assertj.core.api.Assertions.assertThat;

class DigitalSpacePathResolverTest {
    @TempDir Path tempDir;

    @Test
    void repoRootDerivesFromDeploymentRootDir() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        String orig = props.getDeployment().getRootDir();
        try {
            props.getDeployment().setRootDir(tempDir.toString());
            props.getDigitalSpace().setRepoRoot("avatar-spaces/repos");
            Path root = DigitalSpacePathResolver.repoRoot(props);
            assertThat(root).isEqualTo(
                    tempDir.resolve("avatar-spaces/repos").toAbsolutePath().normalize());
        } finally {
            props.getDeployment().setRootDir(orig);
        }
    }

    @Test
    void agentConfigFileResolvesDotAgentMd() {
        AgentRTProp props = AgentRTProp.INSTANCE;
        props.getDigitalSpace().getAgents().setLocal("agents");
        Path file = DigitalSpacePathResolver.agentConfigFile(
                Path.of("/data/repos/agents"), "agent_mdt");
        assertThat(file).isEqualTo(Path.of("/data/repos/agents/agent_mdt/.agent/agent_mdt.md"));
    }

    @Test
    void userRepoPathIncludesUserId() {
        Path userRepo = DigitalSpacePathResolver.userRepo(
                Path.of("/data/repos"), "zhangsan");
        assertThat(userRepo).isEqualTo(Path.of("/data/repos/users/zhangsan"));
    }
}
```

- [ ] **Step 2: 运行测试确认 FAIL**

Run: `cd agt2java && mvn -Dtest=DigitalSpacePathResolverTest test`
Expected: FAIL — class not found

- [ ] **Step 3: 实现 DigitalSpacePathResolver**

```java
package com.winning.ihs.agentrt.core.digitalspace;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.storage.RunDirResolver;
import java.nio.file.Path;
import java.util.List;

public final class DigitalSpacePathResolver {
    public static final String AGENT_CONFIG_DIR = ".agent";
    public static final List<String> HIDDEN_DIRS = List.of(".agent", ".git", ".gitkeep");
    public static final List<String> USER_RESOURCE_DIRS =
            List.of("skills", "tools", "mcp", "knowledge", "a2ui");

    private DigitalSpacePathResolver() {}

    public static Path repoRoot(AgentRTProp props) {
        String configured = props.getDigitalSpace().getRepoRoot();
        if (configured == null || configured.isBlank()) {
            configured = "avatar-spaces/repos";
        }
        Path p = Path.of(configured);
        if (p.isAbsolute()) return p.normalize();
        return RunDirResolver.resolveRootDir(props).resolve(configured).normalize();
    }

    public static Path systemRepo(AgentRTProp props) {
        String local = props.getDigitalSpace().getSystem().getLocal();
        return repoRoot(props).resolve(local != null ? local : "system");
    }

    public static Path agentsRepo(AgentRTProp props) {
        String local = props.getDigitalSpace().getAgents().getLocal();
        return repoRoot(props).resolve(local != null ? local : "agents");
    }

    public static Path userRepo(Path repoRoot, String userId) {
        return repoRoot.resolve("users").resolve(userId);
    }

    public static Path userRepo(AgentRTProp props, String userId) {
        String local = props.getDigitalSpace().getUsers().getLocal();
        Path usersRoot = repoRoot(props).resolve(local != null ? local : "users");
        return usersRoot.resolve(userId);
    }

    public static Path agentDir(Path agentsRoot, String agentId) {
        return agentsRoot.resolve(agentId);
    }

    public static Path agentConfigFile(Path agentsRoot, String agentId) {
        return agentDir(agentsRoot, agentId)
                .resolve(AGENT_CONFIG_DIR)
                .resolve(agentId + ".md");
    }

    public static Path avatarDir(Path userRepoRoot, String avatarDir) {
        return userRepoRoot.resolve(avatarDir);
    }

    public static Path avatarConfigFile(Path userRepoRoot, String avatarDir) {
        return avatarDir(userRepoRoot, avatarDir)
                .resolve(AGENT_CONFIG_DIR)
                .resolve(avatarDir + ".md");
    }

    public static boolean isHiddenOrResourceDir(String name) {
        return HIDDEN_DIRS.contains(name) || USER_RESOURCE_DIRS.contains(name);
    }
}
```

- [ ] **Step 4: 运行测试确认 PASS**

Run: `cd agt2java && mvn -Dtest=DigitalSpacePathResolverTest test`
Expected: BUILD SUCCESS, 3 tests passed

- [ ] **Step 5: Commit**

```bash
git add agt2java/src/main/java/com/winning/ihs/agentrt/core/digitalspace/
git add agt2java/src/test/java/com/winning/ihs/agentrt/core/digitalspace/
git commit -m "feat: 新增 DigitalSpacePathResolver 路径派生"
```

---

### Task 3: DigitalSpaceSyncService 统一 Git 同步

**Files:**
- Create: `core/digitalspace/DigitalSpaceSyncService.java`
- Create: `core/digitalspace/DigitalSpaceRepoType.java`
- Modify: `core/bundle/GitBundleSyncer.java`
- Modify: `core/avatar/AvatarBundleManager.java`

- [ ] **Step 1: 创建 DigitalSpaceRepoType 枚举**

```java
public enum DigitalSpaceRepoType { SYSTEM, AGENTS, USERS }
```

- [ ] **Step 2: 实现 DigitalSpaceSyncService 核心方法**

```java
public final class DigitalSpaceSyncService {
    private static final Map<String, Object> REPO_LOCKS = new ConcurrentHashMap<>();

    public static Path localPath(AgentRTProp props, DigitalSpaceRepoType type, String userId) {
        return switch (type) {
            case SYSTEM -> DigitalSpacePathResolver.systemRepo(props);
            case AGENTS -> DigitalSpacePathResolver.agentsRepo(props);
            case USERS -> DigitalSpacePathResolver.userRepo(props, userId);
        };
    }

    public static String remoteUrl(AgentRTProp props, DigitalSpaceRepoType type, String userId) {
        return switch (type) {
            case SYSTEM -> props.getDigitalSpace().getSystem().getUrl();
            case AGENTS -> props.getDigitalSpace().getAgents().getUrl();
            case USERS -> props.getDigitalSpace().getUsers().resolveUrl(userId);
        };
    }

    public static Path ensureRepo(AgentRTProp props, DigitalSpaceRepoType type, String userId)
            throws Exception {
        String lockKey = type.name() + ":" + (userId != null ? userId : "_");
        Object lock = REPO_LOCKS.computeIfAbsent(lockKey, k -> new Object());
        synchronized (lock) {
            Path local = localPath(props, type, userId);
            if (isGitRepo(local)) return local;
            cloneRepo(props, type, userId, local);
            return local;
        }
    }

    public static boolean pullRepo(AgentRTProp props, DigitalSpaceRepoType type, String userId)
            throws Exception {
        Path local = ensureRepo(props, type, userId);
        String before = GitCommandRunner.gitHead(local);
        GitCommandRunner.runGit(List.of("pull", "--ff-only"), local);
        String after = GitCommandRunner.gitHead(local);
        return before != null && after != null && !before.equals(after);
    }
    // cloneRepo / isGitRepo / buildAuthUrl — 复用 GitCommandRunner
}
```

- [ ] **Step 3: GitBundleSyncer 改为委托**

```java
public static void ensureConfiguredBundles() {
    AgentRTProp props = AgentRTProp.INSTANCE;
    if (props.getDigitalSpace().getAgents().isConfigured()) {
        try {
            DigitalSpaceSyncService.ensureRepo(props, DigitalSpaceRepoType.AGENTS, null);
        } catch (Exception e) {
            log.warn("Ensure agents repo failed: {}", e.getMessage());
        }
        return;
    }
    ensureBundles(props.getBundles(), configBaseDir()); // 旧逻辑 fallback
}
```

- [ ] **Step 4: AvatarBundleManager 改为委托**

```java
public Path ensureUserBundle(String userId) throws Exception {
    AgentRTProp props = AgentRTProp.INSTANCE;
    if (props.getDigitalSpace().getUsers().isConfigured()) {
        return DigitalSpaceSyncService.ensureRepo(props, DigitalSpaceRepoType.USERS, userId);
    }
    // 旧 cache_dir 逻辑保留
}
```

`getLocalPath(userId)` 优先返回 `DigitalSpacePathResolver.userRepo(props, userId)`。

`resolveRepoUrl(userId)` 优先返回 `DigitalSpaceUsersRepoConfig.resolveUrl(userId)`。

- [ ] **Step 5: 编译 + 现有测试**

Run: `cd agt2java && mvn -DskipTests compile && mvn test`
Expected: 无新增失败（允许部分环境无 Git 远端时 skip）

- [ ] **Step 6: Commit**

```bash
git commit -m "feat: DigitalSpaceSyncService 统一 Git clone/pull"
```

---

### Task 4: Agent 加载改造（agents-repo 扫描）

**Files:**
- Create: `core/digitalspace/AgentSpaceScanner.java`
- Create: `test/java/.../AgentSpaceScannerTest.java`
- Modify: `base/service/AgentService.java`

- [ ] **Step 1: 写 AgentSpaceScannerTest（@TempDir 模拟目录）**

```java
@Test
void scansAgentDirsWithDotAgentConfig() throws IOException {
    Path agentsRoot = tempDir.resolve("agents");
    Path agentDir = agentsRoot.resolve("agent_mdt");
    Files.createDirectories(agentDir.resolve(".agent"));
    Files.writeString(agentDir.resolve(".agent/agent_mdt.md"), """
        ---
        description: test
        ---
        prompt body
        """);

    List<Path> configs = AgentSpaceScanner.listAgentConfigFiles(agentsRoot);
    assertThat(configs).containsExactly(agentDir.resolve(".agent/agent_mdt.md"));
}

@Test
void skipsHiddenAndResourceDirs() throws IOException {
    Path agentsRoot = tempDir.resolve("agents");
    Files.createDirectories(agentsRoot.resolve("skills"));
    Files.createDirectories(agentsRoot.resolve(".git"));
    assertThat(AgentSpaceScanner.listAgentConfigFiles(agentsRoot)).isEmpty();
}
```

- [ ] **Step 2: 实现 AgentSpaceScanner**

```java
public final class AgentSpaceScanner {
    public static List<Path> listAgentConfigFiles(Path agentsRoot) throws IOException {
        if (!Files.isDirectory(agentsRoot)) return List.of();
        List<Path> result = new ArrayList<>();
        try (var stream = Files.list(agentsRoot)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                String name = dir.getFileName().toString();
                if (DigitalSpacePathResolver.isHiddenOrResourceDir(name)) continue;
                Path primary = dir.resolve(".agent").resolve(name + ".md");
                Path legacy = dir.resolve(name + ".md");
                if (Files.isRegularFile(primary)) result.add(primary);
                else if (Files.isRegularFile(legacy)) result.add(legacy); // PRD §13.1 短期兼容
            }
        }
        return result;
    }

    public static String agentIdFromConfigPath(Path configFile) {
        Path agentDir = configFile.getParent().getParent();
        return agentDir.getFileName().toString();
    }
}
```

- [ ] **Step 3: 修改 AgentService.scanAgents()**

在 bundle 扫描之前，增加 digital_space 扫描：

```java
private void scanDigitalSpaceAgents() {
    DigitalSpaceConfig ds = AgentRTProp.INSTANCE.getDigitalSpace();
    if (!ds.getAgents().isConfigured()) return;
    Path agentsRoot = DigitalSpacePathResolver.agentsRepo(AgentRTProp.INSTANCE);
    try {
        for (Path configFile : AgentSpaceScanner.listAgentConfigFiles(agentsRoot)) {
            String name = AgentSpaceScanner.agentIdFromConfigPath(configFile);
            String content = Files.readString(configFile);
            AgentInfo info = fileParser.parseAgentMd(name, content);
            info.setDefault(name.equals(AgentRTProp.INSTANCE.getDefaultAgent()));
            // workspace_root 写入 options 供权限边界使用
            Map<String, Object> opts = info.getOptions() != null
                    ? new LinkedHashMap<>(info.getOptions()) : new LinkedHashMap<>();
            opts.put("workspace_root", agentsRoot.resolve(name).toString());
            info.setOptions(opts);
            agentRegistry.put(name, info);
        }
    } catch (IOException e) {
        log.warn("Failed to scan digital space agents: {}", e.getMessage());
    }
}
```

在 `scanAgents()` 中：`scanDigitalSpaceAgents()` → 原有 bundle 扫描（fallback）。

- [ ] **Step 4: 运行测试**

Run: `cd agt2java && mvn -Dtest=AgentSpaceScannerTest test`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git commit -m "feat: AgentService 从 agents-repo/.agent 扫描 agent 配置"
```

---

### Task 5: Avatar 加载改造（user-repo 扫描）

**Files:**
- Create: `core/digitalspace/AvatarSpaceScanner.java`
- Create: `test/java/.../AvatarSpaceScannerTest.java`
- Modify: `core/avatar/AvatarConfigLoader.java`
- Modify: `core/avatar/AvatarService.java`

- [ ] **Step 1: 写 AvatarSpaceScannerTest**

```java
@Test
void scansAvatarDirsUnderUserRepo() throws IOException {
    Path userRepo = tempDir.resolve("users/zhangsan");
    Path avatarDir = userRepo.resolve("fensh1");
    Files.createDirectories(avatarDir.resolve(".agent"));
    Files.writeString(avatarDir.resolve(".agent/fensh1.md"), """
        ---
        display_name: 分身1
        ---
        """);

    List<AvatarSpaceScanner.Entry> entries = AvatarSpaceScanner.scan(userRepo);
    assertThat(entries).hasSize(1);
    assertThat(entries.get(0).avatarDir()).isEqualTo("fensh1");
}
```

- [ ] **Step 2: 实现 AvatarSpaceScanner**

```java
public record Entry(String avatarDir, Path configFile) {}

public final class AvatarSpaceScanner {
    public static List<Entry> scan(Path userRepoRoot) throws IOException {
        // 遍历 userRepoRoot 子目录，跳过 USER_RESOURCE_DIRS + HIDDEN_DIRS
        // 优先 .agent/{dirName}.md，fallback instance/{id}/avatar.yaml
    }
}
```

- [ ] **Step 3: 改造 AvatarConfigLoader.loadAvatars()**

```java
public static List<AgentInfo> loadAvatars(Path userRepoPath, String userId) {
    try {
        List<AgentInfo> result = new ArrayList<>();
        for (AvatarSpaceScanner.Entry entry : AvatarSpaceScanner.scan(userRepoPath)) {
            AgentInfo info = loadFromAgentMd(entry, userId);
            if (info == null) info = loadOneAvatarLegacy(userRepoPath, userId, entry.avatarDir());
            if (info != null) result.add(info);
        }
        return result;
    } catch (IOException e) {
        log.warn("Failed to scan avatars: {}", e.getMessage());
        return List.of();
    }
}

private static AgentInfo loadFromAgentMd(AvatarSpaceScanner.Entry entry, String userId) {
    // 读 entry.configFile()，复用 AgentFileParser.parseAgentMd
    // __avatar meta: userId, instanceId=avatarDir, workspace_root
}
```

- [ ] **Step 4: AvatarService.isEnabled() 扩展**

```java
public static boolean isEnabled() {
    AgentRTProp props = AgentRTProp.INSTANCE;
    return props.getDigitalSpace().getUsers().isConfigured()
            || props.getAvatar().isConfigured();
}
```

- [ ] **Step 5: 运行测试 + Commit**

Run: `cd agt2java && mvn -Dtest=AvatarSpaceScannerTest test`

```bash
git commit -m "feat: Avatar 从 user-repo/{avatarDir}/.agent 加载配置"
```

---

### Task 6: 调度器与 Config API 集成

**Files:**
- Modify: `core/bundle/BundlePullScheduler.java`
- Modify: `base/action/ConfigController.java`
- Modify: `core/bundle/BundleLifecycleConfig.java`

- [ ] **Step 1: BundlePullScheduler.tick() 改造**

```java
void tick() {
    AgentRTProp props = AgentRTProp.INSTANCE;
    if (props.getDigitalSpace().isConfigured()) {
        pullDigitalSpaceRepos(props);
    } else {
        pullCachedAvatarBundles();
        pullAgentBundles();
    }
    AvatarCacheManager.evictLRU(resolveMaxCachedUsers(props));
}

private void pullDigitalSpaceRepos(AgentRTProp props) {
    try {
        if (props.getDigitalSpace().getSystem().isConfigured()) {
            DigitalSpaceSyncService.pullRepo(props, DigitalSpaceRepoType.SYSTEM, null);
        }
        if (props.getDigitalSpace().getAgents().isConfigured()) {
            if (DigitalSpaceSyncService.pullRepo(props, DigitalSpaceRepoType.AGENTS, null)) {
                reloadAllBundles();
            }
        }
        // users: 仅 pull 已缓存用户（复用 AvatarBundleManager.listCachedUsers 逻辑）
    } catch (Exception e) {
        log.warn("Digital space pull failed: {}", e.getMessage());
    }
}
```

- [ ] **Step 2: ConfigController 新增接口**

```java
@PostMapping("/digital-space/sync")
public Result<Map<String, String>> syncDigitalSpace(
        @RequestParam(defaultValue = "agents") String type,
        @RequestParam(required = false) String userId) {
    // type: system | agents | users
    DigitalSpaceRepoType repoType = DigitalSpaceRepoType.valueOf(type.toUpperCase());
    DigitalSpaceSyncService.pullRepo(AgentRTProp.INSTANCE, repoType, userId);
    return Result.success(Map.of("status", "synced", "type", type));
}
```

保留 `/config/reload` 与 `/config/avatar-sync`，内部转发到新 service。

- [ ] **Step 3: BundleLifecycleConfig 启动 ensure**

```java
@PostConstruct
void init() {
    AgentRTProp props = AgentRTProp.INSTANCE;
    if (props.getDigitalSpace().isConfigured()) {
        DigitalSpaceLegacyBridge.apply(props);
        try {
            if (props.getDigitalSpace().getSystem().isConfigured())
                DigitalSpaceSyncService.ensureRepo(props, DigitalSpaceRepoType.SYSTEM, null);
            if (props.getDigitalSpace().getAgents().isConfigured())
                DigitalSpaceSyncService.ensureRepo(props, DigitalSpaceRepoType.AGENTS, null);
        } catch (Exception e) {
            log.warn("Digital space ensure on startup failed: {}", e.getMessage());
        }
    } else {
        GitBundleSyncer.ensureConfiguredBundles();
    }
    // 原有 BundleLoader 初始化...
}
```

- [ ] **Step 4: 本地 restart 验证（agentrt-verify skill）**

Run: `./devctl.sh restart agt2java`
Expected: 日志出现 `Digital space ensure` 或 `Git bundle ensure`；5700 端口正常

- [ ] **Step 5: Commit**

```bash
git commit -m "feat: 数字空间 Git 定时 pull 与 sync API"
```

---

### Task 7: 旧配置兼容桥 + 迁移文档

**Files:**
- Create: `core/digitalspace/DigitalSpaceLegacyBridge.java`
- Create: `test/java/.../DigitalSpaceLegacyBridgeTest.java`
- Create: `docs/superpowers/specs/2026-05-30-digital-space-migration.md`

- [ ] **Step 1: 实现 DigitalSpaceLegacyBridge**

当 `digital_space` 未配置但 `bundles` / `avatar` 存在时，自动填充：

```java
public final class DigitalSpaceLegacyBridge {
    public static void apply(AgentRTProp props) {
        DigitalSpaceConfig ds = props.getDigitalSpace();
        if (ds.isConfigured()) return;

        List<BundleConfig> bundles = props.getBundles();
        AvatarConfig avatar = props.getAvatar();

        if (!bundles.isEmpty() && bundles.get(0).hasGit()) {
            BundleConfig b = bundles.get(0);
            ds.getAgents().setEnabled(true);
            ds.getAgents().setUrl(b.getGit().getUrl());
            ds.getAgents().setBranch(b.getGit().getBranch());
            log.warn("digital_space not configured; mapped bundles[0].git -> digital_space.repos.agents");
        }
        if (avatar.isConfigured()) {
            ds.getUsers().setEnabled(true);
            ds.getUsers().setBaseUrl(avatar.getRepoBaseUrl());
            ds.getSync().setCacheTtl(avatar.getCacheTtl());
            ds.getSync().setMaxCachedUsers(avatar.getMaxCachedUsers());
            ds.getSync().setPullInterval(avatar.getPullInterval());
            ds.setAuth(avatar.getAuth());
            if (avatar.getCacheDir() != null) {
                // cache_dir 的 parent 作为 repo_root（若 endsWith avatar-bundles）
                ds.setRepoRoot(inferRepoRootFromCacheDir(avatar.getCacheDir()));
            }
            log.warn("digital_space not configured; mapped avatar -> digital_space.repos.users");
        }
    }
}
```

- [ ] **Step 2: LegacyBridge 单元测试**

验证：仅 bundles 配置 → agents.url 被填充；仅 avatar 配置 → users.baseUrl 被填充。

- [ ] **Step 3: 编写迁移文档**

`docs/superpowers/specs/2026-05-30-digital-space-migration.md` 包含：

- 旧 → 新目录对照表
- 本地 checkout 初始化命令（mkdir + git clone 示例）
- agent 配置迁移：`agent/*.md` → `{agentId}/.agent/{agentId}.md`
- avatar 配置迁移：`instance/{id}/avatar.yaml` → `{avatarDir}/.agent/{avatarDir}.md`
- 验收清单（对齐 PRD §14）

- [ ] **Step 4: 全量测试**

Run: `cd agt2java && mvn test`
Expected: BUILD SUCCESS

- [ ] **Step 5: 浏览器验收（agentrt-verify）**

1. `./devctl.sh restart agt2java`
2. 浏览器 `http://127.0.0.1:3700` 新建会话
3. 选择 agents-repo 中已有 agent 对话
4. 若有 avatar，切换用户上下文验证分身列表

- [ ] **Step 6: Commit**

```bash
git add agt2java/docs/superpowers/specs/2026-05-30-digital-space-migration.md
git commit -m "docs: 数字空间配置迁移说明与旧配置兼容桥"
```

---

## 验收标准（对齐 PRD §14）

| 项 | 验证方式 |
|----|----------|
| 配置收敛 | `application-lxl.yml` 仅 `digital_space.repo_root` 一处指定 checkout 根 |
| agents 路径 | `DigitalSpacePathResolver.agentsRepo()` = `{repo_root}/agents` |
| users 路径 | `DigitalSpacePathResolver.userRepo(userId)` = `{repo_root}/users/{userId}` |
| agent 配置 | 从 `agents/{agentId}/.agent/{agentId}.md` 加载 |
| avatar 配置 | 从 `users/{userId}/{avatarDir}/.agent/{avatarDir}.md` 加载 |
| Git 同步 | `POST /config/digital-space/sync?type=agents` 成功 |
| 旧配置兼容 | 删除 digital_space 段、保留 bundles+avatar 时服务仍能启动 |
| 路径安全 | `DigitalSpacePathGuard` 拒绝 `../` 与 `.agent` 写入（后续文件管理 API 任务） |

---

## 不在本计划范围（后续迭代）

- 平台侧 Git 同步服务（保存/发布 commit+push）— 由 AgentCC 平台实现
- 数字空间文件管理 REST API（上传/重命名/移动/删除）
- `ResourceService` 三层资源扫描（system / user / agent）— 见 [`资源加载.md`](../../设计方案/资源加载.md)
- 完全移除 `bundles` 列表与 `avatar.yaml` 兼容（P6，单独 PR）

---

## Self-Review

| PRD 章节 | 对应 Task |
|----------|-----------|
| §3 三类仓库 | Task 1 配置、Task 3 同步 |
| §4.2 服务器目录 | Task 2 PathResolver |
| §5 `.agent` 规则 | Task 4/5 Scanner |
| §6.13 agentrt 拉取 | Task 4/5 AgentService/AvatarService |
| §11 Git 同步 | Task 3/6 |
| §13 兼容迁移 | Task 7 |
| §14 验收 | 验收标准表 |

无 TBD / 无 "similar to Task N" 省略。
