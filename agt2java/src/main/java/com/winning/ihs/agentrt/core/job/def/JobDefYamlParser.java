package com.winning.ihs.agentrt.core.job.def;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.job.execute.JobHandlerRegistry;
import com.winning.ihs.agentrt.core.job.schedule.JobNextFireSupport;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * 解析资源包 {@code jobs/*.job.yaml}，对齐 {@code docs/设计方案/智能体任务调度.md} §5.1。
 */
@Component
public class JobDefYamlParser {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final Yaml yaml = new Yaml();

    public ParsedJobDef parse(Path file) {
        try {
            return parseString(Files.readString(file), file);
        } catch (JobDefParseException e) {
            throw e;
        } catch (Exception e) {
            throw new JobDefParseException("Failed to read job file: " + file, e);
        }
    }

    public ParsedJobDef parseString(String content, Path sourceFile) {
        Object root = yaml.load(content);
        if (!(root instanceof Map<?, ?> doc)) {
            throw new JobDefParseException("Job YAML root must be a map: " + sourceFile);
        }
        Map<String, Object> metadata = mapOrEmpty(doc.get("metadata"));
        Map<String, Object> spec = mapOrEmpty(doc.get("spec"));

        String name = stringVal(metadata.get("name"));
        if (name == null || name.isBlank()) {
            throw new JobDefParseException("metadata.name is required: " + sourceFile);
        }

        ParsedJobDef parsed = new ParsedJobDef();
        parsed.setName(name.trim());
        parsed.setDisplayName(firstNonBlank(
                stringVal(metadata.get("displayName")),
                stringVal(metadata.get("display_name")),
                parsed.getName()));
        parsed.setDescription(stringVal(metadata.get("description")));
        parsed.setHandler(stringVal(spec.get("handler")));
        parsed.setParams(mapOrNull(spec.get("params")));
        parsed.setRunMode(stringVal(spec.get("runMode")));
        parsed.setEnabled(boolVal(spec.get("enabled"), true));

        Map<String, Object> trigger = mapOrEmpty(spec.get("trigger"));
        parsed.setTriggerType(stringVal(trigger.get("type")));
        parsed.setTriggerExpr(buildTriggerExpr(trigger));
        parsed.setTriggerTz(firstNonBlank(
                stringVal(trigger.get("timezone")),
                stringVal(trigger.get("timeZone"))));

        Map<String, Object> route = mapOrEmpty(spec.get("route"));
        parsed.setRouteStrategy(firstNonBlank(stringVal(route.get("strategy")), "any"));
        if (route.get("timeoutSeconds") instanceof Number n) {
            parsed.setTimeoutSec(n.intValue());
        }
        if (route.get("maxRetries") instanceof Number n) {
            parsed.setMaxRetries(n.intValue());
        }
        if (route.get("retryIntervalSeconds") instanceof Number n) {
            parsed.setRetryIntervalSec(n.intValue());
        }

        parsed.setMisfireStrategy(normalizeMisfire(stringVal(spec.get("misfireStrategy"))));
        parsed.setBlockStrategy(normalizeBlock(stringVal(spec.get("blockStrategy"))));
        parsed.setOwner(stringVal(spec.get("owner")));
        parsed.setScope(firstNonBlank(stringVal(spec.get("scope")), "workspace"));
        parsed.setSourceFile(sourceFile);
        return parsed;
    }

    public JobDef toJobDef(ParsedJobDef parsed, String scope, String checksum, JobHandlerRegistry registry) {
        String jobScope = parsed.getScope().startsWith("workspace")
                ? scope
                : parsed.getScope();
        JobDef def = new JobDef();
        def.setJobKey(JobKey.of("resource", jobScope, parsed.getName()).canonical());
        def.setSource("resource");
        def.setScope(jobScope);
        def.setName(parsed.getName());
        def.setDisplayName(parsed.getDisplayName());
        def.setDescription(parsed.getDescription());
        def.setHandler(parsed.getHandler());
        def.setRunMode(firstNonBlank(parsed.getRunMode(),
                parsed.getHandler() != null && parsed.getHandler().startsWith("memory.")
                        ? "BEAN" : "GLUE_PROMPT"));
        def.setParamsJson(serializeParams(parsed.getParams()));
        def.setTriggerType(parsed.getTriggerType());
        def.setTriggerExpr(parsed.getTriggerExpr());
        def.setTriggerTz(parsed.getTriggerTz());
        def.setRouteStrategy(parsed.getRouteStrategy());
        def.setMisfireStrategy(parsed.getMisfireStrategy());
        def.setBlockStrategy(parsed.getBlockStrategy());
        def.setTimeoutSec(parsed.getTimeoutSec() > 0 ? parsed.getTimeoutSec() : 3600);
        def.setMaxRetries(Math.max(0, parsed.getMaxRetries()));
        def.setRetryIntervalSec(parsed.getRetryIntervalSec() > 0 ? parsed.getRetryIntervalSec() : 60);
        def.setOwner(parsed.getOwner());
        if (parsed.getParams() != null) {
            Object agent = parsed.getParams().get("agent");
            if (agent != null) {
                def.setAgentCode(String.valueOf(agent));
            }
        }
        def.setChecksum(checksum);
        if (parsed.getSourceFile() != null) {
            def.setResourcePath(parsed.getSourceFile().toString());
        }
        boolean handlerOk = parsed.getHandler() != null && registry.contains(parsed.getHandler());
        def.setEnabled(handlerOk && parsed.isEnabled() ? 1 : 0);
        def.setNextFireAt(JobNextFireSupport.initialNextFire(def, System.currentTimeMillis()));
        return def;
    }

    public JobDefRecord toRecord(ParsedJobDef parsed, String scope, String checksum, JobHandlerRegistry registry) {
        return JobDefRecord.from(toJobDef(parsed, scope, checksum, registry));
    }

    private static String buildTriggerExpr(Map<String, Object> trigger) {
        String type = stringVal(trigger.get("type"));
        if (type == null) {
            return null;
        }
        return switch (type) {
            case "cron" -> stringVal(trigger.get("expression"));
            case "fixed_delay", "fixed_rate" -> {
                String interval = stringVal(trigger.get("interval"));
                yield interval != null ? type + ":" + interval : null;
            }
            case "once" -> "once";
            default -> stringVal(trigger.get("expression"));
        };
    }

    private static String normalizeMisfire(String raw) {
        if (raw == null || raw.isBlank()) {
            return JobDefRecord.MISFIRE_IGNORE;
        }
        return switch (raw.toUpperCase()) {
            case "EXECUTE_ONCE" -> JobDefRecord.MISFIRE_EXECUTE_ONCE;
            default -> JobDefRecord.MISFIRE_IGNORE;
        };
    }

    private static String normalizeBlock(String raw) {
        if (raw == null || raw.isBlank()) {
            return JobDefRecord.BLOCK_SERIAL;
        }
        return switch (raw.toUpperCase()) {
            case "DISCARD_LATER" -> JobDefRecord.BLOCK_DISCARD_LATER;
            case "COVER_EARLY" -> JobDefRecord.BLOCK_COVER_EARLY;
            default -> JobDefRecord.BLOCK_SERIAL;
        };
    }

    private static String serializeParams(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return null;
        }
        try {
            return JSON.writeValueAsString(params);
        } catch (Exception e) {
            throw new JobDefParseException("Failed to serialize spec.params", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOrEmpty(Object o) {
        if (o instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        return Map.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOrNull(Object o) {
        if (o instanceof Map<?, ?> m) {
            return (Map<String, Object>) m;
        }
        return null;
    }

    private static String stringVal(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    private static boolean boolVal(Object o, boolean defaultVal) {
        if (o instanceof Boolean b) {
            return b;
        }
        if (o instanceof String s) {
            return Boolean.parseBoolean(s);
        }
        return defaultVal;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                return v;
            }
        }
        return null;
    }

    public static final class ParsedJobDef {
        private String name;
        private String displayName;
        private String description;
        private String handler;
        private Map<String, Object> params;
        private String runMode;
        private boolean enabled = true;
        private String triggerType;
        private String triggerExpr;
        private String triggerTz;
        private String routeStrategy = "any";
        private int timeoutSec;
        private int maxRetries;
        private int retryIntervalSec;
        private String misfireStrategy = JobDefRecord.MISFIRE_IGNORE;
        private String blockStrategy = JobDefRecord.BLOCK_SERIAL;
        private String owner;
        private String scope = "workspace";
        private Path sourceFile;

        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getDisplayName() { return displayName; }
        public void setDisplayName(String displayName) { this.displayName = displayName; }
        public String getDescription() { return description; }
        public void setDescription(String description) { this.description = description; }
        public String getHandler() { return handler; }
        public void setHandler(String handler) { this.handler = handler; }
        public Map<String, Object> getParams() { return params; }
        public void setParams(Map<String, Object> params) { this.params = params; }
        public String getRunMode() { return runMode; }
        public void setRunMode(String runMode) { this.runMode = runMode; }
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getTriggerType() { return triggerType; }
        public void setTriggerType(String triggerType) { this.triggerType = triggerType; }
        public String getTriggerExpr() { return triggerExpr; }
        public void setTriggerExpr(String triggerExpr) { this.triggerExpr = triggerExpr; }
        public String getTriggerTz() { return triggerTz; }
        public void setTriggerTz(String triggerTz) { this.triggerTz = triggerTz; }
        public String getRouteStrategy() { return routeStrategy; }
        public void setRouteStrategy(String routeStrategy) { this.routeStrategy = routeStrategy; }
        public int getTimeoutSec() { return timeoutSec; }
        public void setTimeoutSec(int timeoutSec) { this.timeoutSec = timeoutSec; }
        public int getMaxRetries() { return maxRetries; }
        public void setMaxRetries(int maxRetries) { this.maxRetries = maxRetries; }
        public int getRetryIntervalSec() { return retryIntervalSec; }
        public void setRetryIntervalSec(int retryIntervalSec) { this.retryIntervalSec = retryIntervalSec; }
        public String getMisfireStrategy() { return misfireStrategy; }
        public void setMisfireStrategy(String misfireStrategy) { this.misfireStrategy = misfireStrategy; }
        public String getBlockStrategy() { return blockStrategy; }
        public void setBlockStrategy(String blockStrategy) { this.blockStrategy = blockStrategy; }
        public String getOwner() { return owner; }
        public void setOwner(String owner) { this.owner = owner; }
        public String getScope() { return scope; }
        public void setScope(String scope) { this.scope = scope; }
        public Path getSourceFile() { return sourceFile; }
        public void setSourceFile(Path sourceFile) { this.sourceFile = sourceFile; }
    }
}
