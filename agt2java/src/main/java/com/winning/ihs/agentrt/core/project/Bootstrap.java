package com.winning.ihs.agentrt.core.project;

/**
 * 项目初始化 — 对应 TS 端 project/Bootstrap.ts。
 *
 * TS Bootstrap 初始化项目：
 * - 创建项目目录、设置配置
 * - 在运行时中注册项目
 *
 * Java 适配：结构化一对一对齐。
 */
public class Bootstrap {

    /** 构造时注册全局单例 */
    public Bootstrap() { INSTANCE = this; }
    /** 全局单例引用 */
    public static volatile Bootstrap INSTANCE;  // volatile 保证多线程可见性


    /**
     * Initialize project — mirrors TS Bootstrap.init().
     */

    public Project init(String projectDirectory) {
        Project project = new Project();
        project.setId(java.util.UUID.randomUUID().toString());
        project.setDirectory(projectDirectory);
        project.setName(projectDirectory.substring(projectDirectory.lastIndexOf('/') + 1));
        project.setInitialized(true);
        return project;
    }

    /**
     * Load existing project — mirrors TS Bootstrap.load().
     */
    public Project load(String projectDirectory) {
        Project project = new Project();
        project.setDirectory(projectDirectory);
        project.setName(projectDirectory.substring(projectDirectory.lastIndexOf('/') + 1));
        project.setInitialized(true);
        return project;
    }
}