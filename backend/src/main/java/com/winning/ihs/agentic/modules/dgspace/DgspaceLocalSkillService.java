package com.winning.ihs.agentic.modules.dgspace;

import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import com.winning.ihs.agentrt.core.skills.SkillScanner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 扫描本地 dgspace 目录中的 SKILL.md，供技能页「全部 / 已启用 / 试运行」Tab 使用。
 */
@Service
public class DgspaceLocalSkillService {

    private static final Logger log = LoggerFactory.getLogger(DgspaceLocalSkillService.class);

    private final GitDspaceSyncProperties props;
    private final Path dgspaceRepoRoot;
    private final SkillScanner skillScanner;

    public DgspaceLocalSkillService(GitDspaceSyncProperties props,
                                    SkillScanner skillScanner,
                                    @Value("${agentrt.dgspace.repo-root:./dgspace}") String dgspaceRepoRoot) {
        this.props = props;
        this.skillScanner = skillScanner;
        this.dgspaceRepoRoot = Path.of(dgspaceRepoRoot).toAbsolutePath().normalize();
    }

    public record LocalSkillItem(
            String id,
            String name,
            String description,
            String status,
            String scope,
            String source,
            String ownerId,
            List<String> scenes,
            List<String> usedBy,
            String directory
    ) {}

    public List<LocalSkillItem> listSkills(String userCode) {
        LinkedHashMap<String, MutableSkill> merged = new LinkedHashMap<>();

        Path systemSkills = dgspaceRoot().resolve(props.getSystem().getLocal()).resolve("skills");
        scanSkillsDir(systemSkills, "system", null, null, "公共技能", merged);

        if (userCode != null && !userCode.isBlank()) {
            Path userShared = dgspaceDoppelUserRoot(userCode).resolve("shared").resolve("skills");
            scanSkillsDir(userShared, "user", userCode, userCode, "个人技能", merged);
            scanAgentLikeSkills(dgspaceDoppelUserRoot(userCode), "avatar", userCode, "分身技能", merged);
        }

        scanAgentLikeSkills(dgspaceAgentsRoot(), "agent", null, "智能体技能", merged);

        Path groupsRoot = dgspaceRoot().resolve("groups");
        scanAgentLikeSkills(groupsRoot, "group", null, "群组技能", merged);

        return merged.values().stream().map(MutableSkill::toItem).toList();
    }

    private void scanSkillsDir(Path skillsRoot,
                               String source,
                               String ownerId,
                               String usedByLabel,
                               String scope,
                               LinkedHashMap<String, MutableSkill> merged) {
        if (!Files.isDirectory(skillsRoot)) {
            return;
        }
        List<SkillInfo> skills = new ArrayList<>();
        skillScanner.scanForSkills(skillsRoot, source, skills);
        for (SkillInfo skill : skills) {
            if (skill.isUiHidden()) {
                continue;
            }
            mergeSkill(merged, skill, source, ownerId, scope, usedByLabel);
        }
    }

    private void scanAgentLikeSkills(Path root,
                                     String source,
                                     String userCode,
                                     String scope,
                                     LinkedHashMap<String, MutableSkill> merged) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (var dirs = Files.list(root)) {
            dirs.filter(Files::isDirectory)
                    .filter(p -> {
                        String n = p.getFileName().toString();
                        return !n.startsWith(".") && !"shared".equals(n);
                    })
                    .forEach(dir -> {
                        Path skillsDir = dir.resolve(".agent").resolve("skills");
                        if (!Files.isDirectory(skillsDir)) {
                            return;
                        }
                        String ownerId = dir.getFileName().toString();
                        String usedByLabel = resolveDisplayName(dir, ownerId);
                        List<SkillInfo> skills = new ArrayList<>();
                        skillScanner.scanForSkills(skillsDir, source + ":" + ownerId, skills);
                        for (SkillInfo skill : skills) {
                            if (skill.isUiHidden()) {
                                continue;
                            }
                            mergeSkill(merged, skill, source, ownerId, scope, usedByLabel);
                        }
                    });
        } catch (Exception e) {
            log.warn("Scan {} skills failed: {}", source, e.getMessage());
        }
    }

    private void mergeSkill(LinkedHashMap<String, MutableSkill> merged,
                            SkillInfo skill,
                            String source,
                            String ownerId,
                            String scope,
                            String usedByLabel) {
        String status = resolveStatus(skill);
        List<String> tags = skill.getMetadata().getTags();
        List<String> agents = skill.getMetadata().getAgents();

        MutableSkill existing = merged.get(skill.getName());
        if (existing == null) {
            MutableSkill created = new MutableSkill(skill, status, scope, source, ownerId);
            if (usedByLabel != null && !usedByLabel.isBlank()) {
                created.usedBy.add(usedByLabel);
            }
            if (!agents.isEmpty()) {
                created.usedBy.addAll(agents);
            }
            if (!tags.isEmpty()) {
                created.scenes.addAll(tags);
            }
            merged.put(skill.getName(), created);
            return;
        }

        existing.merge(status, scope, source, ownerId, usedByLabel, agents, tags);
    }

    private String resolveStatus(SkillInfo skill) {
        String rawStatus = readRawStatus(skill.getDirectory());
        if (rawStatus != null) {
            return mapStatus(rawStatus);
        }
        String name = skill.getName() != null ? skill.getName().toLowerCase(Locale.ROOT) : "";
        if (name.contains("-test") || name.endsWith("test")) {
            return "试运行";
        }
        return "已启用";
    }

    @SuppressWarnings("unchecked")
    private String readRawStatus(String directory) {
        if (directory == null || directory.isBlank()) {
            return null;
        }
        Path skillFile = Path.of(directory).resolve("SKILL.md");
        if (!Files.isRegularFile(skillFile)) {
            return null;
        }
        try {
            String raw = Files.readString(skillFile);
            if (!raw.startsWith("---")) {
                return null;
            }
            int end = raw.indexOf("---", 3);
            if (end < 0) {
                return null;
            }
            Map<String, Object> data = new Yaml().load(raw.substring(3, end).trim());
            if (data == null) {
                return null;
            }
            Object top = data.get("status");
            if (top != null && !String.valueOf(top).isBlank()) {
                return String.valueOf(top);
            }
            Object metaObj = data.get("metadata");
            if (metaObj instanceof Map<?, ?> meta) {
                Object nested = meta.get("status");
                if (nested == null) {
                    nested = meta.get("skill_status");
                }
                if (nested != null && !String.valueOf(nested).isBlank()) {
                    return String.valueOf(nested);
                }
            }
        } catch (Exception ignored) {
            // skip invalid frontmatter
        }
        return null;
    }

    private static String mapStatus(String raw) {
        String value = raw.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "0", "draft", "trial", "test", "试运行", "草稿", "2" -> "试运行";
            case "1", "published", "enabled", "active", "已启用", "已发布", "发布" -> "已启用";
            default -> value.contains("test") || value.contains("trial") || value.contains("draft")
                    ? "试运行"
                    : "已启用";
        };
    }

    private String resolveDisplayName(Path dir, String fallback) {
        Path agentMd = dir.resolve(".agent").resolve("agent.md");
        if (!Files.isRegularFile(agentMd)) {
            agentMd = dir.resolve(".agent").resolve("group.md");
        }
        if (!Files.isRegularFile(agentMd)) {
            return fallback;
        }
        try {
            String content = Files.readString(agentMd);
            if (content.startsWith("---")) {
                int end = content.indexOf("---", 3);
                if (end > 0) {
                    for (String line : content.substring(3, end).split("\n")) {
                        String trimmed = line.trim();
                        if (trimmed.startsWith("display_name:")) {
                            return trimmed.substring("display_name:".length()).trim();
                        }
                        if (trimmed.startsWith("name:")) {
                            return trimmed.substring("name:".length()).trim();
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return fallback;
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

    private static final class MutableSkill {
        private final String id;
        private final String name;
        private final String description;
        private final String directory;
        private String status;
        private String scope;
        private String source;
        private String ownerId;
        private final LinkedHashSet<String> scenes = new LinkedHashSet<>();
        private final LinkedHashSet<String> usedBy = new LinkedHashSet<>();

        private MutableSkill(SkillInfo skill, String status, String scope, String source, String ownerId) {
            this.id = skill.getName();
            this.name = skill.getName();
            this.description = skill.getDescription() != null ? skill.getDescription() : "";
            this.directory = skill.getDirectory();
            this.status = status;
            this.scope = scope;
            this.source = source;
            this.ownerId = ownerId;
        }

        private void merge(String status,
                           String scope,
                           String source,
                           String ownerId,
                           String usedByLabel,
                           List<String> agents,
                           List<String> tags) {
            if ("试运行".equals(status)) {
                this.status = "试运行";
            }
            if (scopePriority(scope) < scopePriority(this.scope)) {
                this.scope = scope;
                this.source = source;
                this.ownerId = ownerId;
            }
            if (usedByLabel != null && !usedByLabel.isBlank()) {
                usedBy.add(usedByLabel);
            }
            usedBy.addAll(agents);
            scenes.addAll(tags);
        }

        private static int scopePriority(String scope) {
            return switch (scope) {
                case "公共技能" -> 0;
                case "个人技能" -> 1;
                case "智能体技能" -> 2;
                case "分身技能" -> 3;
                case "群组技能" -> 4;
                default -> 5;
            };
        }

        private LocalSkillItem toItem() {
            return new LocalSkillItem(
                    id,
                    name,
                    description,
                    status,
                    scope,
                    source,
                    ownerId,
                    List.copyOf(scenes),
                    List.copyOf(usedBy),
                    directory
            );
        }
    }
}
