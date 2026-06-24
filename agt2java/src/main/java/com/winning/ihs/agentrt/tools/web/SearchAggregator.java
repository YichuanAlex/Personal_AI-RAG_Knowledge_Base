package com.winning.ihs.agentrt.tools.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

/** 聚合搜索引擎 — 并行请求多引擎，超时+去重+按优先级排序。 */
public class SearchAggregator {

    private static final Logger log = LoggerFactory.getLogger(SearchAggregator.class);

    /** 引擎优先级顺序（数值越小优先级越高） */
    private static final Map<String, Integer> ENGINE_PRIORITY = Map.of(
            "bing", 0,
            "baidu", 1,
            "so360", 2,
            "sogou", 3
    );

    private static final int DEFAULT_TIMEOUT_SECONDS = 5;

    private final List<SearchEngine> engines;

    /** 独立 bounded 线程池 — 最多 4 线程，避免占用 ForkJoinPool.commonPool */
    private final ExecutorService searchExecutor = Executors.newFixedThreadPool(4,
            r -> {
                Thread t = new Thread(r, "websearch-engine");
                t.setDaemon(true);  // JVM 退出时自动终止，不阻塞进程关闭
                return t;
            });

    public SearchAggregator(List<SearchEngine> engines) {
        this.engines = engines;
    }

    /** 执行搜索 — 并行请求所有引擎，超时 5 秒，去重排序 */
    public List<SearchResult> search(String query, int count) {
        List<CompletableFuture<List<SearchResult>>> futures = new ArrayList<>();

        for (SearchEngine engine : engines) {
            if (engine.isSuspended()) continue;

            CompletableFuture<List<SearchResult>> future = CompletableFuture
                    .<List<SearchResult>>supplyAsync(() -> {
                        try {
                            List<SearchResult> results = engine.search(query, count);
                            log.info("[aggregator] {} 返回 {} 条结果", engine.name(), results.size());
                            return results;
                        } catch (Exception ex) {
                            log.error("[aggregator] {} 异常: {}", engine.name(), ex.getMessage());
                            return new ArrayList<>();
                        }
                    }, searchExecutor)
                    .orTimeout(DEFAULT_TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
                    .exceptionally(ex -> {
                        log.warn("[aggregator] {} 超时: {}", engine.name(), ex.getMessage());
                        return new ArrayList<>();
                    });
            futures.add(future);
        }

        // 等待所有异步结果完成
        List<SearchResult> allResults = futures.stream()
                .map(CompletableFuture::join)
                .flatMap(List::stream)
                .collect(Collectors.toList());

        // 去重 — 同 URL 取 snippet 最长 + 优先级最高的
        Map<String, SearchResult> deduped = new LinkedHashMap<>();
        for (SearchResult r : allResults) {
            String urlKey = normalizeUrl(r.getUrl());
            SearchResult existing = deduped.get(urlKey);
            if (existing == null) {
                deduped.put(urlKey, r);
            } else {
                // 同 URL 时，取 snippet 更长的；snippet 相同则按优先级
                int existingPriority = ENGINE_PRIORITY.getOrDefault(existing.getSource(), 99);
                int newPriority = ENGINE_PRIORITY.getOrDefault(r.getSource(), 99);
                if (r.getSnippet().length() > existing.getSnippet().length()) {
                    deduped.put(urlKey, r);
                } else if (newPriority < existingPriority) {
                    deduped.put(urlKey, r);
                }
            }
        }

        // 按引擎优先级排序
        List<SearchResult> sorted = deduped.values().stream()
                .sorted(Comparator.comparingInt(r -> ENGINE_PRIORITY.getOrDefault(r.getSource(), 99)))
                .limit(count)
                .collect(Collectors.toList());

        log.info("[aggregator] 搜索 '{}' 完成，去重后 {} 条，返回 top {}",
                query, deduped.size(), sorted.size());
        return sorted;
    }

    /** URL 规范化 — 去除尾部 / 和 #fragment，统一协议 */
    private static String normalizeUrl(String url) {
        if (url == null) return "";
        url = url.trim();
        // 去除 fragment
        int hashIdx = url.indexOf('#');
        if (hashIdx > 0) url = url.substring(0, hashIdx);
        // 去除尾部 /
        if (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        // 统一 https
        if (url.startsWith("http://")) url = "https://" + url.substring(7);
        return url;
    }
}
