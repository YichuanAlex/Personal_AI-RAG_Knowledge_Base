package com.winning.ihs.agentic.modules.knowledge;

import com.winning.ihs.agentic.modules.knowledge.dto.KnowledgeIngestJob;
import com.winning.ihs.agentic.modules.knowledge.dto.KnowledgeIngestEvent;
import com.winning.ihs.agentic.modules.knowledge.dto.KnowledgeUploadResult;
import com.winning.ihs.agentrt.rag.api.IngestRequest;
import com.winning.ihs.agentrt.rag.api.IngestResult;
import com.winning.ihs.agentrt.rag.api.RagService;
import com.winning.ihs.agentrt.rag.ingest.ParseProgress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

/**
 * 知识库异步摄入任务管理 —— 大文档(PDF OCR)摄入耗时长(单页约 90s),
 * 同步 HTTP 请求会超时。此 service 把摄入放到后台单线程执行,前端轮询进度。
 *
 * <p>单线程池:匹配 PaddleOCR-VL llama-server --parallel 1,避免并发请求拖垮模型。</p>
 * <p>进度:通过 {@link ParseProgress} ThreadLocal 拿到 PaddleOcrVlEngine 的页级回调。</p>
 * <p>状态存内存(ConcurrentHashMap):进程重启丢失。医疗本地单机场景可接受;
 * 如需持久化再接 DiskJobStore。</p>
 */
@Service
public class KnowledgeIngestJobService {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeIngestJobService.class);

    /** 完成任务保留时长(ms),超过则清理。 */
    private static final long RETENTION_MS = 30 * 60 * 1000L;
    /** 最多保留任务数。 */
    private static final int MAX_JOBS = 500;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "rag-ingest-worker");
            t.setDaemon(true);
            return t;
        }
    });

    private final ConcurrentHashMap<String, KnowledgeIngestJob> jobs = new ConcurrentHashMap<>();

    /**
     * 提交异步摄入。立即返回 jobId。
     *
     * @param ingestReq 已装配好的摄入请求
     * @param docId     文档 ID
     * @param title     文档标题
     */
    public String submit(RagService rag, IngestRequest ingestReq, String docId, String title) {
        cleanup();
        String jobId = "job-" + UUID.randomUUID().toString().substring(0, 12);

        KnowledgeIngestJob job = new KnowledgeIngestJob();
        job.setJobId(jobId);
        job.setDocId(docId);
        job.setTitle(title);
        job.setStatus("queued");
        job.setStage("排队中");
        job.setSubmittedAt(System.currentTimeMillis());
        addEvent(job, "job.started", 0, "job", null, null, null, null, 1.0);
        jobs.put(jobId, job);

        executor.submit(() -> runIngest(rag, ingestReq, job));
        return jobId;
    }

    private void runIngest(RagService rag, IngestRequest ingestReq, KnowledgeIngestJob job) {
        job.setStatus("parsing");
        job.setStage("解析中");
        try {
            ParseProgress.set((page, total, chars) -> {
                job.setStatus("parsing");
                job.setCurrentPage(page);
                job.setTotalPages(total);
                // 解析占总进度 90%,embedding/写库占 10%
                job.setPercent(total > 0 ? (int) Math.round(page * 90.0 / total) : 0);
                job.setStage("OCR 解析第 " + page + "/" + total + " 页");
            });
            ParseProgress.setEventListener(event -> addEvent(job, event.type(), event.page(), event.blockType(),
                    event.bbox(), event.markdown(), event.html(), event.imagePath(), event.confidence()));

            IngestResult result = rag.ingest(ingestReq);

            job.setStatus(result.status());
            job.setPercent(100);
            job.setStage("failed".equals(result.status()) ? "失败" : "完成");
            job.setFinishedAt(System.currentTimeMillis());
            job.setFailures(result.failures());
            job.setResult(mapResult(job.getDocId(), result));
            addEvent(job, "job.completed", job.getCurrentPage(), "job", null, null, null, null, 1.0);

            log.info("Async ingest done: jobId={} docId={} status={} chunks={}",
                    job.getJobId(), job.getDocId(), result.status(), result.chunks());
        } catch (Exception e) {
            job.setStatus("failed");
            job.setStage("异常");
            job.setError(e.getMessage());
            job.setFinishedAt(System.currentTimeMillis());
            addEvent(job, "job.failed", job.getCurrentPage(), "error", null, e.getMessage(), null, null, 0);
            log.error("Async ingest failed: jobId={} docId={}: {}",
                    job.getJobId(), job.getDocId(), e.getMessage(), e);
        } finally {
            ParseProgress.clear();
        }
    }

    public KnowledgeIngestJob status(String jobId) {
        return jobs.get(jobId);
    }

    public List<KnowledgeIngestEvent> events(String jobId, long afterSeq) {
        KnowledgeIngestJob job = jobs.get(jobId);
        if (job == null) return List.of();
        return job.getEvents().stream().filter(e -> e.getSeq() > afterSeq).toList();
    }

    private static void addEvent(KnowledgeIngestJob job, String type, int page, String blockType,
                                 double[] bbox, String markdown, String html, String imagePath,
                                 double confidence) {
        KnowledgeIngestEvent event = new KnowledgeIngestEvent();
        event.setSeq(job.getEvents().size() + 1L);
        event.setType(type);
        event.setDocId(job.getDocId());
        event.setPage(page);
        event.setBlockType(blockType);
        event.setBbox(bbox);
        event.setMarkdown(markdown);
        event.setHtml(html);
        event.setImagePath(imagePath);
        event.setConfidence(confidence);
        event.setAt(System.currentTimeMillis());
        job.getEvents().add(event);
    }

    /** 清理过期/超量任务。 */
    private void cleanup() {
        long now = System.currentTimeMillis();
        jobs.values().removeIf(j -> j.getFinishedAt() > 0 && now - j.getFinishedAt() > RETENTION_MS);
        if (jobs.size() > MAX_JOBS) {
            List<KnowledgeIngestJob> finished = jobs.values().stream()
                    .filter(j -> j.getFinishedAt() > 0)
                    .sorted(Comparator.comparingLong(KnowledgeIngestJob::getFinishedAt))
                    .toList();
            for (KnowledgeIngestJob j : finished) {
                if (jobs.size() <= MAX_JOBS) break;
                jobs.remove(j.getJobId());
            }
        }
    }

    /** IngestResult → KnowledgeUploadResult,与同步路径映射一致。 */
    static KnowledgeUploadResult mapResult(String docId, IngestResult result) {
        KnowledgeUploadResult r = new KnowledgeUploadResult();
        r.setDocId(docId);
        r.setChunks(result.chunks());
        r.setEmbedded(result.embedded());
        r.setFormat(result.format());
        r.setParsedChars(result.parsedChars());
        r.setStatus(result.status());
        r.setFailures(result.failures());
        if (result.quality() != null) {
            KnowledgeUploadResult.QualityInfo q = new KnowledgeUploadResult.QualityInfo();
            q.setQualityScore(result.quality().qualityScore());
            q.setEmbeddingRatio(result.quality().embeddingRatio());
            q.setChineseCharRatio(result.quality().chineseCharRatio());
            q.setAvgChunkChars(result.quality().avgChunkChars());
            q.setMaxChunkChars(result.quality().maxChunkChars());
            q.setShortChunks(result.quality().shortChunks());
            q.setEmptyChunks(result.quality().emptyChunks());
            q.setWarnings(result.quality().warnings());
            r.setQuality(q);
        }
        return r;
    }
}
