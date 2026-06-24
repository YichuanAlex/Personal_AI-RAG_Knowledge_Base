package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.tools.a2ui.A2uiCatalogResolver.CatalogMetaEntry;

import java.nio.file.Path;

/** A2UI 模板条目 — formId、catalog 元数据与模板文件路径。 */
public final class A2uiForm {

    private final String formId;
    private final CatalogMetaEntry meta;
    private final Path file;
    private final String bundleId;

    public A2uiForm(String formId, CatalogMetaEntry meta, Path file, String bundleId) {
        this.formId = formId;
        this.meta = meta;
        this.file = file;
        this.bundleId = bundleId;
    }

    public String formId() { return formId; }

    public CatalogMetaEntry meta() { return meta; }

    public Path file() { return file; }

    public String bundleId() { return bundleId; }
}
