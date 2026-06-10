package com.winning.ihs.agentrt.job.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "agentrt.job")
public class JobProperties {

    private boolean enabled = false;
    private String instanceId = "localhost-1";
    private Scheduler scheduler = new Scheduler();
    private Instance instance = new Instance();
    private Executor executor = new Executor();
    private Watchdog watchdog = new Watchdog();
    private Alarm alarm = new Alarm();
    private ControlPlane controlPlane = new ControlPlane();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getInstanceId() { return instanceId; }
    public void setInstanceId(String instanceId) { this.instanceId = instanceId; }
    public Scheduler getScheduler() { return scheduler; }
    public void setScheduler(Scheduler scheduler) { this.scheduler = scheduler; }
    public Instance getInstance() { return instance; }
    public void setInstance(Instance instance) { this.instance = instance; }
    public Executor getExecutor() { return executor; }
    public void setExecutor(Executor executor) { this.executor = executor; }
    public Watchdog getWatchdog() { return watchdog; }
    public void setWatchdog(Watchdog watchdog) { this.watchdog = watchdog; }
    public Alarm getAlarm() { return alarm; }
    public void setAlarm(Alarm alarm) { this.alarm = alarm; }
    public ControlPlane getControlPlane() { return controlPlane; }
    public void setControlPlane(ControlPlane controlPlane) { this.controlPlane = controlPlane; }

    public static class Scheduler {
        private long heartbeatIntervalMs = 5_000;
        private long leaderLeaseMs = 15_000;
        private int leaderFailThreshold = 5;
        private long scheduleTickMs = 5_000;

        public long getHeartbeatIntervalMs() { return heartbeatIntervalMs; }
        public void setHeartbeatIntervalMs(long heartbeatIntervalMs) { this.heartbeatIntervalMs = heartbeatIntervalMs; }
        public long getLeaderLeaseMs() { return leaderLeaseMs; }
        public void setLeaderLeaseMs(long leaderLeaseMs) { this.leaderLeaseMs = leaderLeaseMs; }
        public int getLeaderFailThreshold() { return leaderFailThreshold; }
        public void setLeaderFailThreshold(int leaderFailThreshold) { this.leaderFailThreshold = leaderFailThreshold; }
        public long getScheduleTickMs() { return scheduleTickMs; }
        public void setScheduleTickMs(long scheduleTickMs) { this.scheduleTickMs = scheduleTickMs; }
    }

    public static class Instance {
        private long heartbeatIntervalMs = 30_000;
        private int offlineThreshold = 3;

        public long getHeartbeatIntervalMs() { return heartbeatIntervalMs; }
        public void setHeartbeatIntervalMs(long heartbeatIntervalMs) { this.heartbeatIntervalMs = heartbeatIntervalMs; }
        public int getOfflineThreshold() { return offlineThreshold; }
        public void setOfflineThreshold(int offlineThreshold) { this.offlineThreshold = offlineThreshold; }
    }

    public static class Executor {
        private int coreThreads = 5;
        private int maxThreads = 8;
        private int queueCapacity = 100;
        private int claimBatchSize = 10;

        public int getCoreThreads() { return coreThreads; }
        public void setCoreThreads(int coreThreads) { this.coreThreads = coreThreads; }
        public int getMaxThreads() { return maxThreads; }
        public void setMaxThreads(int maxThreads) { this.maxThreads = maxThreads; }
        public int getQueueCapacity() { return queueCapacity; }
        public void setQueueCapacity(int queueCapacity) { this.queueCapacity = queueCapacity; }
        public int getClaimBatchSize() { return claimBatchSize; }
        public void setClaimBatchSize(int claimBatchSize) { this.claimBatchSize = claimBatchSize; }
    }

    public static class Watchdog {
        private long checkIntervalMs = 60_000;

        public long getCheckIntervalMs() { return checkIntervalMs; }
        public void setCheckIntervalMs(long checkIntervalMs) { this.checkIntervalMs = checkIntervalMs; }
    }

    public static class Alarm {
        private String webhookUrl = "";
        private int repeatedFailThreshold = 3;
        private int queueBacklogThreshold = 50;

        public String getWebhookUrl() { return webhookUrl; }
        public void setWebhookUrl(String webhookUrl) { this.webhookUrl = webhookUrl; }
        public int getRepeatedFailThreshold() { return repeatedFailThreshold; }
        public void setRepeatedFailThreshold(int repeatedFailThreshold) { this.repeatedFailThreshold = repeatedFailThreshold; }
        public int getQueueBacklogThreshold() { return queueBacklogThreshold; }
        public void setQueueBacklogThreshold(int queueBacklogThreshold) { this.queueBacklogThreshold = queueBacklogThreshold; }
    }

    public static class ControlPlane {
        private boolean enabled = false;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }
}
