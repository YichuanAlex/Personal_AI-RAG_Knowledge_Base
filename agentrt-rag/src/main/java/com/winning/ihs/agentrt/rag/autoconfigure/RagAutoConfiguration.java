package com.winning.ihs.agentrt.rag.autoconfigure;

import com.winning.ihs.agentrt.rag.api.RagService;
import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.ingest.*;
import com.winning.ihs.agentrt.rag.retrieve.*;
import com.winning.ihs.agentrt.rag.spi.*;
import com.winning.ihs.agentrt.rag.store.PgVectorStore;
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

    @Bean @ConditionalOnMissingBean RagChunker chunker() { return new FixedSizeChunker(); }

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

    @Bean @ConditionalOnMissingBean
    RagLexicalRetriever lexical(RagVectorStore vs) { return new PgLexicalRetriever((PgVectorStore) vs); }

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
    PdfDocumentReader pdfReader() {
        log.info("RAG reader: PdfDocumentReader registered (application/pdf)");
        return new PdfDocumentReader();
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

    @Bean @ConditionalOnMissingBean @ConditionalOnBean(org.springframework.ai.chat.model.ChatModel.class)
    Contextualizer ctx(org.springframework.ai.chat.client.ChatClient.Builder b, RagProperties p) { return new Contextualizer(b, p); }

    @Bean @ConditionalOnMissingBean @ConditionalOnBean(org.springframework.ai.chat.model.ChatModel.class)
    QueryTransformer qt(org.springframework.ai.chat.client.ChatClient.Builder b, RagProperties p) { return new QueryTransformer(b, p); }

    @Bean @ConditionalOnMissingBean
    IngestionPipeline ip(RagChunker c, RagEmbedder e, RagVectorStore vs, RagProperties p,
                         @org.springframework.beans.factory.annotation.Autowired(required = false) Contextualizer ctx,
                         ReaderRegistry readerRegistry, MedicalEntityTagger t) {
        return new IngestionPipeline(c, e, vs, p, ctx, readerRegistry, t);
    }

    @Bean @ConditionalOnMissingBean
    RetrievalPipeline rp(RagEmbedder e, RagVectorStore vs, RagLexicalRetriever l, RagReranker rr,
                         RagProperties p,
                         @org.springframework.beans.factory.annotation.Autowired(required = false) QueryTransformer qt) {
        return new RetrievalPipeline(e, vs, l, rr, p, qt);
    }
}
