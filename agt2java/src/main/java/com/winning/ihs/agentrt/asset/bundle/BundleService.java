package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.tools.cli.CliToolScanner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 单 Bundle 原始资源加载 — 仅对 {@link BundleRef#path()} 调用各 {@code *AssetsLoader} 解析磁盘，
 * 不做多层累加、跨层合并或最终去重（这些由 {@link RuntimeAssetsLoader} 在 scope 级处理）。
 */
@Service
public class BundleService {

    public static volatile BundleService INSTANCE;

    private static final Logger log = LoggerFactory.getLogger(BundleService.class);

    private final ConcurrentHashMap<String, BundleAssets> cache = new ConcurrentHashMap<>();

    public BundleService() {
        INSTANCE = this;
    }

    public static BundleAssets load(BundleRef ref) {
        BundleService service = INSTANCE;
        if (service != null) {
            return service.loadBundle(ref);
        }
        return loadFromDisk(ref);
    }

    public BundleAssets loadBundle(BundleRef ref) {
        if (ref == null || ref.path() == null) {
            return empty(ref);
        }
        return cache.computeIfAbsent(cacheKey(ref), k -> {
            BundleAssets assets = loadFromDisk(ref);
            log.info("Bundle loaded: bundleId={}, path={}, skills={}, cliTools={}, mcps={}, a2ui={}, rest={}, jobs={}",
                    ref.bundleId(),
                    ref.path(),
                    assets.skills().size(),
                    assets.cliTools().size(),
                    assets.mcps().size(),
                    assets.a2ui().forms().size(),
                    assets.rest().size(),
                    assets.jobs().size());
            return assets;
        });
    }

    public BundleAssets load(Path root, int priority, String bundleId) {
        if (root == null) {
            return empty(null);
        }
        return loadBundle(new BundleRef(root, priority, bundleId));
    }

    public void invalidateAll() {
        cache.clear();
    }

    public void invalidate(BundleRef ref) {
        if (ref != null) {
            cache.remove(cacheKey(ref));
        }
    }

    public void invalidateByBundleId(String bundleId) {
        if (bundleId != null && !bundleId.isBlank()) {
            cache.keySet().removeIf(key -> key.startsWith(bundleId.trim() + "@"));
        }
    }

    static String cacheKey(BundleRef ref) {
        if (ref == null) {
            return "null";
        }
        Path path = ref.path();
        String pathKey = path != null ? path.toAbsolutePath().normalize().toString() : "null";
        return ref.bundleId() + "@" + pathKey;
    }

    static BundleAssets loadFromDisk(BundleRef ref) {
        if (ref == null || ref.path() == null || !Files.isDirectory(ref.path())) {
            return empty(ref);
        }
        Path root = ref.path();
        String bundleId = ref.bundleId();
        int priority = ref.priority();

        return new BundleAssets(
                ref,
                SkillAssetsLoader.load(root, bundleId),
                CliToolScanner.loadBundleTools(root, bundleId, priority),
                BundleMcpLoader.scanUserMcpRoot(root.resolve(BundleAssetType.MCP.dirName()), bundleId, priority),
                A2uiAssetsLoader.load(root, bundleId),
                RestAssetsLoader.load(root),
                DbAssetsLoader.load(root),
                JobAssetsLoader.load(root));
    }

    private static BundleAssets empty(BundleRef ref) {
        String bundleId = ref != null && ref.bundleId() != null ? ref.bundleId() : "empty";
        return BundleAssets.empty(bundleId);
    }
}
