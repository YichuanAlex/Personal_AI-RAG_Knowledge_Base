package com.winning.ihs.agentrt.tools.a2ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.avatar.Avatar;
import com.winning.ihs.agentrt.asset.bundle.A2uiForm;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.asset.dgspace.DgspaceService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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
        return resolveInAssets(formIdOrSurfaceId, currentAssetsOrNull());
    }

    static FormMeta resolveInAssets(String formIdOrSurfaceId, BundleAssets assets) {
        if (formIdOrSurfaceId == null || formIdOrSurfaceId.isBlank()) {
            return null;
        }
        String target = formIdOrSurfaceId.trim();
        AgentInfo agent = resolveCurrentAgent();
        for (A2uiForm form : formsFromAssets(assets)) {
            TemplateEntry parsed = toTemplateEntry(form);
            if (parsed == null) {
                continue;
            }
            if (!isTemplateVisible(agent, parsed.meta, form.file())) {
                continue;
            }
            if (matchesTarget(parsed.meta, target, form.file())) {
                return parsed.meta;
            }
        }
        return null;
    }

    public static TemplateHit findTemplate(String formIdOrSurfaceId) {
        if (formIdOrSurfaceId == null || formIdOrSurfaceId.isBlank()) {
            return null;
        }
        if (!DgspaceService.isEnabled()) {
            return null;
        }
        return findTemplateInBundleAssets(
                currentAssetsOrNull(),
                formIdOrSurfaceId,
                resolveCurrentAgent());
    }

    /** 在指定 Scope（如 HTTP ?agent= 对应的 bundle）内查找模板。 */
    public static TemplateHit findTemplateInBundleAssets(
            BundleAssets assets, String formIdOrSurfaceId, AgentInfo agent) {
        if (assets == null || formIdOrSurfaceId == null || formIdOrSurfaceId.isBlank()) {
            return null;
        }
        for (String candidate : lookupCandidates(formIdOrSurfaceId, assets)) {
            TemplateHit hit = findFormHit(assets, candidate, agent);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    public static List<String> lookupCandidates(String formIdOrSurfaceId) {
        return lookupCandidates(formIdOrSurfaceId, null);
    }

    public static List<String> lookupCandidates(String formIdOrSurfaceId, BundleAssets assets) {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        String raw = formIdOrSurfaceId.trim();
        if (!A2uiFormIdResolver.isPlaceholderFormId(raw)) {
            candidates.add(raw);
        }
        FormMeta meta = resolveInAssets(raw, assets);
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
        BundleAssets assets = currentAssetsOrNull();
        if (assets == null) {
            return List.of();
        }
        LinkedHashSet<Path> roots = new LinkedHashSet<>();
        for (A2uiForm form : assets.a2ui().forms()) {
            if (form.file() != null && form.file().getParent() != null) {
                roots.add(form.file().getParent());
            }
        }
        return List.copyOf(roots);
    }

    /** 列出 agent 可见的模板 formId（用于 A2uiPrompt 注入） */
    public static List<String> listFormIdsForAgent(AgentInfo agent) {
        if (agent == null) {
            return listFormIdsUnscoped();
        }
        LinkedHashSet<String> formIds = new LinkedHashSet<>();
        for (A2uiForm form : Avatar.assetsFor(agent).a2ui().forms()) {
            formIds.add(form.formId());
        }
        return List.copyOf(formIds);
    }

    /** 列出 agent 可见且含 catalogMeta 的模板（用于 A2uiPrompt formCatalog） */
    public static List<CatalogMetaEntry> listCatalogMetaForAgent(AgentInfo agent) {
        if (agent == null) {
            return listCatalogMetaUnscoped();
        }
        List<CatalogMetaEntry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (A2uiForm form : Avatar.assetsFor(agent).a2ui().forms()) {
            if (form.meta() == null || !seen.add(form.formId())) {
                continue;
            }
            entries.add(form.meta());
        }
        return entries;
    }

    private static List<String> listFormIdsUnscoped() {
        LinkedHashSet<String> formIds = new LinkedHashSet<>();
        BundleAssets assets = currentAssetsOrNull();
        if (assets == null) {
            return List.of();
        }
        AgentInfo agent = resolveCurrentAgent();
        for (A2uiForm form : assets.a2ui().forms()) {
            TemplateEntry parsed = toTemplateEntry(form);
            if (parsed == null) {
                continue;
            }
            if (!isTemplateVisible(agent, parsed.meta, form.file())) {
                continue;
            }
            formIds.add(parsed.meta.formId);
        }
        return List.copyOf(formIds);
    }

    private static List<CatalogMetaEntry> listCatalogMetaUnscoped() {
        List<CatalogMetaEntry> entries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        BundleAssets assets = currentAssetsOrNull();
        if (assets == null) {
            return List.of();
        }
        AgentInfo agent = resolveCurrentAgent();
        for (A2uiForm form : assets.a2ui().forms()) {
            if (form.meta() == null) {
                continue;
            }
            TemplateEntry parsed = toTemplateEntry(form);
            if (parsed == null || parsed.catalogMeta == null) {
                continue;
            }
            if (!isTemplateVisible(agent, parsed.meta, form.file())) {
                continue;
            }
            if (!seen.add(parsed.meta.formId)) {
                continue;
            }
            entries.add(form.meta());
        }
        return entries;
    }

    private static TemplateHit findFormHit(BundleAssets assets, String target, AgentInfo agent) {
        for (A2uiForm form : formsFromAssets(assets)) {
            TemplateEntry parsed = toTemplateEntry(form);
            if (parsed == null) {
                continue;
            }
            if (!isTemplateVisible(agent, parsed.meta, form.file())) {
                continue;
            }
            if (matchesTarget(parsed.meta, target, form.file())) {
                return new TemplateHit(form.file(), form.bundleId(), parsed.meta);
            }
        }
        return null;
    }

    private static boolean matchesTarget(FormMeta meta, String target, Path file) {
        if (target.equals(meta.formId) || target.equals(meta.surfaceId)) {
            return true;
        }
        if (target.equals(stripExt(file.getFileName().toString()))) {
            return true;
        }
        Path parent = file.getParent();
        if (parent != null && target.equals(parent.getFileName().toString())) {
            return true;
        }
        return false;
    }

    private static TemplateEntry toTemplateEntry(A2uiForm form) {
        if (form.meta() != null) {
            CatalogMetaEntry entry = form.meta();
            FormMeta meta = new FormMeta(entry.formId(), entry.meta().surfaceId(), entry.meta().mode());
            return new TemplateEntry(meta, entry.meta());
        }
        return parseTemplateEntry(form.file());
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

    private static boolean isTemplateVisible(AgentInfo agent, FormMeta meta, Path file) {
        if (agent != null && DgspaceService.isEnabled()) {
            Set<Path> allowed = effectiveA2uiFiles(agent);
            return allowed.contains(file.toAbsolutePath().normalize());
        }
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

    private static Set<Path> effectiveA2uiFiles(AgentInfo agent) {
        Set<Path> allowed = new HashSet<>();
        for (A2uiForm form : Avatar.assetsFor(agent).a2ui().forms()) {
            if (form.file() != null) {
                allowed.add(form.file().toAbsolutePath().normalize());
            }
        }
        return allowed;
    }

    private static List<A2uiForm> formsFromAssets(BundleAssets assets) {
        if (assets != null) {
            return assets.a2ui().forms();
        }
        BundleAssets current = currentAssetsOrNull();
        return current != null ? current.a2ui().forms() : List.of();
    }

    private static BundleAssets currentAssetsOrNull() {
        if (!DgspaceService.isEnabled()) {
            return null;
        }
        return Avatar.currentMergedAssets();
    }

    private static AgentInfo resolveCurrentAgent() {
        return Avatar.currentInfo();
    }
}
