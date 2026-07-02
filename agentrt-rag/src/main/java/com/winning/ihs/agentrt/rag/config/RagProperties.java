package com.winning.ihs.agentrt.rag.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RAG / Knowledge 模块配置 —— 挂在 agentrt.rag.* 下。
 * 对齐记忆设计 §10/§12。
 */
@ConfigurationProperties(prefix = "agentrt.rag")
public class RagProperties {

    /** 总开关（对齐记忆设计 §12 knowledge.ragEnabled）。 */
    private boolean enabled = true;

    /** 默认检索模式。 */
    private String defaultMode = "hybrid";

    /** 默认 Top-K。 */
    private int topK = 8;

    /** 相关度阈值，低于此不返回。 */
    private double minScore = 0.5;

    /** embedding 配置。 */
    private Embedding embedding = new Embedding();

    /** 向量存储配置。 */
    private Store store = new Store();

    /** 检索配置（对齐记忆设计 §10）。 */
    private Search search = new Search();

    /** 切分配置。 */
    private Chunk chunk = new Chunk();

    /** 重排配置。 */
    private Rerank rerank = new Rerank();

    /** OCR 配置（扫描件/图片文档解析）。 */
    private Ocr ocr = new Ocr();

    // ===== 内嵌配置类 =====

    public static class Embedding {
        /** provider 选择: bge | openai | ollama。 */
        private String provider = "bge";
        private String model = "bge-m3";
        private int dimension = 1024;
        private String baseUrl = "https://api.siliconflow.cn/v1";
        private String apiKey = "";
        private int batchSize = 32;

        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public int getDimension() { return dimension; }
        public void setDimension(int dimension) { this.dimension = dimension; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public int getBatchSize() { return batchSize; }
        public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
    }

    public static class Store {
        /** vector store provider: pgvector | qdrant(远期)。 */
        private String provider = "pgvector";
        /** 数据库 schema。 */
        private String schema = "agentrt";

        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getSchema() { return schema; }
        public void setSchema(String schema) { this.schema = schema; }
    }

    public static class Search {
        /** 向量路权重（对齐记忆设计 §10）。 */
        private double vectorWeight = 0.7;
        /** BM25 路权重。 */
        private double bm25Weight = 0.3;
        /** 融合模式：rrf | union | weighted。 */
        private String mergeMode = "rrf";
        /** 降级模式：bm25_only。 */
        private String fallbackMode = "bm25_only";
        /** small-to-big 父块扩展。 */
        private SmallToBig smallToBig = new SmallToBig();
        /** query 改写/扩展。 */
        private QueryTransform queryTransform = new QueryTransform();

        public double getVectorWeight() { return vectorWeight; }
        public void setVectorWeight(double vectorWeight) { this.vectorWeight = vectorWeight; }
        public double getBm25Weight() { return bm25Weight; }
        public void setBm25Weight(double bm25Weight) { this.bm25Weight = bm25Weight; }
        public String getMergeMode() { return mergeMode; }
        public void setMergeMode(String mergeMode) { this.mergeMode = mergeMode; }
        public String getFallbackMode() { return fallbackMode; }
        public void setFallbackMode(String fallbackMode) { this.fallbackMode = fallbackMode; }
        public SmallToBig getSmallToBig() { return smallToBig; }
        public void setSmallToBig(SmallToBig smallToBig) { this.smallToBig = smallToBig; }
        public QueryTransform getQueryTransform() { return queryTransform; }
        public void setQueryTransform(QueryTransform queryTransform) { this.queryTransform = queryTransform; }
    }

    public static class SmallToBig {
        /** 是否启用 small-to-big 父块扩展。JDBC 直连模式下暂不支持，默认关闭，计划 Phase 2 恢复。 */
        private boolean enabled = false;
        /** 命中块前后各取多少相邻块（Phase 2 恢复时生效）。 */
        private int adjacentCount = 2;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getAdjacentCount() { return adjacentCount; }
        public void setAdjacentCount(int adjacentCount) { this.adjacentCount = adjacentCount; }
    }

    public static class QueryTransform {
        /** 是否启用 query 改写（多轮补全/扩展）。 */
        private boolean enabled = false;
        /** 最多额外生成的关键词数。 */
        private int maxExpandedKeywords = 3;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getMaxExpandedKeywords() { return maxExpandedKeywords; }
        public void setMaxExpandedKeywords(int maxExpandedKeywords) { this.maxExpandedKeywords = maxExpandedKeywords; }
    }

    public static class Chunk {
        private int sizeTokens = 500;
        private int overlapTokens = 80;
        private Contextual contextual = new Contextual();

        public int getSizeTokens() { return sizeTokens; }
        public void setSizeTokens(int sizeTokens) { this.sizeTokens = sizeTokens; }
        public int getOverlapTokens() { return overlapTokens; }
        public void setOverlapTokens(int overlapTokens) { this.overlapTokens = overlapTokens; }
        public Contextual getContextual() { return contextual; }
        public void setContextual(Contextual contextual) { this.contextual = contextual; }
    }

    public static class Contextual {
        /** 是否启用 contextual chunking。 */
        private boolean enabled = true;
        /** 上下文前缀最大 token 数。 */
        private int maxPrefixTokens = 80;
        /** LLM 生成上下文前缀的 prompt 模板（{title} / {chunk} 占位）。 */
        private String promptTemplate = "";

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getMaxPrefixTokens() { return maxPrefixTokens; }
        public void setMaxPrefixTokens(int maxPrefixTokens) { this.maxPrefixTokens = maxPrefixTokens; }
        public String getPromptTemplate() { return promptTemplate; }
        public void setPromptTemplate(String promptTemplate) { this.promptTemplate = promptTemplate; }
    }

    public static class Rerank {
        private boolean enabled = false;
        private String provider = "bge-reranker";
        private String baseUrl = "https://api.siliconflow.cn";
        private String apiKey = "";
        private int topN = 5;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public int getTopN() { return topN; }
        public void setTopN(int topN) { this.topN = topN; }
    }

    /** OCR 配置 —— 扫描件/图片文档解析。默认禁用，按需启用。 */
    public static class Ocr {
        /** provider: baidu(百度智能云) | local(本地Docker) | disabled。 */
        private String provider = "disabled";
        /** 百度智能云 API Key。 */
        private String apiKey = "";
        /** 百度智能云 Secret Key。 */
        private String secretKey = "";
        /** 百度智能云 endpoint（可留空用默认）。 */
        private String endpoint = "";
        /** 轮询间隔（秒）。 */
        private int pollIntervalSeconds = 5;
        /** 最大等待时间（秒），超时后标记 partial。 */
        private int maxWaitSeconds = 120;

        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getSecretKey() { return secretKey; }
        public void setSecretKey(String secretKey) { this.secretKey = secretKey; }
        public String getEndpoint() { return endpoint; }
        public void setEndpoint(String endpoint) { this.endpoint = endpoint; }
        public int getPollIntervalSeconds() { return pollIntervalSeconds; }
        public void setPollIntervalSeconds(int pollIntervalSeconds) { this.pollIntervalSeconds = pollIntervalSeconds; }
        public int getMaxWaitSeconds() { return maxWaitSeconds; }
        public void setMaxWaitSeconds(int maxWaitSeconds) { this.maxWaitSeconds = maxWaitSeconds; }
    }

    // ===== 顶层 getter/setter =====

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getDefaultMode() { return defaultMode; }
    public void setDefaultMode(String defaultMode) { this.defaultMode = defaultMode; }
    public int getTopK() { return topK; }
    public void setTopK(int topK) { this.topK = topK; }
    public double getMinScore() { return minScore; }
    public void setMinScore(double minScore) { this.minScore = minScore; }
    public Embedding getEmbedding() { return embedding; }
    public void setEmbedding(Embedding embedding) { this.embedding = embedding; }
    public Store getStore() { return store; }
    public void setStore(Store store) { this.store = store; }
    public Search getSearch() { return search; }
    public void setSearch(Search search) { this.search = search; }
    public Chunk getChunk() { return chunk; }
    public void setChunk(Chunk chunk) { this.chunk = chunk; }
    public Rerank getRerank() { return rerank; }
    public void setRerank(Rerank rerank) { this.rerank = rerank; }
    public Ocr getOcr() { return ocr; }
    public void setOcr(Ocr ocr) { this.ocr = ocr; }
}
