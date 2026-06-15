package com.winning.ihs.agentrt.mcp.tfs;

import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class TfsGitMcpTools {

    private final TfsService service = new TfsService();

    @McpTool(name = "tfs_list_repos", description = "列出项目的 Git 仓库")
    public String listRepos(
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.listRepos(project, collection));
    }

    @McpTool(name = "tfs_get_repo", description = "获取 Git 仓库详情")
    public String getRepo(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getRepo(repositoryId, project, collection));
    }

    @McpTool(name = "tfs_get_commits", description = "获取仓库最近提交")
    public String getCommits(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "数量，默认20", required = false) Integer top,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getCommits(repositoryId, project, top != null ? top : 20, collection));
    }

    @McpTool(name = "tfs_list_branches", description = "列出仓库分支")
    public String listBranches(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.listBranches(repositoryId, project, collection));
    }

    @McpTool(name = "tfs_get_branch", description = "获取分支详情")
    public String getBranch(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "分支名") String branchName,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getBranch(repositoryId, project, branchName, collection));
    }

    @McpTool(name = "tfs_get_branch_diffs", description = "获取两分支间差异提交")
    public String getBranchDiffs(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "基准分支") String baseBranch,
            @McpToolParam(description = "目标分支") String targetBranch,
            @McpToolParam(description = "数量上限", required = false) Integer top,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getBranchDiffs(repositoryId, project, baseBranch, targetBranch,
                top != null ? top : 100, collection));
    }

    @McpTool(name = "tfs_check_commit_work_items", description = "检查提交关联的工作项")
    public String checkCommitWorkItems(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "提交 ID") String commitId,
            @McpToolParam(description = "项目", required = false) String project,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.checkCommitWorkItems(repositoryId, commitId, project, collection));
    }

    @McpTool(name = "tfs_create_pr", description = "创建 Pull Request")
    public String createPr(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "源分支") String sourceRefName,
            @McpToolParam(description = "目标分支") String targetRefName,
            @McpToolParam(description = "标题") String title,
            @McpToolParam(description = "描述", required = false) String description,
            @McpToolParam(description = "关联工作项 ID，逗号分隔", required = false) String workItems,
            @McpToolParam(description = "集合", required = false) String collection) {
        List<Integer> wi = parseIds(workItems);
        return TfsMcpSupport.exec(() ->service.createPullRequest(repositoryId, project, sourceRefName, targetRefName,
                title, description, wi.isEmpty() ? null : wi, collection));
    }

    @McpTool(name = "tfs_get_pr", description = "获取 Pull Request 详情")
    public String getPr(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "PR ID") int pullRequestId,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getPullRequest(repositoryId, project, pullRequestId, collection));
    }

    @McpTool(name = "tfs_list_prs", description = "列出 Pull Request")
    public String listPrs(
            @McpToolParam(description = "仓库 ID", required = false) String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "状态 active/completed/abandoned", required = false) String status,
            @McpToolParam(description = "数量", required = false) Integer top,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.listPullRequests(repositoryId, project, status, top != null ? top : 20, collection));
    }

    @McpTool(name = "tfs_get_pr_commits", description = "获取 PR 提交记录")
    public String getPrCommits(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "PR ID") int pullRequestId,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getPullRequestCommits(repositoryId, project, pullRequestId, collection));
    }

    @McpTool(name = "tfs_get_pr_diffs", description = "获取 PR 代码变更列表")
    public String getPrDiffs(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "PR ID") int pullRequestId,
            @McpToolParam(description = "数量", required = false) Integer top,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getPullRequestDiffs(repositoryId, project, pullRequestId,
                top != null ? top : 100, collection));
    }

    @McpTool(name = "tfs_get_pr_workitems", description = "获取 PR 关联工作项")
    public String getPrWorkItems(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "PR ID") int pullRequestId,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.getPullRequestWorkItems(repositoryId, project, pullRequestId, collection));
    }

    @McpTool(name = "tfs_add_pr_comment", description = "添加 PR 评论")
    public String addPrComment(
            @McpToolParam(description = "仓库 ID") String repositoryId,
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "PR ID") int pullRequestId,
            @McpToolParam(description = "评论内容") String content,
            @McpToolParam(description = "线程 ID（回复时）", required = false) Integer threadId,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() ->service.addPullRequestComment(repositoryId, project, pullRequestId, content, threadId, collection));
    }

    private static List<Integer> parseIds(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        return Arrays.stream(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .map(Integer::parseInt).collect(Collectors.toList());
    }
}
