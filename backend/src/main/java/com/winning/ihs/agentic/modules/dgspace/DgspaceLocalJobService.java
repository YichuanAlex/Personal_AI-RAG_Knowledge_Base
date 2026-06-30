package com.winning.ihs.agentic.modules.dgspace;

import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import com.winning.ihs.agentrt.job.definition.JobDefParseException;
import com.winning.ihs.agentrt.job.definition.JobDefYamlParser;
import com.winning.ihs.agentrt.job.definition.JobKey;
import com.winning.ihs.agentrt.job.standalone.StandaloneJobCoordinator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 扫描物料库 {@code *.job.yaml}，供自动化列表等 UI 使用。
 */
@Service
public class DgspaceLocalJobService {

    private static final Logger log = LoggerFactory.getLogger(DgspaceLocalJobService.class);

    private final GitDspaceSyncProperties props;
    private final Path dgspaceRepoRoot;
    private final JobDefYamlParser yamlParser;

    public DgspaceLocalJobService(GitDspaceSyncProperties props,
                                  JobDefYamlParser yamlParser,
                                  @Value("${agentrt.dgspace.repo-root:./dgspace}") String dgspaceRepoRoot) {
        this.props = props;
        this.yamlParser = yamlParser;
        this.dgspaceRepoRoot = Path.of(dgspaceRepoRoot).toAbsolutePath().normalize();
    }

    public record LocalJobItem(
            String jobKey,
            String name,
            String displayName,
            String description,
            String agent,
            String prompt,
            String scope,
            String scopeLabel,
            /** spec.params.workspace — job 产物落盘目录 */
            String workspaceDirectory,
            String yamlPath,
            String yamlRelativePath,
            boolean enabled,
            String triggerType,
            String triggerExpr,
            long updatedAt
    ) {}

    public List<LocalJobItem> listAll() {
        List<LocalJobItem> items = new ArrayList<>();
        scanRepoJobs(dgspaceSystemRoot(), "workspace:system", items);
        Path agentsRoot = dgspaceAgentsRoot();
        if (Files.isDirectory(agentsRoot)) {
            try (Stream<Path> stream = Files.list(agentsRoot)) {
                for (Path agentDir : stream.filter(Files::isDirectory).sorted().toList()) {
                    String agentId = agentDir.getFileName().toString();
                    if (agentId.startsWith(".")) {
                        continue;
                    }
                    scanDirectory(agentDir.resolve(".agent").resolve("jobs"),
                            "workspace:agent-" + agentId, items);
                }
            } catch (IOException e) {
                log.warn("List agents for job scan failed: {}", e.getMessage());
            }
        }
        Path doppelRoot = dgspaceDoppelRoot();
        if (Files.isDirectory(doppelRoot)) {
            try (Stream<Path> stream = Files.list(doppelRoot)) {
                for (Path userDir : stream.filter(Files::isDirectory).sorted().toList()) {
                    String userId = userDir.getFileName().toString();
                    if (userId.startsWith(".")) {
                        continue;
                    }
                    scanRepoJobs(userDir, "workspace:user-" + userId, items);
                }
            } catch (IOException e) {
                log.warn("List doppel users for job scan failed: {}", e.getMessage());
            }
        }
        items.sort(Comparator.comparing(LocalJobItem::updatedAt).reversed());
        return items;
    }

    public Optional<LocalJobItem> findByJobKey(String jobKey) {
        if (jobKey == null || jobKey.isBlank()) {
            return Optional.empty();
        }
        return listAll().stream().filter(item -> jobKey.equals(item.jobKey())).findFirst();
    }

    public LocalJobItem requireByJobKey(String jobKey) {
        return findByJobKey(jobKey)
                .orElseThrow(() -> new IllegalArgumentException("Job not found: " + jobKey));
    }

    public void setEnabled(String jobKey, boolean enabled) throws IOException {
        LocalJobItem item = requireByJobKey(jobKey);
        Path file = Path.of(item.yamlPath());
        Map<String, Object> doc = loadYamlDoc(file);
        @SuppressWarnings("unchecked")
        Map<String, Object> spec = mapOrCreate(doc, "spec");
        spec.put("enabled", enabled);
        writeYamlDoc(file, doc);
        refreshJobRuntime();
    }

    public void deleteByJobKey(String jobKey) throws IOException {
        LocalJobItem item = requireByJobKey(jobKey);
        Files.deleteIfExists(Path.of(item.yamlPath()));
        refreshJobRuntime();
    }

    public record YamlJobUpdate(
            String displayName,
            String prompt,
            String scheduleMode,
            String cronExpr,
            String intervalExpr,
            Long onceAtMs,
            Boolean enabled
    ) {}

    public LocalJobItem updateContent(String jobKey, YamlJobUpdate update) throws IOException {
        LocalJobItem item = requireByJobKey(jobKey);
        Path file = Path.of(item.yamlPath());
        Map<String, Object> doc = loadYamlDoc(file);
        Map<String, Object> metadata = mapOrCreate(doc, "metadata");
        if (update.displayName() != null && !update.displayName().isBlank()) {
            metadata.put("displayName", update.displayName().trim());
        }
        Map<String, Object> spec = mapOrCreate(doc, "spec");
        if (update.prompt() != null) {
            Map<String, Object> params = mapOrCreate(spec, "params");
            params.put("prompt", update.prompt());
        }
        if (update.enabled() != null) {
            spec.put("enabled", update.enabled());
        }
        applySchedule(spec, update);
        writeYamlDoc(file, doc);
        refreshJobRuntime();
        return toItem(file, item.scope());
    }

    private void applySchedule(Map<String, Object> spec, YamlJobUpdate update) {
        if (update.scheduleMode() == null || update.scheduleMode().isBlank()) {
            return;
        }
        Map<String, Object> trigger = mapOrCreate(spec, "trigger");
        String tz = stringVal(trigger.get("timezone"));
        if (tz.isBlank()) {
            trigger.put("timezone", "Asia/Shanghai");
        }
        String mode = update.scheduleMode().trim().toUpperCase();
        switch (mode) {
            case "INTERVAL" -> {
                trigger.put("type", "fixed_delay");
                String expr = update.intervalExpr();
                String interval = expr != null && expr.startsWith("fixed_delay:")
                        ? expr.substring("fixed_delay:".length()).trim()
                        : (expr != null ? expr.trim() : "");
                if (!interval.isBlank()) {
                    trigger.put("interval", interval);
                }
                trigger.remove("expression");
            }
            case "ONCE" -> {
                trigger.put("type", "once");
                trigger.remove("expression");
                trigger.remove("interval");
                if (update.onceAtMs() != null && update.onceAtMs() > 0) {
                    Map<String, Object> params = mapOrCreate(spec, "params");
                    params.put("_onceAtMs", update.onceAtMs());
                }
            }
            default -> {
                if (update.cronExpr() != null && !update.cronExpr().isBlank()) {
                    trigger.put("type", "cron");
                    trigger.put("expression", update.cronExpr().trim());
                    trigger.remove("interval");
                }
            }
        }
    }

    private void scanRepoJobs(Path repoRoot, String scope, List<LocalJobItem> items) {
        if (!Files.isDirectory(repoRoot)) {
            return;
        }
        Path sharedRoot = repoRoot.resolve("shared");
        if (Files.isDirectory(sharedRoot)) {
            scanDirectory(sharedRoot.resolve("jobs"), scope, items);
        }
        scanDirectory(repoRoot.resolve("jobs"), scope, items);
    }

    private void scanDirectory(Path jobsRoot, String scope, List<LocalJobItem> items) {
        if (!Files.isDirectory(jobsRoot)) {
            return;
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(jobsRoot)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".job.yaml"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            log.warn("Job scan failed for {}: {}", jobsRoot, e.getMessage());
            return;
        }
        for (Path file : files) {
            try {
                items.add(toItem(file, scope));
            } catch (JobDefParseException e) {
                log.warn("Skip invalid job yaml {}: {}", file, e.getMessage());
            }
        }
    }

    private LocalJobItem toItem(Path file, String scope) {
        JobDefYamlParser.ParsedJobDef parsed = yamlParser.parse(file);
        String jobKey = JobKey.of("resource", scope, parsed.getName()).canonical();
        Map<String, Object> params = parsed.getParams() != null ? parsed.getParams() : Map.of();
        String agent = stringVal(params.get("agent"));
        String prompt = stringVal(params.get("prompt"));
        String workspaceDirectory = stringVal(params.get("workspace"));
        long updatedAt = fileUpdatedAt(file);
        String relative = dgspaceRepoRoot.relativize(file.toAbsolutePath().normalize()).toString().replace('\\', '/');
        return new LocalJobItem(
                jobKey,
                parsed.getName(),
                parsed.getDisplayName(),
                parsed.getDescription(),
                agent,
                prompt,
                scope,
                scopeLabel(scope),
                workspaceDirectory.isEmpty() ? null : workspaceDirectory,
                file.toAbsolutePath().normalize().toString(),
                relative,
                parsed.isEnabled(),
                parsed.getTriggerType(),
                parsed.getTriggerExpr(),
                updatedAt
        );
    }

    private static String scopeLabel(String scope) {
        if (scope == null) {
            return "";
        }
        if ("workspace:system".equals(scope)) {
            return "公共";
        }
        if (scope.startsWith("workspace:agent-")) {
            return scope.substring("workspace:agent-".length());
        }
        if (scope.startsWith("workspace:user-")) {
            return "用户 " + scope.substring("workspace:user-".length());
        }
        return scope;
    }

    private static long fileUpdatedAt(Path file) {
        try {
            FileTime time = Files.getLastModifiedTime(file);
            return time.toMillis();
        } catch (IOException e) {
            return System.currentTimeMillis();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadYamlDoc(Path file) throws IOException {
        Object root = new Yaml().load(Files.readString(file, StandardCharsets.UTF_8));
        if (!(root instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("Invalid job yaml: " + file);
        }
        return new LinkedHashMap<>((Map<String, Object>) map);
    }

    private static void writeYamlDoc(Path file, Map<String, Object> doc) throws IOException {
        String content = new Yaml().dump(doc);
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mapOrCreate(Map<String, Object> doc, String key) {
        Object existing = doc.get(key);
        if (existing instanceof Map<?, ?> map) {
            LinkedHashMap<String, Object> copy = new LinkedHashMap<>();
            map.forEach((k, v) -> copy.put(String.valueOf(k), v));
            doc.put(key, copy);
            return copy;
        }
        LinkedHashMap<String, Object> created = new LinkedHashMap<>();
        doc.put(key, created);
        return created;
    }

    private static String stringVal(Object value) {
        if (value == null) {
            return "";
        }
        return String.valueOf(value).trim();
    }

    private void refreshJobRuntime() {
        try {
            StandaloneJobCoordinator coordinator = StandaloneJobCoordinator.INSTANCE;
            if (coordinator != null) {
                coordinator.scanYamlDefsNow();
            }
        } catch (Exception e) {
            log.warn("Refresh job runtime after yaml change failed: {}", e.getMessage());
        }
    }

    private Path dgspaceSystemRoot() {
        return dgspaceRepoRoot.resolve(props.getSystem().getLocal());
    }

    private Path dgspaceAgentsRoot() {
        return dgspaceRepoRoot.resolve(props.getAgents().getLocal());
    }

    private Path dgspaceDoppelRoot() {
        return dgspaceRepoRoot.resolve(props.getUser().getLocal());
    }
}
