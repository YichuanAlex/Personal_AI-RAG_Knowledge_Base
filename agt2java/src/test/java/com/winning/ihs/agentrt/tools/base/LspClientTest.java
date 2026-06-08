package com.winning.ihs.agentrt.tools.base;

import com.winning.ihs.agentrt.tools.lsp.LspClient;
import com.winning.ihs.agentrt.tools.base.ToolInfo;
import com.winning.ihs.agentrt.tools.lsp.LspTool;
import org.junit.jupiter.api.*;

import java.io.File;
import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
    * Tests LspClient and LspTool — currently "not configured" by design
    * When LSP servers are configured, these tests should be updated with mock
    * LSP connections and real operation verification
 */
class LspClientTest {

    @Nested
    class LspClientOperations {

        private LspClient client;

        @BeforeEach
        void setUp() {
            client = new LspClient();
        }

        @Test
        void hasClientsReturnsFalse() {
            assertThat(client.hasClients()).isFalse();
        }

        @Test
        void connectIsNoOp() {
            client.connect("java"); // should not throw
        }

        @Test
        void allOperationsReturnNotConfigured() throws IOException {
            File tmpFile = new File(System.getProperty("java.io.tmpdir"), "lsp_test.txt");
            tmpFile.createNewFile();
            try {
                LspClient.LspPosition pos = new LspClient.LspPosition(tmpFile.getAbsolutePath(), 1, 1);

                assertThat(client.definition(pos).output()).contains("not configured");
                assertThat(client.references(pos).output()).contains("not configured");
                assertThat(client.hover(pos).output()).contains("not configured");
                assertThat(client.documentSymbol(tmpFile.getAbsolutePath()).output()).contains("not configured");
                assertThat(client.workspaceSymbol("test").output()).contains("not configured");
                assertThat(client.implementation(pos).output()).contains("not configured");
                assertThat(client.prepareCallHierarchy(pos).output()).contains("not configured");
                assertThat(client.incomingCalls(pos).output()).contains("not configured");
                assertThat(client.outgoingCalls(pos).output()).contains("not configured");
            } finally {
                tmpFile.delete();
            }
        }

        @Test
        void operationsSetContainsAllNineOperations() {
            assertThat(LspClient.OPERATIONS).containsExactlyInAnyOrder(
                    "goToDefinition", "findReferences", "hover", "documentSymbol",
                    "workspaceSymbol", "goToImplementation", "prepareCallHierarchy",
                    "incomingCalls", "outgoingCalls"
            );
        }
    }

    @Nested
    class LspToolExecution {

        private LspTool lspTool;

        @BeforeEach
        void setUp() {
            lspTool = new LspTool();
        }

        @Test
        void rejectsInvalidOperation() {
            Map<String, Object> result = lspTool.execute("invalidOp", "/tmp/test.txt", 1, 1);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Unknown LSP operation");
        }

        @Test
        void rejectsNullOperation() {
            Map<String, Object> result = lspTool.execute(null, "/tmp/test.txt", 1, 1);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("Unknown");
        }

        @Test
        void rejectsNullFilePath() {
            Map<String, Object> result = lspTool.execute("hover", null, 1, 1);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("required");
        }

        @Test
        void rejectsBlankFilePath() {
            Map<String, Object> result = lspTool.execute("hover", "", 1, 1);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("required");
        }

        @Test
        void rejectsNonExistentFile() {
            Map<String, Object> result = lspTool.execute("hover", "/nonexistent/file/path.txt", 1, 1);
            assertThat(result).containsKey("error");
            assertThat((String) result.get("error")).contains("not found");
        }

        @Test
        void returnsNotConfiguredForExistingFile() throws IOException {
            File tmpFile = new File(System.getProperty("java.io.tmpdir"), "lsp_hover_test.txt");
            tmpFile.createNewFile();
            try {
                Map<String, Object> result = lspTool.execute("hover", tmpFile.getAbsolutePath(), 1, 1);
                assertThat(result).containsKey("title");
                assertThat((String) result.get("title")).contains("hover");
                assertThat(result).containsKey("output");
                assertThat((String) result.get("output")).contains("not configured");
            } finally {
                tmpFile.delete();
            }
        }

        @Test
        void allNineOperationsReturnWithoutException() throws IOException {
            File tmpFile = new File(System.getProperty("java.io.tmpdir"), "lsp_all_ops_test.txt");
            tmpFile.createNewFile();
            try {
                String path = tmpFile.getAbsolutePath();
                for (String op : LspClient.OPERATIONS) {
                    Map<String, Object> result = lspTool.execute(op, path, 1, 1);
                    assertThat(result).containsKey("output");
                    assertThat((String) result.get("title")).contains(op);
                }
            } finally {
                tmpFile.delete();
            }
        }
    }

    @Nested
    class ToolDefinition {

        @Test
        void defineReturnsCorrectToolId() {
            assertThat(LspTool.TOOL_ID).isEqualTo("lsp");
        }

        @Test
        void defineReturnsToolInfo() {
            ToolInfo info = LspTool.define();
            assertThat(info.getId()).isEqualTo("lsp");
            assertThat(info.getDescription()).contains("Language Server Protocol");
        }

        @Test
        void parametersContainAllRequiredFields() {
            ToolInfo info = LspTool.define();
            assertThat(info.getParameters()).contains("operation");
            assertThat(info.getParameters()).contains("filePath");
            assertThat(info.getParameters()).contains("line");
            assertThat(info.getParameters()).contains("character");
        }

        @Test
        void allFourParametersAreRequired() {
            ToolInfo info = LspTool.define();
            String params = info.getParameters();
            assertThat(params).contains("required");
            assertThat(params).contains("\"operation\"");
            assertThat(params).contains("\"filePath\"");
            assertThat(params).contains("\"line\"");
            assertThat(params).contains("\"character\"");
        }
    }
}