package com.winning.ihs.agentrt.rag.spi;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 解析引擎注册表 —— 按 name 或 MIME 解析引擎。
 * 复刻 ReaderRegistry 的模式，只把 RagDocumentReader 换成 ParserEngine。
 */
public class ParserEngineRegistry {

    private static final Logger log = LoggerFactory.getLogger(ParserEngineRegistry.class);

    private final Map<String, ParserEngine> enginesByName = new LinkedHashMap<>();
    private final Map<String, ParserEngine> enginesByMime = new LinkedHashMap<>();
    private ParserEngine defaultEngine;

    public void register(ParserEngine engine) {
        if (engine == null) return;

        enginesByName.put(engine.name(), engine);
        if (!engine.isAvailable()) {
            log.warn("ParserEngineRegistry: engine '{}' registered but marked unavailable", engine.name());
        } else {
            log.info("ParserEngineRegistry: registered engine '{}'", engine.name());
        }

            for (String mime : engine.supportedMimeTypes()) {
            if (mime != null) {
                String key = mime.toLowerCase();
                if (enginesByMime.containsKey(key)) {
                    log.info("ParserEngineRegistry: MIME '{}' overridden — '{}' replaces '{}'",
                            key, engine.name(), enginesByMime.get(key).name());
                }
                enginesByMime.put(key, engine);
                log.info("ParserEngineRegistry: MIME '{}' -> engine '{}'", key, engine.name());

                if ("*/*".equals(key)) {
                    defaultEngine = engine;
                    log.info("ParserEngineRegistry: default engine = '{}'", engine.name());
                }
            }
        }
    }

    public ParserEngine resolveByName(String name) {
        if (name == null || name.isBlank()) return defaultEngine;
        return enginesByName.getOrDefault(name.toLowerCase().trim(), defaultEngine);
    }

    public ParserEngine resolveByMime(String mimeType) {
        if (mimeType == null || mimeType.isBlank()) return defaultEngine;

        String key = mimeType.toLowerCase().trim();
        ParserEngine engine = enginesByMime.get(key);
        if (engine != null && engine.isAvailable()) return engine;

        int slash = key.indexOf('/');
        if (slash > 0) {
            String mainType = key.substring(0, slash) + "/*";
            engine = enginesByMime.get(mainType);
            if (engine != null && engine.isAvailable()) return engine;
        }

        if (defaultEngine != null && defaultEngine.isAvailable()) return defaultEngine;
        return null;
    }

    public Collection<ParserEngine> all() {
        return enginesByName.values();
    }

    public int size() {
        return enginesByName.size();
    }
}
