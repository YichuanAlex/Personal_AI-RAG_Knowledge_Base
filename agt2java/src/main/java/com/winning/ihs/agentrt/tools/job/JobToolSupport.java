package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.base.mapper.MapperHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.definition.JobDefRepository;
import com.winning.ihs.agentrt.job.definition.JobKey;
import com.winning.ihs.agentrt.core.project.Instance;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 对话 job_* tools 共享逻辑。 */
public final class JobToolSupport {

    public static final Set<String> HANDLER_WHITELIST = Set.of(
            "prompt.run", "memory.extract", "memory.consolidate", "memory.maintain", "memory.flush", "noop");

    /** 单元测试可强制视为已启用。 */
    private static volatile Boolean forceEnabled;

    private JobToolSupport() {}

    public static void setForceEnabled(Boolean enabled) {
        forceEnabled = enabled;
    }

    public static boolean isEnabled() {
        if (forceEnabled != null) {
            return forceEnabled;
        }
        if (!AgentRTProp.INSTANCE.getJob().isEnabled()) {
            return false;
        }
        if (!AgentRTProp.INSTANCE.getStore().isDb()) {
            return false;
        }
        return MapperHolder.INSTANCE != null && MapperHolder.INSTANCE.jobDefMapper != null;
    }

    public static JobDefRepository repository() {
        if (MapperHolder.INSTANCE == null || MapperHolder.INSTANCE.jobDefMapper == null) {
            return null;
        }
        return new JobDefRepository(MapperHolder.INSTANCE.jobDefMapper);
    }

    public static boolean isHandlerAllowed(String handler) {
        return handler != null && HANDLER_WHITELIST.contains(handler);
    }

    public static String resolveScope(String scopeParam) {
        if (scopeParam != null && scopeParam.equalsIgnoreCase("user")) {
            return "user:" + resolveUserId();
        }
        return workspaceScope();
    }

    public static String workspaceScope() {
        return "workspace:" + Instance.directory();
    }

    /** 数字空间 agent 的 {@code options.workspace_root}；无则 null。 */
    public static String agentWorkspaceDirectory(AgentInfo agent) {
        if (agent == null || agent.getOptions() == null) {
            return null;
        }
        Object root = agent.getOptions().get("workspace_root");
        if (root instanceof String s && !s.isBlank()) {
            return Path.of(s.trim()).toAbsolutePath().normalize().toString();
        }
        return null;
    }

    /**
     * dialog 任务 scope：数字空间 agent 用其资料根目录，否则用当前对话 workspace。
     */
    public static String jobScopeForAgent(String agentName) {
        if (agentName != null && !agentName.isBlank()) {
            Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
            String dir = agentWorkspaceDirectory(runtime != null ? runtime.info() : null);
            if (dir != null && !dir.isBlank()) {
                return "workspace:" + dir;
            }
        }
        return workspaceScope();
    }

    public static String resolveUserId() {
        RequestCtx ctx = RequestCtx.getCurrent();
        if (ctx != null && ctx.getUserId() != null && !ctx.getUserId().isBlank()) {
            return ctx.getUserId();
        }
        return "usr_default";
    }

    public static String dialogJobKey(String scope, String name) {
        return JobKey.of("dialog", scope, name).canonical();
    }

    /**
     * 将模型传入的 jobKey 或任务名（如 {@code daily-mini-game}）解析为库表 canonical job_key。
     * 优先精确匹配；短名在当前 workspace scope 内按 {@code metadata.name} 或 dialog job_key 查找。
     */
    public static Optional<String> resolveJobKey(JobDefRepository repository, String jobKeyOrName) {
        if (repository == null || jobKeyOrName == null || jobKeyOrName.isBlank()) {
            return Optional.empty();
        }
        String trimmed = jobKeyOrName.trim();
        if (repository.getByKey(trimmed).isPresent()) {
            return Optional.of(trimmed);
        }
        String scope = workspaceScope();
        String dialogKey = dialogJobKey(scope, trimmed);
        if (repository.getByKey(dialogKey).isPresent()) {
            return Optional.of(dialogKey);
        }
        List<JobDef> inScope = repository.listByScope(scope, 200);
        for (JobDef def : inScope) {
            if (trimmed.equals(def.getName()) || trimmed.equals(def.getJobKey())) {
                return Optional.of(def.getJobKey());
            }
        }
        if (trimmed.contains(":")) {
            for (JobDef def : inScope) {
                if (def.getJobKey() != null && def.getJobKey().endsWith(":" + trimmed)) {
                    return Optional.of(def.getJobKey());
                }
            }
        }
        if (AgentService.INSTANCE != null) {
            for (Agent agent : AgentService.INSTANCE.listAgents()) {
                String agentScope = jobScopeForAgent(agent.name());
                if (agentScope.equals(scope)) {
                    continue;
                }
                String agentKey = dialogJobKey(agentScope, trimmed);
                if (repository.getByKey(agentKey).isPresent()) {
                    return Optional.of(agentKey);
                }
            }
        }
        return Optional.empty();
    }

    public static Map<String, Object> disabled() {
        return Map.of("error", "Job scheduling is not enabled (cluster + job.enabled required)");
    }

    public static Map<String, Object> error(String message) {
        return Map.of("error", message);
    }
}
