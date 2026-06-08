package com.winning.ihs.agentrt.tools.shell;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.project.Instance;

import java.nio.file.Path;
import java.util.Map;

/**
    * Shell command execution tool — delegates to ProcessBuilder
 */
public class BashTool {

    private static final String PROMPT_EN =
            "Executes a given bash command in a persistent shell session with optional timeout, ensuring proper handling and security measures.\n\n" +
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
            "  - You can specify an optional timeout in milliseconds. If not specified, commands will time out after 120000ms (2 minutes).\n" +
            "  - It is very helpful if you write a clear, concise description of what this command does in 5-10 words.\n" +
            "  - If the output exceeds a certain limit, it will be truncated and the full output will be written to a file. You can use Read with offset/limit to read specific sections or Grep to search the full content. Because of this, you do NOT need to use `head`, `tail`, or other truncation commands to limit output - just run the command directly.\n\n" +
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
            "在持久 shell 会话中执行给定的 bash 命令，支持可选超时，确保正确处理和安全措施。\n\n" +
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
            "  - 可以指定可选的超时时间（毫秒）。未指定时，命令将在 120000ms（2分钟）后超时。\n" +
            "  - 建议用 5-10 个词清晰简洁地描述命令的作用。\n" +
            "  - 如果输出超过一定限制，将被截断，完整输出会写入文件。可以使用 Read 的 offset/limit 参数读取特定部分，或使用 Grep 搜索完整内容。因此，不需要使用 `head`、`tail` 等截断命令来限制输出 — 直接运行命令即可。\n\n" +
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

    /** 根据语言配置返回提示词 */
    public static String prompt() {
        return "zh".equals(AgentRTProp.INSTANCE.getLanguage()) ? PROMPT_ZH : PROMPT_EN;
    }

    public BashTool() { INSTANCE = this; }
    public static volatile BashTool INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(BashTool.class);
    @Tool(name = "bash", description = "Execute a shell command and return stdout, stderr, and exit code")
    public Map<String, Object> execute(
            @ToolParam(description = "The shell command to execute") String command,
            @ToolParam(description = "Timeout in seconds, defaults to 30", required = false) Integer timeout) {
        log.info("=== Tool call: bash === command={}", command);
        try {
            ProcessBuilder pb = new ProcessBuilder("bash", "-c", command);
            pb.directory(Path.of(Instance.directory()).toFile());
            pb.redirectErrorStream(false);
            Process process = pb.start();

            int timeoutSec = timeout != null ? timeout : 30;
            boolean completed = process.waitFor(timeoutSec, java.util.concurrent.TimeUnit.SECONDS);
            if (!completed) {
                process.destroyForcibly();
                return Map.of("exitCode", -1, "stdout", "", "stderr", "Command timed out after " + timeoutSec + "s");
            }

            String stdout = new String(process.getInputStream().readAllBytes());
            String stderr = new String(process.getErrorStream().readAllBytes());
            int exitCode = process.exitValue();
            return Map.of("exitCode", exitCode, "stdout", stdout, "stderr", stderr);
        } catch (Exception e) {
            log.error("bash error: {}", e.getMessage());
            return Map.of("exitCode", -1, "stdout", "", "stderr", "Command execution failed: " + e.getMessage());
        }
    }

    /**
        * ToolDef.define() — returns ToolDef.Info with JSON Schema for parameters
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
                    "timeout": { "type": "number", "description": "Timeout in seconds, defaults to 30", "default": 30 }
                  },
                  "required": ["command"]
                }
                """,
                PROMPT_EN,
                PROMPT_ZH);
    }

}
