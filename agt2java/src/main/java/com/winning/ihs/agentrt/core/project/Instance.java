package com.winning.ihs.agentrt.core.project;


import java.util.Map;

/**
 * 项目实例（全局状态） — 对应 TS 端 project/Instance.ts。
 *
 * TS Instance 表示当前项目实例：
 * - 单例持有项目状态、配置、运行时数据
 *
 * Java 适配：结构化一对一对齐。Spring 管理单例作用域。
 */
public class Instance {

    private Project project;                    // 关联的项目对象
    private String projectDirectory;            // 项目目录路径
    private Map<String, Object> globalState = Map.of();  // 全局状态
    private boolean loaded = false;             // 是否已加载

    /**
     * 获取单例实例 — 对应 TS 端 Instance（全局单例）。
     */
    private static final Instance INSTANCE = new Instance();  // 饿汉式单例

    public static Instance get() {
        return INSTANCE;
    }

    /**
     * 重置实例 — 对应 TS 端 Instance.reset()。
     */
    public void reset() {
        this.project = null;                    // 清空项目引用
        this.projectDirectory = null;           // 清空项目目录
        this.globalState = Map.of();            // 重置全局状态
        this.loaded = false;                    // 标记为未加载
    }


    /** 默认无参构造器 */
    public Instance() { }

    public Project getProject() { return this.project; }

    public void setProject(Project project) { this.project = project; }

    public String getProjectDirectory() { return projectDirectory; }
    public void setProjectDirectory(String projectDirectory) { this.projectDirectory = projectDirectory; }

    /**
     * 当前智能体工作目录 — 对齐 TS {@code Instance.directory}。
     * 优先请求上下文（{@link InstanceContext}），其次实例字段，最后才回退 JVM {@code user.dir}。
     */
    public static String directory() {
        String fromCtx = InstanceContext.get();
        if (fromCtx != null && !fromCtx.isBlank()) {
            return fromCtx;
        }
        String fromField = get().getProjectDirectory();
        if (fromField != null && !fromField.isBlank()) {
            return fromField;
        }
        return System.getProperty("user.dir");
    }

    /**
     * 工作树根目录 — 对齐 TS {@code Instance.worktree}。
     * 当前简化实现：直接返回 directory()。
     * TS 中 git 项目时回退到 common dir 父目录，非 git 时为 "/"。
     */
    public static String worktree() {
        // 简化：直接返回工作目录（后续可补 git 检测逻辑）
        return directory();
    }
    /** 获取全局状态 */
    public Map<String, Object> getGlobalState() { return globalState; }

}