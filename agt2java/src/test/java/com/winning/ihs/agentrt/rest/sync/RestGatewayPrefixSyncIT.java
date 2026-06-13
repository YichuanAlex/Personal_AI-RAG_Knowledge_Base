package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** 依赖 winex-base 入口可达时验证 gatewayPrefix 同步 */
class RestGatewayPrefixSyncIT {

    @Test
    void syncGatewayPrefixFromLiveNginxApi() throws Exception {
        Assumptions.assumeTrue(isReachable("172.16.7.105", 80),
                "winex-base entry not reachable");

        RestCatalogSyncRunner.bootstrapConfig(new String[]{"--spring.profiles.active=local"});
        var auth = AgentRTProp.INSTANCE.getRest().getAuth();
        if (!auth.hasLoginCredentials()) {
            auth.setEnabled(true);
            auth.setAutoLogin(true);
            auth.setLoginUrl("http://172.16.7.105/base");
            auth.setUsername("cs004");
            auth.setPassword("1");
            auth.setPlaintextCredentials(true);
            auth.setCurrentOrgId("993798");
            auth.setOrgName("湖滨测试");
            auth.setHospitalSoid("991827");
        }
        Assumptions.assumeTrue(auth.isEnabled() && auth.hasLoginCredentials(),
                "rest.auth not configured");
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
