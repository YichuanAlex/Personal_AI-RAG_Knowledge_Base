package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.RestSyncConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 将内网 host:port 映射到 ssh2port 本地转发端口 */
public final class RestForwardEndpointResolver {

    private static final Logger log = LoggerFactory.getLogger(RestForwardEndpointResolver.class);
    private static final Pattern REMOTE = Pattern.compile("^([^:]+):(\\d+)$");

    private final String forwardHost;
    private final Map<String, Integer> remoteToLocalPort;

    RestForwardEndpointResolver(String forwardHost, Map<String, Integer> remoteToLocalPort) {
        this.forwardHost = forwardHost == null || forwardHost.isBlank() ? "127.0.0.1" : forwardHost;
        this.remoteToLocalPort = Map.copyOf(remoteToLocalPort);
    }

    public static RestForwardEndpointResolver disabled() {
        return new RestForwardEndpointResolver("127.0.0.1", Map.of());
    }

    public static RestForwardEndpointResolver load(AgentRTProp props) throws IOException {
        RestSyncConfig sync = props.getRest().getSync();
        if (!sync.isUseForward()) {
            return disabled();
        }
        Path tunnelsFile = resolveTunnelsFile(props, sync.getForwardTunnelsFile());
        Map<String, Integer> map = parseTunnelsFile(tunnelsFile);
        log.info("Rest sync forward enabled: {} remote endpoints from {}", map.size(), tunnelsFile);
        return new RestForwardEndpointResolver(sync.getForwardHost(), map);
    }

    public boolean isEnabled() {
        return !remoteToLocalPort.isEmpty();
    }

    public Optional<String> resolveHttpBase(String address, int port) {
        if (address == null || address.isBlank() || port <= 0) {
            return Optional.empty();
        }
        Integer localPort = remoteToLocalPort.get(remoteKey(address, port));
        if (localPort == null) {
            return Optional.empty();
        }
        return Optional.of(forwardHost + ":" + localPort);
    }

    public String requireHttpBase(String address, int port) {
        return resolveHttpBase(address, port).orElseThrow(() ->
                new IllegalStateException("no ssh forward tunnel for " + remoteKey(address, port)
                        + " (check agentrt.rest.sync.forward-tunnels-file)"));
    }

    static Path resolveTunnelsFile(AgentRTProp props, String configured) {
        if (configured != null && !configured.isBlank()) {
            Path p = Path.of(configured.trim());
            if (!p.isAbsolute()) {
                Path dgRoot = Path.of(props.getDgSpace().getRepoRoot()).normalize();
                Path workspace = dgRoot.getParent() != null && dgRoot.getParent().getParent() != null
                        ? dgRoot.getParent().getParent()
                        : Path.of("").toAbsolutePath();
                p = workspace.resolve(p).normalize();
            }
            if (Files.isRegularFile(p)) {
                return p;
            }
            throw new IllegalStateException("forward tunnels file not found: " + p);
        }
        Path dgRoot = Path.of(props.getDgSpace().getRepoRoot()).normalize();
        Path fallback = dgRoot.getParent() != null && dgRoot.getParent().getParent() != null
                ? dgRoot.getParent().getParent().resolve("devops/scripts/ssh2port/tunnels.yml")
                : Path.of("devops/scripts/ssh2port/tunnels.yml");
        if (Files.isRegularFile(fallback)) {
            return fallback.normalize();
        }
        throw new IllegalStateException("forward tunnels file not found: " + fallback
                + " (set agentrt.rest.sync.forward-tunnels-file)");
    }

    static Map<String, Integer> parseTunnelsFile(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        Map<String, Integer> out = new LinkedHashMap<>();
        Integer localPort = null;
        for (String raw : lines) {
            String line = raw.split("#", 2)[0].strip();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("- name:")) {
                localPort = null;
                continue;
            }
            if (line.startsWith("local_port:")) {
                localPort = Integer.parseInt(line.substring("local_port:".length()).strip());
                continue;
            }
            if (line.startsWith("remote:") && localPort != null) {
                String remote = line.substring("remote:".length()).strip();
                Matcher m = REMOTE.matcher(remote);
                if (m.matches()) {
                    out.put(remoteKey(m.group(1), Integer.parseInt(m.group(2))), localPort);
                }
            }
        }
        return out;
    }

    static String remoteKey(String host, int port) {
        return host.strip() + ":" + port;
    }
}
