package com.winning.ihs.agentic.modules.dgspace;

import com.winning.ihs.agentic.common.response.ApiResponse;
import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * 本地数字空间列表 — 扫描 dgspace/agents 与 dgspace/doppel/{user}，
 * 返回智能体/分身清单及「来自中心 / 本地创建」标记（.agent/.synced-from）。
 */
@RestController
@RequestMapping("/api/dgspace-local")
public class DgspaceLocalController {

    private static final Logger log = LoggerFactory.getLogger(DgspaceLocalController.class);

    private final GitDspaceSyncProperties props;
    private final Path dgspaceRepoRoot;

    public DgspaceLocalController(GitDspaceSyncProperties props,
                                  @Value("${agentrt.dgspace.repo-root:./dgspace}") String dgspaceRepoRoot) {
        this.props = props;
        this.dgspaceRepoRoot = Path.of(dgspaceRepoRoot).toAbsolutePath().normalize();
    }

    public record LocalItem(
            String id,
            String name,
            String description,
            String kind,
            boolean syncedFromCenter,
            Map<String, Object> sourceInfo
    ) {}

    @GetMapping("/list")
    public ApiResponse<List<LocalItem>> list(@RequestParam(required = false) String userCode) {
        List<LocalItem> items = new ArrayList<>();
        items.addAll(scanKind("agent", dgspaceAgentsRoot(), null));
        if (userCode != null && !userCode.isBlank()) {
            items.addAll(scanKind("avatar", dgspaceDoppelUserRoot(userCode), userCode));
        } else {
            // 未传 userCode 时扫描所有 doppel 用户
            Path doppelRoot = dgspaceRoot().resolve(props.getUser().getLocal());
            if (Files.isDirectory(doppelRoot)) {
                try (var users = Files.list(doppelRoot)) {
                    users.filter(Files::isDirectory)
                            .filter(p -> !p.getFileName().toString().startsWith("."))
                            .forEach(userDir -> items.addAll(
                                    scanKind("avatar", userDir, userDir.getFileName().toString())));
                } catch (Exception e) {
                    log.warn("Scan doppel users failed: {}", e.getMessage());
                }
            }
        }
        return ApiResponse.ok(items);
    }

    public record SyncedCodes(Set<String> codes, Set<String> avatarCodes) {}

    @GetMapping("/synced-codes")
    public ApiResponse<SyncedCodes> syncedCodes(@RequestParam(required = false) String userCode) {
        Set<String> agentCodes = new LinkedHashSet<>();
        Set<String> avatarCodes = new LinkedHashSet<>();
        collectSynced(dgspaceAgentsRoot(), agentCodes);
        if (userCode != null && !userCode.isBlank()) {
            collectSynced(dgspaceDoppelUserRoot(userCode), avatarCodes);
        } else {
            Path doppelRoot = dgspaceRoot().resolve(props.getUser().getLocal());
            if (Files.isDirectory(doppelRoot)) {
                try (var users = Files.list(doppelRoot)) {
                    users.filter(Files::isDirectory)
                            .filter(p -> !p.getFileName().toString().startsWith("."))
                            .forEach(userDir -> collectSynced(userDir, avatarCodes));
                } catch (Exception ignored) {}
            }
        }
        return ApiResponse.ok(new SyncedCodes(agentCodes, avatarCodes));
    }

    private List<LocalItem> scanKind(String kind, Path root, String userCode) {
        List<LocalItem> items = new ArrayList<>();
        if (!Files.isDirectory(root)) {
            return items;
        }
        try (var dirs = Files.list(root)) {
            dirs.filter(Files::isDirectory)
                    .filter(p -> {
                        String n = p.getFileName().toString();
                        return !n.startsWith(".") && !n.equals("shared");
                    })
                    .forEach(dir -> items.add(buildItem(dir, kind)));
        } catch (Exception e) {
            log.warn("Scan {} under {} failed: {}", kind, root, e.getMessage());
        }
        return items;
    }

    private LocalItem buildItem(Path dir, String kind) {
        String id = dir.getFileName().toString();
        String name = id;
        String description = null;
        Path agentMd = resolveAgentMd(dir);
        if (agentMd != null) {
            try {
                String content = Files.readString(agentMd);
                String[] parsed = parseNameAndDesc(content, id);
                name = parsed[0];
                description = parsed[1];
            } catch (Exception ignored) {}
        }
        Path marker = dir.resolve(".agent/.synced-from");
        boolean synced = Files.exists(marker);
        Map<String, Object> sourceInfo = null;
        if (synced) {
            try {
                sourceInfo = parseSimpleJson(Files.readString(marker));
            } catch (Exception ignored) {}
        }
        return new LocalItem(id, name, description, kind, synced, sourceInfo);
    }

    private void collectSynced(Path root, Set<String> codes) {
        if (!Files.isDirectory(root)) return;
        try (var dirs = Files.list(root)) {
            dirs.filter(Files::isDirectory)
                    .filter(p -> {
                        String n = p.getFileName().toString();
                        return !n.startsWith(".") && !n.equals("shared");
                    })
                    .filter(p -> Files.exists(p.resolve(".agent/.synced-from")))
                    .forEach(p -> codes.add(p.getFileName().toString()));
        } catch (Exception ignored) {}
    }

    private Path resolveAgentMd(Path agentDir) {
        Path agent = agentDir.resolve(".agent");
        if (!Files.isDirectory(agent)) return null;
        Path standard = agent.resolve("agent.md");
        if (Files.exists(standard)) return standard;
        try (var files = Files.list(agent)) {
            return files.filter(p -> p.toString().endsWith(".md") && !p.getFileName().toString().equals(".synced-from.md"))
                    .findFirst().orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    private String[] parseNameAndDesc(String content, String fallback) {
        String name = fallback;
        String desc = null;
        String frontmatter = content;
        if (content.startsWith("---")) {
            int end = content.indexOf("---", 3);
            if (end > 0) frontmatter = content.substring(3, end);
        }
        for (String line : frontmatter.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("display_name:")) {
                name = trimmed.substring("display_name:".length()).trim();
            } else if (trimmed.startsWith("name:") && name.equals(fallback)) {
                name = trimmed.substring("name:".length()).trim();
            } else if (trimmed.startsWith("description:")) {
                desc = trimmed.substring("description:".length()).trim();
            }
        }
        return new String[]{name, desc};
    }

    private Map<String, Object> parseSimpleJson(String json) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (json == null || json.isBlank()) return result;
        String body = json.trim();
        if (body.startsWith("{") && body.endsWith("}")) {
            body = body.substring(1, body.length() - 1);
        }
        for (String pair : body.split(",")) {
            int idx = pair.indexOf(':');
            if (idx < 0) continue;
            String key = pair.substring(0, idx).trim().replace("\"", "");
            String value = pair.substring(idx + 1).trim();
            if (value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length() - 1).replace("\\\"", "\"");
            } else if (value.equals("null")) {
                value = null;
            }
            result.put(key, value);
        }
        return result;
    }

    private Path dgspaceRoot() {
        return dgspaceRepoRoot;
    }

    private Path dgspaceAgentsRoot() {
        return dgspaceRoot().resolve(props.getAgents().getLocal());
    }

    private Path dgspaceDoppelUserRoot(String userCode) {
        return dgspaceRoot().resolve(props.getUser().getLocal()).resolve(userCode);
    }
}
