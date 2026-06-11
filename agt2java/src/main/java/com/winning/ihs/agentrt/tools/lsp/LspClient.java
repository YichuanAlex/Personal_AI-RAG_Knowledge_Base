package com.winning.ihs.agentrt.tools.lsp;

import java.util.Set;

/**
 * Minimal LSP client — mirrors the TS {@code LSP} facade module structure.
 *
 * Currently returns "LSP not configured" for all operations. When LSP server
 * binaries are configured (per-language), only this class needs to be enhanced.
 *
 * API surface mirrors TS LspOperations:
 * {@code definition, references, hover, documentSymbol, workspaceSymbol,
 * implementation, prepareCallHierarchy, incomingCalls, outgoingCalls}
 */
public class LspClient {

    public LspClient() { INSTANCE = this; }
    public static volatile LspClient INSTANCE;

    /** 已知 LSP 操作集合 — 用于操作名称校验 */
    public static final Set<String> OPERATIONS = Set.of(
            "goToDefinition", "findReferences", "hover", "documentSymbol",
            "workspaceSymbol", "goToImplementation", "prepareCallHierarchy",
            "incomingCalls", "outgoingCalls"
    );

    /** LSP 位置 — 格式为 "filePath:line:character"，用于操作特定的上下文 */
    public record LspPosition(String filePath, int line, int character) {}

    /**
     * Connect/initialize LSP server for a language.
     * Currently a no-op — LSP servers are not yet configured.
     */
    public void connect(String language) {
        // no-op: LSP not configured
    }

    public boolean hasClients() {
        return false;
    }

    public LspResult definition(LspPosition position) {
        return notConfigured("goToDefinition", position.filePath);
    }

    public LspResult references(LspPosition position) {
        return notConfigured("findReferences", position.filePath);
    }

    public LspResult hover(LspPosition position) {
        return notConfigured("hover", position.filePath);
    }

    public LspResult documentSymbol(String filePath) {
        return notConfigured("documentSymbol", filePath);
    }

    public LspResult workspaceSymbol(String query) {
        return new LspResult("workspaceSymbol", "LSP not configured — workspace symbol search unavailable for: " + query);
    }

    public LspResult implementation(LspPosition position) {
        return notConfigured("goToImplementation", position.filePath);
    }

    public LspResult prepareCallHierarchy(LspPosition position) {
        return notConfigured("prepareCallHierarchy", position.filePath);
    }

    public LspResult incomingCalls(LspPosition position) {
        return notConfigured("incomingCalls", position.filePath);
    }

    public LspResult outgoingCalls(LspPosition position) {
        return notConfigured("outgoingCalls", position.filePath);
    }

    private LspResult notConfigured(String operation, String filePath) {
        return new LspResult(operation,
                "LSP server is not configured for " + filePath
                        + ". To enable, configure language servers and restart.");
    }

    /** 结构化 LSP 结果 — 对应 TS LspOperations 的 JSON 输出格式 */
    public record LspResult(String operation, String output) {}
}