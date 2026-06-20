package com.winning.ihs.agentrt.core.agt2ui;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.asset.agent.Agent;
import com.winning.ihs.agentrt.asset.agent.AgentInfo;
import com.winning.ihs.agentrt.asset.policy.AgentResourceAllow;
import com.winning.ihs.agentrt.asset.dgspace.DgspaceService;
import com.winning.ihs.agentrt.asset.bundle.A2uiForm;
import com.winning.ihs.agentrt.asset.bundle.BundleAssets;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.tools.a2ui.A2uiCatalogResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * A2UI bundle 资源索引 — mirrors TS A2uiResource.ts。
 */
public final class A2uiResourceService {

    private static final Logger log = LoggerFactory.getLogger(A2uiResourceService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private A2uiResourceService() {}

    public static A2uiResourceIndex.Index index() {
        if (!DgspaceService.isEnabled()) {
            return emptyIndex();
        }
        BundleAssets assets = RuntimeAssetsLoader.loadMergedForCurrentRequest();
        List<String> roots = new ArrayList<>();
        Set<String> schemas = new LinkedHashSet<>();
        Set<String> templates = new LinkedHashSet<>();
        Set<String> examples = new LinkedHashSet<>();
        Set<String> invalidJsonFiles = new LinkedHashSet<>();
        List<A2uiResourceIndex.BundleIndex> bundleIndexes = new ArrayList<>();
        Map<String, A2uiCatalogResolver.CatalogMeta> catalogMeta = new LinkedHashMap<>();

        LinkedHashMap<String, List<A2uiForm>> byBundle = new LinkedHashMap<>();
        for (A2uiForm form : assets.a2ui().forms()) {
            byBundle.computeIfAbsent(form.bundleId(), k -> new ArrayList<>()).add(form);
        }

        for (Map.Entry<String, List<A2uiForm>> entry : byBundle.entrySet()) {
            String bundleId = entry.getKey();
            List<A2uiForm> forms = entry.getValue();
            Path root = forms.stream()
                    .map(A2uiForm::file)
                    .filter(p -> p != null && p.getParent() != null)
                    .map(Path::getParent)
                    .findFirst()
                    .orElse(null);
            if (root == null || !Files.isDirectory(root)) {
                log.warn("a2ui bundle path not found: id={}", bundleId);
                continue;
            }
            roots.add(root.toString());
            Set<String> bundleSchemas = new LinkedHashSet<>();
            Set<String> bundleTemplates = new LinkedHashSet<>();
            Set<String> bundleExamples = new LinkedHashSet<>();
            Set<String> bundleInvalid = new LinkedHashSet<>();

            for (A2uiForm form : forms) {
                Path file = form.file();
                if (file == null) continue;
                String kind = resourceKind(file, root);
                if (kind == null) continue;
                if (!isValidJsonFile(file)) {
                    invalidJsonFiles.add(file.toString());
                    bundleInvalid.add(file.toString());
                    log.warn("invalid a2ui json resource: bundleId={}, file={}", bundleId, file);
                    continue;
                }
                addByKind(kind, file.toString(), schemas, templates, examples,
                        bundleSchemas, bundleTemplates, bundleExamples);
                if ("templates".equals(kind) && form.meta() != null) {
                    catalogMeta.putIfAbsent(form.meta().formId(), form.meta().meta());
                }
            }

            bundleIndexes.add(new A2uiResourceIndex.BundleIndex(
                    bundleId,
                    root.toString(),
                    List.copyOf(bundleSchemas),
                    List.copyOf(bundleTemplates),
                    List.copyOf(bundleExamples),
                    List.copyOf(bundleInvalid)
            ));
        }

        A2uiResourceIndex.Index result = new A2uiResourceIndex.Index(
                List.copyOf(roots),
                List.copyOf(schemas),
                List.copyOf(templates),
                List.copyOf(examples),
                List.copyOf(invalidJsonFiles),
                bundleIndexes,
                catalogMeta
        );
        log.info("a2ui resources indexed: roots={}, schemas={}, templates={}, examples={}, invalid={}, catalogMeta={}",
                result.roots().size(), result.schemas().size(), result.templates().size(),
                result.examples().size(), result.invalidJsonFiles().size(), result.catalogMeta().size());
        return result;
    }

    public static A2uiResourceIndex.Index filteredIndex(String bundleId) {
        return filterIndex(index(), bundleId);
    }

    public static A2uiResourceIndex.Index filterIndex(A2uiResourceIndex.Index source, String bundleId) {
        if (bundleId == null || bundleId.isBlank()) {
            return source;
        }
        List<A2uiResourceIndex.BundleIndex> bundles = source.bundles().stream()
                .filter(b -> bundleId.equals(b.id()) || b.id().startsWith(bundleId + "/"))
                .toList();
        Set<String> schemas = new LinkedHashSet<>();
        Set<String> templates = new LinkedHashSet<>();
        Set<String> examples = new LinkedHashSet<>();
        Set<String> invalidJsonFiles = new LinkedHashSet<>();
        for (A2uiResourceIndex.BundleIndex bundle : bundles) {
            schemas.addAll(bundle.schemas());
            templates.addAll(bundle.templates());
            examples.addAll(bundle.examples());
            invalidJsonFiles.addAll(bundle.invalidJsonFiles());
        }
        return new A2uiResourceIndex.Index(
                bundles.stream().map(A2uiResourceIndex.BundleIndex::root).toList(),
                List.copyOf(schemas),
                List.copyOf(templates),
                List.copyOf(examples),
                List.copyOf(invalidJsonFiles),
                bundles,
                source.catalogMeta()
        );
    }

    public static A2uiResourceIndex.Index filterIndexByAgent(A2uiResourceIndex.Index source, AgentInfo agent) {
        if (agent == null) {
            return source;
        }
        List<String> templates = source.templates().stream()
                .filter(path -> isAllowedTemplateForAgent(agent, path))
                .toList();
        Set<String> templateSet = new HashSet<>(templates);
        List<A2uiResourceIndex.BundleIndex> bundles = source.bundles().stream()
                .map(bundle -> new A2uiResourceIndex.BundleIndex(
                        bundle.id(),
                        bundle.root(),
                        bundle.schemas(),
                        bundle.templates().stream().filter(templateSet::contains).toList(),
                        bundle.examples(),
                        bundle.invalidJsonFiles()
                ))
                .toList();
        return new A2uiResourceIndex.Index(
                source.roots(),
                source.schemas(),
                templates,
                source.examples(),
                source.invalidJsonFiles(),
                bundles,
                source.catalogMeta()
        );
    }

    public static Map<String, Object> toSummary(A2uiResourceIndex.Index index) {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("rootsCount", index.roots().size());
        summary.put("schemasCount", index.schemas().size());
        summary.put("templatesCount", index.templates().size());
        summary.put("examplesCount", index.examples().size());
        summary.put("invalidJsonFilesCount", index.invalidJsonFiles().size());
        summary.put("bundles", index.bundles().stream().map(bundle -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", bundle.id());
            item.put("root", bundle.root());
            item.put("schemasCount", bundle.schemas().size());
            item.put("templatesCount", bundle.templates().size());
            item.put("examplesCount", bundle.examples().size());
            item.put("invalidJsonFilesCount", bundle.invalidJsonFiles().size());
            return item;
        }).toList());
        return summary;
    }

    public static Map<String, Object> toDetail(A2uiResourceIndex.Index index) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("roots", index.roots());
        detail.put("schemas", index.schemas());
        detail.put("templates", index.templates());
        detail.put("examples", index.examples());
        detail.put("invalidJsonFiles", index.invalidJsonFiles());
        detail.put("bundles", index.bundles().stream().map(bundle -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", bundle.id());
            item.put("root", bundle.root());
            item.put("schemas", bundle.schemas());
            item.put("templates", bundle.templates());
            item.put("examples", bundle.examples());
            item.put("invalidJsonFiles", bundle.invalidJsonFiles());
            return item;
        }).toList());
        return detail;
    }

    public static Map<String, Object> withFilterMeta(Map<String, Object> payload, String bundleId) {
        if (bundleId == null || bundleId.isBlank()) {
            return payload;
        }
        Map<String, Object> out = new LinkedHashMap<>(payload);
        out.put("bundleId", bundleId);
        Object bundles = payload.get("bundles");
        out.put("matchedBundles", bundles instanceof List<?> list ? list.size() : 0);
        return out;
    }

    public static A2uiResourceIndex.TemplateLookup findTemplateByFormId(A2uiResourceIndex.Index index, String formId) {
        for (A2uiResourceIndex.BundleIndex bundle : index.bundles()) {
            for (String filepath : bundle.templates()) {
                if (templateIdFromPath(filepath).equals(formId)) {
                    return new A2uiResourceIndex.TemplateLookup(filepath, bundle.id(), bundle.root());
                }
            }
        }
        for (String filepath : index.templates()) {
            if (templateIdFromPath(filepath).equals(formId)) {
                return new A2uiResourceIndex.TemplateLookup(filepath, null, null);
            }
        }
        return null;
    }

    public static String templateIdFromPath(String filepath) {
        String base = Path.of(filepath).getFileName().toString();
        return base.replaceAll("(?i)\\.(json|jsonc|ya?ml)$", "");
    }

    private static boolean isAllowedTemplateForAgent(AgentInfo agent, String filepath) {
        if (!AgentResourceAllow.isAllowedA2uiForm(agent, filepath)) {
            return false;
        }
        try {
            A2uiCatalogResolver.CatalogMetaEntry entry = parseCatalogMetaEntry(Path.of(filepath));
            if (entry != null && !AgentResourceAllow.isAllowedA2uiForm(agent, entry.formId())) {
                return false;
            }
        } catch (Exception ignored) {
            // keep path-based decision
        }
        return true;
    }

    private static A2uiResourceIndex.Index emptyIndex() {
        return new A2uiResourceIndex.Index(
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), Map.of());
    }

    private static List<Path> listResourceFiles(Path dir) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(dir, 4)) {
            stream.filter(Files::isRegularFile)
                    .filter(A2uiResourceService::isResourceFile)
                    .sorted(Comparator.comparing(Path::toString))
                    .forEach(files::add);
        } catch (IOException ignored) {
            // caller handles missing dir
        }
        return files;
    }

    private static boolean isResourceFile(Path file) {
        String lower = file.getFileName().toString().toLowerCase();
        if (lower.endsWith("manifest.md") || lower.endsWith("schema.md") || lower.endsWith("preview.md")) {
            return false;
        }
        return lower.endsWith(".json") || lower.endsWith(".jsonc")
                || lower.endsWith(".yaml") || lower.endsWith(".yml");
    }

    private static String resourceKind(Path file, Path root) {
        String rel = root.relativize(file).toString().replace('\\', '/').toLowerCase();
        if (rel.contains("/schemas/") || rel.startsWith("schemas/")) return "schemas";
        if (rel.contains("/templates/") || rel.startsWith("templates/")) return "templates";
        if (rel.contains("/examples/") || rel.startsWith("examples/")) return "examples";
        if (rel.contains("/a2ui/") || !rel.contains("/")) return "templates";
        return "templates";
    }

    private static void addByKind(String kind, String file,
                                  Set<String> schemas, Set<String> templates, Set<String> examples,
                                  Set<String> bundleSchemas, Set<String> bundleTemplates, Set<String> bundleExamples) {
        switch (kind) {
            case "schemas" -> {
                schemas.add(file);
                bundleSchemas.add(file);
            }
            case "examples" -> {
                examples.add(file);
                bundleExamples.add(file);
            }
            default -> {
                templates.add(file);
                bundleTemplates.add(file);
            }
        }
    }

    private static boolean isValidJsonFile(Path file) {
        String lower = file.getFileName().toString().toLowerCase();
        if (lower.endsWith(".yaml") || lower.endsWith(".yml")) {
            return true;
        }
        try {
            String text = Files.readString(file);
            if (text == null || text.isBlank()) {
                return false;
            }
            MAPPER.readTree(text);
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private static A2uiCatalogResolver.CatalogMetaEntry parseCatalogMetaEntry(Path file) {
        try {
            JsonNode root = MAPPER.readTree(file.toFile());
            if (root == null || !root.isObject() || root.get("catalogMeta") == null || !root.get("catalogMeta").isObject()) {
                return null;
            }
            String formId = text(root.get("formId"));
            if (formId == null) {
                formId = templateIdFromPath(file.toString());
            }
            String surfaceId = text(root.get("surfaceId"));
            if (surfaceId == null) surfaceId = formId;
            JsonNode catalogMetaNode = root.get("catalogMeta");
            String mode = text(catalogMetaNode.get("mode"));
            mode = A2uiCatalogResolver.normalizeMode(mode);
            A2uiCatalogResolver.CatalogMeta meta = new A2uiCatalogResolver.CatalogMeta(
                    surfaceId,
                    textOrEmpty(catalogMetaNode.get("description")),
                    parseStringList(catalogMetaNode.get("keywords")),
                    textOrEmpty(catalogMetaNode.get("stage")),
                    text(catalogMetaNode.get("statusCode")),
                    mode
            );
            return new A2uiCatalogResolver.CatalogMetaEntry(formId, meta);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static String text(JsonNode node) {
        if (node == null || node.isNull()) return null;
        String value = node.asText();
        return value != null && !value.isBlank() ? value.trim() : null;
    }

    private static String textOrEmpty(JsonNode node) {
        String value = text(node);
        return value != null ? value : "";
    }

    private static List<String> parseStringList(JsonNode node) {
        if (node == null || !node.isArray()) return List.of();
        List<String> values = new ArrayList<>();
        for (JsonNode item : node) {
            String value = text(item);
            if (value != null) values.add(value);
        }
        return values;
    }
}
