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
        summary.put("sourceUrl", "http://127.0.0.1:8080/v2/api-docs?group=demo-group");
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
