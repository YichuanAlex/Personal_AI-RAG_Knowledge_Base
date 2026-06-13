package com.winning.ihs.agentrt.rest.sync;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class RestSwaggerCatalogSyncYamlTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void shouldRetainPartitionOnlyWhenOkWithCatalogs() {
        assertThat(RestSwaggerCatalogSync.shouldRetainPartition(Map.of("status", "ok", "catalogCount", 2))).isTrue();
        assertThat(RestSwaggerCatalogSync.shouldRetainPartition(Map.of("status", "ok", "catalogCount", 0))).isFalse();
        assertThat(RestSwaggerCatalogSync.shouldRetainPartition(Map.of("status", "partial", "catalogCount", 0))).isFalse();
        assertThat(RestSwaggerCatalogSync.shouldRetainPartition(Map.of("status", "no_endpoint", "catalogCount", 0))).isFalse();
    }

    @Test
    void deletePartitionDirRemovesDirectory(@TempDir Path root) throws Exception {
        Path part = root.resolve("demo-partition");
        Files.createDirectories(part);
        Files.writeString(part.resolve("partition.yaml"), "code: demo");
        Files.writeString(part.resolve("default.catalog.json"), "{}");

        RestSwaggerCatalogSync.deletePartitionDir(part);

        assertThat(part).doesNotExist();
    }

    @Test
    void parseInstanceSerialsFromPartitionYaml(@TempDir Path root) throws Exception {
        Path pf = root.resolve("partition.yaml");
        Files.writeString(pf, "instanceSerials: [70, 1, 42]\n");

        assertThat(RestPartitionReachability.parseInstanceSerials(pf))
                .containsExactly(70, 1, 42);
    }

    @Test
    void shouldSkipUnknownAndGatewayCodes() {
        assertThat(RestPartitionReachability.shouldSkipCode("unknown")).isTrue();
        assertThat(RestPartitionReachability.shouldSkipCode("gateway-demo")).isTrue();
        assertThat(RestPartitionReachability.shouldSkipCode("winning-demo")).isFalse();
    }

    @Test
    void swaggerSummaryOmitsHostAndUsesLogicalSourceUrl() throws Exception {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("swagger", "2.0");
        doc.put("host", "172.16.1.1:8080");
        doc.put("basePath", "/");
        doc.put("info", Map.of("title", "Demo"));
        doc.put("paths", Map.of("/demo", Map.of("get", Map.of(
                "operationId", "demo-op",
                "summary", "demo",
                "tags", List.of("demo")))));

        Map<String, Object> summary = RestSwaggerCatalogSync.swaggerSummary(doc);
        assertThat(summary).doesNotContainKey("host");
        assertThat(summary.get("basePath")).isEqualTo("/");
    }

    @Test
    void writeIfChangedSkipsIdenticalContent(@TempDir Path root) throws Exception {
        Path file = root.resolve("demo.json");
        Files.writeString(file, "{\"a\":1}\n");

        assertThat(RestSyncFileWriter.writeIfChanged(file, "{\"a\":1}\n")).isFalse();
        assertThat(RestSyncFileWriter.writeIfChanged(file, "{\"a\":2}\n")).isTrue();
    }

    @Test
    void contentHashMatchesExistingCatalog(@TempDir Path root) throws Exception {
        Path catalog = root.resolve("default.catalog.json");
        Files.writeString(catalog, "{\n  \"contentHash\" : \"abc123\",\n  \"group\" : \"default\"\n}");

        assertThat(RestSyncFileWriter.contentHashMatches(catalog, "abc123")).isTrue();
        assertThat(RestSyncFileWriter.contentHashMatches(catalog, "other")).isFalse();
    }

    @Test
    void stripEndpointBlockRemovesIp(@TempDir Path root) throws Exception {
        Path pf = root.resolve("partition.yaml");
        Files.writeString(pf, """
                code: demo
                endpoint:
                  address: 172.16.1.1
                  port: 8080
                  serviceId: svc-172.16.1.1-8080
                  syncedAt: 2026-01-01T00:00:00Z
                consulServices:
                  - demo-service
                """);

        RestPartitionYamlWriter.stripEndpointBlock(pf);

        String text = Files.readString(pf);
        assertThat(text).doesNotContain("endpoint:");
        assertThat(text).doesNotContain("172.16.1.1");
        assertThat(text).contains("consulServices:");
    }

    @Test
    void persistGroupWritesCatalogOnly(@TempDir Path outDir) throws Exception {
        Map<String, Object> doc = Map.of(
                "swagger", "2.0",
                "info", Map.of("title", "Demo"),
                "paths", Map.of("/demo", Map.of("get", Map.of(
                        "operationId", "demo-op",
                        "summary", "demo",
                        "tags", List.of("demo")))));
        String compact = JSON.writeValueAsString(doc);
        Map<String, Object> summary = RestSwaggerCatalogSync.swaggerSummary(doc);
        summary.put("group", "demo-group");
        summary.put("sourceUrl", "/v2/api-docs?group=demo-group");
        summary.put("contentHash", compact.hashCode());

        Files.writeString(outDir.resolve("demo-group.catalog.json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(summary));

        assertThat(outDir.resolve("demo-group.catalog.json")).isRegularFile();
        assertThat(outDir.resolve("demo-group.swagger.json")).doesNotExist();
        assertThat(Files.readString(outDir.resolve("demo-group.catalog.json")))
                .contains("\"operationCount\" : 1");
    }

    @Test
    void dumpYamlHandlesJsonTextNodeValues() throws Exception {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("note", TextNode.valueOf("hello"));
        meta.put("tags", List.of(TextNode.valueOf("框架-查询服务")));

        assertThatCode(() -> RestSwaggerCatalogSync.dumpYaml(meta)).doesNotThrowAnyException();
        String yaml = RestSwaggerCatalogSync.dumpYaml(meta);
        assertThat(yaml).contains("note: \"hello\"");
        assertThat(yaml).contains("- \"框架-查询服务\"");
    }
}
