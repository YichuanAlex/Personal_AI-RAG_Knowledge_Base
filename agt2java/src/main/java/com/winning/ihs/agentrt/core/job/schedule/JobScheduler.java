package com.winning.ihs.agentrt.core.job.schedule;

import com.winning.ihs.agentrt.core.job.config.JobProperties;
import com.winning.ihs.agentrt.core.job.instance.InstanceHeartbeat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class JobScheduler {

    private static final Logger log = LoggerFactory.getLogger(JobScheduler.class);

    private final JobProperties properties;
    private final LeaderElection leaderElection;
    private final TodoGenerator todoGenerator;
    private final InstanceHeartbeat instanceHeartbeat;

    public JobScheduler(JobProperties properties, LeaderElection leaderElection,
                        TodoGenerator todoGenerator, InstanceHeartbeat instanceHeartbeat) {
        this.properties = properties;
        this.leaderElection = leaderElection;
        this.todoGenerator = todoGenerator;
        this.instanceHeartbeat = instanceHeartbeat;
    }

    public void scheduleTick() {
        try {
            instanceHeartbeat.tick();
            String instanceId = properties.getInstanceId();
            if (leaderElection.tryAcquire(instanceId)) {
                int n = todoGenerator.generateDueTodos(properties.getScheduler().getScheduleTickMs());
                if (n > 0) {
                    log.debug("generated {} todos", n);
                }
                leaderElection.renew(instanceId);
            }
        } catch (Exception e) {
            log.error("schedule tick failed: {}", e.getMessage(), e);
        }
    }
}
