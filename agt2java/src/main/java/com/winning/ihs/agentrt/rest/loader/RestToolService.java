package com.winning.ihs.agentrt.rest.loader;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestConfig;
import com.winning.ihs.agentrt.rest.model.RestEndpoint;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestPartition;
import com.winning.ihs.agentrt.rest.model.RestToolInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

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
    private final Map<String, Integer> estimatedCountByPartition = new ConcurrentHashMap<>();
    private final Map<String, RestCircuitBreaker> circuitBreakers = new ConcurrentHashMap<>();
    private volatile boolean catalogPresent;
    private volatile int estimatedToolCount = -1;
    private volatile boolean countsReady;
    private final AtomicInteger pendingPartitions = new AtomicInteger(0);

    public RestToolService() {
        INSTANCE = this;
    }

    @PostConstruct
    public void init() {
        reload();
    }

    public synchronized void reload() {
        partitions.clear();
        toolsByPartition.clear();
        searchIndexByPartition.clear();
        operationByKey.clear();
        estimatedCountByPartition.clear();
        circuitBreakers.clear();
        estimatedToolCount = -1;
        RestEndpointResolver.INSTANCE.invalidateAll();
        AgentRTProp props = AgentRTProp.INSTANCE;
        catalogPresent = RestResourcePaths.isCatalogPresent(props);
        if (!catalogPresent) {
            log.info("Rest catalog not present under dgspace/system/rest");
            return;
        }
        partitions.putAll(RestPartitionLoader.loadAll(props));
        log.info("RestToolService loaded {} partitions (catalogPresent=true)", partitions.size());

        // 后台线程预计算各分区操作数量，避免首次访问时阻塞调用线程
        countsReady = false;
        List<RestPartition> withCatalog = partitions.values().stream()
                .filter(p -> RestResourcePaths.hasPartitionCatalog(props, p.code()))
                .toList();
        pendingPartitions.set(withCatalog.size());
        if (!withCatalog.isEmpty()) {
            Thread bgEstimator = new Thread(() -> {
                int total = 0;
                for (RestPartition p : withCatalog) {
                    int count = RestCatalogLoader.countPartitionOperations(props, p.code());
                    estimatedCountByPartition.put(p.code(), count);
                    total += count;
                    pendingPartitions.decrementAndGet();
                }
                estimatedToolCount = total;
                countsReady = true;
                log.info("Background count estimation done: {} operations across {} partitions",
                        total, withCatalog.size());
            }, "rest-count-estimator");
            bgEstimator.setDaemon(true);
            bgEstimator.start();
        } else {
            estimatedToolCount = 0;
            countsReady = true;
        }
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
        AgentRTProp props = props();
        return partitions.values().stream().filter(p -> p.isCallable(props)).toList();
    }

    public List<RestPartition> listSearchablePartitions() {
        AgentRTProp props = props();
        return partitions.values().stream()
                .filter(p -> RestResourcePaths.hasPartitionCatalog(props, p.code()))
                .toList();
    }

    /** 快速估算可调用操作总数 — 不加载 operations 数组，供 ToolResolver 阈值判断。
     * 首次访问如后台预计算未完成，返回 0（不阻塞调用线程）。 */
    public int getEstimatedToolCount() {
        return countsReady ? estimatedToolCount : 0;
    }

    public int getIndexedToolCount() {
        ensureAllIndexed();
        return operationByKey.size();
    }

    public List<RestToolInfo> getToolInfoList() {
        ensureAllIndexed();
        return operationByKey.values().stream().map(RestSearchIndex::toToolInfo).toList();
    }

    public List<ToolCallback> getToolCallbacks() {
        return getToolInfoList().stream().<ToolCallback>map(RestToolCallback::new).toList();
    }

    public Optional<RestToolInfo> findTool(String toolKey) {
        ensurePartitionIndexed(findPartitionForKey(toolKey));
        RestOperation op = operationByKey.get(toolKey);
        return op == null ? Optional.empty() : Optional.of(RestSearchIndex.toToolInfo(op));
    }

    public Optional<RestOperation> findOperation(String toolKey) {
        ensurePartitionIndexed(findPartitionForKey(toolKey));
        return Optional.ofNullable(operationByKey.get(toolKey));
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
            return "Error: Rest tool '" + toolKey + "' not found. Use rest_search first.";
        }
        RestPartition partition = partitions.get(parsed.partitionCode());
        Optional<RestEndpoint> resolved = partition == null
                ? Optional.empty()
                : RestEndpointResolver.INSTANCE.resolve(partition);
        try {
            return JSON.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(RestOperationHelp.buildHelp(op.get(), partition, resolved.orElse(null)));
        } catch (Exception e) {
            return RestOperationHelp.formatText(op.get(), partition, resolved.orElse(null));
        }
    }

    public List<RestToolInfo> search(String query, String partition, int topK) {
        int limit = Math.min(Math.max(topK, 1), 30);
        if (partition != null && !partition.isBlank()) {
            RestPartitionSearchIndex index = getSearchIndex(partition);
            return index != null ? index.search(query, limit) : List.of();
        }
        List<RestSearchIndex.ScoredTool> merged = new ArrayList<>();
        for (RestPartition p : listSearchablePartitions()) {
            RestPartitionSearchIndex index = getSearchIndex(p.code());
            if (index == null) {
                continue;
            }
            for (RestToolInfo hit : index.search(query, limit)) {
                merged.add(new RestSearchIndex.ScoredTool(
                        hit,
                        RestSearchIndex.scoreTool(hit, query == null ? "" : query.trim().toLowerCase(),
                                RestSearchIndex.tokenizePublic(query == null ? "" : query.trim().toLowerCase()))));
            }
        }
        merged.sort(java.util.Comparator.comparingDouble(RestSearchIndex.ScoredTool::score).reversed());
        List<RestToolInfo> hits = merged.stream().limit(limit).map(RestSearchIndex.ScoredTool::info).toList();
        return RestIntentRouter.applySearchIntent(query, hits);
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
        RestCircuitBreaker breaker = circuitBreaker(parsed.partitionCode());
        if (!breaker.allowCall()) {
            return "Error: " + breaker.getFailureMessage();
        }
        ensurePartitionIndexed(parsed.partitionCode());
        RestOperation op = operationByKey.get(toolKey);
        if (op == null) {
            return "Error: Rest tool '" + toolKey + "' not found. Use rest_search first.";
        }
        RestPartition partition = partitions.get(parsed.partitionCode());
        if (partition == null || !partition.isCallable(props())) {
            return "Error: Partition not callable (Consul not configured): " + parsed.partitionCode();
        }
        Optional<RestEndpoint> endpoint = RestEndpointResolver.INSTANCE.resolve(partition);
        if (endpoint.isEmpty()) {
            return "Error: Could not resolve endpoint from Consul for " + parsed.partitionCode()
                    + " (lookup=" + partition.consulLookupKey() + ")";
        }
        try {
            String result = RestHttpExecutor.execute(
                    endpoint.get(),
                    op,
                    args,
                    props().getRestCallTimeoutMs());
            if (result.startsWith("HTTP ") && result.contains(" error ")) {
                breaker.recordFailure();
            } else {
                breaker.recordSuccess();
            }
            return result;
        } catch (Exception e) {
            breaker.recordFailure();
            log.error("rest_call failed {}: {}", toolKey, e.getMessage());
            return "Error calling rest tool " + toolKey + ": " + e.getMessage();
        }
    }

    /** 搜索模式下注入 System Prompt 的分区概要 */
    public String buildPartitionSummary() {
        RestConfig cfg = props().getRest();
        boolean zh = "zh".equalsIgnoreCase(props().getLanguage());
        StringBuilder sb = new StringBuilder("<rest_partitions>\n");
        List<RestPartition> callable = listCallablePartitions();
        int shown = 0;
        int max = Math.max(cfg.getMaxPartitionsInPrompt(), 1);
        for (RestPartition p : callable) {
            if (shown >= max) {
                break;
            }
            int opCount = getEstimatedCountForPartition(p.code());
            String endpointLabel = p.hasStaticEndpoint()
                    ? p.endpoint().baseUrl()
                    : "consul:" + p.consulLookupKey();
            String summary = p.summary() == null || p.summary().isBlank() ? p.code() : p.summary();
            String countStr = countsReady ? String.format("~%d", opCount) : "estimating...";
            sb.append(String.format("%s: %s operations, %s — %s%n",
                    p.code(), countStr, endpointLabel, summary));
            shown++;
        }
        if (callable.size() > shown) {
            sb.append(zh
                    ? String.format("... 另有 %d 个分区，请用 rest_list_services 查看%n", callable.size() - shown)
                    : String.format("... and %d more partitions; use rest_list_services%n", callable.size() - shown));
        }
        sb.append("</rest_partitions>\n");
        sb.append("<rest_usage>\n");
        if (zh) {
            sb.append("REST 工具未全量注入（数量过多）。推荐流程：\n");
            sb.append("1. rest_list_services(keyword?) → 选择 partition\n");
            sb.append("2. rest_search(query, service=partition) → 返回 tool_key\n");
            sb.append("3. rest_help(tool_key) → 查看 path/header/body 分流与 exampleArguments（可选）\n");
            sb.append("4. rest_call(tool_key, arguments) → 按 in 分流执行 HTTP（header 不进 body）\n");
        } else {
            sb.append("Individual REST operations are NOT all in your tool list (too many). Workflow:\n");
            sb.append("1. rest_list_services(keyword?) → pick a partition\n");
            sb.append("2. rest_search(query, service=partition) → returns tool_key\n");
            sb.append("3. rest_help(tool_key) → path/header/body routing + exampleArguments (optional)\n");
            sb.append("4. rest_call(tool_key, arguments) → HTTP call with args routed by param in\n");
        }
        sb.append("</rest_usage>");
        return sb.toString();
    }

    private List<RestToolInfo> getToolsForPartition(String partitionCode) {
        ensurePartitionIndexed(partitionCode);
        return toolsByPartition.getOrDefault(partitionCode, List.of());
    }

    private int getEstimatedCountForPartition(String partitionCode) {
        Integer cached = estimatedCountByPartition.get(partitionCode);
        return cached != null ? cached : 0;
    }

    private RestCircuitBreaker circuitBreaker(String partitionCode) {
        RestConfig cfg = props().getRest();
        return circuitBreakers.computeIfAbsent(partitionCode, code -> new RestCircuitBreaker(
                code, cfg.getCircuitBreakerThreshold(), cfg.getCircuitBreakerCooldownMs()));
    }

    private void ensureAllIndexed() {
        for (RestPartition p : listSearchablePartitions()) {
            ensurePartitionIndexed(p.code());
        }
    }

    private synchronized void ensurePartitionIndexed(String partitionCode) {
        if (partitionCode == null || toolsByPartition.containsKey(partitionCode)) {
            return;
        }
        RestPartition partition = partitions.get(partitionCode);
        if (partition == null || !RestResourcePaths.hasPartitionCatalog(props(), partitionCode)) {
            toolsByPartition.put(partitionCode, List.of());
            searchIndexByPartition.put(partitionCode, RestPartitionSearchIndex.build(List.of()));
            return;
        }
        List<RestOperation> ops = RestCatalogLoader.loadPartitionCatalog(AgentRTProp.INSTANCE, partitionCode);
        List<RestToolInfo> tools = new ArrayList<>();
        for (RestOperation op : ops) {
            RestToolInfo info = RestSearchIndex.toToolInfo(op);
            tools.add(info);
            operationByKey.put(info.toolKey(), op);
        }
        toolsByPartition.put(partitionCode, List.copyOf(tools));
        searchIndexByPartition.put(partitionCode, RestPartitionSearchIndex.build(tools));
        log.info("Indexed rest partition {}: {} operations", partitionCode, tools.size());
    }

    private String findPartitionForKey(String toolKey) {
        RestToolKeys.Parsed p = RestToolKeys.parse(toolKey);
        return p != null ? p.partitionCode() : null;
    }

    private static AgentRTProp props() {
        return AgentRTProp.INSTANCE;
    }
}
