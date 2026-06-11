package com.winning.ihs.agentrt.core.project;

/**
 * 环境信息 — 对应 TS 端 project/Environment.ts。
 *
 * TS Environment 收集运行时环境信息：
 * - 操作系统、Shell、Git 版本、Node 版本、项目路径
 *
 * Java 适配：使用 System 属性获取环境信息的结构化对齐。
 */
public class Environment {

    private String osName;              // 操作系统名称
    private String osVersion;           // 操作系统版本
    private String shell;               // Shell 类型
    private String javaVersion;         // Java 版本
    private String projectPath;         // 项目路径
    private String homeDir;             // 用户主目录
    private boolean initialized;        // 是否已初始化

    /**
     * 收集当前环境信息 — 对应 TS 端 Environment.collect()。
     */
    public static Environment collect() {
        Environment env = new Environment();
        env.setOsName(System.getProperty("os.name"));          // 获取操作系统名称
        env.setOsVersion(System.getProperty("os.version"));     // 获取操作系统版本
        env.setShell(System.getenv("SHELL"));                   // 获取 Shell 环境变量
        env.setJavaVersion(System.getProperty("java.version")); // 获取 Java 版本
        env.setHomeDir(System.getProperty("user.home"));        // 获取用户主目录
        env.setInitialized(true);                               // 标记为已初始化
        return env;
    }

    /** 默认无参构造器 */
    public Environment() { }

    // --- getter/setter ---
    public void setOsName(String osName) { this.osName = osName; }
    public String getOsVersion() { return osVersion; }
    public void setOsVersion(String osVersion) { this.osVersion = osVersion; }
    public String getShell() { return shell; }
    public void setShell(String shell) { this.shell = shell; }
    public String getJavaVersion() { return javaVersion; }
    public void setJavaVersion(String javaVersion) { this.javaVersion = javaVersion; }
    public String getProjectPath() { return projectPath; }
    public void setProjectPath(String projectPath) { this.projectPath = projectPath; }
    public String getHomeDir() { return homeDir; }
    public void setHomeDir(String homeDir) { this.homeDir = homeDir; }
    public boolean isInitialized() { return initialized; }
    public void setInitialized(boolean initialized) { this.initialized = initialized; }
}