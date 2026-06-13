package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.autoconfigure.AgentRTEnvironmentInitializer;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * 命令行触发 REST Catalog 全量同步。
 * <pre>
 *   mvn -q compile exec:java -Dexec.mainClass=com.winning.ihs.agentrt.rest.sync.RestCatalogSyncRunner
 * </pre>
 */
public final class RestCatalogSyncRunner {

    private static final Logger log = LoggerFactory.getLogger(RestCatalogSyncRunner.class);

    private RestCatalogSyncRunner() {}

    public static void main(String[] args) throws Exception {
        bootstrapConfig(args);
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (!RestCatalogSyncService.shouldSync(props)) {
            System.err.println("Rest sync disabled: check rest.enabled, rest.sync.enabled, rest.consul");
            System.exit(1);
        }
        log.info("Rest catalog sync runner started");
        log.info("Consul: {}", props.getRest().getConsul().baseUrl());
        log.info("Output: {}/system/rest", props.getDgSpace().getRepoRoot());

        if (props.getRest().getSync().isDiscoverPartitions()) {
            int partitions = RestConsulPartitionDiscovery.discover(props);
            log.info("Consul partition discovery done: {} partitions", partitions);
        }
        if (props.getRest().getSync().isSyncGatewayPrefix()) {
            int prefixes = RestGatewayPrefixSync.apply(props);
            log.info("Gateway prefix sync done: {} partition files updated", prefixes);
        }
        RestSwaggerCatalogSync.SyncSummary summary = new RestSwaggerCatalogSync(props).syncAll();
        log.info("Swagger sync done: {}/{} partitions ok, index={}",
                summary.okCount(), summary.totalCount(), summary.indexFile());
        System.out.println("OK " + summary.okCount() + "/" + summary.totalCount() + " partitions, index=" + summary.indexFile());
    }

    public static void bootstrapConfig(String[] args) throws Exception {
        StandardEnvironment env = new StandardEnvironment();
        String profile = System.getProperty("spring.profiles.active", "local");
        env.setActiveProfiles(profile);
        mergeClasspathProperties(env, "application.properties");
        mergeClasspathProperties(env, "application-" + profile + ".properties");
        for (String arg : args) {
            if (arg.startsWith("--spring.profiles.active=")) {
                profile = arg.substring("--spring.profiles.active=".length()).trim();
                env.setActiveProfiles(profile);
                mergeClasspathProperties(env, "application-" + profile + ".properties");
            }
        }
        AgentRTEnvironmentInitializer.applyAgentRtEnvironment(env);
    }

    private static void mergeClasspathProperties(StandardEnvironment env, String resource) throws Exception {
        try (var in = RestCatalogSyncRunner.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                return;
            }
            Properties props = new Properties();
            props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            Map<String, Object> map = new LinkedHashMap<>();
            for (String name : props.stringPropertyNames()) {
                map.put(name, props.getProperty(name));
            }
            env.getPropertySources().addLast(new MapPropertySource(resource, map));
        }
    }
}
