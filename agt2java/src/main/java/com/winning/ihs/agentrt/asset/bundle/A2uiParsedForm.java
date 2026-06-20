package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.tools.a2ui.A2uiCatalogResolver.CatalogMetaEntry;

/** A2UI 文件解析中间结果 — 仅供 {@link A2uiAssetsLoader} 使用。 */
final class A2uiParsedForm {

    private final String formId;
    private final CatalogMetaEntry meta;

    A2uiParsedForm(String formId, CatalogMetaEntry meta) {
        this.formId = formId;
        this.meta = meta;
    }

    String formId() { return formId; }

    CatalogMetaEntry meta() { return meta; }
}
