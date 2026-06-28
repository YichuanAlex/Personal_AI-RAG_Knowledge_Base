package com.winning.ihs.agentrt.chat.resolve;

import com.winning.ihs.agentrt.base.model.JobDef;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内置 Job 注册表 — 始终装配（不受 {@code agentrt.job.enabled} 限制）。
 *
 * <p>职责：
 * <ul>
 *   <li>收集 5 个 platform scheduler 注册的 {@code internal.*} JobDef（仅用于 catalog 可观测性）</li>
 *   <li>提供 {@link #isBuiltin(String)} 判断，供 job_pause/resume/cancel 拒绝内置 job</li>
 *   <li>提供 {@link #listInternalDefs()} 让 {@link JobPromptCacheRefresher} 合并到缓存</li>
 * </ul></p>
 *
 * <p>注意：{@code memory.*} builtin job 由 {@code MemoryJobExecutor} 注册到 DiskJobStore，
 * 通过 {@code JobApi.listDefs} 即可获取，不需要在此重复存。</p>
 */
@Component
public class BuiltinJobRegistry {

    private static final Logger log = LoggerFactory.getLogger(BuiltinJobRegistry.class);

    public static volatile BuiltinJobRegistry INSTANCE;

    /** jobKey 前缀：memory.* builtin job（由 MemoryJobExecutor 注册到 DiskJobStore） */
    public static final String MEMORY_JOB_KEY_PREFIX = "builtin:global:memory.";

    /** handler 前缀：5 个 platform scheduler 注册的 internal job */
    public static final String INTERNAL_HANDLER_PREFIX = "internal.";

    /** 内存表：internal.* JobDef（jobKey → def），仅用于 catalog 可观测性 */
    private final Map<String, JobDef> internalDefs = new ConcurrentHashMap<>();

    public BuiltinJobRegistry() {
        INSTANCE = this;
    }

    /** 由 5 个 platform scheduler 在 @PostConstruct 时调用，注册自身为 internal builtin job */
    public void register(JobDef def) {
        if (def == null || def.getJobKey() == null) return;
        internalDefs.put(def.getJobKey(), def);
        log.info("BuiltinJobRegistry registered internal job: {} handler={}", def.getJobKey(), def.getHandler());
    }

    /** scheduler 便捷注册方法 — 自动构建 internal JobDef */
    public void registerInternal(String name, String triggerType, String triggerExpr, boolean enabled) {
        JobDef def = new JobDef();
        def.setJobKey("builtin:global:" + name);
        def.setSource("builtin");
        def.setScope("global");
        def.setName(name);
        def.setHandler(name); // handler 与 name 同名，前缀 internal.
        def.setRunMode("BEAN");
        def.setTriggerType(triggerType);
        def.setTriggerExpr(triggerExpr);
        def.setRouteStrategy("any");
        def.setTimeoutSec(3600);
        def.setMaxRetries(0);
        def.setEnabled(enabled ? 1 : 0);
        def.setCreatedAt(System.currentTimeMillis());
        def.setUpdatedAt(System.currentTimeMillis());
        def.setNextFireAt(0L);
        register(def);
    }

    /** 判断是否为内置 job（memory.* 或 internal.*）— 供 job_pause/resume/cancel 拒绝 */
    public boolean isBuiltin(String jobKey) {
        if (jobKey == null) return false;
        if (jobKey.startsWith(MEMORY_JOB_KEY_PREFIX)) return true;
        return internalDefs.containsKey(jobKey);
    }

    /** 判断 handler 是否为内置命名空间（memory.* 或 internal.*）— 供 job_create 拒绝 */
    public static boolean isBuiltinHandler(String handler) {
        if (handler == null) return false;
        return handler.startsWith("memory.") || handler.startsWith(INTERNAL_HANDLER_PREFIX);
    }

    /** 返回所有 internal.* JobDef（memory.* 由 JobApi 提供，不在此列） */
    public List<JobDef> listInternalDefs() {
        return new ArrayList<>(internalDefs.values());
    }
}
