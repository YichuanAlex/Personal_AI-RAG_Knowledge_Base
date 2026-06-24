package com.winning.ihs.agentrt.asset.bundle;

import java.nio.file.Path;
import java.util.List;

/** A2UI 资源切片 — {@code a2ui/} 目录根路径与全部 {@link A2uiForm}。 */
public final class A2uiSlice {

    private final Path root;
    private final List<A2uiForm> forms;

    public A2uiSlice(Path root, List<A2uiForm> forms) {
        this.root = root;
        this.forms = List.copyOf(forms);
    }

    public static A2uiSlice empty() {
        return new A2uiSlice(null, List.of());
    }

    public Path root() { return root; }

    public List<A2uiForm> forms() { return forms; }
}
