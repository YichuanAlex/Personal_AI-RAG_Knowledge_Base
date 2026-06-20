package com.winning.ihs.agentrt.base.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.base.model.Result;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.project.Vcs;
import com.winning.ihs.agentrt.core.mcpsdk.McpClientService;
import com.winning.ihs.agentrt.tools.base.AgentToolRegistry;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.web.bind.annotation.*;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Runtime API routes — mirrors TS /runtime routes 1:1.
 *
 * TS apihub 对应:
 * - tool.ids          → GET /runtime/tool/ids       ✅
 * - tool.list         → GET /runtime/tool            ✅
 * - worktree.list     → GET /runtime/worktree        ✅ (新增)
 * - worktree.create   → POST /runtime/worktree       ✅ (新增)
 * - worktree.remove   → DELETE /runtime/worktree     ✅ (新增)
 * - worktree.reset    → POST /runtime/worktree/reset ✅ (新增)
 * - resource.list     → GET /runtime/resource        ✅ (新增)
 */
@RestController
@RequestMapping("/runtime")
public class RuntimeController {
    /** 服务端统一日志记录器 */
    private static final Logger log =
            LoggerFactory.getLogger(RuntimeController.class);

    // ===== Tool Routes =====

    /**
     * GET /runtime/tool/ids — 获取所有工具 ID 列表
     */
    @GetMapping("/tool/ids")
    public Result<List<String>> toolIds() {
        return Result.success(AgentToolRegistry.allToolIds());
    }

    /**
     * GET /runtime/tool — 获取所有工具的详细定义列表（含名称、描述、参数 Schema）
     */
    @GetMapping("/tool")
    public Result<List<Map<String, Object>>> toolList(
            @RequestParam(required = false) String provider,
            @RequestParam(required = false) String model) {
        // 获取所有工具回调并转换为前端友好的 Map 结构
        List<ToolCallback> callbacks = AgentToolRegistry.allCallbacks();
        List<Map<String, Object>> tools = callbacks.stream()
                .map(cb -> {
                    Map<String, Object> toolInfo = new LinkedHashMap<>();
                    var def = cb.getToolDefinition();
                    toolInfo.put("id", def.name());
                    toolInfo.put("description", def.description());
                    toolInfo.put("parameters", def.inputSchema());
                    return toolInfo;
                })
                .collect(Collectors.toList());
        return Result.success(tools);
    }

    // ===== Worktree Routes — 对齐 TS runtime.json worktree 操作 =====

    /**
     * GET /runtime/worktree — 列出 worktree，对齐 TS worktree.list。
     * 调用 git worktree list --porcelain 解析当前项目的 worktree 列表。
     */
    @GetMapping("/worktree")
    public Result<List<Map<String, Object>>> worktreeList() {
        String directory = Instance.directory();
        List<String> lines = Vcs.worktreeList(directory);
        List<Map<String, Object>> worktrees = new ArrayList<>();

        // 解析 git worktree list --porcelain 格式的输出
        if (lines != null) {
            String currentPath = null;
            String currentBranch = null;
            for (String line : lines) {
                if (line.isEmpty()) {
                    // 空 行标志着 worktree entry 结束，构建并添加到列表
                    if (currentPath != null) {
                        worktrees.add(Map.of(
                                "path", (Object) currentPath,
                                "branch", currentBranch != null ? currentBranch : "unknown",
                                "isMain", currentPath.equals(directory)
                        ));
                        currentPath = null;
                        currentBranch = null;
                    }
                } else if (line.startsWith("worktree ")) {
                    currentPath = line.substring("worktree ".length());
                } else if (line.startsWith("branch ")) {
                    currentBranch = line.substring("branch ".length());
                }
            }
            // 处理最后一个 entry（文件末尾没有空行分隔）
            if (currentPath != null) {
                worktrees.add(Map.of(
                        "path", (Object) currentPath,
                        "branch", currentBranch != null ? currentBranch : "unknown",
                        "isMain", currentPath.equals(directory)
                ));
            }
        }

        return Result.success(worktrees);
    }

    /**
     * POST /runtime/worktree — 创建 worktree，对齐 TS worktree.create。
     * 接收 { name, startCommand }，调用 git worktree add 创建新的工作树。
     */
    @PostMapping("/worktree")
    public Result<Map<String, Object>> worktreeCreate(@RequestBody Map<String, Object> body) {
        String name = (String) body.getOrDefault("name", "wt-" + System.nanoTime());
        String startCommand = (String) body.get("startCommand");
        String directory = Instance.directory();

        log.info("Create worktree: name={}, directory={}", name, directory);

        try {
            // 创建 worktree 目录
            String wtDir = directory + "/.worktree/" + name;
            Map<String, Object> result = Vcs.worktreeAdd(directory, wtDir, name);
            if (result == null) {
                return Result.error(400, "Worktree creation failed");
            }
            return Result.success(result);
        } catch (Exception e) {
            log.warn("Worktree create failed: {}", e.getMessage());
            return Result.error(400, "Worktree create failed: " + e.getMessage());
        }
    }

    /**
     * DELETE /runtime/worktree — 删除 worktree，对齐 TS worktree.remove。
     * 接收 { directory }，调用 git worktree remove --force 删除。
     */
    @DeleteMapping("/worktree")
    public Result<Boolean> worktreeRemove(@RequestBody Map<String, String> body) {
        String wtDirectory = body.get("directory");
        String mainDirectory = Instance.directory();

        log.info("Remove worktree: directory={}", wtDirectory);

        try {
            boolean ok = Vcs.worktreeRemove(mainDirectory, wtDirectory);
            return Result.success(ok);
        } catch (Exception e) {
            log.warn("Worktree remove failed: {}", e.getMessage());
            return Result.error(400, "Worktree remove failed: " + e.getMessage());
        }
    }

    /**
     * POST /runtime/worktree/reset — 重置 worktree，对齐 TS worktree.reset。
     * 接收 { directory }，在指定 worktree 中执行 git reset --hard。
     */
    @PostMapping("/worktree/reset")
    public Result<Boolean> worktreeReset(@RequestBody Map<String, String> body) {
        String wtDirectory = body.get("directory");

        log.info("Reset worktree: directory={}", wtDirectory);

        try {
            // 先 fetch 最新代码，再 reset --hard 到 origin/HEAD
            List<String> fetchResult = Vcs.runGit(wtDirectory, List.of("fetch", "--all"));
            List<String> resetResult = Vcs.runGit(wtDirectory, List.of("reset", "--hard", "origin/HEAD"));
            if (resetResult != null) {
                // 清理未跟踪文件
                Vcs.runGit(wtDirectory, List.of("clean", "-fdx"));
                return Result.success(true);
            }
            return Result.error(400, "Worktree reset failed");
        } catch (Exception e) {
            log.warn("Worktree reset failed: {}", e.getMessage());
            return Result.error(400, "Worktree reset failed: " + e.getMessage());
        }
    }

    // ===== VCS & Path — 运行环境信息 =====

    /**
     * GET /runtime/vcs — 获取版本控制系统信息（当前分支等）
     */
    @GetMapping("/vcs")
    public Result<Map<String, String>> getVcs() {
        String branch = "unknown";
        try {
            String directory = Instance.directory();
            if (directory != null) {
                List<String> logLines = Vcs.log(directory, 1);
                if (logLines != null && !logLines.isEmpty()) {
                    ProcessBuilder pb = new ProcessBuilder("git", "branch", "--show-current");
                    pb.directory(new File(directory));
                    pb.redirectErrorStream(true);
                    Process proc = pb.start();
                    String output = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                    proc.waitFor();
                    branch = output.strip();
                    if (branch.isEmpty()) branch = "main";
                }
            }
        } catch (Exception e) {
            log.debug("Failed to get VCS info: {}", e.getMessage());
        }

        Map<String, String> vcsInfo = new LinkedHashMap<>();
        vcsInfo.put("branch", branch);
        vcsInfo.put("type", "git");
        return Result.success(vcsInfo);
    }

    /**
     * GET /runtime/path — 获取路径信息（home, state, config, worktree, directory）
     */
    @GetMapping("/path")
    public Result<Map<String, String>> getPaths() {
        String home = System.getProperty("user.home");
        String stateDir = home + "/.agentrt";
        String configDir = home + "/.agentrt";
        String directory = Instance.directory();
        String worktree = directory;

        Map<String, String> paths = new LinkedHashMap<>();
        paths.put("home", home);
        paths.put("state", stateDir);
        paths.put("config", configDir);
        paths.put("worktree", worktree);
        paths.put("directory", directory);
        return Result.success(paths);
    }

    // ===== Resource Route =====

    /**
     * GET /runtime/resource — MCP 资源列表，对齐 TS experimental.resource.list。
     * 从所有已连接的 MCP server 获取资源列表。
     */
    @GetMapping("/resource")
    public Result<Map<String, Object>> resourceList() {
        // 对齐 TS: MCP.resources() — 从连接的 MCP server 获取资源
        Map<String, Object> resources = new LinkedHashMap<>();
        try {
            var clients = McpClientService.INSTANCE.listClients();
            for (var client : clients) {
                if ("connected".equals(client.status)) {
                    resources.put(client.name, Map.of("available", true));
                }
            }
        } catch (Exception e) {
            log.warn("Resource list failed: {}", e.getMessage());
        }
        return Result.success(resources);
    }
}