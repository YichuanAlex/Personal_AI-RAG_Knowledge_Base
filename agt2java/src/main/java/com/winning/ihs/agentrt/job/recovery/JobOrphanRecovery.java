package com.winning.ihs.agentrt.job.recovery;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.mapper.JobTodoMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.base.model.JobTodo;
import com.winning.ihs.agentrt.chat.loop.AbortReason;
import com.winning.ihs.agentrt.chat.service.ChatService;
import com.winning.ihs.agentrt.job.execute.HeadlessPromptRunner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 回收 executor 已离线（或不存在）的孤儿 {@code running} todo，避免 SERIAL 策略永久阻塞调度。
 */
@Component
public class JobOrphanRecovery {

    private static final Logger log = LoggerFactory.getLogger(JobOrphanRecovery.class);
    static final String RECOVER_MSG = "recovered: executor offline (orphan running)";

    private final JobTodoMapper todoMapper;
    private final JobDefMapper defMapper;

    public JobOrphanRecovery(JobTodoMapper todoMapper, JobDefMapper defMapper) {
        this.todoMapper = todoMapper;
        this.defMapper = defMapper;
    }

    /** @return 回收并改回 pending 的条数 */
    public int recover(long nowMs) {
        List<JobTodo> orphans = todoMapper.listOrphanRunning(nowMs);
        if (orphans.isEmpty()) {
            return 0;
        }
        int recovered = 0;
        for (JobTodo todo : orphans) {
            if (abortPromptRunIfNeeded(todo)) {
                log.debug("abort headless session for orphan todo {}", todo.getId());
            }
            if (todoMapper.recoverOrphanToPending(todo.getId(), nowMs, RECOVER_MSG) == 1) {
                recovered++;
                log.warn("Recovered orphan running todo id={} jobKey={} executorId={}",
                        todo.getId(), todo.getJobKey(), todo.getExecutorId());
            }
        }
        if (recovered > 0) {
            log.info("Job orphan recovery: {} running todo(s) reset to pending", recovered);
        }
        return recovered;
    }

    private boolean abortPromptRunIfNeeded(JobTodo todo) {
        if (todo == null || todo.getJobKey() == null || ChatService.INSTANCE == null) {
            return false;
        }
        JobDef def = defMapper.getByKey(todo.getJobKey());
        if (def == null || !"prompt.run".equals(def.getHandler())) {
            return false;
        }
        ChatService.INSTANCE.requestAbort(
                HeadlessPromptRunner.jobSessionId(todo.getId()), AbortReason.JOB_ORPHAN);
        return true;
    }
}
