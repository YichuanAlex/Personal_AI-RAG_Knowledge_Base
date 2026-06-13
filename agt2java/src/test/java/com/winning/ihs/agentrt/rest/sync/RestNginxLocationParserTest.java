package com.winning.ihs.agentrt.rest.sync;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RestNginxLocationParserTest {

    private static final String SAMPLE_BLOCK = """
            location /clinical-config/ {
                proxy_set_header X-SERVER-NAME 'winning-winex-clinical-config-aaio';
                proxy_pass http://winning-cloud-gateway/winning-winex-clinical-config-aaio/;
            }
            """;

    @Test
    void parseBlockExtractsLocationAndServerName() {
        List<RestNginxLocationParser.LocationMapping> mappings =
                RestNginxLocationParser.parseBlocks("winning-winex-bmts-integration-aaio", List.of(SAMPLE_BLOCK));

        assertThat(mappings).hasSize(1);
        assertThat(mappings.get(0).location()).isEqualTo("/clinical-config");
        assertThat(mappings.get(0).serverName()).isEqualTo("winning-winex-clinical-config-aaio");
    }

    @Test
    void resolveSaasPartitionViaConsulServiceMatch() {
        Map<String, List<RestNginxLocationParser.LocationMapping>> index = new LinkedHashMap<>();
        index.put("winning-saas-aaio", List.of(
                new RestNginxLocationParser.LocationMapping(
                        "winning-saas-aaio", "/groupmanagement", "winning-winex-groupmanagement"),
                new RestNginxLocationParser.LocationMapping(
                        "winning-saas-aaio", "/group", "winning-group-management")
        ));

        assertThat(RestNginxLocationParser.resolvePrefix(
                "winning-saas-aaio",
                "winning-saas-aaio",
                List.of("winning-saas-aaio", "winning-winex-groupmanagement"),
                index)).isEqualTo("/groupmanagement");
    }

    @Test
    void resolveCollectsMultipleConsulServicePrefixes() {
        Map<String, List<RestNginxLocationParser.LocationMapping>> index = new LinkedHashMap<>();
        index.put("winning-winex-finance-insurance-aaio", List.of(
                new RestNginxLocationParser.LocationMapping(
                        "winning-winex-finance-insurance-aaio", "/finance-insurance", "winning-bas-finance-insurance"),
                new RestNginxLocationParser.LocationMapping(
                        "winning-winex-finance-insurance-aaio", "/finance-micf", "winning-bas-finance-micf")
        ));

        assertThat(RestNginxLocationParser.resolvePrefixes(
                "winning-winex-finance-insurance-aaio",
                "winning-winex-finance-insurance-aaio",
                List.of("winning-bas-finance-insurance", "winning-bas-finance-micf"),
                index)).containsExactly("/finance-insurance", "/finance-micf");
        assertThat(RestNginxLocationParser.resolvePrefix(
                "winning-winex-finance-insurance-aaio",
                "winning-winex-finance-insurance-aaio",
                List.of("winning-bas-finance-insurance", "winning-bas-finance-micf"),
                index)).isEqualTo("/finance-insurance");
    }

    @Test
    void resolvePrefersPartitionCodeMatch() {
        Map<String, List<RestNginxLocationParser.LocationMapping>> index = new LinkedHashMap<>();
        index.put("winning-winex-bmts-integration-aaio", List.of(
                new RestNginxLocationParser.LocationMapping(
                        "winning-winex-bmts-integration-aaio", "/mras-admin", "winning-winex-mras-clinical-admin"),
                new RestNginxLocationParser.LocationMapping(
                        "winning-winex-bmts-integration-aaio", "/clinical-config", "winning-winex-clinical-config-aaio"),
                new RestNginxLocationParser.LocationMapping(
                        "winning-winex-bmts-integration-aaio", "/base", "winning-bas-mdm-login")
        ));

        assertThat(RestNginxLocationParser.resolvePrefixes(
                "winning-winex-bmts-integration-aaio",
                "winning-winex-bmts-integration-aaio",
                List.of("winning-winex-bmts-integration-aaio", "winning-bas-mdm-login"),
                index)).containsExactly("/mras-admin", "/clinical-config");
        assertThat(RestNginxLocationParser.resolvePrefix(
                "winning-winex-clinical-config-aaio",
                List.of("winning-winex-clinical-config-aaio"),
                index)).isEqualTo("/clinical-config");
        assertThat(RestNginxLocationParser.resolvePrefix(
                "winning-winex-ipt-std-fhir-pbc",
                List.of("winning-ias-fhir-base", "winning-winex-ipt-std-fhir-pbc"),
                index)).isEmpty();
    }

    @Test
    void updateGatewayPrefixWritesOnlyWhenChanged(@TempDir Path root) throws Exception {
        Path pf = root.resolve("partition.yaml");
        Files.writeString(pf, """
                code: demo
                gatewayPrefix: ""
                swaggerPath: /v2/api-docs
                """);

        assertThat(RestPartitionYamlWriter.updateGatewayPrefixes(
                pf, "/clinical-config", List.of("/clinical-config", "/mras-admin"))).isTrue();
        String text = Files.readString(pf);
        assertThat(text).contains("gatewayPrefix: \"/clinical-config\"");
        assertThat(text).contains("gatewayPrefixes:");
        assertThat(text).contains("  - /clinical-config");
        assertThat(RestPartitionYamlWriter.updateGatewayPrefixes(
                pf, "/clinical-config", List.of("/clinical-config", "/mras-admin"))).isFalse();
    }
}
