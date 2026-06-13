package com.winning.ihs.agentrt.rest.sync;

import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.rest.loader.RestResourcePaths;
import com.winning.ihs.agentrt.rest.loader.RestToolService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/** Consul → dgspace/system/rest/api 同步 + Catalog 变更热加载 */
@Component
public class RestCatalogSyncService implements SchedulingConfigurer, ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(RestCatalogSyncService.class);

    public static volatile RestCatalogSyncService INSTANCE;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile String lastFingerprint = "";
    private volatile Instant lastSyncAt;
    private volatile String lastSyncMessage = "";

    public RestCatalogSyncService() {
        INSTANCE = this;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (!shouldSync(props) || !props.getRest().getSync().isOnStartup()) {
            return;
        }
        log.info("Rest catalog sync scheduled on startup (async)");
        syncAsync();
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (!shouldSync(props)) {
            log.info("Rest catalog sync scheduler skipped (rest.sync/consul not enabled)");
            return;
        }
        long intervalMs = Math.max(60_000L, props.getRest().getSync().getIntervalMinutes() * 60_000L);
        registrar.addFixedDelayTask(new IntervalTask(this::syncAsync, intervalMs, 120_000L));
        log.info("Rest catalog sync scheduler started (intervalMs={})", intervalMs);
    }

    public void syncAsync() {
        if (!shouldSync(AgentRTProp.INSTANCE)) {
            return;
        }
        CompletableFuture.runAsync(this::syncSafely);
    }

    public SyncReport syncSafely() {
        if (!running.compareAndSet(false, true)) {
            return SyncReport.skipped("sync already running");
        }
        try {
            return syncNow();
        } catch (Exception e) {
            log.error("Rest catalog sync failed: {}", e.getMessage(), e);
            lastSyncMessage = e.getMessage();
            return SyncReport.failed(e.getMessage());
        } finally {
            running.set(false);
        }
    }

    public SyncReport syncNow() throws Exception {
        AgentRTProp props = AgentRTProp.INSTANCE;
        if (!shouldSync(props)) {
            return SyncReport.skipped("rest sync disabled");
        }
        String before = readFingerprint(props);
        log.info("Rest catalog sync started (fingerprint before={})", abbrev(before));

        if (props.getRest().getSync().isDiscoverPartitions()) {
            RestConsulPartitionDiscovery.discover(props);
        }
        if (props.getRest().getSync().isSyncGatewayPrefix()) {
            RestGatewayPrefixSync.apply(props);
        }
        RestSwaggerCatalogSync.SyncSummary summary = new RestSwaggerCatalogSync(props).syncAll();

        String after = readFingerprint(props);
        boolean changed = !after.equals(before);
        if (changed && RestToolService.INSTANCE != null) {
            RestToolService.INSTANCE.reload();
            log.info("Rest catalog hot-reloaded after sync");
        }
        lastFingerprint = after;
        lastSyncAt = Instant.now();
        lastSyncMessage = summary.okCount() + "/" + summary.totalCount() + " partitions ok";
        log.info("Rest catalog sync finished: {}, changed={}", lastSyncMessage, changed);
        return new SyncReport(true, changed, lastSyncMessage, lastSyncAt);
    }

    public static boolean shouldSync(AgentRTProp props) {
        return props.isRestEnabled()
                && props.getRest().getSync().isEnabled()
                && props.getRest().getConsul().isConfigured();
    }

    static String readFingerprint(AgentRTProp props) {
        try {
            Path index = RestResourcePaths.restRoot(props).resolve("sync-index.json");
            if (!Files.isRegularFile(index)) {
                return "";
            }
            byte[] bytes = Files.readAllBytes(index);
            return sha256(bytes);
        } catch (Exception e) {
            return "";
        }
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static String abbrev(String s) {
        if (s == null || s.length() <= 12) {
            return s;
        }
        return s.substring(0, 12) + "...";
    }

    public Instant getLastSyncAt() {
        return lastSyncAt;
    }

    public String getLastSyncMessage() {
        return lastSyncMessage;
    }

    public record SyncReport(boolean ran, boolean catalogChanged, String message, Instant at) {
        static SyncReport skipped(String msg) {
            return new SyncReport(false, false, msg, null);
        }

        static SyncReport failed(String msg) {
            return new SyncReport(true, false, msg, Instant.now());
        }
    }
}
