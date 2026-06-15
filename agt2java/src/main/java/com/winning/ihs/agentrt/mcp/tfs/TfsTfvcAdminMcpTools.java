package com.winning.ihs.agentrt.mcp.tfs;

import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

@Component
public class TfsTfvcAdminMcpTools {

    private final TfsService service = new TfsService();

    @McpTool(name = "tfs_list_tfvc_items", description = "列出 TFVC 路径下的文件和文件夹")
    public String listTfvcItems(
            @McpToolParam(description = "TFVC 路径，如 $/项目/目录") String scopePath,
            @McpToolParam(description = "None/OneLevel/Full", required = false) String recursionLevel,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.listTfvcItems(scopePath, recursionLevel, collection));
    }

    @McpTool(name = "tfs_get_tfvc_item", description = "获取 TFVC 单项元信息")
    public String getTfvcItem(
            @McpToolParam(description = "TFVC 路径") String path,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getTfvcItem(path, collection));
    }

    @McpTool(name = "tfs_get_tfvc_file", description = "读取 TFVC 文件内容或落盘")
    public String getTfvcFile(
            @McpToolParam(description = "TFVC 文件路径") String path,
            @McpToolParam(description = "版本/changeset", required = false) String version,
            @McpToolParam(description = "强制 base64", required = false) Boolean asBase64,
            @McpToolParam(description = "落盘路径（指定则不返回内容）", required = false) String savePath,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getTfvcFile(path, version, Boolean.TRUE.equals(asBase64), savePath, collection));
    }

    @McpTool(name = "tfs_download_tfvc_files", description = "批量下载 TFVC 文件到本地")
    public String downloadTfvcFiles(
            @McpToolParam(description = "TFVC 路径列表，逗号分隔") String paths,
            @McpToolParam(description = "本地目标目录") String targetDir,
            @McpToolParam(description = "集合", required = false) String collection) {
        List<String> pathList = Arrays.stream(paths.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        return TfsMcpSupport.exec(() ->service.downloadTfvcFiles(pathList, targetDir, collection));
    }

    @McpTool(name = "tfs_list_tfvc_changesets", description = "列出 TFVC 变更集")
    public String listTfvcChangesets(
            @McpToolParam(description = "数量", required = false) Integer top,
            @McpToolParam(description = "作者", required = false) String author,
            @McpToolParam(description = "路径", required = false) String itemPath,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.listTfvcChangesets(top, author, itemPath, collection));
    }

    @McpTool(name = "tfs_get_tfvc_changeset", description = "获取 TFVC 变更集详情")
    public String getTfvcChangeset(
            @McpToolParam(description = "变更集 ID") int changesetId,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getTfvcChangeset(changesetId, collection));
    }

    @McpTool(name = "tfs_get_tfvc_changeset_changes", description = "获取变更集内文件变更")
    public String getTfvcChangesetChanges(
            @McpToolParam(description = "变更集 ID") int changesetId,
            @McpToolParam(description = "数量", required = false) Integer top,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getTfvcChangesetChanges(changesetId, top != null ? top : 100, collection));
    }

    @McpTool(name = "tfs_list_tfvc_branches", description = "列出 TFVC 分支")
    public String listTfvcBranches(
            @McpToolParam(description = "范围路径", required = false) String scopePath,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.listTfvcBranches(scopePath, collection));
    }

    @McpTool(name = "tfs_list_collections", description = "列出所有 TFS 集合")
    public String listCollections() {
        return TfsMcpSupport.exec(() ->service.listCollections());
    }

    @McpTool(name = "tfs_set_collection", description = "设置当前会话默认集合")
    public String setCollection(@McpToolParam(description = "集合名称") String collectionName) {
        return TfsMcpSupport.exec(() ->service.setCollection(collectionName));
    }

    @McpTool(name = "tfs_get_current_collection", description = "返回当前默认 TFS 集合")
    public String getCurrentCollection() {
        return TfsMcpSupport.exec(() ->service.getCurrentCollection());
    }

    @McpTool(name = "tfs_get_projects", description = "列出内置项目目录")
    public String getProjects() {
        return TfsMcpSupport.exec(() ->service.getProjectsList());
    }

    @McpTool(name = "tfs_update_token", description = "更新当前会话 TFS PAT")
    public String updateToken(@McpToolParam(description = "新 PAT") String pat) {
        return TfsMcpSupport.exec(() ->service.updateToken(pat));
    }

    @McpTool(name = "tfs_whoami", description = "获取当前 PAT 对应用户身份")
    public String whoami(@McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.whoami(collection));
    }
}
