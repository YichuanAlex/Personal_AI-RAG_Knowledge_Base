package com.winning.ihs.agentrt.core.config;

public class MemoryConfig {
    private boolean enabled = false;
    private String defaultUserId = "usr_default";
    private EmbeddingConfig embedding = new EmbeddingConfig();
    private PreloadConfig preload = new PreloadConfig();
    private PinConfig pin = new PinConfig();
    private WriteConfig write = new WriteConfig();
    private JobsConfig jobs = new JobsConfig();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getDefaultUserId() { return defaultUserId; }
    public void setDefaultUserId(String defaultUserId) { this.defaultUserId = defaultUserId; }
    public EmbeddingConfig getEmbedding() { return embedding; }
    public PreloadConfig getPreload() { return preload; }
    public PinConfig getPin() { return pin; }
    public WriteConfig getWrite() { return write; }
    public JobsConfig getJobs() { return jobs; }

    public static class EmbeddingConfig {
        private boolean enabled = false;
        private String model = "bge-m3";
        private int dimension = 1024;
        private String endpoint = "http://localhost:8090/embedding";
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public int getDimension() { return dimension; }
        public void setDimension(int dimension) { this.dimension = dimension; }
        public String getEndpoint() { return endpoint; }
        public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
    }

    public static class PreloadConfig {
        private boolean enabled = true;
        private int onlyStep = 1;
        private int maxEntries = 10;
        private int maxTokens = 2000;
        private int shortTermMaxEntries = 2;
        private double shortTermMaxTokenRatio = 0.2;
        private boolean includeArchived = false;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getOnlyStep() { return onlyStep; }
        public void setOnlyStep(int onlyStep) { this.onlyStep = onlyStep; }
        public int getMaxEntries() { return maxEntries; }
        public void setMaxEntries(int maxEntries) { this.maxEntries = maxEntries; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
        public int getShortTermMaxEntries() { return shortTermMaxEntries; }
        public void setShortTermMaxEntries(int shortTermMaxEntries) { this.shortTermMaxEntries = shortTermMaxEntries; }
        public double getShortTermMaxTokenRatio() { return shortTermMaxTokenRatio; }
        public void setShortTermMaxTokenRatio(double shortTermMaxTokenRatio) { this.shortTermMaxTokenRatio = shortTermMaxTokenRatio; }
        public boolean isIncludeArchived() { return includeArchived; }
        public void setIncludeArchived(boolean includeArchived) { this.includeArchived = includeArchived; }
    }

    public static class PinConfig {
        private int identityMaxTokens = 300;
        private int optionalPreferenceMaxTokens = 150;
        public int getIdentityMaxTokens() { return identityMaxTokens; }
        public void setIdentityMaxTokens(int identityMaxTokens) { this.identityMaxTokens = identityMaxTokens; }
        public int getOptionalPreferenceMaxTokens() { return optionalPreferenceMaxTokens; }
        public void setOptionalPreferenceMaxTokens(int optionalPreferenceMaxTokens) { this.optionalPreferenceMaxTokens = optionalPreferenceMaxTokens; }
    }

    public static class WriteConfig {
        private int maxContentLength = 300;
        private int portraitMaxContentLength = 3000;
        private double deduplicationThreshold = 0.95;
        public int getMaxContentLength() { return maxContentLength; }
        public void setMaxContentLength(int maxContentLength) { this.maxContentLength = maxContentLength; }
        public int getPortraitMaxContentLength() { return portraitMaxContentLength; }
        public void setPortraitMaxContentLength(int portraitMaxContentLength) { this.portraitMaxContentLength = portraitMaxContentLength; }
        public double getDeduplicationThreshold() { return deduplicationThreshold; }
        public void setDeduplicationThreshold(double deduplicationThreshold) { this.deduplicationThreshold = deduplicationThreshold; }
    }

    public static class JobsConfig {
        private ExtractConfig extract = new ExtractConfig();
        private ConsolidateConfig consolidate = new ConsolidateConfig();
        private MaintainConfig maintain = new MaintainConfig();
        public ExtractConfig getExtract() { return extract; }
        public ConsolidateConfig getConsolidate() { return consolidate; }
        public MaintainConfig getMaintain() { return maintain; }
    }

    public static class ExtractConfig {
        private boolean enabled = true;
        private String interval = "5m";
        private String sessionWindow = "24h";
        private int maxSessionsPerRun = 20;
        private int journalCapPerSession = 2;
        private int journalCapPerDay = 5;
        private int lessonCapPerSession = 1;
        private int lessonCapPerDay = 3;
        private double extractionSimilarityThreshold = 0.9;
        /** 可配置的信号关键词列表，用于辅助信号检测。空列表表示只依赖 tool 调用信号。 */
        private java.util.List<String> signalWords = java.util.List.of();
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getInterval() { return interval; }
        public void setInterval(String interval) { this.interval = interval; }
        public String getSessionWindow() { return sessionWindow; }
        public void setSessionWindow(String sessionWindow) { this.sessionWindow = sessionWindow; }
        public int getMaxSessionsPerRun() { return maxSessionsPerRun; }
        public void setMaxSessionsPerRun(int maxSessionsPerRun) { this.maxSessionsPerRun = maxSessionsPerRun; }
        public int getJournalCapPerSession() { return journalCapPerSession; }
        public void setJournalCapPerSession(int journalCapPerSession) { this.journalCapPerSession = journalCapPerSession; }
        public int getJournalCapPerDay() { return journalCapPerDay; }
        public void setJournalCapPerDay(int journalCapPerDay) { this.journalCapPerDay = journalCapPerDay; }
        public int getLessonCapPerSession() { return lessonCapPerSession; }
        public void setLessonCapPerSession(int lessonCapPerSession) { this.lessonCapPerSession = lessonCapPerSession; }
        public int getLessonCapPerDay() { return lessonCapPerDay; }
        public void setLessonCapPerDay(int lessonCapPerDay) { this.lessonCapPerDay = lessonCapPerDay; }
        public double getExtractionSimilarityThreshold() { return extractionSimilarityThreshold; }
        public void setExtractionSimilarityThreshold(double extractionSimilarityThreshold) { this.extractionSimilarityThreshold = extractionSimilarityThreshold; }
        public java.util.List<String> getSignalWords() { return signalWords; }
        public void setSignalWords(java.util.List<String> signalWords) { this.signalWords = signalWords != null ? signalWords : java.util.List.of(); }
    }

    public static class ConsolidateConfig {
        private boolean enabled = true;
        private String cron = "0 3 2 * * *";
        private int minShortTermEntries = 10;
        private int minIntervalHours = 12;
        private int activeWriteProtectionDays = 7;
        private int minEntriesToConsolidate = 3;
        private double relevanceThreshold = 0.5;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getCron() { return cron; }
        public void setCron(String cron) { this.cron = cron; }
        public int getMinShortTermEntries() { return minShortTermEntries; }
        public void setMinShortTermEntries(int minShortTermEntries) { this.minShortTermEntries = minShortTermEntries; }
        public int getMinIntervalHours() { return minIntervalHours; }
        public void setMinIntervalHours(int minIntervalHours) { this.minIntervalHours = minIntervalHours; }
        public int getActiveWriteProtectionDays() { return activeWriteProtectionDays; }
        public void setActiveWriteProtectionDays(int activeWriteProtectionDays) { this.activeWriteProtectionDays = activeWriteProtectionDays; }
        public int getMinEntriesToConsolidate() { return minEntriesToConsolidate; }
        public void setMinEntriesToConsolidate(int minEntriesToConsolidate) { this.minEntriesToConsolidate = minEntriesToConsolidate; }
        public double getRelevanceThreshold() { return relevanceThreshold; }
        public void setRelevanceThreshold(double relevanceThreshold) { this.relevanceThreshold = relevanceThreshold; }
    }

    public static class MaintainConfig {
        private boolean enabled = true;
        private String cron = "0 30 2 * * *";
        private double archiveConfidenceThreshold = 0.2;
        private int archiveMinAgeDays = 90;
        private int deleteArchivedAgeDays = 180;
        private double deduplicationThreshold = 0.95;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getCron() { return cron; }
        public void setCron(String cron) { this.cron = cron; }
        public double getArchiveConfidenceThreshold() { return archiveConfidenceThreshold; }
        public void setArchiveConfidenceThreshold(double archiveConfidenceThreshold) { this.archiveConfidenceThreshold = archiveConfidenceThreshold; }
        public int getArchiveMinAgeDays() { return archiveMinAgeDays; }
        public void setArchiveMinAgeDays(int archiveMinAgeDays) { this.archiveMinAgeDays = archiveMinAgeDays; }
        public int getDeleteArchivedAgeDays() { return deleteArchivedAgeDays; }
        public void setDeleteArchivedAgeDays(int deleteArchivedAgeDays) { this.deleteArchivedAgeDays = deleteArchivedAgeDays; }
        public double getDeduplicationThreshold() { return deduplicationThreshold; }
        public void setDeduplicationThreshold(double deduplicationThreshold) { this.deduplicationThreshold = deduplicationThreshold; }
    }
}
