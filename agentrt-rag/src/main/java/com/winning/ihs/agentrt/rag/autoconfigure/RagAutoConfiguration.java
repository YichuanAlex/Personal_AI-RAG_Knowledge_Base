package com.winning.ihs.agentrt.rag.autoconfigure;

import com.winning.ihs.agentrt.rag.api.RagService;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.*;
import com.winning.ihs.agentrt.rag.retrieve.*;
import com.winning.ihs.agentrt.rag.spi.*;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
import com.winning.ihs.agentrt.rag.store.SqliteVectorStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.List;

@AutoConfiguration
@ConditionalOnProperty(prefix = "agentrt.rag", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(RagProperties.class)
public class RagAutoConfiguration {
    private static final Logger log = LoggerFactory.getLogger(RagAutoConfiguration.class);

    @Bean @ConditionalOnMissingBean
    RagService ragService(IngestionPipeline ip, RetrievalPipeline rp,
                          RagEmbedder e, RagVectorStore vs, RagLexicalRetriever l, RagReranker rr,
                          RagProperties p) {
        DefaultRagService svc = new DefaultRagService(ip, rp, e, vs, l, rr, p);
        RagService.Holder.INSTANCE = svc;
        log.info("RagService initialized: embed={}", p.getEmbedding().getProvider());
        return svc;
    }

    @Bean @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "agentrt.rag.chunk", name = "hierarchical-enabled", havingValue = "false")
    RagChunker fixedSizeChunker() { return new FixedSizeChunker(); }

    @Bean
    @ConditionalOnProperty(prefix = "agentrt.rag.chunk", name = "hierarchical-enabled", havingValue = "true", matchIfMissing = true)
    RagChunker hierarchicalChunker() { return new HierarchicalChunker(); }

    @Bean @ConditionalOnMissingBean
    RagReranker reranker(RagProperties p) { return p.getRerank().isEnabled() ? new BgeReranker(p) : new NoopReranker(); }

    @Bean @ConditionalOnProperty(prefix = "agentrt.rag.store", name = "provider", havingValue = "pgvector", matchIfMissing = true)
    RagVectorStore store(RagProperties p,
            @org.springframework.beans.factory.annotation.Autowired(required = false)
            @org.springframework.beans.factory.annotation.Qualifier("agentrtDataSource") javax.sql.DataSource agentrtDs,
            @org.springframework.beans.factory.annotation.Value("${agentrt.datasource.url:}") String url,
            @org.springframework.beans.factory.annotation.Value("${agentrt.datasource.username:}") String user,
            @org.springframework.beans.factory.annotation.Value("${agentrt.datasource.password:}") String pass) {
        javax.sql.DataSource ds = agentrtDs;
        if (ds == null) {
            log.info("RAG store: pgvector (self-contained HikariCP — agentrtDataSource not available)");
            var hds = new com.zaxxer.hikari.HikariDataSource();
            hds.setDriverClassName("org.postgresql.Driver");
            hds.setJdbcUrl(url); hds.setUsername(user); hds.setPassword(pass);
            hds.setPoolName("rag-pool"); hds.setMinimumIdle(1); hds.setMaximumPoolSize(3);
            ds = hds;
        } else {
            log.info("RAG store: pgvector (Spring-managed agentrtDataSource)");
        }
        return new PgVectorStore(p, ds);
    }

    @Bean
    @ConditionalOnProperty(prefix = "agentrt.rag.store", name = "provider", havingValue = "pgvector", matchIfMissing = true)
    RagLexicalRetriever lexical(RagVectorStore vs) { return new PgLexicalRetriever((PgVectorStore) vs); }

    @Bean
    @ConditionalOnProperty(prefix = "agentrt.rag.store", name = "provider", havingValue = "sqlite")
    SqliteVectorStore sqliteVectorStore(RagProperties p) {
        log.info("RAG store: sqlite (brute-force cosine, single-file db)");
        return new SqliteVectorStore(p);
    }

    @Bean
    @ConditionalOnProperty(prefix = "agentrt.rag.store", name = "provider", havingValue = "sqlite")
    RagLexicalRetriever sqliteLexicalRetriever(SqliteVectorStore vs) {
        log.info("RAG lexical: sqlite (FTS5 + bm25)");
        return new SqliteLexicalRetriever(vs);
    }

    /**
     * BGE Embedder —— 延迟创建模式。
     * 启动时不读 API Key，首次 embed() 调用时从 RagProperties 读取。
     * 无 Key → embed() 抛异常 → IngestionPipeline 自动降级 BM25-only。
     * 前端保存 Key 后，下次上传即刻生效，无需重启。
     */
    @Bean
    @ConditionalOnProperty(prefix = "agentrt.rag.embedding", name = "provider", havingValue = "bge", matchIfMissing = true)
    RagEmbedder bge(RagProperties p,
            @org.springframework.beans.factory.annotation.Autowired(required = false) EmbeddingModel em) {
        if (em != null) {
            log.info("BGE Embedder: using Spring AI auto-configured EmbeddingModel");
            return new BgeEmbedder(em, p);
        }
        log.info("BGE Embedder: lazy mode (will activate when API key is configured)");
        return new BgeEmbedder(p);
    }

    @Bean @ConditionalOnProperty(prefix = "agentrt.rag.embedding", name = "provider", havingValue = "mock")
    RagEmbedder mock(RagProperties p) { return new MockEmbedder(p); }

    // ==================== Reader 链（P1 文档处理增强） ====================

    @Bean @ConditionalOnMissingBean
    TikaDocumentReader tikaReader() {
        log.info("RAG reader: TikaDocumentReader registered as default (*/*)");
        return new TikaDocumentReader();
    }

    @Bean @ConditionalOnMissingBean
    JsoupHtmlReader htmlReader() {
        log.info("RAG reader: JsoupHtmlReader registered (text/html)");
        return new JsoupHtmlReader();
    }

    @Bean @ConditionalOnMissingBean
    PoiDocxReader docxReader() {
        log.info("RAG reader: PoiDocxReader registered (docx)");
        return new PoiDocxReader();
    }

    @Bean @ConditionalOnMissingBean
    PoiXlsxReader xlsxReader() {
        log.info("RAG reader: PoiXlsxReader registered (xlsx)");
        return new PoiXlsxReader();
    }

    @Bean @ConditionalOnMissingBean
    PoiPptxReader pptxReader() {
        log.info("RAG reader: PoiPptxReader registered (pptx)");
        return new PoiPptxReader();
    }

    @Bean
    @ConditionalOnProperty(prefix = "agentrt.rag.ocr", name = "provider", havingValue = "baidu")
    @ConditionalOnMissingBean
    PaddleOcrReader ocrReader(RagProperties p) {
        log.info("RAG reader: PaddleOcrReader registered (OCR via Baidu Cloud)");
        return new PaddleOcrReader(p);
    }

    @Bean
    @ConditionalOnProperty(prefix = "agentrt.rag.ocr", name = "provider", havingValue = "disabled", matchIfMissing = true)
    RagDocumentReader noopOcrReader() {
        log.info("RAG reader: OCR disabled — scanned PDFs/images will not be parsed");
        return new RagDocumentReader() {
            @Override public List<String> supportedMimeTypes() {
                return List.of("image/png", "image/jpeg", "image/bmp", "image/tiff", "image/gif");
            }
            @Override public ParsedDocument read(byte[] rawBytes, String title, String uri) { return null; }
        };
    }

    @Bean @ConditionalOnMissingBean
    ReaderRegistry readerRegistry(List<RagDocumentReader> readers) {
        ReaderRegistry registry = new ReaderRegistry();
        for (RagDocumentReader reader : readers) {
            registry.register(reader);
        }
        log.info("RAG reader: ReaderRegistry initialized with {} reader(s)", readers.size());
        return registry;
    }

    @Bean @ConditionalOnMissingBean MedicalEntityTagger tagger() { return new MedicalEntityTagger(); }

    @Bean @ConditionalOnMissingBean
    QualityGate qualityGate(RagProperties p) {
        return new DefaultQualityGate(p.getQuality());
    }

    @Bean @ConditionalOnMissingBean
    VisionCrossChecker visionCrossChecker(RagProperties p) {
        return new VisionCrossChecker(p.getVision());
    }

    @Bean @ConditionalOnMissingBean
    ArtifactPersister artifactPersister(RagProperties p) {
        return new ArtifactPersister(p.getArtifact());
    }

    @Bean
    @org.springframework.core.annotation.Order(100)
    @ConditionalOnProperty(prefix = "agentrt.rag.docling", name = "enabled", havingValue = "true", matchIfMissing = false)
    ParserEngine doclingParserEngine(RagProperties p) {
        log.info("RAG parser engine: DoclingParserEngine (fallback)");
        return new DoclingParserEngine(
            p.getDocling().getPythonPath(),
            p.getDocling().getTimeoutSeconds()
        );
    }

    @Bean
    @org.springframework.core.annotation.Order(0)
    @ConditionalOnProperty(prefix = "agentrt.rag.open-data-loader", name = "enabled", havingValue = "true", matchIfMissing = false)
    ParserEngine tieredParserEngine(RagProperties p,
            @org.springframework.context.annotation.Lazy @org.springframework.beans.factory.annotation.Autowired(required = false) ParserEngine paddleOcrVlEngine) {
        log.info("RAG parser engine: TieredParserEngine (ODL primary + VL per-page fallback)");
        var odl = new OpenDataLoaderParserEngine(p.getOpenDataLoader().getJarPath(), p.getArtifact().getDir());
        ParserEngine vl = paddleOcrVlEngine;
        if (vl == null || !vl.isAvailable() || !"paddleocr-vl".equals(vl.name())) {
            log.warn("TieredParserEngine: PaddleOcrVlEngine not available, ODL-only mode");
            vl = null;
        }
        return new TieredParserEngine(odl, vl);
    }

    @Bean
    @org.springframework.core.annotation.Order(50)
    @ConditionalOnProperty(prefix = "agentrt.rag.paddle-ocr-vl", name = "enabled", havingValue = "true")
    PaddleOcrVlEngine paddleOcrVlEngine(RagProperties p) {
        log.info("RAG parser engine: PaddleOcrVlEngine (primary, layout pipeline)");
        RagProperties.PaddleOcrVl c = p.getPaddleOcrVl();
        return new PaddleOcrVlEngine(
            c.getPipelineUrl(), c.getTimeoutSeconds(), c.getMaxPages()
        );
    }

    @Bean
    @org.springframework.core.annotation.Order(200)
    @ConditionalOnProperty(prefix = "agentrt.rag.miner-u", name = "enabled", havingValue = "true")
    ParserEngine mineruParserEngine(RagProperties p) {
        log.info("RAG parser engine: MinerUParserEngine enabled");
        return new MinerUParserEngine(
            p.getMinerU().getApiUrl(),
            p.getMinerU().getTimeoutSeconds()
        );
    }

    @Bean @ConditionalOnMissingBean
    ParserEngineRegistry parserEngineRegistry(List<ParserEngine> engines) {
        // 按 @Order 排序：paddle-ocr-vl(50) 先注册,docling(100) 后注册。
        // registry 同 MIME 后注册覆盖前注册,故用倒序让高优先级引擎最后 put(生效)。
        ParserEngineRegistry registry = new ParserEngineRegistry();
        List<ParserEngine> ordered = new java.util.ArrayList<>(engines);
        java.util.Collections.reverse(ordered);
        for (ParserEngine engine : ordered) {
            registry.register(engine);
        }
        log.info("RAG parser engine registry: {} engine(s) registered", engines.size());
        return registry;
    }

    @Bean @ConditionalOnMissingBean @ConditionalOnBean(org.springframework.ai.chat.model.ChatModel.class)
    Contextualizer ctx(org.springframework.ai.chat.client.ChatClient.Builder b, RagProperties p) { return new Contextualizer(b, p); }

    @Bean @ConditionalOnMissingBean @ConditionalOnBean(org.springframework.ai.chat.model.ChatModel.class)
    QueryTransformer qt(org.springframework.ai.chat.client.ChatClient.Builder b, RagProperties p) { return new QueryTransformer(b, p); }

    @Bean @ConditionalOnMissingBean
    IngestionPipeline ip(RagChunker c, RagEmbedder e, RagVectorStore vs, RagProperties p,
                         @org.springframework.beans.factory.annotation.Autowired(required = false) Contextualizer ctx,
                         ReaderRegistry readerRegistry, MedicalEntityTagger t,
                         ParserEngineRegistry parserEngineRegistry, QualityGate qualityGate,
                         VisionCrossChecker visionCrossChecker,
                         ArtifactPersister artifactPersister) {
        return new IngestionPipeline(c, e, vs, p, ctx, readerRegistry, t, parserEngineRegistry, qualityGate, visionCrossChecker, artifactPersister);
    }

    @Bean @ConditionalOnMissingBean
    QueryPlanner queryPlanner() { return new QueryPlanner(); }

    @Bean @ConditionalOnMissingBean
    com.winning.ihs.agentrt.rag.retrieve.NoopDiversityPooler diversityPooler() {
        return new com.winning.ihs.agentrt.rag.retrieve.NoopDiversityPooler();
    }

    @Bean @ConditionalOnMissingBean
    com.winning.ihs.agentrt.rag.retrieve.NoopEvidenceSelector evidenceSelector() {
        return new com.winning.ihs.agentrt.rag.retrieve.NoopEvidenceSelector();
    }

    @Bean @ConditionalOnMissingBean
    com.winning.ihs.agentrt.rag.retrieve.NoopGroundedAnswerService groundedAnswerService() {
        return new com.winning.ihs.agentrt.rag.retrieve.NoopGroundedAnswerService();
    }

    @Bean @ConditionalOnMissingBean
    RetrievalPipeline rp(RagEmbedder e, RagVectorStore vs, RagLexicalRetriever l, RagReranker rr,
                         RagProperties p,
                         @org.springframework.beans.factory.annotation.Autowired(required = false) QueryTransformer qt,
                         @org.springframework.beans.factory.annotation.Autowired(required = false) QueryPlanner qp,
                         @org.springframework.beans.factory.annotation.Autowired(required = false) com.winning.ihs.agentrt.rag.spi.DiversityPooler dp,
                         @org.springframework.beans.factory.annotation.Autowired(required = false) com.winning.ihs.agentrt.rag.spi.EvidenceSelector es,
                         @org.springframework.beans.factory.annotation.Autowired(required = false) com.winning.ihs.agentrt.rag.spi.GroundedAnswerService gas) {
        return new RetrievalPipeline(e, vs, l, rr, p, qt,
                qp != null ? qp : new QueryPlanner(),
                dp != null ? dp : new com.winning.ihs.agentrt.rag.retrieve.NoopDiversityPooler(),
                es != null ? es : new com.winning.ihs.agentrt.rag.retrieve.NoopEvidenceSelector(),
                gas != null ? gas : new com.winning.ihs.agentrt.rag.retrieve.NoopGroundedAnswerService());
    }
}
