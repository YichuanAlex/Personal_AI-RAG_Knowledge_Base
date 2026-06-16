package com.winning.ihs.agentrt.auto.configure;

import org.springframework.context.EnvironmentAware;
import org.springframework.core.env.Environment;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.MetadataReaderFactory;
import org.springframework.core.type.filter.TypeFilter;

import java.util.Set;

/**
 * {@code agentrt.store=disk} 时排除依赖 MyBatis Mapper / 集群任务表的组件，
 * 避免在无 DataSource 时 Spring 仍尝试装配 DB 调度 Bean。
 */
class AgentRTDiskStoreComponentExcludeFilter implements TypeFilter, EnvironmentAware {

    private static final Set<String> DB_BACKED_TYPES = Set.of(
            "com.winning.ihs.agentrt.job.execute.JobExecutor",
            "com.winning.ihs.agentrt.job.schedule.JobScheduler",
            "com.winning.ihs.agentrt.job.watchdog.JobWatchdog",
            "com.winning.ihs.agentrt.job.recovery.JobOrphanRecovery",
            "com.winning.ihs.agentrt.job.logger.JobLogWriter",
            "com.winning.ihs.agentrt.job.monitor.JobMonitor",
            "com.winning.ihs.agentrt.job.instance.InstanceHeartbeat",
            "com.winning.ihs.agentrt.job.schedule.LeaderElection",
            "com.winning.ihs.agentrt.job.schedule.TodoGenerator",
            "com.winning.ihs.agentrt.job.definition.JobDefRepository",
            "com.winning.ihs.agentrt.job.definition.BuiltinJobCatalog",
            "com.winning.ihs.agentrt.job.config.JobRuntimeCoordinator",
            "com.winning.ihs.agentrt.job.definition.JobDefScanner"
    );

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public boolean match(MetadataReader metadataReader, MetadataReaderFactory metadataReaderFactory) {
        if (!isDiskStore()) {
            return false;
        }
        return DB_BACKED_TYPES.contains(metadataReader.getClassMetadata().getClassName());
    }

    private boolean isDiskStore() {
        if (environment == null) {
            return false;
        }
        String store = environment.getProperty("agentrt.store", "db");
        return "disk".equalsIgnoreCase(store) || "file".equalsIgnoreCase(store) || "fs".equalsIgnoreCase(store);
    }
}
