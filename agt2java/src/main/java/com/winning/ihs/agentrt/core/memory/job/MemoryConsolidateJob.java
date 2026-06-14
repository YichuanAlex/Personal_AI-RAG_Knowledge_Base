package com.winning.ihs.agentrt.core.memory.job;

import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class MemoryConsolidateJob implements JobHandler {
    private static final Logger log = LoggerFactory.getLogger(MemoryConsolidateJob.class);

    @Override
    public String handlerName() { return "memory.consolidate"; }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        if (MemoryService.INSTANCE == null) return JobResult.fail("MemoryService not initialized");
        log.info("MemoryConsolidateJob started");
        try {
            // TODO: 按 user_id + workspace_scope 聚合短期记忆
            // 1. findDistinctWorkspaceGroups()
            // 2. 对每组：findActiveShortTerm() → 检查条数
            // 3. 获取/初始化画像
            // 4. 对 4 个章节逐一：检查主动写入保护 → 筛选相关短期 → LLM 合并
            // 5. updatePortraitChapter()
            // 6. 被合并的短期记忆 archiveById()
            return JobResult.success("MemoryConsolidateJob completed");
        } catch (Exception e) {
            log.error("MemoryConsolidateJob failed: {}", e.getMessage());
            return JobResult.fail(e.getMessage());
        }
    }
}
