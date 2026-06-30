package com.winning.ihs.agentrt.job.execute;

import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.server.RequestCtx;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.group.EffectiveAgentResolver;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.asset.space.WorkspaceRef;
import com.winning.ihs.agentrt.core.memory.MemoryWorkspaceScope;
import com.winning.ihs.agentrt.core.project.Instance;
import com.winning.ihs.agentrt.core.project.InstanceContext;
import com.winning.ihs.agentrt.tools.job.JobToolSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Supplier;

/** Job 执行线程绑定 workspace / 数字空间 agent 上下文（无 HTTP 请求）。 */
public final class JobExecutionContextBinder {

    private static final Logger log = LoggerFactory.getLogger(JobExecutionContextBinder.class);
    private static final String WORKSPACE_PREFIX = "workspace:";

    private JobExecutionContextBinder() {}

    public static String workspaceFromScope(String scope) {
        if (scope == null || !scope.startsWith(WORKSPACE_PREFIX)) {
            return null;
        }
        String path = scope.substring(WORKSPACE_PREFIX.length()).trim();
        return path.isEmpty() ? null : path;
    }

    /**
     * prompt.run 等工作目录：job 创建时写入的 params.workspace 优先，
     * 其次数字空间 agent 的 workspace_root，否则 def.scope，最后 Instance。
     */
    public static String resolveWorkspaceDirectory(JobDef def, String agentName) {
        String fromJob = JobToolSupport.workspaceFromJobDef(def);
        if (fromJob != null && !fromJob.isBlank()) {
            return fromJob;
        }
        if (agentName != null && !agentName.isBlank()) {
            Agent runtime = EffectiveAgentResolver.resolveRuntime(agentName);
            String agentDir = JobToolSupport.agentWorkspaceDirectory(runtime != null ? runtime.info() : null);
            if (agentDir != null && !agentDir.isBlank()) {
                return agentDir;
            }
        }
        String fromScope = def != null ? workspaceFromScope(def.getScope()) : null;
        if (fromScope != null && !fromScope.isBlank()) {
            return fromScope;
        }
        return Instance.directory();
    }

    public static <T> T runWithContext(JobDef def, String agentName, String sessionId, Supplier<T> action) {
        String workspace = resolveWorkspaceDirectory(def, agentName);
        String previousCtx = InstanceContext.get();
        RequestCtx previousRequest = RequestCtx.getCurrent();
        WorkspaceRef previousDs = RequestCtx.currentDgSpaceRef();
        String previousScope = RequestCtx.currentWorkspaceScope();
        boolean previousAllowSuspend = RequestCtx.isAllowSuspend();
        try {
            RequestCtx.setCurrent(sessionId, "usr_system", null);
            RequestCtx.setAllowSuspend(false);
            InstanceContext.set(workspace);
            RequestCtx.captureSessionDirectory();
            Agent runtime = agentName != null && !agentName.isBlank()
                    ? EffectiveAgentResolver.resolveRuntime(agentName) : null;
            AgentInfo agent = runtime != null ? runtime.info() : null;
            if (agent != null) {
                RequestCtx.setWorkspaceScope(MemoryWorkspaceScope.resolveFromAgent(agent));
                DgspaceService.bindForAgent(agent);
            }
            log.debug("Job execution context session={} workspace={} agent={}", sessionId, workspace, agentName);
            return action.get();
        } finally {
            RequestCtx.clear();
            if (previousRequest != null) {
                RequestCtx.setCurrent(
                        previousRequest.getSessionId(),
                        previousRequest.getUserId(),
                        previousRequest.getProviderId(),
                        previousScope);
                RequestCtx.setDgSpaceRef(previousDs);
                RequestCtx.setAllowSuspend(previousAllowSuspend);
            }
            if (previousCtx != null && !previousCtx.isBlank()) {
                InstanceContext.set(previousCtx);
            } else {
                InstanceContext.clear();
            }
        }
    }
}
