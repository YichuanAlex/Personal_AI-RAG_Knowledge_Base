package com.winning.ihs.agentrt.tools.a2ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.base.service.AgentService;
import com.winning.ihs.agentrt.core.agents.AgentInfo;
import com.winning.ihs.agentrt.core.agents.AgentResourceAllow;
import com.winning.ihs.agentrt.core.bundle.BundleScopeService;
import com.winning.ihs.agentrt.core.bundle.BundleRuntime;
import com.winning.ihs.agentrt.tools.base.ContextHolder;
import com.winning.ihs.agentrt.core.bundle.BundleContentScanner;
import com.winning.ihs.agentrt.core.bundle.ScopedBundle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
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

    public record CatalogMeta(
            String surfaceId,
            String description,
            List<String> keywords,
            String stage,
            String statusCode,
            String mode
    ) {}

    public record CatalogMetaEntry(String formId, CatalogMeta meta) {}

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

    private static final class TemplateEntry {
        final FormMeta meta;
        final CatalogMeta catalogMeta;

        TemplateEntry(FormMeta meta, CatalogMeta catalogMeta) {
            this.meta = meta;
            this.catalogMeta = catalogMeta;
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
        return resolveInBundle(formIdOrSurfaceId, null);
    }

    static FormMeta resolveInBundle(String formIdOrSurfaceId, ScopedBundle scopedBundle) {
        if (formIdOrSurfaceId == null || formIdOrSurfaceId.isBlank()) return null;
        String target = formIdOrSurfaceId.trim();
        List<A2uiDir> dirs = scopedBundle != null
                ? a2uiDirsFromBundle(scopedBundle)
                : bundleA2uiDirs();
        for (A2uiDir dir : dirs) {
            FormMeta meta = findInDir(dir.path, target);
            if (meta != null) return meta;
        }
        return null;
    }

    public static TemplateHit findTemplate(String formIdOrSurfaceId) {
        if (formIdOrSurfaceId == null || formIdOrSurfaceId.isBlank()) {
            return null;
        }
        if (!BundleRuntime.isDgSpaceEnabled() || BundleScopeService.INSTANCE == null) {
            return null;
        }
        return findTemplateInScopedBundle(
                BundleScopeService.INSTANCE.getCurrentBundle(),
                formIdOrSurfaceId,
                resolveCurrentAgent());
    }

    /** 在指定 Scope（如 HTTP ?agent= 对应的 bundle）内查找模板。 */
    public static TemplateHit findTemplateInScopedBundle(
            ScopedBundle bundle, String formIdOrSurfaceId, AgentInfo agent) {
        if (bundle == null || formIdOrSurfaceId == null || formIdOrSurfaceId.isBlank()) {
            return null;
        }
        for (String candidate : lookupCandidates(formIdOrSurfaceId, bundle)) {
            for (A2uiDir dir : a2uiDirsFromBundle(bundle)) {
                TemplateHit hit = findTemplateInDir(dir, candidate, agent);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    public static List<String> lookupCandidates(String formIdOrSurfaceId) {
        return lookupCandidates(formIdOrSurfaceId, null);
    }

    public static List<String> lookupCandidates(String formIdOrSurfaceId, ScopedBundle scopedBundle) {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        String raw = formIdOrSurfaceId.trim();
        if (!A2uiFormIdResolver.isPlaceholderFormId(raw)) {
            candidates.add(raw);
        }
        FormMeta meta = resolveInBundle(raw, scopedBundle);
        if (meta != null) {
            if (meta.formId != null && !meta.formId.isBlank()
                    && !A2uiFormIdResolver.isPlaceholderFormId(meta.formId)) {
                candidates.add(meta.formId);
            }
            if (meta.surfaceId != null && !meta.surfaceId.isBlank()) {
                candidates.add(meta.surfaceId);
            }
        }
        return List.copyOf(candidates);
    }

    public static JsonNode loadTemplateContent(Path filePath) throws IOException {
        return MAPPER.readTree(filePath.toFile());
    }

    public static List<Path> configuredBundleA2uiDirs() {
        return bundleA2uiDirs().stream().map(d -> d.path).toList();
    }

    /** 列出 agent 可见的模板 formId（用于 A2uiPrompt 注入） */
    public static List<String> listFormIdsForAgent(AgentInfo agent) {
        LinkedHashSet<String> formIds = new LinkedHashSet<>();
        for (A2uiDir dir : bundleA2uiDirs()) {
            for (Path file : listTemplateFiles(dir.path)) {
                TemplateEntry entry = parseTemplateEntry(file);
                if (entry == null) continue;
                if (!isTemplateVisible(agent, entry.meta, file)) continue;
                formIds.add(entry.meta.formId);
            }
        }
        return List.copyOf(formIds);
    }

    /** 列出 agent 可见且含 catalogMeta 的模板（用于 A2uiPrompt formCatalog） */
    public static List<CatalogMetaEntry> listCatalogMetaForAgent(AgentInfo agent) {
        List<CatalogMetaEntry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (A2uiDir dir : bundleA2uiDirs()) {
            for (Path file : listTemplateFiles(dir.path)) {
                TemplateEntry entry = parseTemplateEntry(file);
                if (entry == null || entry.catalogMeta == null) continue;
                if (!isTemplateVisible(agent, entry.meta, file)) continue;
                if (!seen.add(entry.meta.formId)) continue;
                entries.add(new CatalogMetaEntry(entry.meta.formId, entry.catalogMeta));
            }
        }
        return entries;
    }

    private static FormMeta findInDir(Path a2uiDir, String target) {
        AgentInfo agent = resolveCurrentAgent();
        for (Path file : listTemplateFiles(a2uiDir)) {
            FormMeta meta = parseFile(file);
            if (meta == null) continue;
            if (!isTemplateVisible(agent, meta, file)) continue;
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
        TemplateEntry entry = parseTemplateEntry(file);
        return entry != null ? entry.meta : null;
    }

    private static TemplateEntry parseTemplateEntry(Path file) {
        String fileName = file.getFileName().toString();
        String fallbackFormId = stripExt(fileName);
        try {
            JsonNode root = MAPPER.readTree(file.toFile());
            if (root == null || !root.isObject()) return null;
            String formId = text(root.get("formId"));
            JsonNode catalogMetaNode = root.get("catalogMeta");
            if (formId == null && catalogMetaNode != null && catalogMetaNode.isObject()) {
                formId = text(catalogMetaNode.get("formId"));
            }
            if (formId == null) {
                Path parent = file.getParent();
                if (parent != null && !parent.equals(file.getRoot())) {
                    String parentName = parent.getFileName().toString();
                    // 标准目录为 .agent/a2ui/*.json，父目录名是占位符而非业务 formId
                    if (!"a2ui".equalsIgnoreCase(parentName)) {
                        formId = parentName;
                    }
                }
            }
            if (formId == null) {
                formId = fallbackFormId;
            }
            String surfaceId = text(root.get("surfaceId"));
            if (surfaceId == null) surfaceId = formId;
            String mode = null;
            if (catalogMetaNode != null && catalogMetaNode.isObject()) {
                mode = text(catalogMetaNode.get("mode"));
            }
            mode = normalizeMode(mode);
            FormMeta meta = new FormMeta(formId, surfaceId, mode);
            CatalogMeta catalogMeta = null;
            if (catalogMetaNode != null && catalogMetaNode.isObject()) {
                catalogMeta = new CatalogMeta(
                        surfaceId,
                        textOrEmpty(catalogMetaNode.get("description")),
                        parseStringList(catalogMetaNode.get("keywords")),
                        textOrEmpty(catalogMetaNode.get("stage")),
                        text(catalogMetaNode.get("statusCode")),
                        mode
                );
            }
            return new TemplateEntry(meta, catalogMeta);
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    private static String textOrEmpty(JsonNode node) {
        String value = text(node);
        return value != null ? value : "";
    }

    private static List<String> parseStringList(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            String value = text(item);
            if (value != null) {
                values.add(value);
            }
        }
        return values;
    }

    public static String normalizeMode(String rawMode) {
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

    private static TemplateHit findTemplateInDir(A2uiDir dir, String target, AgentInfo agent) {
        if (!Files.isDirectory(dir.path)) return null;
        for (Path file : listTemplateFiles(dir.path)) {
            FormMeta meta = parseFile(file);
            if (meta == null) continue;
            if (!isTemplateVisible(agent, meta, file)) continue;
            if (matchesTarget(meta, target, file)) {
                return new TemplateHit(file, dir.bundleId, meta);
            }
        }
        return null;
    }

    private static boolean isTemplateVisible(AgentInfo agent, FormMeta meta, Path file) {
        if (!AgentResourceAllow.isVisibleA2ui(agent, meta.formId)) {
            return false;
        }
        if (meta.surfaceId != null && !meta.surfaceId.equals(meta.formId)
                && !AgentResourceAllow.isVisibleA2ui(agent, meta.surfaceId)) {
            return false;
        }
        String fileStem = stripExt(file.getFileName().toString());
        if (!fileStem.equals(meta.formId) && !AgentResourceAllow.isVisibleA2ui(agent, fileStem)) {
            return false;
        }
        return true;
    }

    private static AgentInfo resolveCurrentAgent() {
        String agentName = ContextHolder.getAgentName();
        if (agentName == null || agentName.isBlank() || AgentService.INSTANCE == null) {
            return null;
        }
        return AgentService.INSTANCE.getAgent(agentName);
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
        if (!BundleRuntime.isDgSpaceEnabled() || BundleScopeService.INSTANCE == null) {
            return List.of();
        }
        return a2uiDirsFromBundle(BundleScopeService.INSTANCE.getCurrentBundle());
    }

    private static List<A2uiDir> a2uiDirsFromBundle(ScopedBundle bundle) {
        if (bundle == null) {
            return List.of();
        }
        List<A2uiDir> dirs = new ArrayList<>();
        Set<Path> seen = new HashSet<>();
        for (BundleContentScanner.A2uiScanDir scanDir : bundle.a2uiDirs()) {
            Path root = scanDir.path();
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (var stream = Files.list(root)) {
                for (Path child : stream.filter(Files::isDirectory).sorted().toList()) {
                    if (!seen.add(child.normalize())) {
                        continue;
                    }
                    dirs.add(new A2uiDir(scanDir.bundleId() + "/" + child.getFileName(), child));
                }
            } catch (IOException ignored) {
                // skip invalid a2ui root
            }
            if (seen.add(root.normalize())) {
                dirs.add(new A2uiDir(scanDir.bundleId(), root));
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

