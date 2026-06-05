package com.winning.ihs.agentrt.core.job.def;

import com.winning.ihs.agentrt.base.mapper.JobDefMapper;
import com.winning.ihs.agentrt.base.model.JobDef;
import com.winning.ihs.agentrt.core.job.schedule.JobNextFireSupport;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class JobDefRepository {

    private final JobDefMapper mapper;

    public JobDefRepository(JobDefMapper mapper) {
        this.mapper = mapper;
    }

    public void upsert(JobDef def) {
        long now = System.currentTimeMillis();
        getByKey(def.getJobKey()).ifPresent(existing -> {
            if (JobNextFireSupport.shouldPreserveNextFire(existing, def, now)) {
                def.setNextFireAt(existing.getNextFireAt());
            }
        });
        if (def.getCreatedAt() == 0) {
            def.setCreatedAt(now);
        }
        def.setUpdatedAt(now);
        mapper.upsert(def);
    }

    public Optional<JobDef> getByKey(String jobKey) {
        return Optional.ofNullable(mapper.getByKey(jobKey));
    }

    public List<JobDef> listDue(long beforeMs, int limit) {
        return mapper.listDue(beforeMs, limit);
    }

    public List<JobDef> listByScope(String scope, int limit) {
        return mapper.listByScope(scope, limit);
    }

    public void updateNextFire(String jobKey, long nextFireAt) {
        mapper.updateNextFire(jobKey, nextFireAt, System.currentTimeMillis());
    }

    public void setEnabled(String jobKey, boolean enabled) {
        mapper.updateEnabled(jobKey, enabled ? 1 : 0, System.currentTimeMillis());
    }

    public boolean delete(String jobKey) {
        return mapper.deleteByKey(jobKey) > 0;
    }
}
