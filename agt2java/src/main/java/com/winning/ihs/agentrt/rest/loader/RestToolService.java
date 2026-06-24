package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestConfig;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;
import com.winning.ihs.agentrt.tools.base.AbstractAgentTool;
import com.winning.ihs.agentrt.tools.base.AgentToolSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rest 工具运行时 — 加载 dgspace/system/rest，提供搜索与 HTTP 调用。
 */
@Service
public class RestToolService {

    private static final Logger log = LoggerFactory.getLogger(RestToolService.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    public static volatile RestToolService INSTANCE;

    private final Map<String, RestPartition> partitions = new ConcurrentHashMap<>();
    private final Map<String, List<RestToolInfo>> toolsByPartition = new ConcurrentHashMap<>();
    private final Map<String, RestPartitionSearchIndex> searchIndexByPartition = new ConcurrentHashMap<>();
    private final Map<String, RestOperation> operationByKey = new ConcurrentHashMap<>();
    private final Map<String, String> aliasToCanonical = new ConcurrentHashMap<>();
    private final Map<String, Integer> estimatedCountByPartition = new ConcurrentHashMap<>();
    private final Map<String, RestCircuitBreaker> circuitBreakers = new ConcurrentHashMap<>();
    private volatile boolean catalogPresent;
    private volatile int estimatedToolCount = -1;

    public RestToolService() {
        INSTANCE = this;
    }

    @PostConstruct
    public void init() {
        reload();
        warmUpSearchIndexesAsync();
    }

    /** 后台预建全部分区检索索引，避免用户首次 tool_search 承担冷启动 */
    private void warmUpSearchIndexesAsync() {
        if (!catalogPresent || !props().isRestEnabled()) {
            return;
        }
        Thread warmup = new Thread(() -> {
            long started = System.nanoTime();
            try {
                ensureAllIndexed();
                log.info("Rest search index warmup done: {} partitions, {} operations, {}ms",
                        searchIndexByPartition.size(),
                        operationByKey.size(),
                        (System.nanoTime() - started) / 1_000_000);
            } catch (Exception e) {
                log.warn("Rest search index warmup failed: {}", e.getMessage());
            }
        }, "rest-index-warmup");
        warmup.setDaemon(true);
        warmup.start();
    }

    public synchronized void reload() {
        partitions.clear();
        toolsByPartition.clear();
        searchIndexByPartition.clear();
        operationByKey.clear();
        aliasToCanonical.clear();
        estimatedCountByPartition.clear();
        circuitBreakers.clear();
        estimatedToolCount = -1;
        AgentRTProp props = AgentRTProp.INSTANCE;
        catalogPresent = RestResourcePaths.isCatalogPresent(props);
        if (!catalogPresent) {
            log.info("Rest catalog not present under dgspace/system/rest");
            return;
        }
        partitions.putAll(RestPartitionLoader.loadAll(props));
        log.info("RestToolService loaded {} partitions (catalogPresent=true)", partitions.size());
    }

    public boolean isActive() {
        return catalogPresent && props().isRestEnabled();
    }

    public boolean isCatalogPresent() {
        return catalogPresent;
    }

    public int getPartitionCount() {
        return partitions.size();
    }

    public List<RestPartition> listPartitions() {
        return List.copyOf(partitions.values());
    }

    public List<RestPartition> listCallablePartitions() {
        if (SessionRestAuthGate.isRestAvailableForCurrentSession()) {
            return partitions.values().stream()
                    .filter(p -> p.hasEndpoint() || p.isCallableInSession())
                    .toList();
        }
        return partitions.values().stream().filter(RestPartition::hasEndpoint).toList();
    }

    /** 快速估算可调用操作总数 — 不加载 operations 数组，供 ToolResolver 阈值判断 */
    public int getEstimatedToolCount() {
        if (estimatedToolCount >= 0) {
            return estimatedToolCount;
        }
        int total = 0;
        for (RestPartition p : listCallablePartitions()) {
            total += getEstimatedCountForPartition(p.code());
        }
        estimatedToolCount = total;
        return total;
    }

    public int getIndexedToolCount() {
        ensureAllIndexed();
        return operationByKey.size();
    }

    public List<RestToolInfo> getToolInfoList() {
        ensureAllIndexed();
        return operationByKey.values().stream().map(RestSearchIndex::toToolInfo).toList();
    }

    public List<AbstractAgentTool> getAgentTools() {
        return getToolInfoList().stream()
                .map(info -> AgentToolSupport.fromCallback(new RestToolCallback(info)))
                .toList();
    }

    public List<ToolCallback> getToolCallbacks() {
        return getAgentTools().stream().map(AbstractAgentTool::toCallback).toList();
    }

    public Optional<RestToolInfo> findTool(String toolKey) {
        ensurePartitionIndexed(findPartitionForKey(toolKey));
        String resolved = aliasToCanonical.getOrDefault(toolKey, toolKey);
        RestOperation op = operationByKey.get(resolved);
        return op == null ? Optional.empty() : Optional.of(RestSearchIndex.toToolInfo(op));
    }

    public Optional<RestOperation> findOperation(String toolKey) {
        ensurePartitionIndexed(findPartitionForKey(toolKey));
        String resolved = aliasToCanonical.getOrDefault(toolKey, toolKey);
        return Optional.ofNullable(operationByKey.get(resolved));
    }

    public String help(String toolKey) {
        if (!isActive()) {
            return "Error: Rest tools not active.";
        }
        RestToolKeys.Parsed parsed = RestToolKeys.parse(toolKey);
        if (parsed == null) {
            return "Error: Invalid tool_key format.";
        }
        Optional<RestOperation> op = findOperation(toolKey);
        if (op.isEmpty()) {
            return "Error: Rest tool '" + toolKey + "' not found. Use tool_search first.";
        }
        RestPartition partition = partitions.get(parsed.partitionCode());
        try {
            return JSON.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(RestOperationHelp.buildHelp(op.get(), partition));
        } catch (Exception e) {
            return RestOperationHelp.formatText(op.get(), partition);
        }
    }

    public List<RestToolInfo> search(String query, String partition, int topK) {
        return searchScored(query, partition, topK).stream()
                .map(RestSearchIndex.ScoredTool::info)
                .toList();
    }

    public List<RestSearchIndex.ScoredTool> searchScored(String query, String partition, int topK) {
        int limit = Math.min(Math.max(topK, 1), 30);
        if (partition != null && !partition.isBlank()) {
            RestPartitionSearchIndex index = getSearchIndex(partition);
            return index != null ? index.searchScored(query, limit) : List.of();
        }
        List<RestSearchIndex.ScoredTool> merged = new ArrayList<>();
        for (RestPartition p : listCallablePartitions()) {
            RestPartitionSearchIndex index = getSearchIndex(p.code());
            if (index == null) {
                continue;
            }
            merged.addAll(index.searchScored(query, limit));
        }
        merged.sort(java.util.Comparator.comparingDouble(RestSearchIndex.ScoredTool::score).reversed());
        return merged.stream().limit(limit).toList();
    }

    private RestPartitionSearchIndex getSearchIndex(String partitionCode) {
        ensurePartitionIndexed(partitionCode);
        return searchIndexByPartition.get(partitionCode);
    }

    public String callTool(String toolKey, Map<String, Object> args) {
        if (!isActive()) {
            return "Error: Rest tools not active. Check dgspace/system/rest and rest.enabled.";
        }
        RestToolKeys.Parsed parsed = RestToolKeys.parse(toolKey);
        if (parsed == null) {
            return "Error: Invalid rest tool_key format. Expected {partition}__{group}__{operationId}";
        }
        String resolvedKey = aliasToCanonical.getOrDefault(toolKey, toolKey);
        RestCircuitBreaker breaker = circuitBreaker(parsed.partitionCode());
        if (!breaker.allowCall()) {
            return "Error: " + breaker.getFailureMessage();
        }
        ensurePartitionIndexed(parsed.partitionCode());
        RestOperation op = operationByKey.get(resolvedKey);
        if (op == null) {
            return "Error: Rest tool '" + toolKey + "' not found. Use tool_search first.";
        }
        RestPartition partition = partitions.get(parsed.partitionCode());
        if (partition == null || !isPartitionCallable(partition)) {
            return "Error: Partition endpoint not configured for " + parsed.partitionCode();
        }
        try {
            String result = RestHttpExecutor.execute(
                    partition,
                    partition.endpoint(),
                    op,
                    args,
                    props().getRestCallTimeoutMs());
            if (result.startsWith("HTTP ") && result.contains(" error ")) {
                breaker.recordFailure();
            } else {
                breaker.recordSuccess();
            }
            return RestCallResponseAdvisor.advise(result, op, args);
        } catch (Exception e) {
            breaker.recordFailure();
            log.error("rest_call failed {}: {}", toolKey, e.getMessage());
            return "Error calling rest tool " + toolKey + ": " + e.getMessage();
        }
    }

    /** 搜索模式下注入的 REST 调用 workflow（不含分区清单）。 */
    public String buildRestUsagePromptBlock() {
        return buildPartitionUsageBlock();
    }

    /** REST 分区简要列表 — 供 {@code <rest_inventory>} 注入。 */
    public String formatPartitionBriefList() {
        RestConfig cfg = props().getRest();
        boolean zh = "zh".equalsIgnoreCase(props().getLanguage());
        StringBuilder sb = new StringBuilder();
        List<RestPartition> callable = listCallablePartitions();
        int shown = 0;
        int max = Math.max(cfg.getMaxPartitionsInPrompt(), 1);
        for (RestPartition p : callable) {
            if (shown >= max) {
                break;
            }
            int opCount = getEstimatedCountForPartition(p.code());
            String endpoint = p.hasEndpoint() ? p.endpoint().baseUrl() : "n/a";
            String summary = p.summary() == null || p.summary().isBlank() ? p.code() : p.summary();
            sb.append(String.format("- **%s**", p.code()));
            if (zh) {
                sb.append(String.format("（约 %d 个操作，endpoint %s — %s）%n", opCount, endpoint, summary));
            } else {
                sb.append(String.format(" (~%d operations, endpoint %s — %s)%n", opCount, endpoint, summary));
            }
            shown++;
        }
        if (callable.size() > shown) {
            sb.append(zh
                    ? String.format("... 另有 %d 个分区未列出（完整清单见 <rest_inventory> 或 rest_list_tools / tool_search scope=partition）%n",
                    callable.size() - shown)
                    : String.format("... and %d more partitions not listed (see <rest_inventory> or rest_list_tools / tool_search scope=partition)%n",
                    callable.size() - shown));
        }
        return sb.toString();
    }

    /** 按分区分页列举 REST 操作 — 供 {@code rest_list_tools} 使用。 */
    public Map<String, Object> listToolsForPartition(String partitionCode, Integer page, Integer pageSize) {
        int pageNum = page == null || page < 1 ? 1 : page;
        int size = pageSize == null ? 50 : Math.min(Math.max(pageSize, 1), 100);
        RestPartition partition = partitions.get(partitionCode);
        if (partition == null) {
            return Map.of("code", 404, "error", "Error: REST partition '" + partitionCode + "' not found in catalog.");
        }
        if (!isPartitionCallable(partition)) {
            return Map.of("code", 503, "error",
                    "Error: Partition '" + partitionCode + "' is not callable in this session (no endpoint / not logged in).");
        }
        List<RestToolInfo> all = getToolsForPartition(partitionCode);
        int total = all.size();
        int from = (pageNum - 1) * size;
        List<Map<String, Object>> rows = new ArrayList<>();
        if (from < total) {
            int to = Math.min(from + size, total);
            for (RestToolInfo info : all.subList(from, to)) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("tool_key", info.toolKey());
                row.put("method", info.method());
                row.put("path", info.path());
                if (info.description() != null && !info.description().isBlank()) {
                    row.put("description", info.description());
                }
                rows.add(row);
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", 200);
        body.put("partition", partitionCode);
        body.put("total", total);
        body.put("page", pageNum);
        body.put("pageSize", size);
        body.put("tools", rows);
        if (total > pageNum * size) {
            body.put("hasMore", true);
        }
        return body;
    }

    private String buildPartitionUsageBlock() {
        boolean zh = "zh".equalsIgnoreCase(props().getLanguage());
        StringBuilder sb = new StringBuilder("<rest_usage>\n");
        if (zh) {
            sb.append("REST 工具未全量注入（数量过多）。推荐流程：\n");
            sb.append("1. tool_search(query, family=rest) → 返回 partition / tool_key\n");
            sb.append("2. rest_help(tool_key) → 查看 path/header/body 分流与 exampleArguments（可选）\n");
            sb.append("3. rest_call(tool_key, arguments) → 按 in 分流执行 HTTP（header 不进 body）\n");
        } else {
            sb.append("Individual REST operations are NOT all in your tool list (too many). Workflow:\n");
            sb.append("1. tool_search(query, family=rest) → partition / tool_key\n");
            sb.append("2. rest_help(tool_key) → path/header/body routing + exampleArguments (optional)\n");
            sb.append("3. rest_call(tool_key, arguments) → HTTP call with args routed by param in\n");
        }
        sb.append("</rest_usage>");
        return sb.toString();
    }

    private List<RestToolInfo> getToolsForPartition(String partitionCode) {
        ensurePartitionIndexed(partitionCode);
        return toolsByPartition.getOrDefault(partitionCode, List.of());
    }

    private int getEstimatedCountForPartition(String partitionCode) {
        return estimatedCountByPartition.computeIfAbsent(partitionCode, code ->
                RestCatalogLoader.countPartitionOperations(AgentRTProp.INSTANCE, code));
    }

    private RestCircuitBreaker circuitBreaker(String partitionCode) {
        RestConfig cfg = props().getRest();
        return circuitBreakers.computeIfAbsent(partitionCode, code -> new RestCircuitBreaker(
                code, cfg.getCircuitBreakerThreshold(), cfg.getCircuitBreakerCooldownMs()));
    }

    private void ensureAllIndexed() {
        for (RestPartition p : listCallablePartitions()) {
            ensurePartitionIndexed(p.code());
        }
    }

    private synchronized void ensurePartitionIndexed(String partitionCode) {
        if (partitionCode == null || toolsByPartition.containsKey(partitionCode)) {
            return;
        }
        RestPartition partition = partitions.get(partitionCode);
        if (partition == null || !isPartitionCallable(partition)) {
            toolsByPartition.put(partitionCode, List.of());
            searchIndexByPartition.put(partitionCode, RestPartitionSearchIndex.build(List.of()));
            return;
        }
        List<RestOperation> rawOps = RestCatalogLoader.loadPartitionCatalog(AgentRTProp.INSTANCE, partitionCode);
        List<RestOperation> ops = RestOperationCanonicalizer.dedupe(rawOps);
        Map<String, String> aliases = RestOperationCanonicalizer.aliasMap(rawOps);
        aliasToCanonical.putAll(aliases);
        List<RestToolInfo> tools = new ArrayList<>();
        for (RestOperation op : ops) {
            RestToolInfo info = RestSearchIndex.toToolInfo(op);
            tools.add(info);
            operationByKey.put(info.toolKey(), op);
        }
        for (Map.Entry<String, String> alias : aliases.entrySet()) {
            RestOperation canonical = operationByKey.get(alias.getValue());
            if (canonical != null) {
                operationByKey.put(alias.getKey(), canonical);
            }
        }
        toolsByPartition.put(partitionCode, List.copyOf(tools));
        searchIndexByPartition.put(partitionCode, RestPartitionSearchIndex.build(tools));
        log.info("Indexed rest partition {}: {} canonical operations ({} aliases)",
                partitionCode, tools.size(), aliases.size());
    }

    private String findPartitionForKey(String toolKey) {
        RestToolKeys.Parsed p = RestToolKeys.parse(toolKey);
        return p != null ? p.partitionCode() : null;
    }

    private static AgentRTProp props() {
        return AgentRTProp.INSTANCE;
    }

    private static boolean isPartitionCallable(RestPartition partition) {
        if (partition.hasEndpoint()) {
            return true;
        }
        return SessionRestAuthGate.isRestAvailableForCurrentSession() && partition.isCallableInSession();
    }
}
