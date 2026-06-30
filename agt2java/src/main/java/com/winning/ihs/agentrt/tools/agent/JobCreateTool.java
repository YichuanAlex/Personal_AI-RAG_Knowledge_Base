package com.winning.ihs.agentrt.tools.agent;

import com.winning.ihs.agentrt.asset.space.SystemWriteScope;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.job.JobToolSupport;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Path;
import java.util.Map;

/**
 * job_create 工具 — 在调用方自己 {@code .agent/jobs/<name>.job.yaml} 写入一个 JobDefinition 资源文件。
 *
 * <p>schema 对齐 {@code agentrt.io/job/v1} 与 {@link com.winning.ihs.agentrt.job.definition.JobDefYamlParser}，
 * 一个 job 一个文件，写回后触发全量热加载（{@link com.winning.ihs.agentrt.job.definition.JobDefScanner}
 * 只扫描 {@code *.job.yaml}）。仅普通 dgspace 智能体/分身可用。
 */
public class JobCreateTool extends CreateToolBase {

    public static volatile JobCreateTool INSTANCE;
    public static final String TOOL_ID = "job_create";

    public JobCreateTool() {
        INSTANCE = this;
    }

    @Override
    public ToolInfo info() {
        return define();
    }

    public static ToolInfo define() {
        String desc = "Create a cron job as a single .agent/jobs/<name>.job.yaml resource file and hot-reload. "
                + "Schema aligns with agentrt.io/job/v1 (handler=prompt.run by default). "
                + "Only ordinary dgspace agents/avatars (not built-in full-access).";
        return ToolDefintion.define(TOOL_ID, desc, """
                {
                  "type": "object",
                  "properties": {
                    "name": {"type": "string", "description": "Job name; used as filename <name>.job.yaml and metadata.name."},
                    "agentId": {"type": "string", "description": "Agent that runs the job (usually yourself), written to spec.params.agent."},
                    "cronExpr": {"type": "string", "description": "Spring 6-field cron (sec min hour day month weekday), e.g. '0 0 9 * * ?' for daily 09:00."},
                    "tz": {"type": "string", "description": "Timezone, e.g. Asia/Shanghai. Default Asia/Shanghai."},
                    "message": {"type": "string", "description": "Prompt sent to the agent when the job fires; written to spec.params.prompt."},
                    "description": {"type": "string", "description": "Job description.", "required": false},
                    "enabled": {"type": "boolean", "description": "Default true.", "required": false},
                    "handler": {"type": "string", "description": "Handler name, default prompt.run. Allowed: prompt.run, noop, memory.extract, memory.consolidate, memory.maintain, memory.flush.", "required": false}
                  },
                  "required": ["name", "agentId", "cronExpr", "message"]
                }
                """);
    }

    @Tool(name = "job_create", description = "Create a cron job as a single .agent/jobs/<name>.job.yaml resource file and hot-reload.")
    public Map<String, Object> execute(
            @ToolParam(description = "Job name; used as filename <name>.job.yaml and metadata.name") String name,
            @ToolParam(description = "Agent that runs the job") String agentId,
            @ToolParam(description = "Spring 6-field cron (sec min hour day month weekday), e.g. '0 0 9 * * ?'") String cronExpr,
            @ToolParam(description = "Timezone, default Asia/Shanghai", required = false) String tz,
            @ToolParam(description = "Prompt sent to the agent when the job fires") String message,
            @ToolParam(description = "Job description", required = false) String description,
            @ToolParam(description = "Default true", required = false) Boolean enabled,
            @ToolParam(description = "Handler name, default prompt.run", required = false) String handler) {

        log.info("=== Tool call: job_create === name={} agent={} cron={} caller={}",
                name, agentId, cronExpr, callerName());

        SystemWriteScope scope = requireScope();
        if (scope == null) return noScopeError();
        if (isBlank(name) || isBlank(agentId) || isBlank(cronExpr) || isBlank(message)) {
            return fail("name/agentId/cronExpr/message 不能为空");
        }
        Map<String, Object> idErr = validateId(name);
        if (idErr != null) return idErr;

        String handlerName = isBlank(handler) ? "prompt.run" : handler.trim();
        if (com.winning.ihs.agentrt.chat.resolve.BuiltinJobRegistry.isBuiltinHandler(handlerName)) {
            return fail("handler 命名空间被保留（memory.* / internal.* 为系统内置），不能用于 job_create");
        }
        if (!JobToolSupport.isHandlerAllowed(handlerName)) {
            return fail("handler 不在白名单: " + handlerName
                    + "（允许: " + JobToolSupport.HANDLER_WHITELIST + "）");
        }

        String fileName = name.trim() + ".job.yaml";
        String relPath = "jobs/" + fileName;
        try {
            Path file = scope.resolve(relPath);
            String existing = readText(file);
            if (existing != null && !existing.isBlank()) {
                return fail("job 文件已存在: " + relPath + "（如需更新请直接编辑或先删除）");
            }

            String yaml = buildJobYaml(
                    name.trim(),
                    agentId.trim(),
                    cronExpr.trim(),
                    isBlank(tz) ? "Asia/Shanghai" : tz.trim(),
                    message,
                    description == null ? "" : description.trim(),
                    enabled == null || enabled,
                    handlerName,
                    JobToolSupport.captureSessionWorkspaceDirectory());
            writeText(file, yaml);
            reload();
            int schedulerUpserts = notifyJobScheduler();
            com.winning.ihs.agentrt.chat.resolve.JobPrompt.invalidate();

            Map<String, Object> out = ok(scope, relPath, file);
            out.put("jobName", name.trim());
            out.put("handler", handlerName);
            out.put("schedulerUpserts", schedulerUpserts);
            return out;
        } catch (IllegalArgumentException e) {
            return fail(e.getMessage());
        } catch (Exception e) {
            log.warn("job_create failed: name={} {}", name, e.getMessage());
            return fail("创建失败: " + e.getMessage());
        }
    }

    private static String buildJobYaml(String name, String agentId, String cronExpr,
                                       String tz, String message, String description,
                                       boolean enabled, String handler, String workspace) {
        StringBuilder sb = new StringBuilder();
        sb.append("apiVersion: agentrt.io/job/v1\n");
        sb.append("kind: JobDefinition\n\n");
        sb.append("metadata:\n");
        sb.append("  name: ").append(name).append("\n");
        sb.append("  displayName: ").append(escYaml(name)).append("\n");
        if (!description.isBlank()) {
            sb.append("  description: ").append(escYaml(description)).append("\n");
        }
        sb.append("\nspec:\n");
        sb.append("  handler: ").append(handler).append("\n");
        sb.append("  enabled: ").append(enabled).append("\n");
        sb.append("  params:\n");
        sb.append("    agent: ").append(agentId).append("\n");
        if (workspace != null && !workspace.isBlank()) {
            sb.append("    workspace: ").append(escYaml(workspace)).append("\n");
        }
        sb.append("    prompt: |\n");
        for (String line : message.split("\n", -1)) {
            sb.append("      ").append(line).append("\n");
        }
        sb.append("  trigger:\n");
        sb.append("    type: cron\n");
        sb.append("    expression: \"").append(cronExpr).append("\"\n");
        sb.append("    timezone: ").append(tz).append("\n");
        sb.append("  route:\n");
        sb.append("    strategy: any\n");
        sb.append("    timeoutSeconds: 600\n");
        sb.append("    maxRetries: 1\n");
        sb.append("    retryIntervalSeconds: 120\n");
        sb.append("  misfireStrategy: IGNORE\n");
        sb.append("  blockStrategy: SERIAL\n");
        return sb.toString();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /**
     * 通知 Job 调度器立即扫描新写入的 .job.yaml：
     * <ul>
     *   <li>disk 模式：调用 {@link com.winning.ihs.agentrt.job.standalone.StandaloneJobCoordinator#scanYamlDefsNow()}</li>
     *   <li>db 模式：调用 {@link com.winning.ihs.agentrt.job.definition.JobDefScanner#scanAll()}</li>
     * </ul>
     * 两者都不可用时返回 0（不阻塞工具成功）。
     */
    private static int notifyJobScheduler() {
        try {
            var standalone = com.winning.ihs.agentrt.job.standalone.StandaloneJobCoordinator.INSTANCE;
            if (standalone != null) {
                return standalone.scanYamlDefsNow();
            }
            var scanner = com.winning.ihs.agentrt.job.definition.JobDefScanner.INSTANCE;
            if (scanner != null) {
                return scanner.scanAll();
            }
        } catch (Exception e) {
            log.warn("notifyJobScheduler failed (file already written): {}", e.getMessage());
        }
        return 0;
    }
}
