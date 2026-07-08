package com.winning.ihs.agentic.modules.knowledge.dto;

import lombok.Data;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 异步摄入任务状态 —— 前端轮询用。
 */
@Data
public class KnowledgeIngestJob {
    /** 任务 ID。 */
    private String jobId;
    /** 文档 ID。 */
    private String docId;
    /** 文档标题。 */
    private String title;
    /** queued | parsing | embedding | success | partial | failed。 */
    private String status;
    /** 当前完成页。 */
    private int currentPage;
    /** 总页数(解析开始后才知道,未知为 0)。 */
    private int totalPages;
    /** 进度百分比 0-100。 */
    private int percent;
    /** 阶段人类可读描述。 */
    private String stage;
    /** 提交时间(epoch ms)。 */
    private long submittedAt;
    /** 完成时间(epoch ms,未完成为 0)。 */
    private long finishedAt;
    /** 错误信息(失败时)。 */
    private String error;
    /** 完成后的最终结果(成功/部分成功时)。 */
    private KnowledgeUploadResult result;
    /** 失败详情。 */
    private List<String> failures;
    /** 流式解析事件。 */
    private List<KnowledgeIngestEvent> events = new CopyOnWriteArrayList<>();
}
