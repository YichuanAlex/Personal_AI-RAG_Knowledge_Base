package com.winning.ihs.agentrt.core.job.log;

import com.winning.ihs.agentrt.base.mapper.JobLogMapper;
import com.winning.ihs.agentrt.base.model.JobLog;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class JobLogWriter {

    private final JobLogMapper mapper;

    public JobLogWriter(JobLogMapper mapper) {
        this.mapper = mapper;
    }

    public void info(String service, String todoId, String jobKey, String message) {
        insert(service, "info", message, todoId, jobKey, null);
    }

    public void error(String service, String todoId, String jobKey, String message) {
        insert(service, "error", message, todoId, jobKey, null);
    }

    private void insert(String service, String level, String message, String todoId, String jobKey, String extra) {
        JobLog row = new JobLog();
        row.setId(UUID.randomUUID().toString().replace("-", ""));
        row.setService(service);
        row.setLevel(level);
        row.setMessage(message);
        row.setTodoId(todoId);
        row.setJobKey(jobKey);
        row.setExtra(extra);
        row.setCreatedAt(System.currentTimeMillis());
        mapper.insert(row);
    }
}
