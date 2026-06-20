package com.winning.ihs.agentrt.chat.group;

import com.winning.ihs.agentrt.asset.group.GroupInfo;
import com.winning.ihs.agentrt.asset.group.GroupRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 群组黑板 — {@code groups/{id}/} 下的共享读写区（artifacts / seq）。
 *
 * <ul>
 *   <li>议题与讨论流水见主会话；系统 prompt 注入 {@code current_topic}，不写 goal.md。</li>
 *   <li>{@code artifacts/} 可选成员产出；分配全局单调 {@code seq}。</li>
 * </ul>
 */
public final class GroupBlackboard {

    private static final Logger log = LoggerFactory.getLogger(GroupBlackboard.class);

    private static final Map<String, GroupBlackboard> INSTANCES = new ConcurrentHashMap<>();

    private final Path workspaceRoot;
    private final AtomicLong seq;

    private GroupBlackboard(Path workspaceRoot) {
        this.workspaceRoot = workspaceRoot;
        this.seq = new AtomicLong(loadPersistedSeq(workspaceRoot));
    }

    /** 按 groupId 取黑板（从注册表解析 workspaceRoot）。 */
    public static GroupBlackboard forGroup(String groupId) {
        GroupInfo info = GroupRegistry.get(groupId);
        if (info == null || info.getWorkspaceRoot() == null) return null;
        return forWorkspace(Path.of(info.getWorkspaceRoot()));
    }

    /** 按 workspace 目录取黑板（同目录复用同实例，保证 seq 单调）。 */
    public static GroupBlackboard forWorkspace(Path workspaceRoot) {
        Path normalized = workspaceRoot.toAbsolutePath().normalize();
        return INSTANCES.computeIfAbsent(normalized.toString(), k -> new GroupBlackboard(normalized));
    }

    /** 下一个全局单调序号（线程安全 + 落盘）。 */
    public long nextSeq() {
        long next = seq.incrementAndGet();
        persistSeq(next);
        return next;
    }

    public long currentSeq() {
        return seq.get();
    }

    // ── thread（遗留；讨论已改读主会话）──
    public synchronized void appendThread(String speaker, String content, Map<String, Object> meta) {
        long s = nextSeq();
        StringBuilder sb = new StringBuilder();
        sb.append("\n---\n");
        sb.append("seq: ").append(s).append("  speaker: ").append(speaker)
                .append("  at: ").append(Instant.now()).append("\n");
        if (meta != null && !meta.isEmpty()) {
            sb.append("meta: ").append(meta).append("\n");
        }
        sb.append("\n").append(content == null ? "" : content).append("\n");
        appendFile("thread.md", sb.toString());
    }

    public String readThread() {
        return readFile("thread.md");
    }

    // ── summary ──
    public String readSummary() {
        return readFile("summary.md");
    }

    public void writeSummary(String content) {
        writeFile("summary.md", content);
    }

    // ── artifacts ──
    public Path writeArtifact(String fileName, String content) {
        try {
            Path dir = workspaceRoot.resolve("artifacts");
            Files.createDirectories(dir);
            Path file = dir.resolve(sanitize(fileName));
            Files.writeString(file, content == null ? "" : content);
            return file;
        } catch (IOException e) {
            log.warn("writeArtifact failed {}: {}", fileName, e.getMessage());
            return null;
        }
    }

    public List<String> listArtifacts() {
        Path dir = workspaceRoot.resolve("artifacts");
        if (!Files.isDirectory(dir)) return List.of();
        List<String> names = new ArrayList<>();
        try (var stream = Files.list(dir)) {
            for (Path p : stream.filter(Files::isRegularFile).sorted().toList()) {
                names.add(p.getFileName().toString());
            }
        } catch (IOException e) {
            log.warn("listArtifacts failed: {}", e.getMessage());
        }
        return names;
    }

    // ── helpers ──
    private String readFile(String name) {
        Path file = workspaceRoot.resolve(name);
        if (!Files.isRegularFile(file)) return null;
        try {
            return Files.readString(file);
        } catch (IOException e) {
            return null;
        }
    }

    private void writeFile(String name, String content) {
        try {
            Files.createDirectories(workspaceRoot);
            Files.writeString(workspaceRoot.resolve(name), content == null ? "" : content);
        } catch (IOException e) {
            log.warn("writeFile failed {}: {}", name, e.getMessage());
        }
    }

    private void appendFile(String name, String content) {
        try {
            Files.createDirectories(workspaceRoot);
            Files.writeString(workspaceRoot.resolve(name), content,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            log.warn("appendFile failed {}: {}", name, e.getMessage());
        }
    }

    private static long loadPersistedSeq(Path workspaceRoot) {
        Path seqFile = workspaceRoot.resolve(".seq");
        if (!Files.isRegularFile(seqFile)) return 0L;
        try {
            return Long.parseLong(Files.readString(seqFile).trim());
        } catch (Exception e) {
            return 0L;
        }
    }

    private void persistSeq(long value) {
        try {
            Files.createDirectories(workspaceRoot);
            Files.writeString(workspaceRoot.resolve(".seq"), Long.toString(value));
        } catch (IOException e) {
            log.debug("persistSeq failed: {}", e.getMessage());
        }
    }

    private static String sanitize(String name) {
        if (name == null || name.isBlank()) return "artifact-" + System.nanoTime();
        return name.replaceAll("[/\\\\:*?\"<>|]", "_");
    }
}
