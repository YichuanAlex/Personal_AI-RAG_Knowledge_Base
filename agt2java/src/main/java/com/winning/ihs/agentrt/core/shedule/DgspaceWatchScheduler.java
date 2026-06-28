package com.winning.ihs.agentrt.core.shedule;

import com.winning.ihs.agentrt.asset.agent.AgentService;
import com.winning.ihs.agentrt.asset.avatar.AvatarService;
import com.winning.ihs.agentrt.asset.bundle.RuntimeAssetsLoader;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import com.winning.ihs.agentrt.asset.space.ContentKind;
import com.winning.ihs.agentrt.asset.space.DgspaceService;
import com.winning.ihs.agentrt.chat.resolve.BuiltinJobRegistry;
import com.winning.ihs.agentrt.core.config.AgentRTProp;
import com.winning.ihs.agentrt.core.config.DgSpaceSyncConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * dgspace 本地资产文件指纹定时扫描调度器。
 *
 * <p>周期性 walk {@code agents/doppel/groups/system} 入口文件（{@code agent.md} /
 * {@code seat.yaml} / {@code group.yaml} 等），比对 {@code mtime+size} 指纹，
 * 按最小范围 invalidate 缓存（用户/群组/agent 粒度），避免无变化时全量 reload 的开销。
 *
 * <p>与 {@link BundlePullScheduler} 互补：
 * <ul>
 *   <li>Git 同步场景（{@code git_enabled=true}）由 pull 触发 {@code DgspaceService.reload()}；</li>
 *   <li>本地编辑器/外部工具直接改 dgspace 文件，由本调度器检测并按粒度失效缓存。</li>
 * </ul>
 *
 * <p>默认开启（{@code agentrt.dgspace.sync.watch-enabled=true}），周期默认 5s。
 * 首次扫描仅建立 baseline，不触发 reload。
 */
@Component
public class DgspaceWatchScheduler implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(DgspaceWatchScheduler.class);

    /** 入口指纹缓存：absolute path → "mtime|size" */
    private final Map<String, String> fingerprint = new HashMap<>();
    private volatile boolean baselineReady = false;

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        AgentRTProp props = AgentRTProp.INSTANCE;
        DgSpaceSyncConfig sync = props.getDgSpace().getSync();
        boolean watchEnabled = sync.isWatchEnabled() && DgspaceService.isEnabled();
        // 注册到 BuiltinJobRegistry（用于 catalog 可观测性，不受 watchEnabled 影响——状态字段反映）
        if (BuiltinJobRegistry.INSTANCE != null) {
            BuiltinJobRegistry.INSTANCE.registerInternal(
                    "internal.dgspace-watch", "fixed_delay",
                    "fixed_delay:" + sync.getWatchIntervalSeconds() + "s",
                    watchEnabled);
        }
        if (!watchEnabled) {
            log.info("Dgspace watch scheduler skipped (watchEnabled={} dgspaceEnabled={})",
                    sync.isWatchEnabled(), DgspaceService.isEnabled());
            return;
        }
        long intervalMs = Math.max(2_000L, sync.getWatchIntervalSeconds() * 1000L);
        registrar.addFixedDelayTask(new IntervalTask(this::tick, intervalMs, 15_000L));
        log.info("Dgspace watch scheduler started (intervalMs={})", intervalMs);
    }

    private void tick() {
        try {
            DgspaceService svc = DgspaceService.INSTANCE;
            if (svc == null || !DgspaceService.isEnabled()) {
                return;
            }
            Map<String, String> current = scanFingerprint(svc);
            if (!baselineReady) {
                fingerprint.clear();
                fingerprint.putAll(current);
                baselineReady = true;
                log.debug("Dgspace watch baseline established: {} entries", current.size());
                return;
            }
            DiffResult diff = diff(current, fingerprint, svc);
            if (diff.isEmpty()) {
                return;
            }
            applyDiff(svc, diff);
            fingerprint.clear();
            fingerprint.putAll(current);
            log.info("Dgspace watch detected changes: agents={} groups={} users={} system={}",
                    diff.agentsChanged, diff.groupsChanged, diff.affectedUsers.size(), diff.systemChanged);
        } catch (Exception e) {
            log.warn("Dgspace watch tick failed: {}", e.getMessage());
        }
    }

    // ── 扫描入口 ────────────────────────────────────────────
    // agents:  agents/*/.agent/agent.md
    // doppel:  doppel/{user}/*/.agent/agent.md
    // groups:  groups/*/group.yaml + groups/*/.agent/group.md + groups/*/.agent/seats/*/seat.yaml
    // system:  system/{skills,rest,mcp,a2ui,jobs}/**/*.{yaml,yml,md}（深度 ≤2）
    private Map<String, String> scanFingerprint(DgspaceService svc) {
        Map<String, String> map = new HashMap<>();
        scanAgents(svc, map);
        scanDoppel(svc, map);
        scanGroups(svc, map);
        scanSystem(svc, map);
        return map;
    }

    private void scanAgents(DgspaceService svc, Map<String, String> map) {
        Path root = svc.contentRoot(ContentKind.AGENTS);
        if (!Files.isDirectory(root)) return;
        try (Stream<Path> dirs = Files.list(root).filter(Files::isDirectory)) {
            dirs.forEach(d -> addFingerprint(map, d.resolve(".agent/agent.md")));
        } catch (Exception e) {
            log.debug("scanAgents failed: {}", e.getMessage());
        }
    }

    private void scanDoppel(DgspaceService svc, Map<String, String> map) {
        Path doppelRoot = svc.contentRoot(ContentKind.DOPPEL);
        if (!Files.isDirectory(doppelRoot)) return;
        try (Stream<Path> users = Files.list(doppelRoot).filter(Files::isDirectory)) {
            users.forEach(userDir -> {
                try (Stream<Path> avatars = Files.list(userDir).filter(Files::isDirectory)) {
                    avatars.forEach(av -> addFingerprint(map, av.resolve(".agent/agent.md")));
                } catch (Exception ignore) {}
            });
        } catch (Exception e) {
            log.debug("scanDoppel failed: {}", e.getMessage());
        }
    }

    private void scanGroups(DgspaceService svc, Map<String, String> map) {
        Path root = svc.contentRoot(ContentKind.GROUP);
        if (!Files.isDirectory(root)) return;
        try (Stream<Path> dirs = Files.list(root).filter(Files::isDirectory)) {
            dirs.forEach(g -> {
                addFingerprint(map, g.resolve("group.yaml"));
                addFingerprint(map, g.resolve(".agent/group.md"));
                Path seats = g.resolve(".agent/seats");
                if (Files.isDirectory(seats)) {
                    try (Stream<Path> seatDirs = Files.list(seats).filter(Files::isDirectory)) {
                        seatDirs.forEach(s -> addFingerprint(map, s.resolve("seat.yaml")));
                    } catch (Exception ignore) {}
                }
            });
        } catch (Exception e) {
            log.debug("scanGroups failed: {}", e.getMessage());
        }
    }

    private void scanSystem(DgspaceService svc, Map<String, String> map) {
        Path root = svc.contentRoot(ContentKind.SYSTEM);
        if (!Files.isDirectory(root)) return;
        for (String sub : new String[]{"skills", "rest", "mcp", "a2ui", "jobs"}) {
            Path subDir = root.resolve(sub);
            if (!Files.isDirectory(subDir)) continue;
            try (Stream<Path> top = Files.walk(subDir, 2)) {
                top.filter(Files::isRegularFile)
                        .filter(p -> {
                            String name = p.getFileName().toString();
                            return name.endsWith(".yaml") || name.endsWith(".yml") || name.endsWith(".md");
                        })
                        .forEach(p -> addFingerprint(map, p));
            } catch (Exception ignore) {}
        }
    }

    private void addFingerprint(Map<String, String> map, Path p) {
        try {
            BasicFileAttributes attrs = Files.readAttributes(p, BasicFileAttributes.class);
            map.put(p.toAbsolutePath().toString(),
                    attrs.lastModifiedTime().toMillis() + "|" + attrs.size());
        } catch (Exception ignore) {
            // 文件不存在则不加入；消失会被 diff 检测
        }
    }

    // ── diff ────────────────────────────────────────────────
    private DiffResult diff(Map<String, String> current, Map<String, String> last, DgspaceService svc) {
        DiffResult r = new DiffResult();
        Path agentsRoot = svc.contentRoot(ContentKind.AGENTS);
        Path doppelRoot = svc.contentRoot(ContentKind.DOPPEL);
        Path groupsRoot = svc.contentRoot(ContentKind.GROUP);
        Path systemRoot = svc.contentRoot(ContentKind.SYSTEM);

        for (Map.Entry<String, String> e : current.entrySet()) {
            String prev = last.get(e.getKey());
            if (prev == null || !prev.equals(e.getValue())) {
                classify(r, e.getKey(), agentsRoot, doppelRoot, groupsRoot, systemRoot);
            }
        }
        for (String path : last.keySet()) {
            if (!current.containsKey(path)) {
                classify(r, path, agentsRoot, doppelRoot, groupsRoot, systemRoot);
            }
        }
        return r;
    }

    private void classify(DiffResult r, String pathStr,
                          Path agents, Path doppel, Path groups, Path system) {
        Path p = Path.of(pathStr);
        if (startsWith(p, doppel)) {
            Path rel = doppel.relativize(p);
            if (rel.getNameCount() >= 1) {
                r.affectedUsers.add(rel.getName(0).toString());
            }
        } else if (startsWith(p, agents)) {
            r.agentsChanged = true;
        } else if (startsWith(p, groups)) {
            r.groupsChanged = true;
        } else {
            r.systemChanged = true; // system 或未知路径兜底
        }
    }

    private static boolean startsWith(Path p, Path prefix) {
        return p.toAbsolutePath().startsWith(prefix.toAbsolutePath());
    }

    // ── 应用变更 ────────────────────────────────────────────
    private void applyDiff(DgspaceService svc, DiffResult diff) {
        // system 变化走全量 reload（system 影响 all bundle）
        if (diff.systemChanged) {
            svc.reload();
            return;
        }
        if (diff.agentsChanged && AgentService.INSTANCE != null) {
            AgentService.INSTANCE.invalidateAgentRegistry();
            AgentService.INSTANCE.listAgents(); // 触发 ensureScanned 重扫
        }
        if (diff.groupsChanged) {
            GroupRegistry.reload();
        }
        for (String userId : diff.affectedUsers) {
            try {
                // invalidateUser 清 AvatarRegistry 用户条目；
                // ensureUserLoaded 重新 loadFromDisk（内部会调 RuntimeAssetsLoader.invalidateForUserCode）
                AvatarService.invalidateUser(userId);
                AvatarService.ensureUserLoaded(userId);
                log.info("Dgspace watch hot-reload avatar user={}", userId);
            } catch (Exception e) {
                log.warn("Dgspace watch reload avatar user={} failed: {}", userId, e.getMessage());
            }
        }
    }

    private static class DiffResult {
        boolean agentsChanged;
        boolean groupsChanged;
        boolean systemChanged;
        final Set<String> affectedUsers = new LinkedHashSet<>();

        boolean isEmpty() {
            return !agentsChanged && !groupsChanged && !systemChanged && affectedUsers.isEmpty();
        }
    }
}
