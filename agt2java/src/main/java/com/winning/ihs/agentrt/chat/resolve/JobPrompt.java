package com.winning.ihs.agentrt.chat.resolve;

import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.base.api.JobApi;
import com.winning.ihs.agentrt.base.api.JobApiHolder;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.tools.job.JobToolSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/**
 * Job 系统提示 — 在每轮 LLM 调用前注入当前智能体可见的定时任务清单。
 *
 * <p>结构对齐 {@link A2uiPrompt}：
 * <ul>
 *   <li>{@link #jobRules()} — 静态规则段 {@code <job-rules>}，教 LLM 怎么回答</li>
 *   <li>{@link #jobCatalog(AgentInfo)} — 动态清单段 {@code <job-catalog>}，按当前 agent 继承集合 filter</li>
 *   <li>{@link #instructions(AgentInfo)} — 组合；{@code agentrt.job.enabled=false} 时返回空</li>
 * </ul>
 *
 * <p>缓存策略：缓存全量 JobDef + running jobKey 集合，由
 * {@link JobPromptCacheRefresher} 定时（10s）调 {@link #refreshCacheIfDirty()} 刷新；
 * job_create / job_pause / job_resume / job_cancel 工具调用后调 {@link #invalidate()} 同步刷新。
 */
public final class JobPrompt {

    private static final Logger log = LoggerFactory.getLogger(JobPrompt.class);

    private static final String BUILTIN_SOURCE = "builtin";
    private static final String BUILTIN_SCOPE = "global";
    private static final String SYSTEM_SCOPE = "workspace:system";

    /** 内置 job 中文名映射（英文 name → 中文显示名）。未命中的内置 job 回退到英文名。 */
    private static final java.util.Map<String, String> BUILTIN_ZH_NAMES = java.util.Map.of(
            "memory.maintain", "记忆维护",
            "memory.consolidate", "记忆整合",
            "memory.extract", "记忆抽取",
            "internal.todo-cleanup", "待办清理",
            "internal.dgspace-watch", "数字空间监听",
            "internal.bundle-pull", "资源包拉取",
            "internal.token-refresh", "令牌刷新",
            "internal.mcp-sync", "MCP状态同步"
    );

    private JobPrompt() {}

    /** 内置 job 显示名：优先中文映射，回退英文名。 */
    private static String builtinDisplayName(String name, boolean zh) {
        if (name == null) return "";
        if (zh) {
            String zhName = BUILTIN_ZH_NAMES.get(name);
            if (zhName != null) return zhName;
        }
        return name;
    }

    // ==================== 缓存 ====================

    private static volatile List<JobDef> cachedDefs = List.of();
    private static volatile Set<String> cachedRunningJobKeys = Set.of();
    private static volatile long cacheRefreshedAtMs = 0L;
    private static volatile boolean dirty = true;

    /** 工具调用后主动失效缓存并同步重拉一次。 */
    public static void invalidate() {
        dirty = true;
        refreshCacheIfDirty();
    }

    /** 幂等刷新：dirty 时重拉，否则跳过。供 @Scheduled 与 invalidate 共用。 */
    public static void refreshCacheIfDirty() {
        if (!dirty && cacheRefreshedAtMs > 0L) {
            return;
        }
        JobApi api = JobApiHolder.INSTANCE;
        try {
            // memory.* builtin job 来自 JobApi（MemoryJobExecutor 注册到 DiskJobStore）
            List<JobDef> apiDefs = (api != null) ? api.listDefs(null) : List.of();
            // internal.* builtin job 来自 BuiltinJobRegistry（5 个 scheduler 注册，不在 JobApi 里）
            List<JobDef> internalDefs = (BuiltinJobRegistry.INSTANCE != null)
                    ? BuiltinJobRegistry.INSTANCE.listInternalDefs() : List.of();

            // 合并去重（apiDefs 优先）
            LinkedHashMap<String, JobDef> merged = new LinkedHashMap<>();
            for (JobDef def : apiDefs) {
                if (def != null && def.getJobKey() != null) merged.put(def.getJobKey(), def);
            }
            for (JobDef def : internalDefs) {
                if (def != null && def.getJobKey() != null) merged.putIfAbsent(def.getJobKey(), def);
            }

            List<JobTodo> running = (api != null) ? api.listRunningTodos() : List.of();
            Set<String> runningKeys = new HashSet<>();
            for (JobTodo t : running) {
                if (t.getJobKey() != null) {
                    runningKeys.add(t.getJobKey());
                }
            }
            cachedDefs = new ArrayList<>(merged.values());
            cachedRunningJobKeys = runningKeys;
            dirty = false;
            cacheRefreshedAtMs = System.currentTimeMillis();
            log.debug("JobPrompt cache refreshed: defs={} (api={} internal={}) running={}",
                    cachedDefs.size(), apiDefs.size(), internalDefs.size(), runningKeys.size());
        } catch (Exception e) {
            log.warn("JobPrompt cache refresh failed: {}", e.getMessage());
        }
    }

    // ==================== 规则段 ====================

    public static String jobRules() {
        return AgentRTProp.INSTANCE.isZh() ? jobRulesZh() : jobRulesEn();
    }

    private static String jobRulesZh() {
        return String.join("\n", List.of(
                "<job-rules>",
                "你当前已注册若干定时任务（cron job），定义见下方 <job-catalog>。",
                "",
                "字段含义：",
                "  - name        任务名（内置任务显示中文名；自定义任务显示用户命名）",
                "  - 标识        内置任务的英文标识（如 memory.maintain），仅供引用/日志检索，内置任务不能用 job_pause/resume/cancel 控制",
                "  - 归属        自己专属 / 继承自 system / 继承自 shared / 系统内置",
                "  - 状态        启用 / 暂停 / 运行中（enabled=0 显示暂停；有正在执行的 Todo 显示运行中）",
                "  - handler     处理器名（prompt.run / noop / memory.* / internal.* 等）",
                "  - trigger     cron 表达式+时区 或 fixed_delay 间隔 或 event_driven (事件名)",
                "  - 下次运行     下次触发时间（ISO 时间）；暂停显示\"已暂停\"；事件触发显示\"事件触发\"；内置 fixed_delay scheduler 显示\"持续运行\"；未排程显示\"未排程\"",
                "",
                "回答规则：",
                "1. 用户问\"我有多少 job / 有哪些定时任务 / 任务状态如何\"时，直接基于 <job-catalog> 回答，不要调 job_list 工具。必须列出 <job-catalog> 中的全部任务，包括\"暂停\"状态的任务，不得因状态为暂停而漏列或自行过滤。",
                "2. <job-catalog> 是唯一权威清单，不要凭记忆报数量或字段值。",
                "3. 用户要\"暂停\"→ 调 job_pause；\"恢复\"→ 调 job_resume；\"删除\"→ 调 job_cancel(deleteDef=true)。",
                "4. 用户要\"新建\"→ 调 job_create。",
                "5. 归属为\"继承自 system / shared\"的任务不能在当前 agent 直接修改，引导用户去对应目录（system/jobs 或 user shared/jobs）改 yaml 文件。",
                "6. \"运行中\"是瞬态，可能下一秒就结束；用户问\"还在跑吗\"时调 job_list 查实时状态。",
                "7. 归属\"系统内置\"的任务（memory.* / internal.*）启停受对应参数控制，不能用 job_pause/job_resume 控制：",
                "   - memory.*      → agentrt.memory.jobs.*.enabled",
                "   - internal.dgspace-watch → agentrt.dgspace.sync.watch-enabled",
                "   - internal.mcp-sync     → 配置 mcp 服务",
                "   - internal.bundle-pull  → dgspace 配置",
                "   - internal.token-refresh → REST auth 配置",
                "   - internal.todo-cleanup → 无参数（始终运行）",
                "8. agentrt.job.enabled=false 时，catalog 仅显示系统内置任务，YAML/dialog 任务不显示也不执行。",
                "</job-rules>"
        ));
    }

    private static String jobRulesEn() {
        return String.join("\n", List.of(
                "<job-rules>",
                "You have registered cron jobs — definitions are in <job-catalog> below.",
                "",
                "Field semantics:",
                "  - name        Job name (builtin jobs show a localized display name; custom jobs show user-given name)",
                "  - key         English identifier for builtin jobs (e.g. memory.maintain), for reference/log only; builtin jobs cannot be controlled via job_pause/resume/cancel",
                "  - ownership   self / inherited-from-system / inherited-from-shared / builtin",
                "  - status      enabled / paused / running (enabled=0 → paused; running Todo → running)",
                "  - handler     Handler name (prompt.run / noop / memory.* / internal.* etc.)",
                "  - trigger     cron expr+tz / fixed_delay interval / event_driven (event name)",
                "  - nextRun     Next fire time (ISO); paused → \"paused\"; event-triggered → \"event-triggered\"; builtin fixed_delay scheduler → \"continuous\"; unscheduled → \"(unscheduled)\"",
                "",
                "Rules:",
                "1. When user asks \"how many jobs / what jobs / job status\", answer from <job-catalog> directly — do NOT call job_list. You MUST list EVERY job in <job-catalog>, including those in \"paused\" status; never omit a job because it is paused.",
                "2. <job-catalog> is the authoritative list — never report counts or fields from memory.",
                "3. To pause → job_pause; resume → job_resume; delete → job_cancel(deleteDef=true).",
                "4. To create → job_create.",
                "5. Jobs marked \"inherited-from-system / shared\" cannot be modified from current agent; guide user to edit yaml in system/jobs or user shared/jobs.",
                "6. \"running\" is a transient state — if user asks \"is it still running\", call job_list for realtime status.",
                "7. Jobs marked \"builtin\" (memory.* / internal.*) are controlled by their own config params, NOT job_pause/job_resume:",
                "   - memory.*              → agentrt.memory.jobs.*.enabled",
                "   - internal.dgspace-watch → agentrt.dgspace.sync.watch-enabled",
                "   - internal.mcp-sync     → configure mcp servers",
                "   - internal.bundle-pull  → dgspace config",
                "   - internal.token-refresh → REST auth config",
                "   - internal.todo-cleanup → no param (always running)",
                "8. When agentrt.job.enabled=false, catalog shows only builtin jobs; YAML/dialog jobs are hidden and not executed.",
                "</job-rules>"
        ));
    }

    // ==================== 清单段 ====================

    public static String jobCatalog(AgentInfo agent) {
        if (agent == null || agent.getName() == null) {
            return "";
        }
        refreshCacheIfDirty();
        List<JobDef> defs = cachedDefs;
        if (defs.isEmpty()) {
            return "";
        }
        Set<String> runningKeys = cachedRunningJobKeys;

        String agentName = agent.getName();
        // resource job (来自 .agent/jobs/*.job.yaml) 的 scope 形如 "workspace:agent-<id>"；
        // dialog job (来自 job_schedule) 的 scope 是 agent workspace_root 路径。
        String ownResourceScope = "workspace:agent-" + agentName;
        String ownDialogScope = JobToolSupport.jobScopeForAgent(agentName);
        boolean zh = AgentRTProp.INSTANCE.isZh();
        boolean jobSubsystemEnabled = JobToolSupport.isEnabled();

        List<JobDef> visible = new ArrayList<>();
        for (JobDef def : defs) {
            String scope = def.getScope();
            String source = def.getSource();
            boolean isBuiltin = BUILTIN_SOURCE.equals(source) && BUILTIN_SCOPE.equals(scope);

            if (isBuiltin) {
                // builtin job（memory.* / internal.*）始终对所有智能体可见，不随智能体变化
                visible.add(def);
                continue;
            }

            // YAML / dialog job 仅在 job 子系统启用时包含
            if (!jobSubsystemEnabled) {
                continue;
            }
            if (ownResourceScope.equals(scope) || (ownDialogScope != null && ownDialogScope.equals(scope))) {
                visible.add(def);
                continue;
            }
            if (SYSTEM_SCOPE.equals(scope)) {
                visible.add(def);
                continue;
            }
            if (scope != null && scope.startsWith("workspace:user-")) {
                visible.add(def);
            }
        }

        log.debug("JobPrompt jobCatalog: agent={} jobEnabled={} defs={} visible={}",
                agentName, jobSubsystemEnabled, defs.size(), visible.size());

        if (visible.isEmpty()) {
            return "";
        }

        List<String> lines = new ArrayList<>();
        lines.add("<job-catalog>");
        lines.add(zh ? "你当前可访问的定时任务：" : "Scheduled jobs accessible to you:");
        lines.add("");
        for (JobDef def : visible) {
            lines.add(renderJobLine(def, ownResourceScope, ownDialogScope, runningKeys, zh));
            lines.add("");
        }
        lines.add(zh
                ? "用户问\"我有多少 job / 有哪些定时任务\"时，直接基于本 catalog 回答，不要调工具。"
                : "When user asks about job count/list, answer from this catalog directly.");
        // 显式总数，防止模型凭历史记忆报错数量或漏列
        int total = visible.size();
        lines.add(zh
                ? "以上共 " + total + " 个任务，必须全部列出（含暂停状态），不得遗漏或自行增减。"
                : "Total " + total + " jobs above; list ALL of them (including paused), do not omit or add.");
        lines.add("</job-catalog>");
        String catalog = String.join("\n", lines);
        return catalog;
    }

    private static String renderJobLine(JobDef def, String ownResourceScope, String ownDialogScope,
                                        Set<String> runningKeys, boolean zh) {
        String ownership = computeOwnership(def, ownResourceScope, ownDialogScope, zh);
        String status = computeStatus(def, runningKeys, zh);
        String trigger = renderTrigger(def);
        String nextFire = renderNextFire(def);
        boolean isBuiltin = BUILTIN_SOURCE.equals(def.getSource()) && BUILTIN_SCOPE.equals(def.getScope());
        String displayName = isBuiltin ? builtinDisplayName(def.getName(), zh) : def.getName();
        List<String> lines = new ArrayList<>();
        lines.add("- name=\"" + displayName + "\"");
        // 内置 job 保留英文标识，便于日志检索与规则段引用（内置 job 不可用 job_pause/resume/cancel 控制）
        if (isBuiltin) {
            lines.add("    " + (zh ? "标识" : "key") + ": " + def.getName());
        }
        lines.add("    " + (zh ? "归属" : "ownership") + ": " + ownership);
        lines.add("    " + (zh ? "状态" : "status") + ": " + status);
        lines.add("    handler: " + def.getHandler());
        lines.add("    trigger: " + trigger);
        lines.add("    " + (zh ? "下次运行" : "nextRun") + ": " + nextFire);
        return String.join("\n", lines);
    }

    private static String computeOwnership(JobDef def, String ownResourceScope, String ownDialogScope,
                                           boolean zh) {
        String scope = def.getScope();
        String source = def.getSource();
        if (BUILTIN_SOURCE.equals(source) && BUILTIN_SCOPE.equals(scope)) {
            return zh ? "系统内置" : "builtin";
        }
        if ((ownResourceScope != null && ownResourceScope.equals(scope))
                || (ownDialogScope != null && ownDialogScope.equals(scope))) {
            return zh ? "自己专属" : "self";
        }
        if (SYSTEM_SCOPE.equals(scope)) {
            return zh ? "继承自 system" : "inherited-from-system";
        }
        if (scope != null && scope.startsWith("workspace:user-")) {
            return zh ? "继承自 shared" : "inherited-from-shared";
        }
        return zh ? "继承" : "inherited";
    }

    private static String computeStatus(JobDef def, Set<String> runningKeys, boolean zh) {
        if (def.getEnabled() == 0) {
            return zh ? "暂停" : "paused";
        }
        if (runningKeys.contains(def.getJobKey())) {
            return zh ? "运行中" : "running";
        }
        return zh ? "启用" : "enabled";
    }

    private static String renderTrigger(JobDef def) {
        String type = def.getTriggerType();
        String expr = def.getTriggerExpr();
        if (type == null) {
            return "(unset)";
        }
        if ("cron".equals(type)) {
            String tz = def.getTriggerTz() != null && !def.getTriggerTz().isBlank()
                    ? def.getTriggerTz() : "Asia/Shanghai";
            return "cron \"" + expr + "\" tz=" + tz;
        }
        if ("fixed_delay".equals(type) || "fixed_rate".equals(type)) {
            return type + " " + (expr != null ? expr : "");
        }
        if ("once".equals(type)) {
            return "once";
        }
        if ("event_driven".equals(type)) {
            return "event_driven" + (expr != null && !expr.isBlank() ? " (" + expr + ")" : "");
        }
        return type + " " + (expr != null ? expr : "");
    }

    private static String renderNextFire(JobDef def) {
        // 暂停的 job 不显示遗留的 nextFireAt（避免"暂停却有排期"的矛盾）
        if (def.getEnabled() == 0) {
            boolean zh = AgentRTProp.INSTANCE.isZh();
            return zh ? "已暂停" : "paused";
        }
        String type = def.getTriggerType();
        // event_driven scheduler 无固定排期，由事件触发
        if ("event_driven".equals(type)) {
            boolean zh = AgentRTProp.INSTANCE.isZh();
            return zh ? "事件触发" : "event-triggered";
        }
        long ms = def.getNextFireAt();
        if (ms <= 0) {
            boolean zh = AgentRTProp.INSTANCE.isZh();
            // builtin fixed_delay scheduler 是持续运行的 Spring @Scheduled，没有"下次运行"概念
            boolean isBuiltinScheduler = BUILTIN_SOURCE.equals(def.getSource())
                    && BUILTIN_SCOPE.equals(def.getScope())
                    && ("fixed_delay".equals(type) || "fixed_rate".equals(type));
            if (isBuiltinScheduler) {
                return zh ? "持续运行" : "continuous";
            }
            return zh ? "未排程" : "(unscheduled)";
        }
        String tz = def.getTriggerTz() != null && !def.getTriggerTz().isBlank()
                ? def.getTriggerTz() : "Asia/Shanghai";
        try {
            return Instant.ofEpochMilli(ms).atZone(ZoneId.of(tz))
                    .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
        } catch (Exception e) {
            return Instant.ofEpochMilli(ms).toString();
        }
    }

    // ==================== 入口 ====================

    public static List<String> instructions(AgentInfo agent) {
        // 始终渲染 — builtin job（memory.* / internal.*）的可观测性独立于 agentrt.job.enabled
        List<String> out = new ArrayList<>();
        out.add(jobRules());
        String catalog = jobCatalog(agent);
        if (catalog != null && !catalog.isBlank()) {
            out.add(catalog);
        }
        return out;
    }
}
