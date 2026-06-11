package com.winning.ihs.agentrt.core.agt2ui;

import com.winning.ihs.agentrt.tools.interact.A2uiCatalogResolver;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A2UI 资源索引结构 — mirrors TS A2uiResourceIndex / A2uiBundleIndex. */
public final class A2uiResourceIndex {

    private A2uiResourceIndex() {}

    public record BundleIndex(
            String id,
            String root,
            List<String> schemas,
            List<String> templates,
            List<String> examples,
            List<String> invalidJsonFiles
    ) {}

    public record Index(
            List<String> roots,
            List<String> schemas,
            List<String> templates,
            List<String> examples,
            List<String> invalidJsonFiles,
            List<BundleIndex> bundles,
            Map<String, A2uiCatalogResolver.CatalogMeta> catalogMeta
    ) {}

    public record TemplateLookup(String filepath, String bundleId, String bundleRoot) {}
}
