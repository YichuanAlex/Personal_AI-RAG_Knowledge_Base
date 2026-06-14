package com.winning.ihs.agentrt.core.memory.job;

import com.winning.ihs.agentrt.base.service.MemoryService;
import com.winning.ihs.agentrt.core.memory.extract.JournalExtractor;
import com.winning.ihs.agentrt.core.memory.extract.LessonExtractor;
import com.winning.ihs.agentrt.job.execute.ExecutionContext;
import com.winning.ihs.agentrt.job.execute.JobHandler;
import com.winning.ihs.agentrt.job.execute.JobResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class MemoryExtractJob implements JobHandler {
    private static final Logger log = LoggerFactory.getLogger(MemoryExtractJob.class);

    @Override
    public String handlerName() { return "memory.extract"; }

    @Override
    public JobResult execute(ExecutionContext ctx) {
        if (MemoryService.INSTANCE == null) return JobResult.fail("MemoryService not initialized");
        log.info("MemoryExtractJob started");
        try {
            // TODO: 扫描近期 session，增量抽取
            // 1. 查询 24h 内更新的 session（max 20）
            // 2. 对每个 session：检查 fingerprint → 读取增量消息 → 信号检测
            // 3. 并行调用 JournalExtractor + LessonExtractor
            // 4. 质量门控 + cap 检查
            // 5. MemoryService.batchWrite(entries)
            // 6. 更新 session.data.memoryExtract 状态
            return JobResult.success("MemoryExtractJob completed");
        } catch (Exception e) {
            log.error("MemoryExtractJob failed: {}", e.getMessage());
            return JobResult.fail(e.getMessage());
        }
    }
}
