package com.winning.ihs.agentrt.job.config;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.job.definition.BuiltinJobCatalog;
import com.winning.ihs.agentrt.job.definition.JobDefScanner;
import com.winning.ihs.agentrt.job.execute.JobExecutor;
import com.winning.ihs.agentrt.job.schedule.JobScheduler;
import com.winning.ihs.agentrt.job.recovery.JobOrphanRecovery;
import com.winning.ihs.agentrt.job.watchdog.JobWatchdog;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * cluster + job.enabled 时启动 DB 调度 tick。
 */
@Component
@ConditionalOnProperty(prefix = "agentrt.job", name = "enabled", havingValue = "true")
public class JobRuntimeCoordinator {

    private static final Logger log = LoggerFactory.getLogger(JobRuntimeCoordinator.class);

    private final JobScheduler jobScheduler;
    private final JobExecutor jobExecutor;
    private final JobWatchdog jobWatchdog;
    private final BuiltinJobCatalog builtinJobCatalog;
    private final JobDefScanner jobDefScanner;
    private final JobOrphanRecovery orphanRecovery;

    public JobRuntimeCoordinator(JobScheduler jobScheduler, JobExecutor jobExecutor,
                                 JobWatchdog jobWatchdog, BuiltinJobCatalog builtinJobCatalog,
                                 JobDefScanner jobDefScanner, JobOrphanRecovery orphanRecovery) {
        this.jobScheduler = jobScheduler;
        this.jobExecutor = jobExecutor;
        this.jobWatchdog = jobWatchdog;
        this.builtinJobCatalog = builtinJobCatalog;
        this.jobDefScanner = jobDefScanner;
        this.orphanRecovery = orphanRecovery;
    }

    @PostConstruct
    public void initDefs() {
        if (!isCluster()) {
            return;
        }
        builtinJobCatalog.registerAll();
        int scanned = jobDefScanner.scanAll();
        int recovered = orphanRecovery.recover(System.currentTimeMillis());
        log.info("JobRuntimeCoordinator initDefs: scanned {} job definition(s), recovered {} orphan running todo(s)",
                scanned, recovered);
    }

    @Scheduled(fixedDelayString = "${job.scheduler.schedule-tick-ms:5000}")
    public void schedulerTick() {
        if (!isCluster()) return;
        jobScheduler.scheduleTick();
    }

    @Scheduled(fixedDelayString = "${job.scheduler.schedule-tick-ms:5000}")
    public void executorTick() {
        if (!isCluster()) return;
        jobExecutor.claimAndRunTick();
    }

    @Scheduled(fixedDelayString = "${job.watchdog.check-interval-ms:60000}")
    public void watchdogTick() {
        if (!isCluster()) return;
        jobWatchdog.scan();
    }

    private boolean isCluster() {
        return AgentRTProp.INSTANCE.getStore().isDb();
    }
}
