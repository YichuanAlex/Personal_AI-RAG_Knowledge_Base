package com.winning.ihs.agentrt.core.agtjob;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * Job 注册器 — 对应 TS 端 base/job/JobRegistry.ts。
 *
 * TS JobRegistry 管理已注册的 Job：
 * - register(job) — 注册 Job，ID 重复时发出警告
 * - startAll(config) — 启用并启动所有 Job，追踪运行状态
 * - stopAll() — 停止运行中的 Job，移除运行状态
 * - getStatus() — 列出所有 Job 及运行状态
 *
 * Java 适配：纯实例方法（非静态单例），不使用 DI，不使用 Spring。
 * 使用内部 Job 接口和 JobConfig 接口对应 TS 端 JobTypes。
 */
public class JobRegistry {

    /** 已注册的 Job 映射表，按 ID 存储 */
    private final Map<String, Job> jobs = new java.util.LinkedHashMap<>();
    /** 当前运行中的 Job ID 集合 */
    private final HashSet<String> running = new HashSet<>();

    /**
     * 注册一个 Job — 对应 TS 端 JobRegistry.register(job)。
     * 若 Job ID 已存在则发出警告并跳过。
     */
    public void register(Job job) {
        if (jobs.containsKey(job.getId())) {  // 检查 ID 是否已注册
            // TS: log.warn("job already registered", { id: job.id })
            return;  // 已存在时跳过注册
        }
        jobs.put(job.getId(), job);  // 注册新 Job
    }

    /**
     * 启动所有已启用的 Job — 对应 TS 端 JobRegistry.startAll(config)。
     * 捕获启动异常，不会标记为运行中。
     */
    public void startAll(JobConfig config) {
        for (Job job : jobs.values()) {
            if (job.isEnabled(config)) {  // 检查 Job 是否在给定配置下启用
                try {
                    job.start();  // 启动 Job
                    running.add(job.getId());  // 将 Job ID 加入运行中集合
                } catch (Exception e) {
                    // TS: log.error("job start failed", { id: job.id, error: String(e) }) — 启动失败时不标记运行
                }
            }
        }
    }

    /**
     * 停止所有运行中的 Job — 对应 TS 端 JobRegistry.stopAll()。
     * 捕获停止异常，但仍从运行集合中移除。
     */
    public void stopAll() {
        for (Job job : jobs.values()) {
            if (running.contains(job.getId())) {  // 仅停止运行中的 Job
                try {
                    job.stop();  // 停止 Job
                } catch (Exception e) {
                    // TS: log.error("job stop failed", { id: job.id, error: String(e) }) — 停止异常不影响移除
                } finally {
                    running.remove(job.getId());  // 无论停止是否成功，都从运行集合中移除
                }
            }
        }
    }

    /**
     * 获取所有已注册 Job 的状态 — 对应 TS 端 JobRegistry.getStatus()。
     *
     * @return 每个 Job 的 {id, name, running} 状态列表
     */
    public List<JobStatus> getStatus() {
        List<JobStatus> result = new ArrayList<>();
        for (Job job : jobs.values()) {
            // 为每个 Job 构建状态条目
            result.add(new JobStatus(job.getId(), job.getName(), running.contains(job.getId())));
        }
        return result;
    }

    // ===== Job 接口 — 对应 TS 端 JobTypes.Job =====

    /**
     * 所有 Job 的基础接口 — 对应 TS 端 abstract class Job。
     */
    public interface Job {
        String getId();                  // 获取 Job 的唯一标识
        String getName();                // 获取 Job 的名称
        boolean isEnabled(JobConfig config);  // 检查 Job 在给定配置下是否启用
        void start();                    // 启动 Job
        void stop();                     // 停止 Job
    }

    // ===== JobConfig 接口 — 对应 TS 端 JobTypes.JobConfig =====

    /**
     * 最小化的配置接口，供 job.isEnabled() 使用 — 对应 TS 端 JobConfig。
     */
    public interface JobConfig {
        // 占位接口 — Job 可实现自己的配置结构
    }

    // ===== JobStatus — 对应 TS 端 getStatus() 返回类型 =====

    /**
     * 已注册 Job 的状态条目 — 对应 TS 端 getStatus() 返回结构。
     */
    public static class JobStatus {
        private final String id;          // Job 唯一标识
        private final String name;        // Job 名称
        private final boolean running;    // 是否运行中

        public JobStatus(String id, String name, boolean running) {
            this.id = id;
            this.name = name;
            this.running = running;
        }

        public String getId() { return id; }
        public String getName() { return name; }
        public boolean isRunning() { return running; }

        @Override
        public String toString() {
            return "JobStatus{id='" + id + "', name='" + name + "', running=" + running + "}";
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            JobStatus that = (JobStatus) o;
            return java.util.Objects.equals(id, that.id)
                    && java.util.Objects.equals(name, that.name)
                    && running == that.running;
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(id, name, running);
        }
    }
}