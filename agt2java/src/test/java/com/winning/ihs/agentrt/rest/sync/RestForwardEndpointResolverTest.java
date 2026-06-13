package com.winning.ihs.agentrt.rest.sync;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class RestForwardEndpointResolverTest {

    @Test
    void parseTunnelsFileMapsRemoteToLocalPort(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("tunnels.yml");
        Files.writeString(file, """
                  - name: rest-biz-gateway
                    local_port: 6071
                    remote: 172.16.9.107:6475
                  - name: test-consul
                    local_port: 6061
                    remote: 172.16.9.104:8500
                """);

        var map = RestForwardEndpointResolver.parseTunnelsFile(file);
        assertThat(map).containsEntry("172.16.9.107:6475", 6071);
        assertThat(map).containsEntry("172.16.9.104:8500", 6061);
    }

    @Test
    void resolveHttpBaseUsesForwardHost() {
        var resolver = new RestForwardEndpointResolver("127.0.0.1", java.util.Map.of("172.16.9.107:6475", 6071));
        assertThat(resolver.resolveHttpBase("172.16.9.107", 6475)).contains("127.0.0.1:6071");
        assertThat(resolver.resolveHttpBase("172.16.9.107", 9999)).isEmpty();
    }
}
