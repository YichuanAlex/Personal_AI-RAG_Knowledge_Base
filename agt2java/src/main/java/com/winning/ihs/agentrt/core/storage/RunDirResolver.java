package com.winning.ihs.agentrt.core.storage;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DeploymentConfig;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 运行目录路径解析器 — 从 {@code deployment.rootDir} 统一派生所有运行路径。
 *
 * <p>所有子路径（data/logs/memory/tool-output/jobLog）从 rootDir 自动派生，
 * 显式配置的子路径优先于派生值（向后兼容）。</p>
 *
 * <p>相对路径统一用 {@code AGENTRT_CONFIG} 环境变量锚定，
 * 不依赖 {@code user.dir}（避免不同启动方式产生不同的路径）。</p>
 */
public class RunDirResolver {

    /** 默认 rootDir */
    public static final String DEFAULT_ROOT_DIR = ".run";

    // ===== 根目录解析 =====

    /** 解析 rootDir 为绝对路径 */
    public static Path resolveRootDir(AgentRTProp props) {
        String rootDir = DEFAULT_ROOT_DIR;

        // 读取 deployment.rootDir 配置
        if (props != null && props.getDeployment() != null) {
            String configured = props.getDeployment().getRootDir();
            if (configured != null && !configured.isBlank()) {
                rootDir = configured;
            }
        }

        return resolveToAbsolute(rootDir);
    }

    /** 解析相对路径为绝对路径 — AGENTRT_CONFIG 锚定优先，否则 user.dir */
    static Path resolveToAbsolute(String path) {
        Path p = Path.of(path);
        if (p.isAbsolute()) {
            return p.normalize();
        }

        // AGENTRT_CONFIG 环境变量锚定（如指向 YAML 配置文件，取其父目录）
        String configRoot = System.getenv("AGENTRT_CONFIG");
        if (configRoot != null && !configRoot.isBlank()) {
            Path root = Path.of(configRoot);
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

    private static String standaloneGet(AgentRTProp props, String key) {
        if (props == null || props.getDeployment() == null) return null;
        var standalone = props.getDeployment().getStandalone();
        if (standalone == null) return null;
        Object val = standalone.get(key);
        return val != null && !String.valueOf(val).isBlank() ? String.valueOf(val) : null;
    }

    /** 解析 session 目录 — standalone.sessionDir 或 {rootDir}/data */
    public static Path resolveSessionDir(AgentRTProp props) {
        String explicit = standaloneGet(props, "sessionDir");
        if (explicit != null) return resolveToAbsolute(explicit);
        return resolveRootDir(props).resolve("data");
    }

    /** 解析 memory 目录 — standalone.memoryDir 或 {rootDir}/data/memory */
    public static Path resolveMemoryDir(AgentRTProp props) {
        String explicit = standaloneGet(props, "memoryDir");
        if (explicit != null) return resolveToAbsolute(explicit);
        return resolveRootDir(props).resolve("data").resolve("memory");
    }

    /** 解析 toolOutput 目录 — standalone.toolOutputDir 或 {rootDir}/data/tool-output */
    public static Path resolveToolOutputDir(AgentRTProp props) {
        String explicit = standaloneGet(props, "toolOutputDir");
        if (explicit != null) return resolveToAbsolute(explicit);
        return resolveRootDir(props).resolve("data").resolve("tool-output");
    }

    /** 解析日志目录 — logs.app.dir 或 {rootDir}/logs */
    public static Path resolveLogDir(AgentRTProp props) {
        if (props != null && props.getLogs() != null && props.getLogs().getApp() != null) {
            String configured = props.getLogs().getApp().getDir();
            if (configured != null && !configured.isBlank()) {
                return resolveToAbsolute(configured);
            }
        }
        return resolveRootDir(props).resolve("logs");
    }

    /** 解析 jobLog 目录 — standalone.jobLogDir 或 {rootDir}/logs/jobLog */
    public static Path resolveJobLogDir(AgentRTProp props) {
        String explicit = standaloneGet(props, "jobLogDir");
        if (explicit != null) return resolveToAbsolute(explicit);
        return resolveRootDir(props).resolve("logs").resolve("jobLog");
    }

    // ===== 辅助 =====

    /** 返回 rootDir 的 basename（如 ".run"），供 ListTool 排除模式使用 */
    public static String rootDirName(AgentRTProp props) {
        String rootDir = DEFAULT_ROOT_DIR;
        if (props != null && props.getDeployment() != null) {
            String configured = props.getDeployment().getRootDir();
            if (configured != null && !configured.isBlank()) {
                rootDir = configured;
            }
        }
        return Path.of(rootDir).getFileName().toString();
    }
}