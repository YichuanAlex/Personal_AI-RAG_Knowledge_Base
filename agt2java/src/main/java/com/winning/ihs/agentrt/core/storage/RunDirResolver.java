package com.winning.ihs.agentrt.core.storage;

import com.winning.ihs.agentrt.core.config.AgentRTProp;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 运行目录路径解析器 — 从全局 {@code rootDir} 统一派生所有运行路径。
 *
 * <p>相对路径锚定顺序：{@code AGENTRT_RUN_ROOT}（仅默认 {@code .run}）→
 * {@code AGENTRT_CONFIG} → {@code user.dir}。</p>
 */
public class RunDirResolver {

    /** 默认 rootDir */
    public static final String DEFAULT_ROOT_DIR = ".run";

    /** devctl / 部署脚本注入的运行目录（指向仓库根的 {@code .run}） */
    static final String ENV_RUN_ROOT = "AGENTRT_RUN_ROOT";

    /** 配置文件锚点（指向 agentrt 配置文件或其父目录） */
    static final String ENV_CONFIG = "AGENTRT_CONFIG";

    // ===== 根目录解析 =====

    /** 解析 rootDir 为绝对路径 */
    public static Path resolveRootDir(AgentRTProp props) {
        String rootDir = DEFAULT_ROOT_DIR;

        // 读取全局 rootDir 配置
        if (props != null) {
            String configured = props.getRootDir();
            if (configured != null && !configured.isBlank()) rootDir = configured;
        }

        return resolveToAbsolute(rootDir);
    }

    /** 解析相对路径为绝对路径 */
    static Path resolveToAbsolute(String path) {
        return resolveToAbsolute(path, System.getenv(ENV_RUN_ROOT), System.getenv(ENV_CONFIG));
    }

    /** 包内/同包测试用 — 可注入环境变量值 */
    static Path resolveToAbsolute(String path, String runRootEnv, String configEnv) {
        Path p = Path.of(path);
        if (p.isAbsolute()) {
            return p.normalize();
        }

        if (DEFAULT_ROOT_DIR.equals(path) && runRootEnv != null && !runRootEnv.isBlank()) {
            return Path.of(runRootEnv).normalize();
        }

        if (configEnv != null && !configEnv.isBlank()) {
            Path root = Path.of(configEnv);
            if (Files.isRegularFile(root)) {
                root = root.getParent();
            }
            if (root != null) {
                return root.resolve(p).normalize();
            }
        }

        return Path.of(System.getProperty("user.dir")).resolve(p).normalize();
    }

    // ===== 子路径派生 =====

    /** 解析 session 目录 — {rootDir}/data */
    public static Path resolveSessionDir(AgentRTProp props) {
        return resolveRootDir(props).resolve("data");
    }

    /** 解析 memory 目录 — {rootDir}/data/memory */
    public static Path resolveMemoryDir(AgentRTProp props) {
        return resolveRootDir(props).resolve("data").resolve("memory");
    }

    /** 解析 toolOutput 目录 — {rootDir}/data/tool-output */
    public static Path resolveToolOutputDir(AgentRTProp props) {
        return resolveRootDir(props).resolve("data").resolve("tool-output");
    }

    /** 解析日志目录 — {rootDir}/logs */
    public static Path resolveLogDir(AgentRTProp props) {
        return resolveRootDir(props).resolve("logs");
    }

    /** 解析 jobLog 目录 — {rootDir}/logs/jobLog */
    public static Path resolveJobLogDir(AgentRTProp props) {
        return resolveRootDir(props).resolve("logs").resolve("jobLog");
    }

    // ===== 辅助 =====

    /** 返回 rootDir 的 basename（如 ".run"），供 ListTool 排除模式使用 */
    public static String rootDirName(AgentRTProp props) {
        String rootDir = DEFAULT_ROOT_DIR;
        if (props != null) {
            String configured = props.getRootDir();
            if (configured != null && !configured.isBlank()) rootDir = configured;
        }
        return Path.of(rootDir).getFileName().toString();
    }
}