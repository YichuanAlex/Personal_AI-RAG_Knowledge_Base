package com.winning.ihs.agentrt.core.config;

/**
    * 记忆配置 — 控制长期记忆的启用、嵌入、预加载、重排序和调度
 */
public class MemoryConfig {
    private boolean enabled = true; // 是否启用长期记忆（与 TS memory.enabled !== false 一致；YAML 可显式 false）
    private EmbeddingConfig embedding = new EmbeddingConfig(); // 嵌入向量配置
    private PreloadConfig preload = new PreloadConfig(); // 预加载配置
    private RerankConfig rerank = new RerankConfig(); // 重排序配置
    private ScheduleConfig schedule = new ScheduleConfig(); // 调度配置

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public EmbeddingConfig getEmbedding() { return embedding; }
    public PreloadConfig getPreload() { return preload; }
    public RerankConfig getRerank() { return rerank; }
    public ScheduleConfig getSchedule() { return schedule; }

    /** 嵌入向量配置 — 控制记忆检索时向量嵌入的模型与参数 */
    public static class EmbeddingConfig {
        private boolean enabled = true; // 是否启用嵌入向量检索
        private String provider; // 嵌入模型提供商
        private String model; // 嵌入模型名称
        private int dimensions = 0; // 嵌入向量维度（0 表示自动）
        private double weight = 0.7; // 嵌入向量在检索中的权重
        private String citations = "auto"; // 引用标注模式
        private int readTimeoutSeconds = 120; // Embedding API 读超时（秒）

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public int getDimensions() { return dimensions; }
        public void setDimensions(int dimensions) { this.dimensions = dimensions; }
        public double getWeight() { return weight; }
        public void setWeight(double weight) { this.weight = weight; }
        public String getCitations() { return citations; }
        public void setCitations(String citations) { this.citations = citations; }
        public int getReadTimeoutSeconds() { return readTimeoutSeconds; }
        public void setReadTimeoutSeconds(int readTimeoutSeconds) { this.readTimeoutSeconds = readTimeoutSeconds; }
    }

    /** 预加载配置 — 控制会话开始时预加载相关记忆条目 */
    public static class PreloadConfig {
        private boolean enabled = true; // 是否启用预加载
        private int maxTokens = 2000; // 预加载内容最大 token 数
        private int maxEntries = 10; // 预加载条目最大数量
        private boolean includeGlobal = true; // 检索时合并 global 层（''/global）

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }
        public int getMaxEntries() { return maxEntries; }
        public void setMaxEntries(int maxEntries) { this.maxEntries = maxEntries; }
        public boolean isIncludeGlobal() { return includeGlobal; }
        public void setIncludeGlobal(boolean includeGlobal) { this.includeGlobal = includeGlobal; }
    }

    /** 重排序配置 — 控制记忆检索结果的重排序（二次精排） */
    public static class RerankConfig {
        private boolean enabled = false; // 是否启用重排序
        private String provider; // 重排序模型提供商
        private String model; // 重排序模型名称

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
    }

    /** 调度配置 — 控制日常和长期记忆索引的定时构建 */
    public static class ScheduleConfig {
        private DailyConfig daily = new DailyConfig(); // 日常记忆调度配置
        private LongTermConfig longTerm = new LongTermConfig(); // 长期记忆调度配置

        public DailyConfig getDaily() { return daily; }
        public LongTermConfig getLongTerm() { return longTerm; }
    }

    /** 日常记忆调度配置 — 控制近 24 小时会话记忆的定时索引构建 */
    public static class DailyConfig {
        private boolean enabled = true; // 是否启用日常记忆调度
        private int intervalMinutes = 5; // 调度间隔（分钟）
        private int lookbackHours = 24; // 回溯时间窗口（小时）
        private int maxSessionsPerRun = 50; // 每次调度最多处理的会话数
        private int maxMessageSnippets = 3; // 用户要点条数上限
        private int maxSnippetChars = 200; // 单条要点字符上限
        private int maxContentChars = 4000; // content 硬上限
        private int maxDescriptionChars = 150; // description 上限
        private int extractorPreviewChars = 300; // Extractor 引用预览长度
        private boolean skipIfUnchanged = true; // 消息指纹未变则跳过写入

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getIntervalMinutes() { return intervalMinutes; }
        public void setIntervalMinutes(int intervalMinutes) { this.intervalMinutes = intervalMinutes; }
        public int getLookbackHours() { return lookbackHours; }
        public void setLookbackHours(int lookbackHours) { this.lookbackHours = lookbackHours; }
        public int getMaxSessionsPerRun() { return maxSessionsPerRun; }
        public void setMaxSessionsPerRun(int maxSessionsPerRun) { this.maxSessionsPerRun = maxSessionsPerRun; }
        public int getMaxMessageSnippets() { return maxMessageSnippets; }
        public void setMaxMessageSnippets(int maxMessageSnippets) { this.maxMessageSnippets = maxMessageSnippets; }
        public int getMaxSnippetChars() { return maxSnippetChars; }
        public void setMaxSnippetChars(int maxSnippetChars) { this.maxSnippetChars = maxSnippetChars; }
        public int getMaxContentChars() { return maxContentChars; }
        public void setMaxContentChars(int maxContentChars) { this.maxContentChars = maxContentChars; }
        public int getMaxDescriptionChars() { return maxDescriptionChars; }
        public void setMaxDescriptionChars(int maxDescriptionChars) { this.maxDescriptionChars = maxDescriptionChars; }
        public int getExtractorPreviewChars() { return extractorPreviewChars; }
        public void setExtractorPreviewChars(int extractorPreviewChars) { this.extractorPreviewChars = extractorPreviewChars; }
        public boolean isSkipIfUnchanged() { return skipIfUnchanged; }
        public void setSkipIfUnchanged(boolean skipIfUnchanged) { this.skipIfUnchanged = skipIfUnchanged; }
    }

    /** 长期记忆调度配置 — 控制近一周（168 小时）会话记忆的定时索引构建 */
    public static class LongTermConfig {
        private boolean enabled = true; // 是否启用长期记忆调度
        private int intervalMinutes = 10; // 调度间隔（分钟）
        private int lookbackHours = 168; // 回溯时间窗口（小时，默认一周）
        private int maxSessionsPerRun = 20; // 每次调度最多处理的会话数

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getIntervalMinutes() { return intervalMinutes; }
        public void setIntervalMinutes(int intervalMinutes) { this.intervalMinutes = intervalMinutes; }
        public int getLookbackHours() { return lookbackHours; }
        public void setLookbackHours(int lookbackHours) { this.lookbackHours = lookbackHours; }
        public int getMaxSessionsPerRun() { return maxSessionsPerRun; }
        public void setMaxSessionsPerRun(int maxSessionsPerRun) { this.maxSessionsPerRun = maxSessionsPerRun; }
    }
}