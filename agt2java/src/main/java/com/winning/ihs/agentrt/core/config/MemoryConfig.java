package com.winning.ihs.agentrt.core.config;

public class MemoryConfig {
    private boolean enabled = false;
    private EmbeddingConfig embedding = new EmbeddingConfig();
    private PreloadConfig preload = new PreloadConfig();
    private PinConfig pin = new PinConfig();
    private WriteConfig write = new WriteConfig();
    private JobsConfig jobs = new JobsConfig();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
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
        public int getOnlyStep() { return onlyStep; }
        public int getMaxEntries() { return maxEntries; }
        public int getMaxTokens() { return maxTokens; }
        public int getShortTermMaxEntries() { return shortTermMaxEntries; }
        public double getShortTermMaxTokenRatio() { return shortTermMaxTokenRatio; }
        public boolean isIncludeArchived() { return includeArchived; }
    }

    public static class PinConfig {
        private int identityMaxTokens = 300;
        private int optionalPreferenceMaxTokens = 150;
        public int getIdentityMaxTokens() { return identityMaxTokens; }
        public int getOptionalPreferenceMaxTokens() { return optionalPreferenceMaxTokens; }
    }

    public static class WriteConfig {
        private int maxContentLength = 300;
        private int portraitMaxContentLength = 3000;
        private double deduplicationThreshold = 0.95;
        public int getMaxContentLength() { return maxContentLength; }
        public int getPortraitMaxContentLength() { return portraitMaxContentLength; }
        public double getDeduplicationThreshold() { return deduplicationThreshold; }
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
        public String getSessionWindow() { return sessionWindow; }
        public int getMaxSessionsPerRun() { return maxSessionsPerRun; }
        public int getJournalCapPerSession() { return journalCapPerSession; }
        public int getJournalCapPerDay() { return journalCapPerDay; }
        public int getLessonCapPerSession() { return lessonCapPerSession; }
        public int getLessonCapPerDay() { return lessonCapPerDay; }
        public double getExtractionSimilarityThreshold() { return extractionSimilarityThreshold; }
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
        public int getMinShortTermEntries() { return minShortTermEntries; }
        public int getMinIntervalHours() { return minIntervalHours; }
        public int getActiveWriteProtectionDays() { return activeWriteProtectionDays; }
        public int getMinEntriesToConsolidate() { return minEntriesToConsolidate; }
        public double getRelevanceThreshold() { return relevanceThreshold; }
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
        public double getArchiveConfidenceThreshold() { return archiveConfidenceThreshold; }
        public int getArchiveMinAgeDays() { return archiveMinAgeDays; }
        public int getDeleteArchivedAgeDays() { return deleteArchivedAgeDays; }
        public double getDeduplicationThreshold() { return deduplicationThreshold; }
    }
}
