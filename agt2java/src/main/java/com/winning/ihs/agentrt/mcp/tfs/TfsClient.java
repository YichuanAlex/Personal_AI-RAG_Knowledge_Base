package com.winning.ihs.agentrt.mcp.tfs;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.winning.ihs.agentrt.mcp.conn.McpBuiltinConfigResolver;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** TFS 2018 REST 客户端 — 对齐 opencode/tfs-mcp，纯 HTTP 无 SDK。 */
public class TfsClient {

    private final TfsRuntimeConfig config;

    public TfsClient() {
        this(McpBuiltinConfigResolver.tfs());
    }

    public TfsClient(String collection) {
        this(resolveConfig(collection));
    }

    TfsClient(TfsRuntimeConfig config) {
        this.config = config;
    }

    private static TfsRuntimeConfig resolveConfig(String collection) {
        TfsRuntimeConfig base = McpBuiltinConfigResolver.tfs();
        TfsRuntimeConfig resolved = (collection == null || collection.isBlank())
                ? base : base.withCollection(collection.trim());
        // 模型按上下文传的 collection 优先，其次 mcp.yaml 的 TFS_COLLECTION 默认；
        // 两者都缺时不悄悄回落到任何固定集合，直接报错让模型补传。
        if (resolved.collection() == null || resolved.collection().isBlank()) {
            throw new IllegalStateException(
                    "未指定 TFS 集合：请在调用工具时传 collection 参数，或在 mcp.yaml 配置 TFS_COLLECTION。"
                            + "可用集合可通过 tfs_list_collections 查询。");
        }
        return resolved;
    }

    public TfsRuntimeConfig config() {
        return config;
    }

    public String serverUrl() {
        return config.serverUrl();
    }

    // ── Work Items ─────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public Map<String, Object> getWorkItem(int id) throws Exception {
        String url = serverUrl() + "/_apis/wit/workitems/" + id + "?api-version=4.1&$expand=all";
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getWorkItems(List<Integer> ids) throws Exception {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        String idStr = ids.stream().map(String::valueOf).collect(Collectors.joining(","));
        String url = serverUrl() + "/_apis/wit/workitems?ids=" + idStr + "&$expand=All&api-version=4.1";
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        Object data = resp.get("data");
        if (data instanceof Map<?, ?> map && map.get("value") instanceof List<?> list) {
            return (List<Map<String, Object>>) list;
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> queryWorkItems(String wiql, String project) throws Exception {
        String url = serverUrl() + "/_apis/wit/wiql?api-version=4.1";
        if (project != null && !project.isBlank()) {
            url += "&project=" + encode(project);
        }
        Map<String, Object> resp = postJson(url, Map.of("query", wiql));
        ensureOk(resp);
        Map<String, Object> data = (Map<String, Object>) resp.get("data");
        List<Integer> ids = new ArrayList<>();

        if (data.get("workItems") instanceof List<?> workItems) {
            for (Object wi : workItems) {
                if (wi instanceof Map<?, ?> m && m.get("id") instanceof Number n) {
                    ids.add(n.intValue());
                }
            }
        }
        if (data.get("workItemRelations") instanceof List<?> relations) {
            for (Object rel : relations) {
                if (rel instanceof Map<?, ?> m) {
                    addIdFromRelation(m, "source", ids);
                    addIdFromRelation(m, "target", ids);
                }
            }
        }
        if (ids.isEmpty()) {
            return List.of();
        }
        return getWorkItems(ids.stream().distinct().toList());
    }

    private static void addIdFromRelation(Map<?, ?> rel, String key, List<Integer> ids) {
        if (rel.get(key) instanceof Map<?, ?> node && node.get("id") instanceof Number n) {
            ids.add(n.intValue());
        }
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> queryBySavedId(String queryId, String project) throws Exception {
        String url = serverUrl() + "/_apis/wit/wiql/" + queryId + "?api-version=4.1";
        if (project != null && !project.isBlank()) {
            url += "&project=" + encode(project);
        }
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        Map<String, Object> data = (Map<String, Object>) resp.get("data");
        List<Integer> ids = new ArrayList<>();
        if (data.get("workItems") instanceof List<?> workItems) {
            for (Object wi : workItems) {
                if (wi instanceof Map<?, ?> m && m.get("id") instanceof Number n) {
                    ids.add(n.intValue());
                }
            }
        }
        return ids.isEmpty() ? List.of() : getWorkItems(ids);
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> patchWorkItem(int id, List<Map<String, Object>> document) throws Exception {
        String url = serverUrl() + "/_apis/wit/workitems/" + id + "?api-version=4.1";
        Map<String, Object> resp = patchJson(url, document, "application/json-patch+json");
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> createWorkItem(String project, String workItemType, List<Map<String, Object>> document)
            throws Exception {
        String type = TfsConstants.WORK_ITEM_TYPE_MAP.getOrDefault(workItemType, workItemType);
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/wit/workitems/$"
                + encodePath(type) + "?api-version=4.1";
        Map<String, Object> resp = postJson(url, document, "application/json-patch+json");
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    // ── Attachments ────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public Map<String, Object> uploadAttachment(String fileName, byte[] content) throws Exception {
        String url = serverUrl() + "/_apis/wit/attachments?fileName=" + encode(fileName) + "&api-version=4.1";
        Map<String, Object> resp = postBytes(url, content, "application/octet-stream");
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    public byte[] downloadBytes(String url) throws Exception {
        HttpURLConnection conn = open(url, "GET");
        int status = conn.getResponseCode();
        InputStream is = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
        if (status >= 400) {
            throw new IllegalStateException("HTTP " + status + ": " + readStream(is));
        }
        return readStreamBytes(is);
    }

    // ── Git ────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listRepositories(String project) throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories?api-version=4.1";
        return listValue(getJson(url));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getRepository(String project, String repositoryId) throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "?api-version=4.1";
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getCommits(String project, String repositoryId, int top) throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/commits?api-version=4.1&$top=" + top;
        return listValue(getJson(url));
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listBranches(String project, String repositoryId) throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/refs?filter=heads/&api-version=4.1";
        return listValue(getJson(url));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getCommitByRepository(String repositoryId, String commitId) throws Exception {
        String url = serverUrl() + "/_apis/git/repositories/" + repositoryId
                + "/commits/" + commitId + "?api-version=4.1";
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getCommit(String project, String repositoryId, String commitId) throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/commits/" + commitId + "?api-version=4.1";
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getItem(String project, String repositoryId, String filePath, String version)
            throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/items?path=" + encode(filePath) + "&includeContent=true&api-version=4.1";
        if (version != null && !version.isBlank()) {
            url += "&versionDescriptor.version=" + encode(version) + "&versionDescriptor.versionType=branch";
        }
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> createPullRequest(String project, String repositoryId, Map<String, Object> body)
            throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/pullrequests?api-version=4.1";
        Map<String, Object> resp = postJson(url, body);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getPullRequest(String project, String repositoryId, int pullRequestId) throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/pullrequests/" + pullRequestId + "?api-version=4.1";
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listPullRequests(String project, String repositoryId, String status, int top)
            throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/pullrequests?searchCriteria.status=" + (status != null ? status : "active")
                + "&$top=" + top + "&api-version=4.1";
        return listValue(getJson(url));
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getPullRequestCommits(String project, String repositoryId, int pullRequestId)
            throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/pullrequests/" + pullRequestId + "/commits?api-version=4.1";
        return listValue(getJson(url));
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getPullRequestIterations(String project, String repositoryId, int pullRequestId)
            throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/pullrequests/" + pullRequestId + "/iterations?api-version=4.1";
        return listValue(getJson(url));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getPullRequestIterationChanges(String project, String repositoryId,
                                                               int pullRequestId, int iterationId, int top)
            throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/pullrequests/" + pullRequestId + "/iterations/" + iterationId + "/changes?$top=" + top
                + "&api-version=4.1";
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    public void linkPullRequestWorkItem(String project, String repositoryId, int pullRequestId, int workItemId)
            throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/pullrequests/" + pullRequestId + "/workitems?api-version=4.1";
        postJson(url, Map.of("workItemId", workItemId));
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getPullRequestWorkItems(String project, String repositoryId, int pullRequestId)
            throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/pullrequests/" + pullRequestId + "/workitems?api-version=4.1";
        return listValue(getJson(url));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> addPullRequestThread(String project, String repositoryId, int pullRequestId,
                                                     Map<String, Object> thread) throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/pullrequests/" + pullRequestId + "/threads?api-version=4.1";
        Map<String, Object> resp = postJson(url, thread);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> addPullRequestComment(String project, String repositoryId, int pullRequestId,
                                                      int threadId, Map<String, Object> comment) throws Exception {
        String url = serverUrl() + "/" + encodePath(project) + "/_apis/git/repositories/" + repositoryId
                + "/pullrequests/" + pullRequestId + "/threads/" + threadId + "/comments?api-version=4.1";
        Map<String, Object> resp = postJson(url, comment);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    // ── TFVC ───────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listTfvcItems(String scopePath, String recursionLevel) throws Exception {
        String url = serverUrl() + "/_apis/tfvc/items?scopePath=" + encode(scopePath)
                + "&recursionLevel=" + encode(recursionLevel) + "&api-version=2.0";
        return listValue(getJson(url));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getTfvcItem(String path) throws Exception {
        String url = serverUrl() + "/_apis/tfvc/items?path=" + encode(path) + "&api-version=2.0";
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    public byte[] getTfvcFileContent(String path, String version) throws Exception {
        StringBuilder url = new StringBuilder(serverUrl())
                .append("/_apis/tfvc/items?path=").append(encode(path))
                .append("&download=true&api-version=2.0");
        if (version != null && !version.isBlank()) {
            url.append("&versionDescriptor.version=").append(encode(version))
                    .append("&versionDescriptor.versionType=changeset");
        }
        return downloadBytes(url.toString());
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listTfvcChangesets(Map<String, String> params) throws Exception {
        StringBuilder url = new StringBuilder(serverUrl()).append("/_apis/tfvc/changesets?api-version=2.0");
        params.forEach((k, v) -> url.append("&").append(k).append("=").append(encode(v)));
        return listValue(getJson(url.toString()));
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> getTfvcChangeset(int changesetId) throws Exception {
        String url = serverUrl() + "/_apis/tfvc/changesets/" + changesetId + "?api-version=2.0";
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        return (Map<String, Object>) resp.get("data");
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getTfvcChangesetChanges(int changesetId, int top) throws Exception {
        String url = serverUrl() + "/_apis/tfvc/changesets/" + changesetId + "/changes?$top=" + top + "&api-version=2.0";
        return listValue(getJson(url));
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> listTfvcBranches(String scopePath) throws Exception {
        String url = serverUrl() + "/_apis/tfvc/branches?api-version=2.0";
        if (scopePath != null && !scopePath.isBlank()) {
            url += "&scopePath=" + encode(scopePath);
        }
        return listValue(getJson(url));
    }

    // ── Identity / Projects ────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public Map<String, Object> whoami() throws Exception {
        String base = serverUrl().replaceAll("/[^/]+$", "");
        String url = base + "/_apis/connectionData?api-version=1.0";
        Map<String, Object> resp = getJson(url);
        ensureOk(resp);
        Map<String, Object> data = (Map<String, Object>) resp.get("data");
        Map<String, Object> user = data.get("authenticatedUser") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        return user;
    }

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getProjectsApi() throws Exception {
        String url = serverUrl() + "/_apis/projects?api-version=4.1";
        return listValue(getJson(url));
    }

    public Map<String, Object> getJsonPublic(String url) throws Exception {
        return getJson(url);
    }

    // ── HTTP helpers ───────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> listValue(Map<String, Object> resp) throws Exception {
        ensureOk(resp);
        Object data = resp.get("data");
        if (data instanceof Map<?, ?> map && map.get("value") instanceof List<?> list) {
            return (List<Map<String, Object>>) list;
        }
        if (data instanceof List<?> list) {
            return (List<Map<String, Object>>) list;
        }
        return List.of();
    }

    private Map<String, Object> getJson(String url) throws Exception {
        return readJson(open(url, "GET"), null);
    }

    private Map<String, Object> postJson(String url, Object body) throws Exception {
        return postJson(url, body, "application/json");
    }

    private Map<String, Object> postJson(String url, Object body, String contentType) throws Exception {
        HttpURLConnection conn = open(url, "POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", contentType);
        byte[] bytes = TfsJson.mapper().writeValueAsBytes(body);
        conn.setRequestProperty("Content-Length", String.valueOf(bytes.length));
        try (OutputStream os = conn.getOutputStream()) {
            os.write(bytes);
        }
        return readJson(conn, null);
    }

    private Map<String, Object> postBytes(String url, byte[] body, String contentType) throws Exception {
        HttpURLConnection conn = open(url, "POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", contentType);
        conn.setRequestProperty("Content-Length", String.valueOf(body.length));
        try (OutputStream os = conn.getOutputStream()) {
            os.write(body);
        }
        return readJson(conn, null);
    }

    private Map<String, Object> patchJson(String url, Object body, String contentType) throws Exception {
        HttpURLConnection conn = open(url, "PATCH");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", contentType);
        byte[] bytes = TfsJson.mapper().writeValueAsBytes(body);
        conn.setRequestProperty("Content-Length", String.valueOf(bytes.length));
        try (OutputStream os = conn.getOutputStream()) {
            os.write(bytes);
        }
        return readJson(conn, null);
    }

    private HttpURLConnection open(String url, String method) throws Exception {
        if (config.pat() == null || config.pat().isBlank()) {
            throw new IllegalStateException("未配置 TFS_PAT");
        }
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(TfsConstants.REQUEST_TIMEOUT_MS);
        conn.setReadTimeout(TfsConstants.REQUEST_TIMEOUT_MS);
        conn.setRequestProperty("Accept", "application/json");
        String token = Base64.getEncoder().encodeToString((":" + config.pat()).getBytes(StandardCharsets.UTF_8));
        conn.setRequestProperty("Authorization", "Basic " + token);
        return conn;
    }

    private Map<String, Object> readJson(HttpURLConnection conn, String overrideText) throws Exception {
        int status = conn.getResponseCode();
        InputStream is = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
        String text = overrideText != null ? overrideText : readStream(is);
        LinkedHashMap<String, Object> out = new LinkedHashMap<>();
        out.put("status", status);
        out.put("ok", status >= 200 && status < 300);
        if (text != null && !text.isBlank()) {
            try {
                out.put("data", TfsJson.mapper().readValue(text, new TypeReference<Object>() {}));
            } catch (Exception e) {
                out.put("data", text);
            }
        }
        if (status >= 400) {
            out.put("error", text);
        }
        return out;
    }

    static void ensureOk(Map<String, Object> resp) {
        if (!Boolean.TRUE.equals(resp.get("ok"))) {
            throw new IllegalStateException(String.valueOf(resp.getOrDefault("error", resp.get("status"))));
        }
    }

    private static String readStream(InputStream is) throws Exception {
        if (is == null) {
            return "";
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        is.transferTo(bos);
        return bos.toString(StandardCharsets.UTF_8);
    }

    private static byte[] readStreamBytes(InputStream is) throws Exception {
        if (is == null) {
            return new byte[0];
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        is.transferTo(bos);
        return bos.toByteArray();
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String encodePath(String value) {
        return value.replace(" ", "%20");
    }
}
