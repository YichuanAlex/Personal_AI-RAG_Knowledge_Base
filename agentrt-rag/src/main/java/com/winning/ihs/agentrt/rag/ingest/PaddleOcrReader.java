package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.config.RagProperties;
import com.winning.ihs.agentrt.rag.spi.ParsedDocument;
import com.winning.ihs.agentrt.rag.spi.RagDocumentReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * PaddleOCR-VL reader — async cloud OCR for scanned PDFs and images.
 *
 * <p>Registered for image/* MIME types and as fallback when PDFBox returns null
 * (scanned PDF without text layer). Uses Baidu Cloud Document Parsing API (async:
 * submit → poll → get markdown result).</p>
 *
 * <p>Safety notes for medical scenarios:</p>
 * <ul>
 *   <li>Results tagged with extractionMethod="ocr" — LLM should treat with caution due to
 *       PaddleOCR-VL's acknowledged hallucination risk</li>
 *   <li>Requires explicit opt-in (ocr.provider=baidu), disabled by default</li>
 *   <li>API transmits document bytes over HTTPS to Baidu Cloud</li>
 * </ul>
 */
public class PaddleOcrReader implements RagDocumentReader {

    private static final Logger log = LoggerFactory.getLogger(PaddleOcrReader.class);

    private static final String TOKEN_URL = "https://aip.baidubce.com/oauth/2.0/token";
    private static final String SUBMIT_URL_TEMPLATE =
            "https://aip.baidubce.com/rest/2.0/solution/v1/document_parser/v2/task/submit" +
            "?access_token=%s&file_type=%s";
    private static final String RESULT_URL_TEMPLATE =
            "https://aip.baidubce.com/rest/2.0/solution/v1/document_parser/v2/task/result" +
            "?access_token=%s&task_id=%s";

    private final RagProperties.Ocr config;
    private final RestTemplate restTemplate;
    private volatile String cachedAccessToken;
    private volatile long tokenExpiresAt;

    public PaddleOcrReader(RagProperties properties) {
        this.config = properties.getOcr();
        var factory = new org.springframework.http.client.SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(15));
        factory.setReadTimeout(Duration.ofSeconds(120));
        this.restTemplate = new RestTemplate(factory);
    }

    @Override
    public List<String> supportedMimeTypes() {
        // Image types + scanned PDF fallback
        return List.of("image/png", "image/jpeg", "image/bmp",
                "image/tiff", "image/gif");
    }

    @Override
    public ParsedDocument read(byte[] rawBytes, String title, String uri) {
        if (!isEnabled()) {
            log.debug("PaddleOcrReader: OCR disabled (provider={})", config.getProvider());
            return null;
        }
        if (rawBytes == null || rawBytes.length == 0) {
            log.warn("PaddleOcrReader: empty input for '{}'", title);
            return null;
        }

        // Size check: API limits PDF to 50MB / images to 20MB
        if (rawBytes.length > 50L * 1024 * 1024) {
            log.warn("PaddleOcrReader: file too large ({} bytes) for '{}'", rawBytes.length, title);
            return null;
        }

        String docTitle = title != null ? title : "untitled";
        String accessToken = getAccessToken();
        if (accessToken == null) {
            log.warn("PaddleOcrReader: cannot obtain access token, skipping '{}'", docTitle);
            return null;
        }

        try {
            // Step 1: Submit
            String fileType = detectFileType(rawBytes);
            String submitUrl = String.format(SUBMIT_URL_TEMPLATE, accessToken, fileType);

            HttpHeaders submitHeaders = new HttpHeaders();
            submitHeaders.setContentType(MediaType.APPLICATION_JSON);

            Map<String, Object> submitBody = new LinkedHashMap<>();
            submitBody.put("file", java.util.Base64.getEncoder().encodeToString(rawBytes));

            ResponseEntity<Map> submitResp = restTemplate.exchange(
                    submitUrl, HttpMethod.POST,
                    new HttpEntity<>(submitBody, submitHeaders),
                    Map.class);

            if (submitResp.getBody() == null) {
                log.warn("PaddleOcrReader: submit returned null body for '{}'", docTitle);
                return null;
            }

            Map<String, Object> result = submitResp.getBody();
            String taskId = (String) result.get("result");
            if (taskId == null) {
                log.warn("PaddleOcrReader: submit failed for '{}': {}", docTitle,
                        result.get("error_msg"));
                return null;
            }
            log.info("PaddleOcrReader: submitted '{}' → taskId={}", docTitle, taskId);

            // Step 2: Poll for result
            String markdown = pollForResult(accessToken, taskId, docTitle);
            if (markdown == null || markdown.isBlank()) {
                log.warn("PaddleOcrReader: no markdown result for '{}' (taskId={})",
                        docTitle, taskId);
                return null;
            }

            Map<String, String> meta = new LinkedHashMap<>();
            meta.put("format", "markdown");
            meta.put("contentType", "text/markdown");
            meta.put("extractionMethod", "ocr");
            meta.put("ocrProvider", "paddleocr-vl");
            meta.put("ocrTaskId", taskId);

            log.info("PaddleOcrReader: OCR extracted {} chars from '{}'", markdown.length(), docTitle);
            return new ParsedDocument(docTitle, markdown, meta, uri);

        } catch (Exception e) {
            log.warn("PaddleOcrReader: OCR failed for '{}': {}", docTitle, e.getMessage());
            return null;
        }
    }

    private boolean isEnabled() {
        return "baidu".equalsIgnoreCase(config.getProvider()) &&
               config.getApiKey() != null && !config.getApiKey().isBlank() &&
               config.getSecretKey() != null && !config.getSecretKey().isBlank();
    }

    /** Get or refresh Baidu OAuth access token. */
    private synchronized String getAccessToken() {
        if (cachedAccessToken != null && System.currentTimeMillis() < tokenExpiresAt - 60_000) {
            return cachedAccessToken;
        }
        try {
            String url = TOKEN_URL + "?grant_type=client_credentials" +
                    "&client_id=" + config.getApiKey() +
                    "&client_secret=" + config.getSecretKey();
            ResponseEntity<Map> resp = restTemplate.exchange(
                    url, HttpMethod.POST, HttpEntity.EMPTY, Map.class);
            if (resp.getBody() != null) {
                cachedAccessToken = (String) resp.getBody().get("access_token");
                Integer expiresIn = (Integer) resp.getBody().get("expires_in");
                if (expiresIn != null) {
                    tokenExpiresAt = System.currentTimeMillis() + expiresIn * 1000L;
                }
                log.debug("PaddleOcrReader: token refreshed, expires in {}s", expiresIn);
                return cachedAccessToken;
            }
        } catch (Exception e) {
            log.warn("PaddleOcrReader: token refresh failed: {}", e.getMessage());
        }
        return cachedAccessToken; // fallback to expired token
    }

    /** Poll the result endpoint until done or timeout. */
    private String pollForResult(String token, String taskId, String title) {
        int maxWait = config.getMaxWaitSeconds();
        int interval = config.getPollIntervalSeconds();
        long deadline = System.currentTimeMillis() + maxWait * 1000L;

        while (System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(interval * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }

            try {
                String url = String.format(RESULT_URL_TEMPLATE, token, taskId);
                ResponseEntity<Map> resp = restTemplate.exchange(
                        url, HttpMethod.POST, HttpEntity.EMPTY, Map.class);

                if (resp.getBody() == null) continue;

                Map<String, Object> body = resp.getBody();
                String status = (String) body.get("status");

                if ("success".equalsIgnoreCase(status)) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> resultData = (Map<String, Object>) body.get("result");
                    if (resultData != null) {
                        String markdown = (String) resultData.get("markdown");
                        return markdown;
                    }
                } else if ("failed".equalsIgnoreCase(status)) {
                    log.warn("PaddleOcrReader: task {} failed for '{}': {}",
                            taskId, title, body.get("error_msg"));
                    return null;
                }
                // else: "running" — continue polling

            } catch (Exception e) {
                log.warn("PaddleOcrReader: poll error for task {}: {}", taskId, e.getMessage());
            }
        }

        log.warn("PaddleOcrReader: task {} timed out after {}s for '{}'",
                taskId, maxWait, title);
        return null;
    }

    /** Detect file type for Baidu API parameter. */
    private String detectFileType(byte[] bytes) {
        if (bytes.length < 4) return "pdf";

        // PNG magic: 89 50 4E 47
        if (bytes[0] == (byte) 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47)
            return "png";
        // JPEG magic: FF D8
        if (bytes[0] == (byte) 0xFF && bytes[1] == (byte) 0xD8)
            return "jpg";
        // BMP magic: 42 4D
        if (bytes[0] == 0x42 && bytes[1] == 0x4D)
            return "bmp";
        // TIFF magic: 49 49 2A 00 or 4D 4D 00 2A
        if ((bytes[0] == 0x49 && bytes[1] == 0x49) || (bytes[0] == 0x4D && bytes[1] == 0x4D))
            return "tiff";
        // PDF magic: 25 50 44 46
        if (bytes[0] == 0x25 && bytes[1] == 0x50 && bytes[2] == 0x44 && bytes[3] == 0x46)
            return "pdf";

        return "pdf"; // default
    }
}
