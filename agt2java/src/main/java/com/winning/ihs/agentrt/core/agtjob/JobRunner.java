package com.winning.ihs.agentrt.core.agtjob;

/**
 * Job 运行器 — 对应 TS 端 base/job/JobRunner.ts。
 *
 * TS JobRunner 管理 Job 生命周期：
 * - startIfConfigured()：若配置启用则注册并启动 memory daily/longTerm Job
 * - stopAll()：停止所有运行中的 Job，关闭 JobLogFactory
 *
 * Java 适配：测试用途的简化版本。
 * 完整的生产版本会依赖 AgentRTProperties 获取配置，
 * 以及 MemoryDailyJob/MemoryLongTermJob 实现实际 Job。
 *
 * 测试用途：提供直接传入 ScheduleConfig 的最小版本（不依赖 Spring Boot 上下文）。
 */
public class JobRunner {

    /** Job 注册器，管理所有已注册的 Job */
    private final JobRegistry registry;

    /** 默认构造器，使用新的 JobRegistry */
    public JobRunner() {
        this(new JobRegistry());
    }

    /** 指定 JobRegistry 的构造器 */
    public JobRunner(JobRegistry registry) {
        this.registry = registry;
    }

    /**
     * 若配置启用则启动调度 — 对应 TS 端 JobRunner.startIfConfigured()。
     *
     * @param config ScheduleConfig，包含 daily/longTerm 的启用标志
     */
    public void startIfConfigured(ScheduleConfig config) {
        if (config == null) return;  // 配置为空时不启动

        // 检查是否有任何调度项被启用
        boolean anyEnabled = (config.daily != null && config.daily.enabled)
                || (config.longTerm != null && config.longTerm.enabled);
        if (!anyEnabled) return;  // 无启用项时不启动

        // 注册并启动 Memory Daily 调度 Job
        if (config.daily != null && config.daily.enabled) {
            registry.register(new MemoryScheduleJob(
                    "memory.daily", "Memory Daily",
                    config.daily.intervalMinutes, true));
        }

        // 注册并启动 Memory LongTerm 调度 Job
        if (config.longTerm != null && config.longTerm.enabled) {
            registry.register(new MemoryScheduleJob(
                    "memory.longTerm", "Memory LongTerm",
                    config.longTerm.intervalMinutes, true));
        }

        registry.startAll(null);  // 启动所有已注册的 Job
    }

    /**
     * 停止所有运行中的 Job — 对应 TS 端 JobRunner.stopAll()。
     */
    public void stopAll() {
        registry.stopAll();  // 通过注册器停止所有 Job
    }

    /**
     * 获取底层注册器，用于状态检查。
     */
    public JobRegistry getRegistry() {
        return registry;  // 返回内部 JobRegistry 实例
    }

    // ===== ScheduleConfig — 对应 TS 端 memory.schedule 配置结构 =====

    /**
     * 调度配置 — 对应 TS 端 Config.Info.memory.schedule。
     */
    public static class ScheduleConfig {
        public ScheduleEntry daily;        // 每日调度配置
        public ScheduleEntry longTerm;     // 长期调度配置

        public ScheduleConfig() {}

        public ScheduleConfig(ScheduleEntry daily, ScheduleEntry longTerm) {
            this.daily = daily;
            this.longTerm = longTerm;
        }
    }

    // ===== ScheduleEntry — 对应 TS 端调度条目 =====

    /**
     * 调度条目 — 对应 TS 端 Config.Info.memory.schedule.daily/longTerm。
     */
    public static class ScheduleEntry {
        public boolean enabled;            // 是否启用
        public int intervalMinutes;        // 执行间隔（分钟）

        public ScheduleEntry() {}

        public ScheduleEntry(boolean enabled, int intervalMinutes) {
            this.enabled = enabled;
            this.intervalMinutes = intervalMinutes;
        }
    }

    // ===== MemoryScheduleJob — 简化的调度 Job =====

    /**
     * Memory 调度 Job — TS 端 MemoryDailyJob/MemoryLongTermJob 的简化版本。
     * 用于测试，仅追踪是否在运行中。
     */
    static class MemoryScheduleJob implements JobRegistry.Job {
        private final String id;                    // Job 唯一标识
        private final String name;                  // Job 名称
        private final int intervalMinutes;          // 执行间隔（分钟）
        private final boolean enabled;              // 是否启用

        MemoryScheduleJob(String id, String name, int intervalMinutes, boolean enabled) {
            this.id = id;
            this.name = name;
            this.intervalMinutes = intervalMinutes;
            this.enabled = enabled;
        }

        @Override
        public String getId() { return id; }

        @Override
        public String getName() { return name; }

        @Override
        public boolean isEnabled(JobRegistry.JobConfig config) { return enabled; }

        @Override
        public void start() {
            // TS: 实际的 memory 调度实现
            // Java: 简化版 — 仅通过注册器标记为运行中
        }

        @Override
        public void stop() {
            // TS: 实际的清理逻辑
            // Java: 简化版
        }
    }
}