package com.winning.ihs.agentrt.mcp.tfs;

import com.winning.ihs.agentrt.mcp.conn.BuiltinMcpIds;
import com.winning.ihs.agentrt.mcp.conn.McpBuiltinConfigResolver;
import com.winning.ihs.agentrt.mcp.conn.SessionMcpAuthContext;
import com.winning.ihs.agentrt.mcp.conn.SessionMcpAuthService;
import com.winning.ihs.agentrt.mcp.server.BuiltinMcpReqtContext;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/** TFS 业务逻辑 — 对齐 opencode/tfs-mcp 全部工具实现。 */
public class TfsService {

    private TfsClient client(String collection) {
        return new TfsClient(collection);
    }

    // ── Work Item Queries ──────────────────────────────────────────────

    public Map<String, Object> getWorkItem(int id, String collection) throws Exception {
        if (collection != null && !collection.isBlank()) {
            Map<String, Object> wi = client(collection).getWorkItem(id);
            Map<String, Object> formatted = TfsWorkItemHelper.formatWorkItem(wi);
            formatted.put("collection", collection);
            return formatted;
        }
        Map<String, Object> found = findWorkItemInCollections(id);
        if (found == null) {
            throw new IllegalArgumentException("工作项 " + id + " 在所有集合中都未找到");
        }
        return found;
    }

    private Map<String, Object> findWorkItemInCollections(int id) throws Exception {
        String defaultCol = McpBuiltinConfigResolver.tfs().collection();
        try {
            Map<String, Object> wi = client(defaultCol).getWorkItem(id);
            if (wi != null && wi.get("id") != null) {
                Map<String, Object> f = TfsWorkItemHelper.formatWorkItem(wi);
                f.put("collection", defaultCol);
                return f;
            }
        } catch (Exception ignored) {
        }
        for (String name : TfsConstants.collections().keySet()) {
            if (name.equals(defaultCol)) continue;
            try {
                Map<String, Object> wi = client(name).getWorkItem(id);
                if (wi != null && wi.get("id") != null) {
                    Map<String, Object> f = TfsWorkItemHelper.formatWorkItem(wi);
                    f.put("collection", name);
                    return f;
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    public List<Map<String, Object>> getMyTasks(String project, String collection) throws Exception {
        String wiql = """
                SELECT [System.Id],[System.Title],[System.State],[System.AssignedTo]
                FROM WorkItems WHERE [System.WorkItemType] = 'Task'
                AND [System.State] <> 'Closed' AND [System.AssignedTo] = @me
                """ + (project != null && !project.isBlank()
                ? " AND [System.TeamProject] = '" + TfsWorkItemHelper.escapeWiql(project) + "'"
                : "") + " ORDER BY [System.ChangedDate] DESC";
        return TfsWorkItemHelper.formatAll(client(collection).queryWorkItems(wiql, project));
    }

    public List<Map<String, Object>> queryWiql(String wiql, String project, String collection) throws Exception {
        return TfsWorkItemHelper.formatAll(client(collection).queryWorkItems(wiql, project));
    }

    public List<Map<String, Object>> searchWorkItems(String keyword, String project, String collection) throws Exception {
        if (keyword == null || keyword.isBlank()) {
            throw new IllegalArgumentException("keyword 不能为空");
        }
        String safe = TfsWorkItemHelper.escapeWiql(keyword.trim());
        String wiql = "SELECT [System.Id],[System.Title],[System.State],[System.WorkItemType] FROM WorkItems "
                + "WHERE [System.Title] CONTAINS '" + safe + "'"
                + (project != null && !project.isBlank()
                ? " AND [System.TeamProject] = '" + TfsWorkItemHelper.escapeWiql(project) + "'"
                : "")
                + " ORDER BY [System.ChangedDate] DESC";
        return TfsWorkItemHelper.formatAll(client(collection).queryWorkItems(wiql, project));
    }

    public List<Map<String, Object>> getOpenBugs(String project, String collection) throws Exception {
        String wiql = """
                SELECT [System.Id],[System.Title],[System.State],[Microsoft.VSTS.Common.Severity]
                FROM WorkItems WHERE [System.WorkItemType] = 'Bug' AND [System.State] <> 'Closed'
                """ + (project != null && !project.isBlank()
                ? " AND [System.TeamProject] = '" + TfsWorkItemHelper.escapeWiql(project) + "'"
                : "") + " ORDER BY [System.CreatedDate] DESC";
        return TfsWorkItemHelper.formatAll(client(collection).queryWorkItems(wiql, project));
    }

    public List<Map<String, Object>> getRecentResolved(String project, int days, String collection) throws Exception {
        LocalDate start = LocalDate.now().minusDays(days <= 0 ? 7 : days);
        String wiql = """
                SELECT [System.Id],[System.Title],[System.WorkItemType],[System.State],[System.AssignedTo],[System.ChangedDate]
                FROM WorkItems WHERE [System.State] IN ('Resolved','Closed','已解决','已关闭')
                AND [System.ChangedDate] >= '%s'
                """.formatted(start) + (project != null && !project.isBlank()
                ? " AND [System.TeamProject] = '" + TfsWorkItemHelper.escapeWiql(project) + "'"
                : "") + " ORDER BY [System.ChangedDate] DESC";
        return TfsWorkItemHelper.formatAll(client(collection).queryWorkItems(wiql, project));
    }

    public List<Map<String, Object>> runSavedQuery(String project, String queryId, String collection) throws Exception {
        return TfsWorkItemHelper.formatAll(client(collection).queryBySavedId(queryId, project));
    }

    public List<Map<String, Object>> getWorkItemsByIds(List<Integer> ids, String collection) throws Exception {
        if (ids == null || ids.isEmpty()) return List.of();
        return TfsWorkItemHelper.formatAll(client(collection).getWorkItems(ids));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getRelations(int id, String relationType, String collection) throws Exception {
        Map<String, Object> found = collection != null && !collection.isBlank()
                ? Map.of("wi", client(collection).getWorkItem(id), "collection", collection)
                : null;
        if (found == null) {
            for (String name : TfsConstants.collections().keySet()) {
                try {
                    Map<String, Object> wi = client(name).getWorkItem(id);
                    found = Map.of("wi", wi, "collection", name);
                    break;
                } catch (Exception ignored) {
                }
            }
        }
        if (found == null) {
            throw new IllegalArgumentException("工作项 " + id + " 未找到");
        }
        Map<String, Object> wi = (Map<String, Object>) found.get("wi");
        String col = String.valueOf(found.get("collection"));
        List<Map<String, Object>> relations = wi.get("relations") instanceof List<?> l
                ? (List<Map<String, Object>>) l : List.of();
        List<Integer> relatedIds = new ArrayList<>();
        List<String> types = new ArrayList<>();
        for (Map<String, Object> rel : relations) {
            String relName = String.valueOf(rel.get("rel"));
            boolean isParent = "System.LinkTypes.Hierarchy-Reverse".equals(relName);
            boolean isChild = "System.LinkTypes.Hierarchy-Forward".equals(relName);
            if (!isParent && !isChild) {
                continue;
            }
            String url = String.valueOf(rel.get("url"));
            int itemId;
            try {
                itemId = Integer.parseInt(url.substring(url.lastIndexOf('/') + 1));
            } catch (NumberFormatException e) {
                continue;
            }
            if (isParent && "parent".equals(relationType)) {
                relatedIds.add(itemId);
                types.add("parent");
            } else if (isChild && ("children".equals(relationType) || relationType == null || relationType.isBlank())) {
                relatedIds.add(itemId);
                types.add("child");
            }
        }
        List<Map<String, Object>> related = relatedIds.isEmpty()
                ? List.of()
                : TfsWorkItemHelper.formatAll(client(col).getWorkItems(relatedIds));
        for (int i = 0; i < related.size() && i < types.size(); i++) {
            related.get(i).put("relationType", types.get(i));
        }
        Map<String, Object> fields = wi.get("fields") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        return Map.of(
                "workItemId", id,
                "collection", col,
                "title", fields.getOrDefault("System.Title", ""),
                "relations", related
        );
    }

    public Map<String, Object> customQuery(List<String> fields, String where, String orderBy, String project,
                                            String collection, int top, int skip, List<String> types,
                                            boolean disableLimit) throws Exception {
        TfsWorkItemHelper.validateWiqlWhere(where);
        List<String> fieldList = fields == null || fields.isEmpty() ? TfsConstants.defaultQueryFields() : fields;
        String fieldSql = fieldList.stream().map(f -> "[" + f + "]").reduce((a, b) -> a + ", " + b).orElse("[System.Id]");
        List<String> conditions = new ArrayList<>();
        if (types != null && !types.isEmpty()) {
            String typeIn = types.stream().map(t -> "'" + TfsWorkItemHelper.escapeWiql(t) + "'")
                    .reduce((a, b) -> a + ", " + b).orElse("");
            conditions.add("[System.WorkItemType] IN (" + typeIn + ")");
        }
        if (where != null && !where.isBlank()) {
            conditions.add("(" + where + ")");
        }
        String whereClause = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
        String orderClause = " ORDER BY [System.ChangedDate] DESC";
        if (orderBy != null && !orderBy.isBlank()) {
            String o = orderBy.trim();
            boolean desc = o.toLowerCase().endsWith(" desc");
            boolean asc = o.toLowerCase().endsWith(" asc");
            String field = o.replaceAll("(?i)\\s+(desc|asc)$", "").trim();
            orderClause = " ORDER BY [" + field + "] " + (desc ? "DESC" : asc ? "ASC" : "DESC");
        }
        String wiql = "SELECT " + fieldSql + " FROM WorkItems" + whereClause + orderClause;
        TfsClient c = client(collection);
        List<Map<String, Object>> all = c.queryWorkItems(wiql, project);
        int total = all.size();
        int effectiveTop = disableLimit ? total : Math.min(top <= 0 ? 20 : top, TfsConstants.MAX_QUERY_RESULTS);
        int from = Math.max(0, skip);
        List<Map<String, Object>> page = all.stream().skip(from).limit(effectiveTop).toList();
        List<Map<String, Object>> workItems = page.stream().map(wi -> {
            Map<String, Object> fieldsMap = wi.get("fields") instanceof Map<?, ?> m
                    ? (Map<String, Object>) m : Map.of();
            return Map.<String, Object>of("id", wi.get("id"), "fields", fieldsMap);
        }).toList();
        return Map.of("total", total, "returned", workItems.size(), "workItems", workItems);
    }

    public Map<String, Object> getWorkItemsByCustomer(String customerName, List<String> stateIn,
                                                       List<String> excludeStates, String changedAfter,
                                                       String changedBefore, String outputDir) throws Exception {
        if (customerName == null || customerName.isBlank()) {
            throw new IllegalArgumentException("customerName 不能为空");
        }
        String escaped = TfsWorkItemHelper.escapeWiql(customerName.trim());
        StringBuilder wiql = new StringBuilder("""
                SELECT [System.Id],[System.Title],[System.State],[System.WorkItemType],
                [Winning.Custom.Name],[System.TeamProject],[System.AssignedTo],[System.ChangedDate]
                FROM WorkItems WHERE [Winning.Custom.Name] CONTAINS '""").append(escaped).append("' AND [System.WorkItemType] = '需求'");
        if (stateIn != null && !stateIn.isEmpty()) {
            wiql.append(" AND [System.State] IN (").append(stateIn.stream()
                    .map(s -> "'" + TfsWorkItemHelper.escapeWiql(s) + "'").reduce((a, b) -> a + ", " + b).orElse("")).append(")");
        } else if (excludeStates != null && !excludeStates.isEmpty()) {
            wiql.append(" AND [System.State] NOT IN (").append(excludeStates.stream()
                    .map(s -> "'" + TfsWorkItemHelper.escapeWiql(s) + "'").reduce((a, b) -> a + ", " + b).orElse("")).append(")");
        } else {
            wiql.append(" AND [System.State] <> 'Closed'");
        }
        if (changedAfter != null && !changedAfter.isBlank()) {
            wiql.append(" AND [System.ChangedDate] >= '").append(TfsWorkItemHelper.escapeWiql(changedAfter)).append("'");
        }
        if (changedBefore != null && !changedBefore.isBlank()) {
            wiql.append(" AND [System.ChangedDate] <= '").append(TfsWorkItemHelper.escapeWiql(changedBefore)).append("'");
        }
        wiql.append(" ORDER BY [System.ChangedDate] DESC");

        List<Map<String, Object>> allItems = new ArrayList<>();
        List<Map<String, Object>> collectionCounts = new ArrayList<>();
        for (String name : TfsConstants.collections().keySet()) {
            try {
                List<Map<String, Object>> results = client(name).queryWorkItems(wiql.toString(), null);
                if (!results.isEmpty()) {
                    List<Map<String, Object>> formatted = TfsWorkItemHelper.formatAll(results);
                    formatted.forEach(item -> item.put("collection", name));
                    allItems.addAll(formatted);
                    collectionCounts.add(Map.of("collection", name, "count", results.size()));
                }
            } catch (Exception ignored) {
            }
        }
        String filePath = writeCustomerCsv(allItems, customerName, outputDir);
        return Map.of(
                "customerName", customerName,
                "totalCount", allItems.size(),
                "collectionCounts", collectionCounts,
                "file", filePath
        );
    }

    private String writeCustomerCsv(List<Map<String, Object>> items, String customerName, String outputDir)
            throws IOException {
        Path dir = outputDir != null && !outputDir.isBlank()
                ? Path.of(outputDir)
                : Path.of(System.getProperty("java.io.tmpdir"), "tfs-export");
        Files.createDirectories(dir);
        String ts = String.valueOf(System.currentTimeMillis());
        Path file = dir.resolve("tfs-export-" + customerName.replaceAll("[^a-zA-Z0-9\\u4e00-\\u9fa5_-]", "_") + "-" + ts + ".csv");
        StringBuilder csv = new StringBuilder("\uFEFFID,标题,状态,负责人,项目,集合,优先级,标签,最后修改时间\n");
        for (Map<String, Object> item : items) {
            csv.append(item.getOrDefault("id", "")).append(',')
                    .append(csvEscape(item.get("title"))).append(',')
                    .append(csvEscape(item.get("state"))).append(',')
                    .append(csvEscape(item.get("assignedTo"))).append(',')
                    .append(csvEscape(item.get("project"))).append(',')
                    .append(csvEscape(item.get("collection"))).append(',')
                    .append(csvEscape(item.get("priority"))).append(',')
                    .append(csvEscape(item.get("tags"))).append(',')
                    .append(csvEscape(item.get("changedDate"))).append('\n');
        }
        Files.writeString(file, csv.toString(), StandardCharsets.UTF_8);
        return file.toAbsolutePath().toString();
    }

    private static String csvEscape(Object value) {
        if (value == null) return "";
        String s = String.valueOf(value);
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) {
            return "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getWorkItemCommits(int workItemId, int top, boolean includeChildren,
                                                   String collection) throws Exception {
        Map<String, Object> found = resolveRawWorkItem(workItemId, collection);
        Map<String, Object> wi = (Map<String, Object>) found.get("wi");
        String col = String.valueOf(found.get("collection"));
        Map<String, Object> fields = wi.get("fields") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        String project = String.valueOf(fields.getOrDefault("System.TeamProject", ""));
        String workItemType = String.valueOf(fields.getOrDefault("System.WorkItemType", ""));
        List<Integer> searchIds = new ArrayList<>(List.of(workItemId));
        List<Map<String, Object>> childWorkItems = new ArrayList<>();
        if (includeChildren && List.of("Requirement", "User Story", "Feature", "Epic", "需求").contains(workItemType)) {
            List<Map<String, Object>> relations = wi.get("relations") instanceof List<?> l
                    ? (List<Map<String, Object>>) l : List.of();
            for (Map<String, Object> rel : relations) {
                if ("System.LinkTypes.Hierarchy-Forward".equals(rel.get("rel"))) {
                    String url = String.valueOf(rel.get("url"));
                    searchIds.add(Integer.parseInt(url.substring(url.lastIndexOf('/') + 1)));
                }
            }
            if (searchIds.size() > 1) {
                childWorkItems = TfsWorkItemHelper.formatAll(client(col).getWorkItems(searchIds.subList(1, searchIds.size())));
            }
        }
        List<Map<String, Object>> commits = new ArrayList<>();
        List<Map<String, Object>> pullRequests = new ArrayList<>();
        Set<String> seenCommits = new HashSet<>();
        Set<String> seenPrs = new HashSet<>();
        TfsClient c = client(col);
        for (int wiId : searchIds) {
            Map<String, Object> item = wiId == workItemId ? wi : c.getWorkItem(wiId);
            List<Map<String, Object>> rels = item.get("relations") instanceof List<?> l
                    ? (List<Map<String, Object>>) l : List.of();
            for (Map<String, Object> rel : rels) {
                String url = String.valueOf(rel.getOrDefault("url", ""));
                if ("ArtifactLink".equals(rel.get("rel")) && url.startsWith("vstfs:///Git/Commit/")) {
                    Map<String, String> parsed = parseCommitUrl(url);
                    if (parsed != null) {
                        String key = parsed.get("repositoryId") + "-" + parsed.get("commitId");
                        if (seenCommits.add(key)) {
                            Map<String, Object> detail = getCommitDetail(c, parsed.get("repositoryId"),
                                    parsed.get("commitId"));
                            detail.put("linkedWorkItems", List.of(wiId));
                            commits.add(detail);
                        }
                    }
                }
                if ("ArtifactLink".equals(rel.get("rel")) && url.startsWith("vstfs:///Git/PullRequestId/")) {
                    Map<String, Object> pr = parsePullRequestUrl(url);
                    if (pr != null) {
                        String repoId = String.valueOf(pr.get("repositoryId"));
                        int prId = ((Number) pr.get("pullRequestId")).intValue();
                        String key = repoId + "-" + prId;
                        if (seenPrs.add(key)) {
                            try {
                                Map<String, Object> prDetail = c.getPullRequest(project, repoId, prId);
                                pullRequests.add(Map.of(
                                        "pullRequestId", prDetail.get("pullRequestId"),
                                        "title", prDetail.getOrDefault("title", ""),
                                        "status", prDetail.getOrDefault("status", ""),
                                        "linkedWorkItems", List.of(wiId)
                                ));
                            } catch (Exception ignored) {
                            }
                        }
                    }
                }
            }
        }
        return Map.of(
                "workItemId", workItemId,
                "collection", col,
                "project", project,
                "workItemTitle", fields.getOrDefault("System.Title", ""),
                "workItemType", workItemType,
                "childWorkItems", childWorkItems,
                "totalCommits", commits.size(),
                "totalPullRequests", pullRequests.size(),
                "commits", commits.stream().limit(top).toList(),
                "pullRequests", pullRequests
        );
    }

    private Map<String, Object> resolveRawWorkItem(int id, String collection) throws Exception {
        if (collection != null && !collection.isBlank()) {
            return Map.of("wi", client(collection).getWorkItem(id), "collection", collection);
        }
        for (String name : TfsConstants.collections().keySet()) {
            try {
                Map<String, Object> wi = client(name).getWorkItem(id);
                return Map.of("wi", wi, "collection", name);
            } catch (Exception ignored) {
            }
        }
        throw new IllegalArgumentException("工作项 " + id + " 未找到");
    }

    private static Map<String, String> parseCommitUrl(String url) {
        if (!url.startsWith("vstfs:///Git/Commit/")) return null;
        try {
            String decoded = java.net.URLDecoder.decode(url.replace("vstfs:///Git/Commit/", ""),
                    StandardCharsets.UTF_8);
            String[] parts = decoded.split("/");
            if (parts.length >= 3) {
                return Map.of("repositoryId", parts[1], "commitId", parts[2]);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static Map<String, Object> parsePullRequestUrl(String url) {
        if (!url.startsWith("vstfs:///Git/PullRequestId/")) return null;
        try {
            String decoded = java.net.URLDecoder.decode(url.replace("vstfs:///Git/PullRequestId/", ""),
                    StandardCharsets.UTF_8);
            String[] parts = decoded.split("/");
            if (parts.length >= 3) {
                return Map.of("repositoryId", parts[1], "pullRequestId", Integer.parseInt(parts[2]));
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private Map<String, Object> getCommitDetail(TfsClient c, String repositoryId, String commitId) {
        try {
            Map<String, Object> data = c.getCommitByRepository(repositoryId, commitId);
            LinkedHashMap<String, Object> out = new LinkedHashMap<>();
            out.put("commitId", data.getOrDefault("commitId", commitId));
            out.put("shortId", commitId.length() > 8 ? commitId.substring(0, 8) : commitId);
            out.put("message", data.getOrDefault("comment", ""));
            out.put("author", data.getOrDefault("author", ""));
            out.put("committer", data.getOrDefault("committer", ""));
            out.put("repositoryId", repositoryId);
            return out;
        } catch (Exception e) {
            LinkedHashMap<String, Object> out = new LinkedHashMap<>();
            out.put("commitId", commitId);
            out.put("shortId", commitId.substring(0, Math.min(8, commitId.length())));
            out.put("repositoryId", repositoryId);
            return out;
        }
    }

    // ── Update ─────────────────────────────────────────────────────────

    public Map<String, Object> updateWorkItem(int id, Map<String, String> updates, String comment,
                                               String collection) throws Exception {
        List<Map<String, Object>> doc = new ArrayList<>();
        for (Map.Entry<String, String> e : updates.entrySet()) {
            Object value = "System.State".equals(e.getKey())
                    ? TfsWorkItemHelper.resolveState(e.getValue()) : e.getValue();
            doc.add(Map.of("op", "add", "path", "/fields/" + e.getKey(), "value", value));
        }
        if (comment != null && !comment.isBlank()) {
            doc.add(Map.of("op", "add", "path", "/fields/System.History", "value", comment));
        }
        Map<String, Object> updated = client(collection).patchWorkItem(id, doc);
        Map<String, Object> fields = updated.get("fields") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        return Map.of(
                "success", true,
                "workItemId", id,
                "updatedFields", updates.keySet(),
                "revision", updated.getOrDefault("rev", ""),
                "message", "成功更新工作项 " + id,
                "workItem", Map.of(
                        "id", updated.get("id"),
                        "title", fields.getOrDefault("System.Title", ""),
                        "state", fields.getOrDefault("System.State", ""),
                        "type", fields.getOrDefault("System.WorkItemType", "")
                )
        );
    }

    public Map<String, Object> changeState(int id, String newState, String reason, String collection) throws Exception {
        Map<String, String> updates = new LinkedHashMap<>();
        updates.put("System.State", newState);
        if (reason != null && !reason.isBlank()) {
            updates.put("System.Reason", reason);
        }
        return updateWorkItem(id, updates, null, collection);
    }

    public Map<String, Object> createWorkItem(String project, String workItemType, String title,
                                               String description, Integer parentWorkItemId, String assignedTo,
                                               String areaPath, String iterationPath, String collection)
            throws Exception {
        String col = collection != null && !collection.isBlank()
                ? collection : TfsConstants.projectCollection(project);
        List<Map<String, Object>> doc = new ArrayList<>();
        doc.add(Map.of("op", "add", "path", "/fields/System.Title", "value", title));
        if (description != null && !description.isBlank()) {
            doc.add(Map.of("op", "add", "path", "/fields/System.Description", "value", description));
        }
        if (assignedTo != null && !assignedTo.isBlank()) {
            doc.add(Map.of("op", "add", "path", "/fields/System.AssignedTo", "value", assignedTo));
        }
        if (areaPath != null && !areaPath.isBlank()) {
            doc.add(Map.of("op", "add", "path", "/fields/System.AreaPath", "value", areaPath));
        }
        if (iterationPath != null && !iterationPath.isBlank()) {
            doc.add(Map.of("op", "add", "path", "/fields/System.IterationPath", "value", iterationPath));
        }
        if (parentWorkItemId != null && parentWorkItemId > 0) {
            String url = client(col).serverUrl() + "/_apis/wit/workitems/" + parentWorkItemId;
            doc.add(Map.of("op", "add", "path", "/relations/-", "value", Map.of(
                    "rel", "System.LinkTypes.Hierarchy-Reverse",
                    "url", url
            )));
        }
        Map<String, Object> created = client(col).createWorkItem(project, workItemType, doc);
        Map<String, Object> fields = created.get("fields") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        return Map.of(
                "success", true,
                "workItemId", created.get("id"),
                "title", fields.getOrDefault("System.Title", title),
                "type", fields.getOrDefault("System.WorkItemType", workItemType),
                "state", fields.getOrDefault("System.State", ""),
                "parentWorkItemId", parentWorkItemId,
                "message", "成功创建工作项 " + created.get("id")
        );
    }

    // ── Attachments ────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public Map<String, Object> listAttachments(int workItemId, String collection) throws Exception {
        Map<String, Object> wi = client(collection).getWorkItem(workItemId);
        List<Map<String, Object>> relations = wi.get("relations") instanceof List<?> l
                ? (List<Map<String, Object>>) l : List.of();
        List<Map<String, Object>> attachments = new ArrayList<>();
        int idx = 0;
        for (Map<String, Object> rel : relations) {
            if ("AttachedFile".equals(rel.get("rel"))) {
                Map<String, Object> attrs = rel.get("attributes") instanceof Map<?, ?> m
                        ? (Map<String, Object>) m : Map.of();
                attachments.add(Map.of(
                        "index", idx++,
                        "name", attrs.getOrDefault("name", "附件" + idx),
                        "url", rel.get("url"),
                        "size", attrs.getOrDefault("resourceSize", 0)
                ));
            }
        }
        return Map.of("workItemId", workItemId, "count", attachments.size(), "attachments", attachments);
    }

    public Map<String, Object> downloadAttachments(int workItemId, String targetDir, String collection) throws Exception {
        Map<String, Object> listed = listAttachments(workItemId, collection);
        int count = (int) listed.get("count");
        if (count == 0) {
            return Map.of("success", true, "message", "工作项没有附件", "workItemId", workItemId, "downloaded", List.of());
        }
        Path dir = targetDir != null && !targetDir.isBlank()
                ? Path.of(targetDir)
                : Path.of(System.getProperty("java.io.tmpdir"), "tfs-prd", String.valueOf(workItemId));
        Files.createDirectories(dir);
        List<Map<String, Object>> downloaded = new ArrayList<>();
        for (Map<String, Object> att : (List<Map<String, Object>>) listed.get("attachments")) {
            try {
                String url = String.valueOf(att.get("url"));
                String name = String.valueOf(att.get("name"));
                Path target = dir.resolve(name);
                Files.write(target, client(collection).downloadBytes(url));
                downloaded.add(Map.of("name", name, "success", true, "path", target.toAbsolutePath().toString()));
            } catch (Exception e) {
                downloaded.add(Map.of("name", att.get("name"), "success", false, "error", e.getMessage()));
            }
        }
        long successCount = downloaded.stream().filter(d -> Boolean.TRUE.equals(d.get("success"))).count();
        return Map.of(
                "success", true,
                "workItemId", workItemId,
                "downloadDir", dir.toAbsolutePath().toString(),
                "total", count,
                "successCount", successCount,
                "failCount", count - successCount,
                "downloaded", downloaded
        );
    }

    public Map<String, Object> uploadAttachment(int workItemId, String filePath, String fileName,
                                                   String comment, String collection) throws Exception {
        Path path = Path.of(filePath);
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("文件不存在: " + filePath);
        }
        String actualName = fileName != null && !fileName.isBlank() ? fileName : path.getFileName().toString();
        byte[] content = Files.readAllBytes(path);
        Map<String, Object> ref = client(collection).uploadAttachment(actualName, content);
        List<Map<String, Object>> doc = List.of(Map.of(
                "op", "add",
                "path", "/relations/-",
                "value", Map.of(
                        "rel", "AttachedFile",
                        "url", ref.get("url"),
                        "attributes", Map.of("comment", comment != null ? comment : "上传文件: " + actualName)
                )
        ));
        client(collection).patchWorkItem(workItemId, doc);
        return Map.of(
                "success", true,
                "workItemId", workItemId,
                "fileName", actualName,
                "attachmentUrl", ref.get("url"),
                "message", "成功上传附件 \"" + actualName + "\" 到工作项 " + workItemId
        );
    }

    // ── Admin ──────────────────────────────────────────────────────────

    public Map<String, Object> listCollections() {
        String defaultCol = McpBuiltinConfigResolver.tfs().collection();
        List<Map<String, Object>> list = TfsConstants.collections().values().stream()
                .map(c -> Map.<String, Object>of(
                        "name", c.name(),
                        "url", c.url(),
                        "description", c.description(),
                        "isDefault", c.name().equals(defaultCol)
                )).toList();
        return Map.of("defaultCollection", defaultCol, "collections", list);
    }

    public Map<String, Object> getCurrentCollection() {
        TfsRuntimeConfig cfg = McpBuiltinConfigResolver.tfs();
        TfsConstants.CollectionInfo info = TfsConstants.collection(cfg.collection());
        return Map.of(
                "name", cfg.collection(),
                "url", info != null ? info.url() : cfg.serverUrl(),
                "description", info != null ? info.description() : ""
        );
    }

    public Map<String, Object> setCollection(String collectionName) {
        if (TfsConstants.collection(collectionName) == null
                && !TfsConstants.collections().containsKey(collectionName)) {
            throw new IllegalArgumentException("集合不存在: " + collectionName);
        }
        mergeSessionEnv(Map.of("TFS_COLLECTION", collectionName));
        return Map.of(
                "success", true,
                "message", "默认集合已设置为: " + collectionName + "（仅在当前会话生效）",
                "collection", collectionName
        );
    }

    public Map<String, Object> updateToken(String newPat) {
        mergeSessionEnv(Map.of("TFS_PAT", newPat));
        return Map.of("success", true, "message", "PAT 已更新（仅在当前会话生效）");
    }

    public Map<String, Object> whoami(String collection) throws Exception {
        Map<String, Object> user = client(collection).whoami();
        return Map.of(
                "id", user.getOrDefault("id", ""),
                "displayName", user.getOrDefault("providerDisplayName", user.getOrDefault("displayName", "")),
                "uniqueName", user.getOrDefault("uniqueName", ""),
                "isActive", user.getOrDefault("isActive", true)
        );
    }

    public List<Map<String, Object>> getProjectsList() {
        return TfsConstants.projects().entrySet().stream()
                .map(e -> Map.<String, Object>of(
                        "id", e.getValue(),
                        "name", e.getKey(),
                        "collection", TfsConstants.projectCollection(e.getKey())
                )).toList();
    }

    private void mergeSessionEnv(Map<String, String> updates) {
        String sessionId = BuiltinMcpReqtContext.sessionId();
        if (sessionId == null || sessionId.isBlank() || SessionMcpAuthService.INSTANCE == null) {
            return;
        }
        SessionMcpAuthContext ctx = SessionMcpAuthService.contextFor(BuiltinMcpIds.TFS, sessionId);
        Map<String, String> env = new LinkedHashMap<>();
        if (ctx != null && ctx.env() != null) {
            env.putAll(ctx.env());
        }
        TfsRuntimeConfig defaults = McpBuiltinConfigResolver.tfs();
        env.putIfAbsent("TFS_URL", defaults.baseUrl());
        env.putIfAbsent("TFS_COLLECTION", defaults.collection());
        env.putIfAbsent("TFS_PAT", defaults.pat());
        env.putAll(updates);
        SessionMcpAuthService.INSTANCE.save(sessionId, BuiltinMcpIds.TFS, env);
    }

    // ── Git / PR / TFVC ────────────────────────────────────────────────

    public List<Map<String, Object>> listRepos(String project, String collection) throws Exception {
        return client(collection).listRepositories(project).stream()
                .map(r -> Map.<String, Object>of(
                        "id", r.get("id"),
                        "name", r.get("name"),
                        "url", r.getOrDefault("url", ""),
                        "defaultBranch", r.getOrDefault("defaultBranch", ""),
                        "project", project
                )).toList();
    }

    public Map<String, Object> getRepo(String repositoryId, String project, String collection) throws Exception {
        Map<String, Object> repo = client(collection).getRepository(project, repositoryId);
        return Map.of(
                "id", repo.get("id"),
                "name", repo.get("name"),
                "url", repo.getOrDefault("url", ""),
                "defaultBranch", repo.getOrDefault("defaultBranch", ""),
                "project", project,
                "size", repo.getOrDefault("size", 0),
                "remoteUrl", repo.getOrDefault("remoteUrl", "")
        );
    }

    public List<Map<String, Object>> getCommits(String repositoryId, String project, int top, String collection)
            throws Exception {
        return client(collection).getCommits(project, repositoryId, top).stream()
                .map(c -> Map.<String, Object>of(
                        "commitId", c.get("commitId"),
                        "shortId", String.valueOf(c.get("commitId")).substring(0, Math.min(8, String.valueOf(c.get("commitId")).length())),
                        "comment", c.getOrDefault("comment", ""),
                        "author", extractNested(c, "author", "name"),
                        "date", extractNested(c, "author", "date"),
                        "url", c.getOrDefault("url", "")
                )).toList();
    }

    public List<Map<String, Object>> listBranches(String repositoryId, String project, String collection)
            throws Exception {
        return client(collection).listBranches(project, repositoryId).stream()
                .map(b -> Map.<String, Object>of(
                        "name", b.get("name"),
                        "objectId", b.get("objectId")
                )).toList();
    }

    public Map<String, Object> getBranch(String repositoryId, String project, String branchName, String collection)
            throws Exception {
        return client(collection).listBranches(project, repositoryId).stream()
                .filter(b -> String.valueOf(b.get("name")).contains(branchName))
                .findFirst()
                .map(b -> Map.<String, Object>of(
                        "name", b.get("name"),
                        "objectId", b.get("objectId")
                ))
                .orElseThrow(() -> new IllegalArgumentException("分支不存在: " + branchName));
    }

    public List<Map<String, Object>> getBranchDiffs(String repositoryId, String project, String baseBranch,
                                                       String targetBranch, int top, String collection)
            throws Exception {
        if (baseBranch == null || baseBranch.isBlank()) {
            throw new IllegalArgumentException("baseBranch 不能为空");
        }
        if (targetBranch == null || targetBranch.isBlank()) {
            throw new IllegalArgumentException("targetBranch 不能为空");
        }
        String base = baseBranch.startsWith("refs/") ? baseBranch : "refs/heads/" + baseBranch;
        String target = targetBranch.startsWith("refs/") ? targetBranch : "refs/heads/" + targetBranch;
        String url = client(collection).serverUrl() + "/" + project + "/_apis/git/repositories/" + repositoryId
                + "/commits?searchCriteria.itemVersion.version=" + encodeBranch(target)
                + "&searchCriteria.compareVersion.version=" + encodeBranch(base)
                + "&$top=" + top + "&api-version=4.1";
        TfsClient c = client(collection);
        Map<String, Object> resp = c.getJsonPublic(url);
        TfsClient.ensureOk(resp);
        Object data = resp.get("data");
        if (data instanceof Map<?, ?> map && map.get("value") instanceof List<?> list) {
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> commits = (List<Map<String, Object>>) list;
            return commits.stream().map(commit -> Map.<String, Object>of(
                    "commitId", commit.get("commitId"),
                    "comment", commit.getOrDefault("comment", ""),
                    "author", extractNested(commit, "author", "name"),
                    "date", extractNested(commit, "author", "date")
            )).toList();
        }
        return List.of();
    }

    private static String encodeBranch(String ref) {
        try {
            return java.net.URLEncoder.encode(ref, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return ref;
        }
    }

    public Map<String, Object> checkCommitWorkItems(String repositoryId, String commitId, String project,
                                                     String collection) throws Exception {
        Map<String, Object> commit = client(collection).getCommit(project, repositoryId, commitId);
        List<?> workItems = commit.get("workItems") instanceof List<?> l ? l : List.of();
        return Map.of(
                "commitId", commitId,
                "shortId", commitId.substring(0, Math.min(8, commitId.length())),
                "hasWorkItems", !workItems.isEmpty(),
                "workItemCount", workItems.size(),
                "workItems", workItems
        );
    }

    public Map<String, Object> createPullRequest(String repositoryId, String project, String sourceRefName,
                                                  String targetRefName, String title, String description,
                                                  List<Integer> workItems, String collection) throws Exception {
        TfsClient c = client(collection);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sourceRefName", sourceRefName.startsWith("refs/") ? sourceRefName : "refs/heads/" + sourceRefName);
        body.put("targetRefName", targetRefName.startsWith("refs/") ? targetRefName : "refs/heads/" + targetRefName);
        body.put("title", title);
        body.put("description", description != null ? description : "");
        Map<String, Object> pr = c.createPullRequest(project, repositoryId, body);
        if (workItems != null) {
            for (int wiId : workItems) {
                try {
                    c.linkPullRequestWorkItem(project, repositoryId,
                            ((Number) pr.get("pullRequestId")).intValue(), wiId);
                } catch (Exception ignored) {
                }
            }
        }
        return Map.of(
                "pullRequestId", pr.get("pullRequestId"),
                "title", pr.get("title"),
                "status", pr.get("status"),
                "sourceRefName", pr.get("sourceRefName"),
                "targetRefName", pr.get("targetRefName"),
                "url", pr.getOrDefault("url", "")
        );
    }

    public Map<String, Object> getPullRequest(String repositoryId, String project, int pullRequestId,
                                               String collection) throws Exception {
        Map<String, Object> pr = client(collection).getPullRequest(project, repositoryId, pullRequestId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("pullRequestId", pr.get("pullRequestId"));
        out.put("title", pr.get("title"));
        out.put("description", pr.getOrDefault("description", ""));
        out.put("status", pr.get("status"));
        out.put("sourceRefName", pr.get("sourceRefName"));
        out.put("targetRefName", pr.get("targetRefName"));
        out.put("createdBy", extractNested(pr, "createdBy", "displayName"));
        out.put("creationDate", pr.get("creationDate"));
        out.put("mergeStatus", pr.getOrDefault("mergeStatus", ""));
        out.put("isDraft", pr.getOrDefault("isDraft", false));
        out.put("url", pr.getOrDefault("url", ""));
        return out;
    }

    public List<Map<String, Object>> listPullRequests(String repositoryId, String project, String status,
                                                        int top, String collection) throws Exception {
        TfsClient c = client(collection);
        List<Map<String, Object>> repos;
        if (repositoryId != null && !repositoryId.isBlank()) {
            repos = List.of(Map.of("id", repositoryId));
        } else {
            repos = c.listRepositories(project);
        }
        List<Map<String, Object>> all = new ArrayList<>();
        for (Map<String, Object> repo : repos) {
            String repoId = String.valueOf(repo.get("id"));
            for (Map<String, Object> pr : c.listPullRequests(project, repoId, status, top)) {
                all.add(Map.of(
                        "pullRequestId", pr.get("pullRequestId"),
                        "repositoryId", repoId,
                        "title", pr.get("title"),
                        "status", pr.get("status"),
                        "sourceRefName", pr.get("sourceRefName"),
                        "targetRefName", pr.get("targetRefName"),
                        "createdBy", extractNested(pr, "createdBy", "displayName"),
                        "creationDate", pr.get("creationDate")
                ));
            }
        }
        return all.stream().limit(top).toList();
    }

    public List<Map<String, Object>> getPullRequestCommits(String repositoryId, String project, int pullRequestId,
                                                            String collection) throws Exception {
        return client(collection).getPullRequestCommits(project, repositoryId, pullRequestId).stream()
                .map(c -> Map.<String, Object>of(
                        "commitId", c.get("commitId"),
                        "comment", c.getOrDefault("comment", ""),
                        "author", extractNested(c, "author", "name"),
                        "date", extractNested(c, "author", "date")
                )).toList();
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getPullRequestDiffs(String repositoryId, String project, int pullRequestId,
                                                          int top, String collection) throws Exception {
        TfsClient c = client(collection);
        List<Map<String, Object>> iterations = c.getPullRequestIterations(project, repositoryId, pullRequestId);
        if (iterations.isEmpty()) return List.of();
        int iterationId = ((Number) iterations.get(iterations.size() - 1).get("id")).intValue();
        Map<String, Object> changes = c.getPullRequestIterationChanges(project, repositoryId, pullRequestId,
                iterationId, top);
        List<Map<String, Object>> entries = changes.get("changeEntries") instanceof List<?> l
                ? (List<Map<String, Object>>) l : List.of();
        return entries.stream().map(ch -> {
            Map<String, Object> item = ch.get("item") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
            return Map.<String, Object>of(
                    "changeType", ch.getOrDefault("changeType", ""),
                    "path", item.getOrDefault("path", "")
            );
        }).toList();
    }

    public Map<String, Object> addPullRequestComment(String repositoryId, String project, int pullRequestId,
                                                      String content, Integer threadId, String collection)
            throws Exception {
        TfsClient c = client(collection);
        if (threadId != null && threadId > 0) {
            Map<String, Object> comment = c.addPullRequestComment(project, repositoryId, pullRequestId, threadId,
                    Map.of("content", content, "commentType", 1));
            return Map.of("id", comment.get("id"), "content", comment.get("content"));
        }
        Map<String, Object> thread = c.addPullRequestThread(project, repositoryId, pullRequestId, Map.of(
                "comments", List.of(Map.of("content", content, "commentType", 1)),
                "status", 1
        ));
        return Map.of("threadId", thread.get("id"), "status", thread.get("status"));
    }

    public List<Map<String, Object>> getPullRequestWorkItems(String repositoryId, String project, int pullRequestId,
                                                              String collection) throws Exception {
        List<Map<String, Object>> refs = client(collection).getPullRequestWorkItems(project, repositoryId, pullRequestId);
        List<Integer> ids = refs.stream()
                .filter(r -> r.get("id") instanceof Number)
                .map(r -> ((Number) r.get("id")).intValue()).toList();
        return ids.isEmpty() ? List.of() : getWorkItemsByIds(ids, collection);
    }

    public Map<String, Object> listTfvcItems(String scopePath, String recursionLevel, String collection)
            throws Exception {
        validateTfvcPath(scopePath);
        String level = recursionLevel != null && !recursionLevel.isBlank() ? recursionLevel : "OneLevel";
        List<Map<String, Object>> items = client(collection).listTfvcItems(scopePath, level);
        List<Map<String, Object>> folders = items.stream().filter(i -> Boolean.TRUE.equals(i.get("isFolder"))).toList();
        List<Map<String, Object>> files = items.stream().filter(i -> !Boolean.TRUE.equals(i.get("isFolder"))).toList();
        return Map.of("scopePath", scopePath, "recursionLevel", level, "count", items.size(),
                "folders", folders, "files", files);
    }

    public Map<String, Object> getTfvcItem(String path, String collection) throws Exception {
        validateTfvcPath(path);
        return client(collection).getTfvcItem(path);
    }

    public Map<String, Object> getTfvcFile(String path, String version, boolean asBase64, String savePath,
                                            String collection) throws Exception {
        validateTfvcPath(path);
        if (savePath != null && !savePath.isBlank()) {
            byte[] bytes = client(collection).getTfvcFileContent(path, version);
            Path target = Path.of(savePath);
            Files.createDirectories(target.getParent() != null ? target.getParent() : Path.of("."));
            Files.write(target, bytes);
            return Map.of("path", path, "encoding", "file", "savedTo", target.toAbsolutePath().toString(),
                    "bytesWritten", bytes.length);
        }
        byte[] bytes = client(collection).getTfvcFileContent(path, version);
        boolean binary = isBinary(bytes);
        if (asBase64 || binary) {
            return Map.of("path", path, "encoding", "base64", "content", Base64.getEncoder().encodeToString(bytes),
                    "isBinary", binary, "size", bytes.length);
        }
        return Map.of("path", path, "encoding", "text", "content", new String(bytes, StandardCharsets.UTF_8),
                "isBinary", false, "size", bytes.length);
    }

    public Map<String, Object> downloadTfvcFiles(List<String> paths, String targetDir, String collection)
            throws Exception {
        Path dir = Path.of(targetDir);
        Files.createDirectories(dir);
        List<Map<String, Object>> files = new ArrayList<>();
        long totalBytes = 0;
        int success = 0;
        for (String tfvcPath : paths) {
            validateTfvcPath(tfvcPath);
            try {
                byte[] bytes = client(collection).getTfvcFileContent(tfvcPath, null);
                String rel = tfvcPath.replace("$/", "").replace('/', java.io.File.separatorChar);
                Path local = dir.resolve(rel);
                Files.createDirectories(local.getParent());
                Files.write(local, bytes);
                success++;
                totalBytes += bytes.length;
                files.add(Map.of("path", tfvcPath, "success", true, "savedTo", local.toAbsolutePath().toString(),
                        "bytesWritten", bytes.length));
            } catch (Exception e) {
                files.add(Map.of("path", tfvcPath, "success", false, "error", e.getMessage()));
            }
        }
        return Map.of("targetDir", dir.toAbsolutePath().toString(), "total", paths.size(), "successCount", success,
                "failCount", paths.size() - success, "totalBytes", totalBytes, "files", files);
    }

    public List<Map<String, Object>> listTfvcChangesets(Integer top, String author, String itemPath,
                                                         String collection) throws Exception {
        Map<String, String> params = new LinkedHashMap<>();
        if (top != null) params.put("$top", String.valueOf(top));
        if (author != null && !author.isBlank()) params.put("searchCriteria.author", author);
        if (itemPath != null && !itemPath.isBlank()) params.put("searchCriteria.itemPath", itemPath);
        return client(collection).listTfvcChangesets(params);
    }

    public Map<String, Object> getTfvcChangeset(int changesetId, String collection) throws Exception {
        return client(collection).getTfvcChangeset(changesetId);
    }

    public List<Map<String, Object>> getTfvcChangesetChanges(int changesetId, int top, String collection)
            throws Exception {
        return client(collection).getTfvcChangesetChanges(changesetId, top);
    }

    public List<Map<String, Object>> listTfvcBranches(String scopePath, String collection) throws Exception {
        return client(collection).listTfvcBranches(scopePath);
    }

    private static void validateTfvcPath(String path) {
        if (path == null || !path.startsWith("$/")) {
            throw new IllegalArgumentException("TFVC 路径必须以 \"$/\" 开头: " + path);
        }
    }

    private static boolean isBinary(byte[] buf) {
        int sample = Math.min(buf.length, 4096);
        int nonText = 0;
        for (int i = 0; i < sample; i++) {
            int c = buf[i] & 0xFF;
            if (c == 0) return true;
            if (c < 32 && c != 9 && c != 10 && c != 13) nonText++;
        }
        return sample > 0 && nonText / (double) sample > 0.1;
    }

    @SuppressWarnings("unchecked")
    private static Object extractNested(Map<String, Object> map, String key1, String key2) {
        if (map.get(key1) instanceof Map<?, ?> m) {
            return ((Map<String, Object>) m).getOrDefault(key2, "");
        }
        return "";
    }
}
