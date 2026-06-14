package com.winning.ihs.agentrt.base.service;
import com.winning.ihs.agentrt.base.mapper.MapperHolder;

import com.winning.ihs.agentrt.base.model.JobLog;
import com.winning.ihs.agentrt.base.model.Memory;

import java.util.List;
import java.util.UUID;

import com.winning.ihs.agentrt.job.config.JobProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 定时任务服务 — 旧版内存日常整理与长期归档任务已迁移至新 Job Handler：
 * <ul>
 *   <li>{@code memory.extract} → MemoryExtractJob</li>
 *   <li>{@code memory.consolidate} → MemoryConsolidateJob</li>
 *   <li>{@code memory.maintain} → MemoryMaintainJob</li>
 * </ul>
 * 此类保留为兼容壳，仅保留 logJob 工具方法。
 */
@Service
public class JobService {

    /** 全局静态实例 */
    public static volatile JobService INSTANCE;
    private static final Logger log = LoggerFactory.getLogger(JobService.class);

    private final JobProperties jobProperties;

    @Autowired
    public JobService(JobProperties jobProperties) {
        this.jobProperties = jobProperties != null ? jobProperties : new JobProperties();
        INSTANCE = this;
    }

    // ===== 旧版 runDaily / runLongTerm 及辅助方法已删除 =====
    // 这些功能已由新的 Job Handler 替代：
    //   - MemoryExtractJob (extract/)
    //   - MemoryConsolidateJob (job/)
    //   - MemoryMaintainJob (job/)
    //
    // 删除的依赖类包括：
    //   DailySessionLogBuilder, MemoryConsolidator, MemorySource,
    //   ColdStorage, MemoryMarkdown

    /** 记录定时任务日志到数据库 */
    private void logJob(String service, String level, String message) {
        JobLog jobLog = new JobLog();
        jobLog.setId(UUID.randomUUID().toString());
        jobLog.setService(service);
        jobLog.setLevel(level);
        jobLog.setMessage(message);
        jobLog.setCreatedAt(System.currentTimeMillis());
        MapperHolder.INSTANCE.jobLogMapper.insert(jobLog);
    }
}
