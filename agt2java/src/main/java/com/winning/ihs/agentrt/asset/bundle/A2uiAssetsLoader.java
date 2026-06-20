package com.winning.ihs.agentrt.asset.bundle;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.winning.ihs.agentrt.asset.dgspace.DgSpacePaths;
import com.winning.ihs.agentrt.tools.a2ui.A2uiCatalogResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/** 加载 bundle {@code a2ui/} → {@link A2uiSlice}。 */
final class A2uiAssetsLoader {

    private static final Logger log = LoggerFactory.getLogger(A2uiAssetsLoader.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private A2uiAssetsLoader() {}

    static A2uiSlice load(Path bundleRoot, String bundleId) {
        Path a2uiRoot = bundleRoot.resolve(BundleAssetType.A2UI.dirName());
        if (!Files.isDirectory(a2uiRoot)) {
            return A2uiSlice.empty();
        }
        LinkedHashMap<String, A2uiForm> byFormId = new LinkedHashMap<>();
        try (var stream = Files.list(a2uiRoot)) {
            for (Path child : stream.sorted().toList()) {
                if (Files.isRegularFile(child)) {
                    addForm(child, bundleId, byFormId);
                    continue;
                }
                if (!Files.isDirectory(child)) {
                    continue;
                }
                String templateId = child.getFileName().toString();
                if (DgSpacePaths.isHiddenOrSharedDir(templateId)) {
                    continue;
                }
                collectForms(child, templateId, bundleId, byFormId);
            }
        } catch (IOException e) {
            log.warn("Failed to scan a2ui root {}: {}", a2uiRoot, e.getMessage());
        }
        collectForms(a2uiRoot, "root", bundleId, byFormId);
        return new A2uiSlice(a2uiRoot, List.copyOf(byFormId.values()));
    }

    private static void addForm(Path file, String bundleId, LinkedHashMap<String, A2uiForm> byFormId) {
        String lower = file.getFileName().toString().toLowerCase();
        if (!isTemplateExt(lower)) {
            return;
        }
        String templateId = stripExt(file.getFileName().toString());
        putParsed(file, templateId, bundleId, byFormId);
    }

    private static void collectForms(Path dir, String templateId, String bundleId,
                                     LinkedHashMap<String, A2uiForm> byFormId) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (var stream = Files.walk(dir, 3)) {
            for (Path file : stream.filter(Files::isRegularFile).toList()) {
                String lower = file.getFileName().toString().toLowerCase();
                if (lower.endsWith(".md") || !isTemplateExt(lower)) {
                    continue;
                }
                if (lower.endsWith("manifest.md") || lower.endsWith("schema.md") || lower.endsWith("preview.md")) {
                    continue;
                }
                String name = templateId + "/" + dir.relativize(file).toString().replace('\\', '/');
                putParsed(file, name, bundleId, byFormId);
            }
        } catch (IOException e) {
            log.warn("Failed to walk a2ui dir {}: {}", dir, e.getMessage());
        }
    }

    private static void putParsed(Path file, String fallbackFormId, String bundleId,
                                  LinkedHashMap<String, A2uiForm> byFormId) {
        A2uiParsedForm parsed = parseForm(file, fallbackFormId);
        if (parsed == null) {
            return;
        }
        if (byFormId.containsKey(parsed.formId())) {
            return;
        }
        byFormId.put(parsed.formId(), new A2uiForm(parsed.formId(), parsed.meta(), file, bundleId));
    }

    private static A2uiParsedForm parseForm(Path file, String fallbackFormId) {
        try {
            JsonNode root = MAPPER.readTree(file.toFile());
            if (root == null || !root.isObject()) {
                return null;
            }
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
            if (surfaceId == null) {
                surfaceId = formId;
            }
            String mode = null;
            A2uiCatalogResolver.CatalogMeta catalogMeta = null;
            if (catalogMetaNode != null && catalogMetaNode.isObject()) {
                mode = text(catalogMetaNode.get("mode"));
                mode = A2uiCatalogResolver.normalizeMode(mode);
                catalogMeta = new A2uiCatalogResolver.CatalogMeta(
                        surfaceId,
                        textOrEmpty(catalogMetaNode.get("description")),
                        parseStringList(catalogMetaNode.get("keywords")),
                        textOrEmpty(catalogMetaNode.get("stage")),
                        text(catalogMetaNode.get("statusCode")),
                        mode);
            } else {
                A2uiCatalogResolver.normalizeMode(null);
            }
            A2uiCatalogResolver.CatalogMetaEntry metaEntry = catalogMeta != null
                    ? new A2uiCatalogResolver.CatalogMetaEntry(formId, catalogMeta)
                    : null;
            return new A2uiParsedForm(formId, metaEntry);
        } catch (IOException | RuntimeException e) {
            log.debug("Skip a2ui file {}: {}", file, e.getMessage());
            return null;
        }
    }

    private static boolean isTemplateExt(String lower) {
        return lower.endsWith(".json") || lower.endsWith(".yaml") || lower.endsWith(".yml");
    }

    private static String stripExt(String name) {
        String lower = name.toLowerCase();
        if (lower.endsWith(".json")) return name.substring(0, name.length() - 5);
        if (lower.endsWith(".yaml")) return name.substring(0, name.length() - 5);
        if (lower.endsWith(".yml")) return name.substring(0, name.length() - 4);
        return name;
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
