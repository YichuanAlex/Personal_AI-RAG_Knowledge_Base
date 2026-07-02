package com.winning.ihs.agentrt.rag.ingest;

import com.winning.ihs.agentrt.rag.spi.RagDocumentReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reader registry: MIME type to Reader mapping with priority and wildcard fallback.
 *
 * <p>Registration rules:</p>
 * <ul>
 *   <li>Each Reader declares supported MIME types via {@link RagDocumentReader#supportedMimeTypes()}</li>
 *   <li>First registered wins for each MIME</li>
 *   <li>Wildcard (&quot;*&#47;*&quot;) serves as final fallback (registered by TikaDocumentReader)</li>
 *   <li>Resolution order: exact MIME, main-type wildcard, wildcard fallback</li>
 * </ul>
 */
public class ReaderRegistry {

    private static final Logger log = LoggerFactory.getLogger(ReaderRegistry.class);

    /** Wildcard fallback MIME constant. */
    static final String WILDCARD = "*/*";

    /** MIME to Reader mapping (LinkedHashMap preserves registration order). */
    private final Map<String, RagDocumentReader> registry = new LinkedHashMap<>();

    /** Default fallback Reader (usually TikaDocumentReader). */
    private RagDocumentReader defaultReader;

    /**
     * Register a Reader: iterate its supportedMimeTypes, register each MIME.
     * Same MIME already registered is skipped (first registered wins).
     */
    public void register(RagDocumentReader reader) {
        if (reader == null) return;

        List<String> mimeTypes = reader.supportedMimeTypes();
        if (mimeTypes == null || mimeTypes.isEmpty()) {
            log.debug("ReaderRegistry: {} has no supportedMimeTypes, skipping auto-register",
                    reader.getClass().getSimpleName());
            return;
        }

        for (String mime : mimeTypes) {
            String key = mime.toLowerCase();
            if (registry.containsKey(key)) {
                log.debug("ReaderRegistry: MIME '{}' already registered by {}, skipping {}",
                        key,
                        registry.get(key).getClass().getSimpleName(),
                        reader.getClass().getSimpleName());
            } else {
                registry.put(key, reader);
                log.info("ReaderRegistry: registered '{}' -> {}", key, reader.getClass().getSimpleName());
            }
        }

        if (mimeTypes.contains(WILDCARD)) {
            defaultReader = reader;
            log.info("ReaderRegistry: default reader = {}", reader.getClass().getSimpleName());
        }
    }

    /**
     * Resolve a Reader by MIME type.
     * <ol>
     *   <li>Exact MIME match (e.g., application/pdf)</li>
     *   <li>Main-type wildcard (e.g., text&#47;* for text/html)</li>
     *   <li>Wildcard fallback</li>
     * </ol>
     *
     * @param mimeType MIME type, null or blank returns default Reader
     * @return matching Reader, or null if no registry and no default
     */
    public RagDocumentReader resolve(String mimeType) {
        if (mimeType == null || mimeType.isBlank()) {
            log.debug("ReaderRegistry: null/blank mimeType -> default: {}",
                    defaultReader != null ? defaultReader.getClass().getSimpleName() : "NONE");
            return defaultReader;
        }

        String key = mimeType.toLowerCase().trim();

        RagDocumentReader reader = registry.get(key);
        if (reader != null) {
            log.debug("ReaderRegistry: resolved '{}' -> {}", key, reader.getClass().getSimpleName());
            return reader;
        }

        int slash = key.indexOf('/');
        if (slash > 0) {
            String mainType = key.substring(0, slash) + "/*";
            reader = registry.get(mainType);
            if (reader != null) {
                log.debug("ReaderRegistry: resolved '{}' via main-type '{}' -> {}",
                        key, mainType, reader.getClass().getSimpleName());
                return reader;
            }
        }

        if (defaultReader != null) {
            log.debug("ReaderRegistry: resolved '{}' -> default {}", key, defaultReader.getClass().getSimpleName());
        } else {
            log.warn("ReaderRegistry: no reader for '{}' and no default registered", key);
        }
        return defaultReader;
    }

    /** Manually set the default fallback Reader. */
    public void setDefaultReader(RagDocumentReader defaultReader) {
        this.defaultReader = defaultReader;
    }

    /** Number of registered MIME entries (including wildcard). */
    public int size() {
        return registry.size();
    }
}
