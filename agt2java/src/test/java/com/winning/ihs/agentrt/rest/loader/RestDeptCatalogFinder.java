package com.winning.ihs.agentrt.rest.loader;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.model.RestOperation;
import com.winning.ihs.agentrt.rest.model.RestPartition;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 测试/集成测试专用 — 从 catalog 中定位科室查询类接口。
 * <p>
 * 供 {@link RestDeptCatalogFinderTest}、{@link RestDeptQueryViaCatalogIT} 使用，非生产 API。
 */
public final class RestDeptCatalogFinder {

    private static final List<String> DEFAULT_PARTITION_ORDER = List.of(
            "winning-winex-encounter-basic-aaio",
            "winning-winex-triage-aaio",
            "winning-winex-outpatient-aaio"
    );

    private RestDeptCatalogFinder() {}

    public static Optional<RestOperation> findDeptQueryOperation(AgentRTProp props, String partitionCode) {
        List<RestOperation> ops = RestCatalogLoader.loadPartitionCatalog(props, partitionCode);
        return ops.stream()
                .filter(RestDeptCatalogFinder::isDeptQueryCandidate)
                .max(Comparator.comparingInt(RestDeptCatalogFinder::score));
    }

    /** 按常用分区顺序扫描 catalog，返回首个命中的科室查询接口 */
    public static Optional<DeptQueryMatch> findFirstDeptQuery(AgentRTProp props) {
        for (String code : DEFAULT_PARTITION_ORDER) {
            Optional<RestOperation> op = findDeptQueryOperation(props, code);
            if (op.isPresent()) {
                RestPartition partition = RestPartitionLoader.loadAll(props).get(code);
                if (partition != null) {
                    return Optional.of(new DeptQueryMatch(partition, op.get()));
                }
            }
        }
        for (RestPartition partition : RestPartitionLoader.loadAll(props).values()) {
            Optional<RestOperation> op = findDeptQueryOperation(props, partition.code());
            if (op.isPresent()) {
                return Optional.of(new DeptQueryMatch(partition, op.get()));
            }
        }
        return Optional.empty();
    }

    static boolean isDeptQueryCandidate(RestOperation op) {
        if (op == null || op.path() == null || op.path().isBlank()) {
            return false;
        }
        String method = op.method() == null ? "" : op.method().toUpperCase(Locale.ROOT);
        if (!"POST".equals(method)) {
            return false;
        }
        String path = op.path().toLowerCase(Locale.ROOT);
        String summary = op.summary() == null ? "" : op.summary();
        return path.contains("dept")
                || path.contains("all_dept")
                || summary.contains("科室");
    }

    static int score(RestOperation op) {
        String path = op.path().toLowerCase(Locale.ROOT);
        String summary = op.summary() == null ? "" : op.summary();
        if (path.contains("dept_list_by_schedule_empl_auth/query/by_example")) {
            return 100;
        }
        if (path.contains("all_dept/query/by_example") && summary.contains("全部科室")) {
            return 95;
        }
        if (path.contains("all_dept/query/by_example")) {
            return 90;
        }
        if (summary.contains("查询全部科室")) {
            return 85;
        }
        if (path.contains("dept_list") && summary.contains("科室")) {
            return 80;
        }
        return 10;
    }

    public record DeptQueryMatch(RestPartition partition, RestOperation operation) {}

    static List<String> defaultPartitionOrder() {
        return List.copyOf(DEFAULT_PARTITION_ORDER);
    }
}
