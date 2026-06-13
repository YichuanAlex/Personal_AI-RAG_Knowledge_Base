package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * REST Catalog 全量同步集成测试 — 分区发现 + gateway 前缀 + Swagger。
 * <p>
 * 运行（需内网 Consul / winex-base 可达，约 5–15 分钟）：
 * <pre>
 *   mvn test -Dtest=RestCatalogFullSyncIT -Dspring.profiles.active=local,rest-sync
 * </pre>
 * 配置见 {@code application-rest-sync.properties}（profile {@code rest-sync}）。
 */
@Tag("integration")
class RestCatalogFullSyncIT {

    private static final String PROFILES = "local,rest";

    @Test
    @Timeout(value = 30, unit = TimeUnit.MINUTES)
    void syncDiscoverGatewayPrefixAndSwagger() throws Exception {
        Assumptions.assumeTrue(isReachable("172.16.7.104", 8500), "Consul not reachable");
        Assumptions.assumeTrue(isReachable("172.16.7.105", 80), "winex-base not reachable");

        RestCatalogSyncRunner.bootstrapConfig(new String[]{"--spring.profiles.active=" + PROFILES});
        AgentRTProp props = AgentRTProp.INSTANCE;
        Assumptions.assumeTrue(RestCatalogSyncService.shouldSync(props), "rest sync not enabled in config");

        RestCatalogFullSync.Result result = RestCatalogFullSync.run(props);

        assertThat(result.partitionsDiscovered()).isGreaterThan(0);
        if (props.getRest().getSync().isSyncGatewayPrefix()) {
            assertThat(result.gatewayPrefixesUpdated()).isGreaterThan(0);
        }
        assertThat(result.swagger().okCount()).isGreaterThan(0);
        assertThat(result.swagger().totalCount()).isGreaterThan(0);

        Path restRoot = Path.of(props.getDgSpace().getRepoRoot(), "system/rest");
        assertThat(restRoot).isDirectory();
        assertThat(restRoot.resolve("sync-index.json")).isRegularFile();

        Path encounter = restRoot.resolve("winning-winex-encounter-basic-aaio/partition.yaml");
        if (Files.isRegularFile(encounter)) {
            String yaml = Files.readString(encounter);
            assertThat(yaml).contains("gatewayPrefix:");
            assertThat(yaml).doesNotContain("gatewayPrefix: \"\"");
        }
        try (var stream = Files.list(restRoot)) {
            long withCatalog = stream
                    .filter(Files::isDirectory)
                    .filter(dir -> Files.isRegularFile(dir.resolve("default.catalog.json")))
                    .count();
            assertThat(withCatalog).isGreaterThan(0);
        }
    }

    private static boolean isReachable(String host, int port) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
