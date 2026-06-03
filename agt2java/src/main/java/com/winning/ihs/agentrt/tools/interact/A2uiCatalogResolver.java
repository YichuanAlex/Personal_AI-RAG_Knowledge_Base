package com.winning.ihs.agentrt.tools.interact;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.BundleConfig;
import com.winning.ihs.agentrt.core.resource.ResourceScanner;
import com.winning.ihs.agentrt.core.resource.ResourceService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 解析 A2UI 模板的 catalogMeta（mode）和 surfaceId。
 *
 * 对齐 TS 运行时模式纠偏语义：
 * - mode: display  -> display_surface
 * - mode: blocking -> await_surface
 * - 无 mode         -> 默认 blocking
 */
public final class A2uiCatalogResolver {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private A2uiCatalogResolver() {}

    public static class FormMeta {
        public final String formId;
        public final String surfaceId;
        public final String mode;

        FormMeta(String formId, String surfaceId, String mode) {
            this.formId = formId;
            this.surfaceId = surfaceId;
            this.mode = mode;
        }
    }

    public static class TemplateHit {
        public final Path filePath;
        public final String bundleId;
        public final FormMeta meta;

        TemplateHit(Path filePath, String bundleId, FormMeta meta) {
            this.filePath = filePath;
            this.bundleId = bundleId;
            this.meta = meta;
        }
    }

    static FormMeta resolve(String formIdOrSurfaceId) {
        if (formIdOrSurfaceId == null || formIdOrSurfaceId.isBlank()) return null;
        String target = formIdOrSurfaceId.trim();
        for (A2uiDir dir : bundleA2uiDirs()) {
            FormMeta meta = findInDir(dir.path, target);
            if (meta != null) return meta;
        }
        return null;
    }

    public static TemplateHit findTemplate(String formIdOrSurfaceId) {
        if (formIdOrSurfaceId == null || formIdOrSurfaceId.isBlank()) return null;
        String target = formIdOrSurfaceId.trim();
        for (A2uiDir dir : bundleA2uiDirs()) {
            TemplateHit hit = findTemplateInDir(dir, target);
            if (hit != null) return hit;
        }
        return null;
    }

    public static JsonNode loadTemplateContent(Path filePath) throws IOException {
        return MAPPER.readTree(filePath.toFile());
    }

    public static List<Path> configuredBundleA2uiDirs() {
        return bundleA2uiDirs().stream().map(d -> d.path).toList();
    }

    private static FormMeta findInDir(Path a2uiDir, String target) {
        for (Path file : listTemplateFiles(a2uiDir)) {
            FormMeta meta = parseFile(file);
            if (meta == null) continue;
            if (matchesTarget(meta, target, file)) {
                return meta;
            }
        }
        return null;
    }

    private static boolean matchesTarget(FormMeta meta, String target, Path file) {
        if (target.equals(meta.formId) || target.equals(meta.surfaceId)) {
            return true;
        }
        // 允许以 surfaceId 命名的文件（如 schedule_confirm.json）用 surfaceId 直接查找
        if (target.equals(stripExt(file.getFileName().toString()))) {
            return true;
        }
        Path parent = file.getParent();
        if (parent != null && target.equals(parent.getFileName().toString())) {
            return true;
        }
        return false;
    }

    private static FormMeta parseFile(Path file) {
        String fileName = file.getFileName().toString();
        String fallbackFormId = stripExt(fileName);
        try {
            JsonNode root = MAPPER.readTree(file.toFile());
            if (root == null || !root.isObject()) return null;
            String formId = text(root.get("formId"));
            JsonNode catalogMeta = root.get("catalogMeta");
            if (formId == null && catalogMeta != null && catalogMeta.isObject()) {
                formId = text(catalogMeta.get("formId"));
            }
            if (formId == null) {
                Path parent = file.getParent();
                if (parent != null && !parent.equals(file.getRoot())) {
                    formId = parent.getFileName().toString();
                }
            }
            if (formId == null) {
                formId = fallbackFormId;
            }
            String surfaceId = text(root.get("surfaceId"));
            if (surfaceId == null) surfaceId = formId;
            String mode = null;
            if (catalogMeta != null && catalogMeta.isObject()) {
                mode = text(catalogMeta.get("mode"));
            }
            mode = normalizeMode(mode);
            return new FormMeta(formId, surfaceId, mode);
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    static String normalizeMode(String rawMode) {
        if (rawMode == null || rawMode.isBlank()) return "blocking";
        String mode = rawMode.trim().toLowerCase();
        return "display".equals(mode) ? "display" : "blocking";
    }

    private static String text(JsonNode node) {
        if (node == null || node.isNull()) return null;
        String value = node.asText();
        return value != null && !value.isBlank() ? value.trim() : null;
    }

    private static String stripExt(String name) {
        String lower = name.toLowerCase();
        if (lower.endsWith(".json")) return name.substring(0, name.length() - 5);
        if (lower.endsWith(".yaml")) return name.substring(0, name.length() - 5);
        if (lower.endsWith(".yml")) return name.substring(0, name.length() - 4);
        return name;
    }

    private static TemplateHit findTemplateInDir(A2uiDir dir, String target) {
        if (!Files.isDirectory(dir.path)) return null;
        for (Path file : listTemplateFiles(dir.path)) {
            FormMeta meta = parseFile(file);
            if (meta == null) continue;
            if (matchesTarget(meta, target, file)) {
                return new TemplateHit(file, dir.bundleId, meta);
            }
        }
        return null;
    }

    private static List<Path> listTemplateFiles(Path a2uiDir) {
        if (!Files.isDirectory(a2uiDir)) {
            return List.of();
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(a2uiDir, 4)) {
            stream.filter(Files::isRegularFile)
                    .filter(A2uiCatalogResolver::isTemplateFile)
                    .sorted(Comparator.comparing(Path::toString))
                    .forEach(files::add);
        } catch (IOException ignored) {
            // caller handles missing template
        }
        return files;
    }

    private static boolean isTemplateFile(Path file) {
        String lower = file.getFileName().toString().toLowerCase();
        if (lower.endsWith("manifest.md") || lower.endsWith("schema.md") || lower.endsWith("preview.md")) {
            return false;
        }
        return lower.endsWith(".json") || lower.endsWith(".yaml") || lower.endsWith(".yml");
    }

    private static List<A2uiDir> bundleA2uiDirs() {
        List<A2uiDir> dirs = new ArrayList<>();
        Set<Path> seen = new HashSet<>();
        if (ResourceService.isDigitalSpaceEnabled()) {
            for (A2uiDir dir : digitalSpaceA2uiDirs()) {
                if (seen.add(dir.path.normalize())) {
                    dirs.add(dir);
                }
            }
        }
        for (A2uiDir dir : legacyBundleA2uiDirs()) {
            if (seen.add(dir.path.normalize())) {
                dirs.add(dir);
            }
        }
        return dirs;
    }

    private static List<A2uiDir> legacyBundleA2uiDirs() {
        List<A2uiDir> dirs = new ArrayList<>();
        Set<Path> seen = new HashSet<>();
        List<BundleConfig> bundles = AgentRTProp.INSTANCE.getBundles();
        if (bundles == null) return List.of();
        for (BundleConfig b : bundles) {
            if (b == null || !b.isEnabled() || b.getPath() == null || b.getPath().isBlank()) continue;
            Path root = Paths.get(b.getPath().trim()).toAbsolutePath().normalize();
            Path a2uiDir = root.getFileName() != null && "a2ui".equalsIgnoreCase(root.getFileName().toString())
                    ? root
                    : root.resolve("a2ui").normalize();
            if (!Files.isDirectory(a2uiDir) || !seen.add(a2uiDir)) continue;
            dirs.add(new A2uiDir(b.getId(), a2uiDir));
        }
        return dirs;
    }

    private static List<A2uiDir> digitalSpaceA2uiDirs() {
        if (ResourceService.INSTANCE == null) return List.of();
        if (ResourceService.INSTANCE.getA2uiDirs().isEmpty()) {
            ResourceService.INSTANCE.scanAll();
        }
        List<A2uiDir> dirs = new ArrayList<>();
        Set<Path> seen = new HashSet<>();
        for (ResourceScanner.A2uiScanDir scanDir : ResourceService.INSTANCE.getA2uiDirs()) {
            Path root = scanDir.path();
            if (!Files.isDirectory(root)) continue;
            try (var stream = Files.list(root)) {
                for (Path child : stream.filter(Files::isDirectory).sorted().toList()) {
                    if (!seen.add(child.normalize())) continue;
                    dirs.add(new A2uiDir(scanDir.sourceId() + "/" + child.getFileName(), child));
                }
            } catch (IOException ignored) {
                // skip invalid a2ui root
            }
            if (seen.add(root.normalize())) {
                dirs.add(new A2uiDir(scanDir.sourceId(), root));
            }
        }
        return dirs;
    }

    private static final class A2uiDir {
        final String bundleId;
        final Path path;

        private A2uiDir(String bundleId, Path path) {
            this.bundleId = bundleId;
            this.path = path;
        }
    }
}

