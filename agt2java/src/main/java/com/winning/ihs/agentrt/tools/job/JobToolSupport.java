package com.winning.ihs.agentrt.tools.job;

import com.winning.ihs.agentrt.base.api.JobApi;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.execute.HeadlessPromptRunner;
import com.winning.ihs.agentrt.job.definition.JobKey;
import com.winning.ihs.agentrt.core.project.Instance;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 对话 job_* tools 共享逻辑 — 通过 {@link JobApiHolder#INSTANCE} 支持 DB + Disk 双模式。 */
public final class JobToolSupport {

    public static final Set<String> HANDLER_WHITELIST = Set.of(
            "prompt.run", "memory.extract", "memory.consolidate", "memory.maintain", "memory.flush", "noop");

    /** job yaml/dialog params：创建时写入的前端工作空间，执行时产物落盘目录 */
    public static final String PARAM_WORKSPACE = "workspace";

    /** 单元测试可强制视为已启用。 */
    private static volatile Boolean forceEnabled;

    private JobToolSupport() {}

    public static void setForceEnabled(Boolean enabled) {
        forceEnabled = enabled;
    }

    /** Job Tools 启用条件：agentrt.job.enabled=true 且 JobApi 已初始化 */
    public static boolean isEnabled() {
        if (forceEnabled != null) {
            return forceEnabled;
        }
        if (!AgentRTProp.INSTANCE.getJob().isEnabled()) {
            return false;
        }
        // DB 和 Disk 模式均可：只要 JobApi 初始化了就行
        return JobApiHolder.INSTANCE != null;
    }

    /** 获取当前活跃的 JobApi 实例 */
    public static JobApi jobApi() {
        return JobApiHolder.INSTANCE;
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
        return workspaceScope(Instance.directory());
    }

    public static String workspaceScope(String directory) {
        return "workspace:" + Path.of(directory).toAbsolutePath().normalize();
    }

    /** 数字空间 agent 的 {@code options.workspace_root}；无则 null。 */
    public static String agentWorkspaceDirectory(AgentInfo agent) {
        if (agent == null || agent.getOptions() == null) {
            return null;
        }
        Object root = agent.getOptions().get("workspace_root");
        if (root instanceof String s && !s.isBlank()) {
            return normalizeWorkspacePath(s);
        }
        return null;
    }

    public static String normalizeWorkspacePath(String directory) {
        if (directory == null || directory.isBlank()) {
            return null;
        }
        return Path.of(directory.trim()).toAbsolutePath().normalize().toString();
    }

    public static String workspaceFromJobParams(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return null;
        }
        Object value = params.get(PARAM_WORKSPACE);
        if (value instanceof String s && !s.isBlank()) {
            return normalizeWorkspacePath(s);
        }
        return null;
    }

    public static String workspaceFromJobDef(JobDef def) {
        if (def == null) {
            return null;
        }
        return workspaceFromJobParams(HeadlessPromptRunner.parseParams(def));
    }

    /** 创建 job 时捕获当前会话的前端工作空间（?directory= / InstanceContext）。 */
    public static String captureSessionWorkspaceDirectory() {
        String dir = RequestCtx.capturedSessionDirectory();
        if (dir == null || dir.isBlank()) {
            dir = RequestCtx.sessionDirectory();
        }
        return normalizeWorkspacePath(dir);
    }

    /**
     * dialog 任务 scope：数字空间 agent 用其资料根目录，否则用当前对话 workspace。
     */
    public static String jobScopeForAgent(String agentName) {
        return jobScopeForAgent(agentName, Instance.directory());
    }

    public static String jobScopeForAgent(String agentName, String workspaceDirectory) {
        if (agentName != null && !agentName.isBlank()) {
            Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
            String dir = agentWorkspaceDirectory(runtime != null ? runtime.info() : null);
            if (dir != null && !dir.isBlank()) {
                return "workspace:" + dir;
            }
        }
        return workspaceScope(workspaceDirectory);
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

    /** 当前对话可见的 job scope：工作区 + 各 agent 资料根（与 job_schedule / resolveJobKey 一致） */
    public static List<String> visibleJobScopes() {
        return visibleJobScopes(Instance.directory());
    }

    public static List<String> visibleJobScopes(String workspaceDirectory) {
        return JobDialogOperations.visibleScopes(workspaceDirectory,
                agent -> jobScopeForAgent(agent, workspaceDirectory));
    }

    /** 汇总当前上下文可见的全部 JobDef（去重 jobKey） */
    public static List<JobDef> listVisibleDefs(JobApi api) {
        LinkedHashMap<String, JobDef> merged = new LinkedHashMap<>();
        for (String scope : visibleJobScopes()) {
            for (JobDef def : api.listDefs(scope)) {
                if (def.getJobKey() != null) {
                    merged.put(def.getJobKey(), def);
                }
            }
        }
        return new ArrayList<>(merged.values());
    }

    /**
     * 将模型传入的 jobKey 或任务名解析为 canonical job_key。
     * 通过 JobApi 查询，DB 和 Disk 模式均可。
     */
    public static Optional<String> resolveJobKey(String jobKeyOrName) {
        JobApi api = JobApiHolder.INSTANCE;
        if (api == null || jobKeyOrName == null || jobKeyOrName.isBlank()) {
            return Optional.empty();
        }
        String trimmed = jobKeyOrName.trim();
        // 精确匹配
        if (api.getByKey(trimmed) != null) {
            return Optional.of(trimmed);
        }
        // dialog jobKey 按当前 scope 查
        String scope = workspaceScope();
        String dialogKey = dialogJobKey(scope, trimmed);
        if (api.getByKey(dialogKey) != null) {
            return Optional.of(dialogKey);
        }
        // 在当前 scope 内按 name 查找
        List<JobDef> inScope = api.listDefs(scope);
        for (JobDef def : inScope) {
            if (trimmed.equals(def.getName()) || trimmed.equals(def.getJobKey())) {
                return Optional.of(def.getJobKey());
            }
        }
        // 模糊匹配后缀
        if (trimmed.contains(":")) {
            for (JobDef def : inScope) {
                if (def.getJobKey() != null && def.getJobKey().endsWith(":" + trimmed)) {
                    return Optional.of(def.getJobKey());
                }
            }
        }
        // 跨 agent scope 查找
        if (AgentService.INSTANCE != null) {
            for (Agent agent : AgentService.INSTANCE.listAgents()) {
                String agentScope = jobScopeForAgent(agent.name());
                if (agentScope.equals(scope)) {
                    continue;
                }
                String agentKey = dialogJobKey(agentScope, trimmed);
                if (api.getByKey(agentKey) != null) {
                    return Optional.of(agentKey);
                }
            }
        }
        return Optional.empty();
    }

    public static Map<String, Object> disabled() {
        return Map.of("error", "Job scheduling is not enabled (agentrt.job.enabled=true required)");
    }

    public static Map<String, Object> error(String message) {
        return Map.of("error", message);
    }
}
