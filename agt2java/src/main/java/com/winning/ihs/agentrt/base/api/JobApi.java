package com.winning.ihs.agentrt.base.api;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.tools.job.JobDialogOperations;

import java.util.List;

/**
 * 定时任务 API — 宿主应用通过此接口管理 AgentRT 的 Job 定义和执行，无需 HTTP。
 *
 * <p>提供 JobDef 管理、手动触发、Todo 查询和中止能力：
 * <ul>
 *   <li>{@link #listDefs} — 列出所有 JobDef（可选 scope 过滤）</li>
 *   <li>{@link #getByKey} — 按 jobKey 查单个 JobDef</li>
 *   <li>{@link #trigger} — 手动触发 Job 执行，返回 todoId</li>
 *   <li>{@link #killTodo} — 中止正在运行的 Todo</li>
 *   <li>{@link #registerDef} — 注册或更新 JobDef</li>
 *   <li>{@link #removeDef} — 删除 JobDef</li>
 *   <li>{@link #enableDef} — 启用/禁用 JobDef</li>
 *   <li>{@link #listTodosByJobKey} — 查某 Job 下所有 Todo</li>
 *   <li>{@link #listRunningTodos} — 查所有正在运行的 Todo</li>
 * </ul></p>
 *
 * <p>DB 模式下委托 MyBatis Mapper，Disk 模式下委托 DiskJobStore（JSON 文件存储）。</p>
 *
 * <p>线程安全：所有方法可从任意线程调用。</p>
 */
public interface JobApi {

    // ── 查询 JobDef ──

    /**
     * 列出所有 JobDef — 可选按 scope 过滤。
     *
     * @param scope 作用域过滤（null = 所有 scope）
     * @return JobDef 列表
     */
    List<JobDef> listDefs(String scope);

    /**
     * 按 jobKey 查单个 JobDef。
     *
     * @param jobKey Job 唯一键（格式 source:scope:name）
     * @return JobDef；不存在时返回 null
     */
    JobDef getByKey(String jobKey);

    // ── 查询 Todo ──

    /**
     * 按 ID 查单个 Todo。
     *
     * @param todoId Todo ID
     * @return JobTodo；不存在时返回 null
     */
    JobTodo getTodoById(String todoId);

    /**
     * 查某 Job 下所有 Todo（pending + running + completed + failed 等）。
     *
     * @param jobKey Job 唯一键
     * @return Todo 列表
     */
    List<JobTodo> listTodosByJobKey(String jobKey);

    /**
     * 查某 Job 下全部状态的 Todo（含 pending/running/终态）— 用于执行历史与 lastRun。
     */
    List<JobTodo> listAllTodosByJobKey(String jobKey);

    /**
     * 查所有正在运行的 Todo。
     *
     * @return running Todo 列表
     */
    List<JobTodo> listRunningTodos();

    // ── 触发 ──

    /**
     * 手动触发 Job — 创建一条 pending Todo，由调度器自动认领执行。
     *
     * @param jobKey Job 唯一键（必须存在且 enabled=1）
     * @return 创建的 Todo ID
     * @throws IllegalArgumentException jobKey 不存在或已禁用时抛出
     */
    String trigger(String jobKey);

    // ── 中止 ──

    /**
     * 中止正在运行的 Todo — 将状态改为 killed，并请求中止底层 prompt session。
     *
     * @param todoId Todo ID
     * @return true 表示中止成功；false 表示 Todo 不存在或不在 running 状态
     */
    boolean killTodo(String todoId);

    // ── JobDef 管理 ──

    /**
     * 注册或更新 JobDef — upsert 语义，相同 jobKey 时更新。
     *
     * @param def JobDef 对象（jobKey 必填）
     * @return 注册后的 JobDef（含自动填充字段）
     */
    JobDef registerDef(JobDef def);

    /**
     * 删除 JobDef — 同时清理关联的 pending Todo。
     *
     * @param jobKey Job 唯一键
     * @return true 表示删除成功；false 表示 jobKey 不存在
     */
    boolean removeDef(String jobKey);

    /**
     * 启用/禁用 JobDef。
     *
     * @param jobKey  Job 唯一键
     * @param enabled true=启用(1)，false=禁用(0)
     * @return true 表示操作成功；false 表示 jobKey 不存在
     */
    boolean enableDef(String jobKey, boolean enabled);

    // ── dialog 任务（UI + job_schedule）──

    /**
     * 列出 workspace 视图下全部 dialog 任务（多 scope 合并、jobKey 去重）。
     */
    List<JobDef> listDialogDefs(String workspaceDirectory);

    /**
     * 创建或更新 dialog 定时任务。
     */
    JobDef upsertDialogSchedule(DialogJobSpec spec);

    default JobTodo findLatestTodo(String jobKey) {
        return JobDialogOperations.pickLatest(listAllTodosByJobKey(jobKey));
    }

    default int countFinishedTodos(String jobKey) {
        return JobDialogOperations.countFinished(listAllTodosByJobKey(jobKey));
    }
}
