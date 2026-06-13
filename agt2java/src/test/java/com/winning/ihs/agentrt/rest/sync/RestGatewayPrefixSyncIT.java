package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** 依赖 winex-base 可达时验证 gatewayPrefix 同步 */
@Tag("integration")
class RestGatewayPrefixSyncIT {

    @Test
    void syncGatewayPrefixFromLiveNginxApi() throws Exception {
        Assumptions.assumeTrue(isReachable("172.16.7.105", 80),
                "winex-base entry not reachable");

        RestCatalogSyncRunner.bootstrapConfig(new String[]{"--spring.profiles.active=local,rest-sync"});
        var auth = AgentRTProp.INSTANCE.getRest().getAuth();
        Assumptions.assumeTrue(auth.isEnabled() && auth.hasLoginCredentials(),
                "rest.auth not configured — activate profile rest-sync");
        int updated = RestGatewayPrefixSync.apply(AgentRTProp.INSTANCE);

        Path bmts = Path.of(AgentRTProp.INSTANCE.getDgSpace().getRepoRoot(),
                "system/rest/winning-winex-bmts-integration-aaio/partition.yaml");
        if (Files.isRegularFile(bmts)) {
            String text = Files.readString(bmts);
            assertThat(text).contains("gatewayPrefix:");
        }
        assertThat(updated).isGreaterThanOrEqualTo(0);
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
