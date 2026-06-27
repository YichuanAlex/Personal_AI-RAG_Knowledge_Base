package com.winning.ihs.agentrt.tools.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.winning.ihs.agentrt.asset.space.SystemWriteScope;
import com.winning.ihs.agentrt.tools.base.ToolDefintion;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

/**
 * job_create 工具 — 在当前调用方自己 .agent/jobs/jobs.json 聚合文件中追加一个定时任务。
 *
 * <p>读取现有 jobs.json → 往 jobs 数组追加新 job 对象（自动生成 id/时间戳）→ 写回 → 热加载。
 * 保留既有任务。仅普通 dgspace 智能体/分身可用。
 */
public class JobCreateTool extends BundleAssetCreateToolBase {

    public static volatile JobCreateTool INSTANCE;
    public static final String TOOL_ID = "job_create";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public JobCreateTool() {
        INSTANCE = this;
    }

    @Override
    public ToolInfo info() {
        return define();
    }

    public static ToolInfo define() {
        String desc = "Append a new cron job to your own .agent/jobs/jobs.json and hot-reload. "
                + "Auto-generates id/createdAt/updatedAt; preserves existing jobs. "
                + "Only ordinary dgspace agents/avatars (not built-in full-access).";
        return ToolDefintion.define(TOOL_ID, desc, """
                {
                  "type": "object",
                  "properties": {
                    "name": {"type": "string", "description": "Job name."},
                    "agentId": {"type": "string", "description": "Agent that runs the job (usually yourself)."},
                    "cronExpr": {"type": "string", "description": "Cron expression, e.g. '0 8 * * *'."},
                    "tz": {"type": "string", "description": "Timezone, e.g. Asia/Shanghai. Default Asia/Shanghai."},
                    "message": {"type": "string", "description": "Message sent to the agent when the job fires."},
                    "description": {"type": "string", "description": "Job description.", "required": false},
                    "enabled": {"type": "boolean", "description": "Default true.", "required": false}
                  },
                  "required": ["name", "agentId", "cronExpr", "message"]
                }
                """);
    }

    @Tool(name = "job_create", description = "Append a new cron job to your own .agent/jobs/jobs.json and hot-reload.")
    public Map<String, Object> execute(
            @ToolParam(description = "Job name") String name,
            @ToolParam(description = "Agent that runs the job") String agentId,
            @ToolParam(description = "Cron expression, e.g. '0 8 * * *'") String cronExpr,
            @ToolParam(description = "Timezone, default Asia/Shanghai", required = false) String tz,
            @ToolParam(description = "Message sent to the agent when the job fires") String message,
            @ToolParam(description = "Job description", required = false) String description,
            @ToolParam(description = "Default true", required = false) Boolean enabled) {

        log.info("=== Tool call: job_create === name={} agent={} cron={} caller={}",
                name, agentId, cronExpr, callerName());

        SystemWriteScope scope = requireScope();
        if (scope == null) return noScopeError();
        if (isBlank(name) || isBlank(agentId) || isBlank(cronExpr) || isBlank(message)) {
            return fail("name/agentId/cronExpr/message 不能为空");
        }

        String relPath = "jobs/jobs.json";
        try {
            Path file = scope.resolve(relPath);
            ObjectNode root;
            ArrayNode jobs;
            String existing = readText(file);
            if (existing == null) {
                root = MAPPER.createObjectNode();
                root.put("version", 1);
                jobs = root.putArray("jobs");
            } else {
                JsonNode parsed = MAPPER.readTree(existing);
                root = parsed instanceof ObjectNode o ? o : MAPPER.createObjectNode();
                JsonNode jobsNode = root.get("jobs");
                jobs = jobsNode instanceof ArrayNode a ? a : root.putArray("jobs");
                if (!root.has("version")) {
                    root.put("version", 1);
                }
            }

            long now = System.currentTimeMillis();
            ObjectNode job = MAPPER.createObjectNode();
            job.put("id", UUID.randomUUID().toString());
            job.put("agentId", agentId.trim());
            job.put("name", name.trim());
            job.put("description", description == null ? "" : description.trim());
            job.put("enabled", enabled == null || enabled);
            job.put("createdAtMs", now);
            job.put("updatedAtMs", now);
            ObjectNode schedule = job.putObject("schedule");
            schedule.put("kind", "cron");
            schedule.put("expr", cronExpr.trim());
            schedule.put("tz", isBlank(tz) ? "Asia/Shanghai" : tz.trim());
            job.put("sessionTarget", "isolated");
            job.put("wakeMode", "now");
            ObjectNode payload = job.putObject("payload");
            payload.put("kind", "agentTurn");
            payload.put("message", message);

            jobs.add(job);
            String json = MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root);
            writeText(file, json);
            reload();
            Map<String, Object> out = ok(scope, relPath, file);
            out.put("jobId", job.get("id").asText());
            out.put("totalJobs", jobs.size());
            return out;
        } catch (IllegalArgumentException e) {
            return fail(e.getMessage());
        } catch (Exception e) {
            log.warn("job_create failed: name={} {}", name, e.getMessage());
            return fail("创建失败: " + e.getMessage());
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
