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

    /** 候选深度等运行期检索参数（agentrt.rag.retrieval.*）。 */
    private Retrieval retrieval = new Retrieval();

    /** 切分配置。 */
    private Chunk chunk = new Chunk();

    /** 重排配置。 */
    private Rerank rerank = new Rerank();

    /** OCR 配置（扫描件/图片文档解析）。 */
    private Ocr ocr = new Ocr();

    /** Docling 外部解析器配置。 */
    private Docling docling = new Docling();

    /** MinerU 外部解析器配置。 */
    private MinerU minerU = new MinerU();

    /** OpenDataLoader 本地 CLI 解析器配置。 */
    private OpenDataLoader openDataLoader = new OpenDataLoader();

    /** PaddleOCR-VL 本地 llama-server 解析器配置。 */
    private PaddleOcrVl paddleOcrVl = new PaddleOcrVl();

    /** 质量门禁配置。 */
    private Quality quality = new Quality();

    /** 视觉交叉质检配置。 */
    private Vision vision = new Vision();

    /** 产物落盘配置。 */
    private Artifact artifact = new Artifact();

    /** 查询理解（QueryPlanner）配置。 */
    private QueryPlannerConfig queryPlanner = new QueryPlannerConfig();

    /** 多样性池化（DiversityPooler）配置。 */
    private DiversityConfig diversity = new DiversityConfig();

    /** 证据选择（EvidenceSelector）配置。 */
    private EvidenceConfig evidence = new EvidenceConfig();

    /** 带引用回答（GroundedAnswerService）配置。 */
    private GroundedAnswerConfig groundedAnswer = new GroundedAnswerConfig();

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
        /** vector store provider: pgvector | sqlite。 */
        private String provider = "pgvector";
        /** 数据库 schema。 */
        private String schema = "agentrt";
        /** sqlite provider 单文件库路径（默认 ${user.dir}/.run/data/rag.db）。 */
        private String sqlitePath = "${user.dir}/.run/data/rag.db";

        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getSchema() { return schema; }
        public void setSchema(String schema) { this.schema = schema; }
        public String getSqlitePath() { return sqlitePath; }
        public void setSqlitePath(String sqlitePath) { this.sqlitePath = sqlitePath; }
    }

    public static class Search {
        /** @deprecated 用 rrf.denseWeight。历史死配置，未进入 RRF。 */
        @Deprecated
        private double vectorWeight = 0.7;
        /** @deprecated 用 rrf.lexicalWeight。历史死配置，未进入 RRF。 */
        @Deprecated
        private double bm25Weight = 0.3;
        /** 融合模式：rrf | union | weighted。 */
        private String mergeMode = "rrf";
        /** 降级模式：lexical_only（旧值 bm25_only 仍兼容）。 */
        private String fallbackMode = "lexical_only";
        /** RRF 融合配置（denseWeight/lexicalWeight/k），真实进入融合。 */
        private Rrf rrf = new Rrf();
        /** small-to-big 父块扩展。 */
        private SmallToBig smallToBig = new SmallToBig();
        /** query 改写/扩展。 */
        private QueryTransform queryTransform = new QueryTransform();

        @Deprecated public double getVectorWeight() { return vectorWeight; }
        @Deprecated public void setVectorWeight(double vectorWeight) { this.vectorWeight = vectorWeight; }
        @Deprecated public double getBm25Weight() { return bm25Weight; }
        @Deprecated public void setBm25Weight(double bm25Weight) { this.bm25Weight = bm25Weight; }
        public String getMergeMode() { return mergeMode; }
        public void setMergeMode(String mergeMode) { this.mergeMode = mergeMode; }
        public String getFallbackMode() { return fallbackMode; }
        public void setFallbackMode(String fallbackMode) { this.fallbackMode = fallbackMode; }
        public Rrf getRrf() { return rrf; }
        public void setRrf(Rrf rrf) { this.rrf = rrf; }
        public SmallToBig getSmallToBig() { return smallToBig; }
        public void setSmallToBig(SmallToBig smallToBig) { this.smallToBig = smallToBig; }
        public QueryTransform getQueryTransform() { return queryTransform; }
        public void setQueryTransform(QueryTransform queryTransform) { this.queryTransform = queryTransform; }
    }

    /** RRF 融合权重与常数（agentrt.rag.search.rrf.*）。真实进入 rrfFuse。 */
    public static class Rrf {
        /** dense（向量）路权重。 */
        private double denseWeight = 0.7;
        /** lexical（PG_FTS）路权重。 */
        private double lexicalWeight = 0.3;
        /** RRF 常数 k。 */
        private double k = 60.0;

        public double getDenseWeight() { return denseWeight; }
        public void setDenseWeight(double denseWeight) { this.denseWeight = denseWeight; }
        public double getLexicalWeight() { return lexicalWeight; }
        public void setLexicalWeight(double lexicalWeight) { this.lexicalWeight = lexicalWeight; }
        public double getK() { return k; }
        public void setK(double k) { this.k = k; }
    }

    /** 运行期检索参数（agentrt.rag.retrieval.*）。 */
    public static class Retrieval {
        /** 每路候选深度。<=0 时回退 topK*3。 */
        private int candidateDepth = 0;

        public int getCandidateDepth() { return candidateDepth; }
        public void setCandidateDepth(int candidateDepth) { this.candidateDepth = candidateDepth; }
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
        private boolean hierarchicalEnabled = true;
        private int maxTokensHardLimit = 800;
        private double forcedSplitOverlapRatio = 0.12;
        private boolean repeatTableHeader = true;
        private boolean keepHeaderFooterBlocks = true;

        public int getSizeTokens() { return sizeTokens; }
        public void setSizeTokens(int sizeTokens) { this.sizeTokens = sizeTokens; }
        public int getOverlapTokens() { return overlapTokens; }
        public void setOverlapTokens(int overlapTokens) { this.overlapTokens = overlapTokens; }
        public Contextual getContextual() { return contextual; }
        public void setContextual(Contextual contextual) { this.contextual = contextual; }
        public boolean isHierarchicalEnabled() { return hierarchicalEnabled; }
        public void setHierarchicalEnabled(boolean v) { this.hierarchicalEnabled = v; }
        public int getMaxTokensHardLimit() { return maxTokensHardLimit; }
        public void setMaxTokensHardLimit(int v) { this.maxTokensHardLimit = v; }
        public double getForcedSplitOverlapRatio() { return forcedSplitOverlapRatio; }
        public void setForcedSplitOverlapRatio(double v) { this.forcedSplitOverlapRatio = v; }
        public boolean isRepeatTableHeader() { return repeatTableHeader; }
        public void setRepeatTableHeader(boolean v) { this.repeatTableHeader = v; }
        public boolean isKeepHeaderFooterBlocks() { return keepHeaderFooterBlocks; }
        public void setKeepHeaderFooterBlocks(boolean v) { this.keepHeaderFooterBlocks = v; }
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

    public static class Quality {
        /** 是否启用质量门禁。 */
        private boolean enabled = true;
        /** 质检模式: off(关闭) | observe(观察不阻断) | enforce(阻断不合格入库)。 */
        private String mode = "enforce";
        /** 质检采样率 0.0~1.0，1.0 表示全量。 */
        private double sampleRate = 1.0;
        /** 接受块比例阈值，低于此不入库。 */
        private double acceptedBlockRatioThreshold = 0.5;
        /** 质量分数阈值，低于此不入库。 */
        private double qualityScoreThreshold = 0.6;
        /** 乱码比例阈值，高于此拒绝块。 */
        private double garbledRatioThreshold = 0.3;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getMode() { return mode; }
        public void setMode(String mode) { this.mode = mode; }
        public double getSampleRate() { return sampleRate; }
        public void setSampleRate(double sampleRate) { this.sampleRate = sampleRate; }
        public double getAcceptedBlockRatioThreshold() { return acceptedBlockRatioThreshold; }
        public void setAcceptedBlockRatioThreshold(double acceptedBlockRatioThreshold) { this.acceptedBlockRatioThreshold = acceptedBlockRatioThreshold; }
        public double getQualityScoreThreshold() { return qualityScoreThreshold; }
        public void setQualityScoreThreshold(double qualityScoreThreshold) { this.qualityScoreThreshold = qualityScoreThreshold; }
        public double getGarbledRatioThreshold() { return garbledRatioThreshold; }
        public void setGarbledRatioThreshold(double garbledRatioThreshold) { this.garbledRatioThreshold = garbledRatioThreshold; }
    }

    public static class Docling {
        /** Python venv 路径，如 /path/to/venv/bin/python。 */
        private String pythonPath = "";
        /** 超时时间（秒）。 */
        private int timeoutSeconds = 300;
        /** 是否启用。默认为 true——若 Python/docling 环境不可用则自动降级。 */
        private boolean enabled = true;

        public String getPythonPath() { return pythonPath; }
        public void setPythonPath(String pythonPath) { this.pythonPath = pythonPath; }
        public int getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    public static class Vision {
        /** 是否启用视觉交叉质检。 */
        private boolean enabled = false;
        /** 视觉模型 provider: doubao | qwen | openai */
        private String provider = "doubao";
        /** API 地址（OpenAI 兼容格式）。 */
        private String baseUrl = "https://ark.cn-beijing.volces.com/api/v3";
        /** API Key。 */
        private String apiKey = "";
        /** 模型名称。 */
        private String model = "doubao-vision-pro-32k";
        /** 最多检查页面数。 */
        private int maxPages = 3;
        /** 最低接受分数。 */
        private double minScore = 0.6;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public int getMaxPages() { return maxPages; }
        public void setMaxPages(int maxPages) { this.maxPages = maxPages; }
        public double getMinScore() { return minScore; }
        public void setMinScore(double minScore) { this.minScore = minScore; }
    }

    public static class MinerU {
        /** API 地址，如 http://localhost:8000。 */
        private String apiUrl = "http://localhost:8000";
        /** 超时时间（秒）。 */
        private int timeoutSeconds = 600;
        /** 是否启用。 */
        private boolean enabled = false;

        public String getApiUrl() { return apiUrl; }
        public void setApiUrl(String apiUrl) { this.apiUrl = apiUrl; }
        public int getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    public static class Artifact {
        private boolean enabled = true;
        private String dir = ".run/data/rag-parse";

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getDir() { return dir; }
        public void setDir(String dir) { this.dir = dir; }
    }

    public static class OpenDataLoader {
        /** opendataloader-pdf-cli.jar 路径。默认 tools/opendataloader-pdf-cli.jar。 */
        private String jarPath = "agentrt-rag/tools/opendataloader-pdf-cli.jar";
        /** 是否启用。默认 true——若 jar 不可用则自动降级。 */
        private boolean enabled = true;

        public String getJarPath() { return jarPath; }
        public void setJarPath(String jarPath) { this.jarPath = jarPath; }
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }

    public static class PaddleOcrVl {
        /** Python paddleocr pipeline 服务端点（做 layout+图裁切+编排）。 */
        private String pipelineUrl = "http://127.0.0.1:8128";
        /** 解析请求超时（秒）。整份文档串行 OCR，大文档较慢，默认 1800(30分钟)。 */
        private int timeoutSeconds = 1800;
        /** 最多解析页数（防止超大 PDF 拖垮）。默认 200。 */
        private int maxPages = 200;
        /** 是否启用。默认 false，显式打开。 */
        private boolean enabled = false;
        /** 裁切图根目录绝对路径（对应 Python pipeline OCR_OUTPUT_DIR）。空串时回退相对路径。 */
        private String imageBaseDir = "";

        public String getPipelineUrl() { return pipelineUrl; }
        public void setPipelineUrl(String pipelineUrl) { this.pipelineUrl = pipelineUrl; }
        public int getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
        public int getMaxPages() { return maxPages; }
        public void setMaxPages(int maxPages) { this.maxPages = maxPages; }
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getImageBaseDir() { return imageBaseDir; }
        public void setImageBaseDir(String imageBaseDir) { this.imageBaseDir = imageBaseDir; }
    }

    public static class QueryPlannerConfig {
        private boolean enabled = true;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
    }
    public static class DiversityConfig {
        private boolean enabled = false;
        private int maxPerParent = 3;
        private int maxPerDoc = 5;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getMaxPerParent() { return maxPerParent; }
        public void setMaxPerParent(int v) { this.maxPerParent = v; }
        public int getMaxPerDoc() { return maxPerDoc; }
        public void setMaxPerDoc(int v) { this.maxPerDoc = v; }
    }
    public static class EvidenceConfig {
        private boolean enabled = false;
        private int maxSentences = 3;
        private double minRelevance = 0.3;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public int getMaxSentences() { return maxSentences; }
        public void setMaxSentences(int v) { this.maxSentences = v; }
        public double getMinRelevance() { return minRelevance; }
        public void setMinRelevance(double v) { this.minRelevance = v; }
    }
    public static class GroundedAnswerConfig {
        private boolean enabled = false;
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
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
    public Retrieval getRetrieval() { return retrieval; }
    public void setRetrieval(Retrieval retrieval) { this.retrieval = retrieval; }
    public Chunk getChunk() { return chunk; }
    public void setChunk(Chunk chunk) { this.chunk = chunk; }
    public Rerank getRerank() { return rerank; }
    public void setRerank(Rerank rerank) { this.rerank = rerank; }
    public Ocr getOcr() { return ocr; }
    public void setOcr(Ocr ocr) { this.ocr = ocr; }
    public Docling getDocling() { return docling; }
    public void setDocling(Docling docling) { this.docling = docling; }
    public MinerU getMinerU() { return minerU; }
    public void setMinerU(MinerU minerU) { this.minerU = minerU; }
    public OpenDataLoader getOpenDataLoader() { return openDataLoader; }
    public void setOpenDataLoader(OpenDataLoader o) { this.openDataLoader = o; }
    public PaddleOcrVl getPaddleOcrVl() { return paddleOcrVl; }
    public void setPaddleOcrVl(PaddleOcrVl paddleOcrVl) { this.paddleOcrVl = paddleOcrVl; }
    public Quality getQuality() { return quality; }
    public void setQuality(Quality quality) { this.quality = quality; }
    public Vision getVision() { return vision; }
    public void setVision(Vision vision) { this.vision = vision; }
    public Artifact getArtifact() { return artifact; }
    public void setArtifact(Artifact artifact) { this.artifact = artifact; }
    public QueryPlannerConfig getQueryPlanner() { return queryPlanner; }
    public void setQueryPlanner(QueryPlannerConfig q) { this.queryPlanner = q; }
    public DiversityConfig getDiversity() { return diversity; }
    public void setDiversity(DiversityConfig d) { this.diversity = d; }
    public EvidenceConfig getEvidence() { return evidence; }
    public void setEvidence(EvidenceConfig e) { this.evidence = e; }
    public GroundedAnswerConfig getGroundedAnswer() { return groundedAnswer; }
    public void setGroundedAnswer(GroundedAnswerConfig g) { this.groundedAnswer = g; }
}
