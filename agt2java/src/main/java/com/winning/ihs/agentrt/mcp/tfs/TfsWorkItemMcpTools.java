package com.winning.ihs.agentrt.mcp.tfs;

import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Component
public class TfsWorkItemMcpTools {

    private final TfsService service = new TfsService();

    @McpTool(name = "tfs_custom_query", description = "自定义 WIQL 查询，支持字段/条件/排序/分页")
    public String customQuery(
            @McpToolParam(description = "返回字段，逗号分隔", required = false) String fields,
            @McpToolParam(description = "WHERE 条件", required = false) String where,
            @McpToolParam(description = "排序，如 System.ChangedDate DESC", required = false) String orderBy,
            @McpToolParam(description = "项目", required = false) String project,
            @McpToolParam(description = "集合", required = false) String collection,
            @McpToolParam(description = "返回数量，默认20，最大500", required = false) Integer top,
            @McpToolParam(description = "分页偏移", required = false) Integer skip,
            @McpToolParam(description = "工作项类型，逗号分隔", required = false) String types,
            @McpToolParam(description = "禁用分页限制", required = false) Boolean disableLimit) {
        return TfsMcpSupport.exec(() -> service.customQuery(split(fields), where, orderBy, project, collection,
                top != null ? top : 20, skip != null ? skip : 0, split(types),
                Boolean.TRUE.equals(disableLimit)));
    }

    @McpTool(name = "tfs_get_workitem", description = "根据 ID 获取 TFS 工作项详情")
    public String getWorkItem(
            @McpToolParam(description = "工作项 ID") int id,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.getWorkItem(id, collection));
    }

    @McpTool(name = "tfs_get_my_tasks", description = "查询分配给当前用户的未关闭任务")
    public String getMyTasks(
            @McpToolParam(description = "项目", required = false) String project,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.getMyTasks(project, collection));
    }

    @McpTool(name = "tfs_query_wiql", description = "执行 WIQL 查询工作项")
    public String queryWiql(
            @McpToolParam(description = "WIQL 语句") String query,
            @McpToolParam(description = "项目", required = false) String project,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.queryWiql(query, project, collection));
    }

    @McpTool(name = "tfs_run_saved_query", description = "执行已保存的 TFS 查询")
    public String runSavedQuery(
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "查询 ID") String queryId,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.runSavedQuery(project, queryId, collection));
    }

    @McpTool(name = "tfs_get_relations", description = "获取工作项父/子关系")
    public String getRelations(
            @McpToolParam(description = "工作项 ID") int id,
            @McpToolParam(description = "parent 或 children", required = false) String relationType,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.getRelations(id, relationType, collection));
    }

    @McpTool(name = "tfs_get_bugs", description = "查询开放的 Bug")
    public String getBugs(
            @McpToolParam(description = "项目", required = false) String project,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.getOpenBugs(project, collection));
    }

    @McpTool(name = "tfs_get_recent_resolved", description = "查询最近解决/关闭的工作项")
    public String getRecentResolved(
            @McpToolParam(description = "项目", required = false) String project,
            @McpToolParam(description = "天数，默认7", required = false) Integer days,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.getRecentResolved(project, days != null ? days : 7, collection));
    }

    @McpTool(name = "tfs_search_work_items", description = "按标题关键词搜索工作项")
    public String searchWorkItems(
            @McpToolParam(description = "关键词") String keyword,
            @McpToolParam(description = "项目", required = false) String project,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.searchWorkItems(keyword, project, collection));
    }

    @McpTool(name = "tfs_get_work_items", description = "批量按 ID 获取工作项")
    public String getWorkItems(
            @McpToolParam(description = "ID 列表，逗号分隔") String ids,
            @McpToolParam(description = "集合", required = false) String collection) {
        List<Integer> idList = parseIds(ids);
        return TfsMcpSupport.exec(() -> service.getWorkItemsByIds(idList, collection));
    }

    @McpTool(name = "tfs_get_work_items_by_customer", description = "按客户名称查询需求（跨集合）")
    public String getWorkItemsByCustomer(
            @McpToolParam(description = "客户名称") String customerName,
            @McpToolParam(description = "包含状态，逗号分隔", required = false) String stateIn,
            @McpToolParam(description = "排除状态，逗号分隔", required = false) String excludeStates,
            @McpToolParam(description = "修改日期起", required = false) String changedAfter,
            @McpToolParam(description = "修改日期止", required = false) String changedBefore,
            @McpToolParam(description = "CSV 输出目录", required = false) String outputDir) {
        return TfsMcpSupport.exec(() -> service.getWorkItemsByCustomer(customerName, split(stateIn), split(excludeStates),
                changedAfter, changedBefore, outputDir));
    }

    @McpTool(name = "tfs_get_work_item_commits", description = "获取工作项关联的 Git 提交与 PR")
    public String getWorkItemCommits(
            @McpToolParam(description = "工作项 ID") int workItemId,
            @McpToolParam(description = "返回提交数上限", required = false) Integer top,
            @McpToolParam(description = "是否包含子工作项", required = false) Boolean includeChildren,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.getWorkItemCommits(workItemId, top != null ? top : 100,
                includeChildren == null || includeChildren, collection));
    }

    private static List<String> split(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    private static List<Integer> parseIds(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .map(Integer::parseInt).collect(Collectors.toList());
    }
}
