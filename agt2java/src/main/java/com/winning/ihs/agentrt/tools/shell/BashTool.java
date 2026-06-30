package com.winning.ihs.agentrt.tools.shell;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.tools.file.FsPathHelper;
import com.winning.ihs.agentrt.core.gurad.DgSpacePathGuard;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Shell command execution tool — delegates to ProcessBuilder.
 */
public class BashTool extends ShellTool {

    private static final String PROMPT_EN =
            "Executes a given bash command in a fresh subprocess (each call is independent — no shared shell state between calls).\n\n" +
            "All commands run in the working directory by default. Use the `workdir` parameter if you need to run a command in a different directory. AVOID using `cd <directory> && <command>` patterns - use `workdir` instead.\n\n" +
            "IMPORTANT: This tool is for terminal operations like git, npm, docker, etc. DO NOT use it for file operations (reading, writing, editing, searching, finding files) - use the specialized tools for this instead.\n\n" +
            "Before executing the command, please follow these steps:\n\n" +
            "1. Directory Verification:\n" +
            "   - If the command will create new directories or files, first use `ls` to verify the parent directory exists and is the correct location\n" +
            "   - For example, before running \"mkdir foo/bar\", first use `ls` to check that \"foo\" exists and is the intended parent directory\n\n" +
            "2. Command Execution:\n" +
            "   - Always quote file paths that contain spaces with double quotes (e.g., rm \"path with spaces/file.txt\")\n" +
            "   - After ensuring proper quoting, execute the command.\n" +
            "   - Capture the output of the command.\n\n" +
            "Usage notes:\n" +
            "  - The command argument is required.\n" +
            "  - You can specify an optional timeout in seconds (`timeout`). If not specified, commands time out after 120 seconds.\n" +
            "  - Use `workdir` (absolute directory path) to run in a different folder; do NOT use `cd dir && cmd`.\n" +
            "  - If the output exceeds a certain limit, it will be truncated and the full output may be written to a file. Use Read or Grep to inspect the saved file. Because of this, you do NOT need to use `head`, `tail`, or other truncation commands to limit output - just run the command directly.\n\n" +
            "  - Avoid using Bash with the `find`, `grep`, `cat`, `head`, `tail`, `sed`, `awk`, or `echo` commands, unless explicitly instructed or when these commands are truly necessary for the task. Instead, always prefer using the dedicated tools for these commands:\n" +
            "    - File search: Use Glob (NOT find or ls)\n" +
            "    - Content search: Use Grep (NOT grep or rg)\n" +
            "    - Read files: Use Read (NOT cat/head/tail)\n" +
            "    - Edit files: Use Edit (NOT sed/awk)\n" +
            "    - Write files: Use Write (NOT echo >/cat <<EOF)\n" +
            "    - Communication: Output text directly (NOT echo/printf)\n" +
            "  - When issuing multiple commands:\n" +
            "    - If the commands are independent and can run in parallel, make multiple Bash tool calls in a single message.\n" +
            "    - If the commands depend on each other and must run sequentially, use a single Bash call with '&&' to chain them together.\n" +
            "    - Use ';' only when you need to run commands sequentially but don't care if earlier commands fail\n" +
            "    - DO NOT use newlines to separate commands (newlines are ok in quoted strings)\n" +
            "  - AVOID using `cd <directory> && <command>`. Use the `workdir` parameter to change directories instead.\n\n" +
            "Git Safety Protocol:\n" +
            "- NEVER update the git config\n" +
            "- NEVER run destructive/irreversible git commands (like push --force, hard reset, etc) unless the user explicitly requests them\n" +
            "- NEVER skip hooks (--no-verify, --no-gpg-sign, etc) unless the user explicitly requests it\n" +
            "- NEVER run force push to main/master, warn the user if they request it\n" +
            "- CRITICAL: Always create NEW commits rather than amending, unless the user explicitly requests a git amend\n" +
            "- NEVER commit changes unless the user explicitly asks you to. It is VERY IMPORTANT to only commit when explicitly asked.";

    private static final String PROMPT_ZH =
            "在独立的 bash 子进程中执行命令（每次调用相互独立，没有跨调用的 shell 状态）。\n\n" +
            "所有命令默认在工作目录中运行。如果需要在不同目录中运行命令，请使用 `workdir` 参数。避免使用 `cd <directory> && <command>` 模式 — 请改用 `workdir`。\n\n" +
            "重要提示：此工具用于终端操作，如 git、npm、docker 等。不要用它进行文件操作（读取、写入、编辑、搜索、查找文件）— 请使用专用工具。\n\n" +
            "执行命令前，请遵循以下步骤：\n\n" +
            "1. 目录验证：\n" +
            "   - 如果命令将创建新的目录或文件，首先使用 `ls` 确认父目录存在且是正确的位置\n" +
            "   - 例如，在运行 \"mkdir foo/bar\" 之前，先用 `ls` 检查 \"foo\" 是否存在\n\n" +
            "2. 命令执行：\n" +
            "   - 包含空格的文件路径始终用双引号括起来（例如 rm \"path with spaces/file.txt\"）\n" +
            "   - 确保正确引用后，执行命令。\n" +
            "   - 捕获命令输出。\n\n" +
            "使用说明：\n" +
            "  - command 参数是必填的。\n" +
            "  - 可指定可选超时时间（秒，`timeout`）。未指定时，命令在 120 秒后超时。\n" +
            "  - 使用 `workdir`（绝对目录路径）切换工作目录；不要用 `cd dir && cmd`。\n" +
            "  - 如果输出超过一定限制，将被截断，完整输出可能写入文件。请用 Read 或 Grep 查看保存的文件。因此，不需要使用 `head`、`tail` 等截断命令 — 直接运行命令即可。\n\n" +
            "  - 避免使用 Bash 执行 `find`、`grep`、`cat`、`head`、`tail`、`sed`、`awk` 或 `echo` 命令，除非明确指示或确实需要。请优先使用专用工具：\n" +
            "    - 文件搜索：使用 Glob（而非 find 或 ls）\n" +
            "    - 内容搜索：使用 Grep（而非 grep 或 rg）\n" +
            "    - 读取文件：使用 Read（而非 cat/head/tail）\n" +
            "    - 编辑文件：使用 Edit（而非 sed/awk）\n" +
            "    - 写入文件：使用 Write（而非 echo >/cat <<EOF）\n" +
            "    - 通信：直接输出文本（而非 echo/printf）\n" +
            "  - 执行多个命令时：\n" +
            "    - 如果命令相互独立且可并行运行，在一条消息中发起多个 Bash 工具调用\n" +
            "    - 如果命令相互依赖且必须顺序运行，用 '&&' 链接在单个 Bash 调用中\n" +
            "    - 仅当不在乎前一个命令是否失败时才使用 ';' 分隔\n" +
            "    - 不要用换行符分隔命令（引号字符串内的换行符除外）\n" +
            "  - 避免使用 `cd <directory> && <command>`。请使用 `workdir` 参数切换目录。\n\n" +
            "Git 安全协议：\n" +
            "- 不要更新 git config\n" +
            "- 不要执行破坏性/不可逆的 git 命令（如 push --force、hard reset 等），除非用户明确要求\n" +
            "- 不要跳过钩子（--no-verify、--no-gpg-sign 等），除非用户明确要求\n" +
            "- 不要对 main/master 执行 force push，如果用户要求则发出警告\n" +
            "- 关键：始终创建新提交而非修改现有提交，除非用户明确要求 amend\n" +
            "- 不要在用户未明确要求时提交更改。仅在明确要求时才提交。";

    @Deprecated
    public static String prompt() {
        return legacyPrompt(PROMPT_EN, PROMPT_ZH);
    }


    @Override
    public ToolInfo info() {
        return define();
    }


    public BashTool() { INSTANCE = this; }
    public static volatile BashTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(BashTool.class);
    /** 单次 stdout/stderr 最大读取字节数，防止大输出 OOM */
    public static final int MAX_OUTPUT_BYTES = 10 * 1024 * 1024;
    /** 超时后等待进程退出的宽限秒数 */
    private static final int DESTROY_GRACE_SECONDS = 5;

    /**
     * 专用 stdout/stderr drain 线程池 — 守护线程、按需伸缩、60s 回收空闲线程。
     * 不占用 ForkJoinPool.commonPool，避免大量并发 bash 时拖垮公共池/造成假死。
     */
    private static final java.util.concurrent.ExecutorService DRAIN_POOL =
            new java.util.concurrent.ThreadPoolExecutor(
                    0, Integer.MAX_VALUE,
                    60L, java.util.concurrent.TimeUnit.SECONDS,
                    new java.util.concurrent.SynchronousQueue<>(),
                    new DrainThreadFactory());

    private static final class DrainThreadFactory implements java.util.concurrent.ThreadFactory {
        private final java.util.concurrent.atomic.AtomicInteger seq = new java.util.concurrent.atomic.AtomicInteger();

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "bash-drain-" + seq.incrementAndGet());
            t.setDaemon(true);
            return t;
        }
    }

    @Tool(name = "bash", description = "Execute a shell command and return stdout, stderr, and exit code")
    public Map<String, Object> execute(
            @ToolParam(description = "The shell command to execute") String command,
            @ToolParam(description = "Timeout in seconds, defaults to 120", required = false) Integer timeout,
            @ToolParam(description = "Working directory for the command, defaults to session workspace", required = false) String workdir) {
        log.info("=== Tool call: bash === command={}", command);
        if (command == null || command.isBlank()) {
            return Map.of("exitCode", -1, "stdout", "", "stderr", "Command is required");
        }
        Process process = null;
        try {
            Path cwd = resolveWorkingDirectory(workdir);
            if (cwd == null) {
                return Map.of("exitCode", -1, "stdout", "", "stderr", "Invalid workdir: " + workdir);
            }
            ProcessBuilder pb = new ProcessBuilder("bash", "-c", command);
            pb.directory(cwd.toFile());
            pb.redirectErrorStream(false);
            process = pb.start();
            Process proc = process;
            CompletableFuture<String> stdoutFuture = CompletableFuture.supplyAsync(() -> readStream(proc.getInputStream()), DRAIN_POOL);
            CompletableFuture<String> stderrFuture = CompletableFuture.supplyAsync(() -> readStream(proc.getErrorStream()), DRAIN_POOL);

            int timeoutSec = timeout != null ? timeout : 120;
            boolean completed = process.waitFor(timeoutSec, java.util.concurrent.TimeUnit.SECONDS);
            if (!completed) {
                closeProcessStreams(process);
                process.destroyForcibly();
                process.waitFor(DESTROY_GRACE_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
                String stdout = stdoutFuture.getNow("");
                String stderr = stderrFuture.getNow("");
                String timeoutMessage = "Command timed out after " + timeoutSec + "s";
                return Map.of(
                        "exitCode", -1,
                        "stdout", stdout,
                        "stderr", stderr.isBlank() ? timeoutMessage : stderr + "\n" + timeoutMessage);
            }

            String stdout = stdoutFuture.join();
            String stderr = stderrFuture.join();
            int exitCode = process.exitValue();
            return Map.of("exitCode", exitCode, "stdout", stdout, "stderr", stderr);
        } catch (Exception e) {
            log.error("bash error: {}", e.getMessage());
            return Map.of("exitCode", -1, "stdout", "", "stderr", "Command execution failed: " + e.getMessage());
        } finally {
            if (process != null && process.isAlive()) {
                closeProcessStreams(process);
                process.destroyForcibly();
            }
        }
    }

    private Path resolveWorkingDirectory(String workdir) {
        // 默认 cwd 对齐会话工作空间（与 env workspace、list/write 一致），
        // fallback 到 Instance.directory()。
        String sessionDir = RequestCtx.sessionDirectory();
        Path defaultCwd = (sessionDir != null && !sessionDir.isBlank()
                && java.nio.file.Files.isDirectory(Path.of(sessionDir)))
                ? Path.of(sessionDir).toAbsolutePath().normalize()
                : Path.of(Instance.directory()).toAbsolutePath().normalize();
        if (workdir == null || workdir.isBlank()) {
            return defaultCwd;
        }
        // workdir 必须落在允许的读根（workspace/materials/dgspace）之下，
        // 拒绝工作空间与物料空间之外的目录（与 list/glob/read 一致）。
        try {
            Path resolved = FsPathHelper.resolveReadRoot(workdir);
            return java.nio.file.Files.isDirectory(resolved) ? resolved : null;
        } catch (DgSpacePathGuard.ForbiddenPathException e) {
            return null;
        }
    }

    private void closeProcessStreams(Process process) {
        try {
            process.getInputStream().close();
        } catch (IOException ignored) {
        }
        try {
            process.getOutputStream().close();
        } catch (IOException ignored) {
        }
        try {
            process.getErrorStream().close();
        } catch (IOException ignored) {
        }
    }

    private String readStream(InputStream stream) {
        try (stream) {
            byte[] data = stream.readNBytes(MAX_OUTPUT_BYTES + 1);
            if (data.length > MAX_OUTPUT_BYTES) {
                return new String(data, 0, MAX_OUTPUT_BYTES, StandardCharsets.UTF_8)
                        + "\n...(output truncated at " + MAX_OUTPUT_BYTES + " bytes)";
            }
            return new String(data, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    /**
     * ToolDef.define() — returns ToolDef.Info with JSON Schema for parameters.
     */
    public static ToolInfo define() {
        return ToolDefintion.define(
                "bash",
                "Execute a shell command and return stdout, stderr, and exit code",
                """
                {
                  "type": "object",
                  "properties": {
                    "command": { "type": "string", "description": "The shell command to execute" },
                    "timeout": { "type": "number", "description": "Timeout in seconds, defaults to 120", "default": 120 },
                    "workdir": { "type": "string", "description": "Working directory for the command, defaults to session workspace" }
                  },
                  "required": ["command"]
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }

}
