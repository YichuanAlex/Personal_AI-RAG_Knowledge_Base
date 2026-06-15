package com.winning.ihs.agentrt.mcp.tfs;

import org.springaicommunity.mcp.annotation.McpTool;
import org.springaicommunity.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class TfsWriteMcpTools {

    private final TfsService service = new TfsService();

    @McpTool(name = "tfs_create_workitem", description = "创建工作项，可挂载到父工作项")
    public String createWorkItem(
            @McpToolParam(description = "项目") String project,
            @McpToolParam(description = "类型，如 Task/Bug/需求") String workItemType,
            @McpToolParam(description = "标题") String title,
            @McpToolParam(description = "描述", required = false) String description,
            @McpToolParam(description = "父工作项 ID", required = false) Integer parentWorkItemId,
            @McpToolParam(description = "指派人", required = false) String assignedTo,
            @McpToolParam(description = "区域路径", required = false) String areaPath,
            @McpToolParam(description = "迭代路径", required = false) String iterationPath,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.createWorkItem(project, workItemType, title, description,
                parentWorkItemId, assignedTo, areaPath, iterationPath, collection));
    }

    @McpTool(name = "tfs_update_workitem", description = "更新工作项字段（JSON 键值对）")
    public String updateWorkItem(
            @McpToolParam(description = "工作项 ID") int workItemId,
            @McpToolParam(description = "字段 JSON，如 {\"System.Title\":\"新标题\"}") String fieldsJson,
            @McpToolParam(description = "历史评论", required = false) String comment,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> {
            @SuppressWarnings("unchecked")
            Map<String, String> updates = TfsJson.mapper().readValue(fieldsJson, Map.class);
            return service.updateWorkItem(workItemId, updates, comment, collection);
        });
    }

    @McpTool(name = "tfs_add_tags", description = "追加标签到工作项")
    public String addTags(
            @McpToolParam(description = "工作项 ID") int workItemId,
            @McpToolParam(description = "标签，分号分隔") String tags,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.updateWorkItem(workItemId, Map.of("System.Tags", tags), null, collection));
    }

    @McpTool(name = "tfs_change_state", description = "更改工作项状态")
    public String changeState(
            @McpToolParam(description = "工作项 ID") int workItemId,
            @McpToolParam(description = "新状态") String newState,
            @McpToolParam(description = "原因", required = false) String reason,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.changeState(workItemId, newState, reason, collection));
    }

    @McpTool(name = "tfs_assign", description = "指派工作项")
    public String assign(
            @McpToolParam(description = "工作项 ID") int workItemId,
            @McpToolParam(description = "指派人") String assignedTo,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.updateWorkItem(workItemId,
                Map.of("System.AssignedTo", assignedTo), null, collection));
    }

    @McpTool(name = "tfs_add_comment", description = "添加工作项评论")
    public String addComment(
            @McpToolParam(description = "工作项 ID") int workItemId,
            @McpToolParam(description = "评论内容") String comment,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.updateWorkItem(workItemId, Map.of(), comment, collection));
    }

    @McpTool(name = "tfs_list_attachments", description = "列出工作项附件")
    public String listAttachments(
            @McpToolParam(description = "工作项 ID") int workItemId,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.listAttachments(workItemId, collection));
    }

    @McpTool(name = "tfs_download_attachments", description = "下载工作项全部附件到本地")
    public String downloadAttachments(
            @McpToolParam(description = "工作项 ID") int workItemId,
            @McpToolParam(description = "目标目录", required = false) String targetDir,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.downloadAttachments(workItemId, targetDir, collection));
    }

    @McpTool(name = "tfs_upload_attachment", description = "上传附件到工作项")
    public String uploadAttachment(
            @McpToolParam(description = "工作项 ID") int workItemId,
            @McpToolParam(description = "本地文件路径") String filePath,
            @McpToolParam(description = "文件名", required = false) String fileName,
            @McpToolParam(description = "备注", required = false) String comment,
            @McpToolParam(description = "集合", required = false) String collection) {
        return TfsMcpSupport.exec(() -> service.uploadAttachment(workItemId, filePath, fileName, comment, collection));
    }
}
