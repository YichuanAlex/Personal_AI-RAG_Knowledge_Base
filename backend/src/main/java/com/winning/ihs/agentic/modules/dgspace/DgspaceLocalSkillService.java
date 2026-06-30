package com.winning.ihs.agentic.modules.dgspace;

import com.winning.ihs.agentic.config.GitDspaceSyncProperties;
import com.winning.ihs.agentrt.asset.bundle.RuntimeSkillIndex;
import com.winning.ihs.agentrt.core.skills.SkillFileParser;
import com.winning.ihs.agentrt.core.skills.SkillMetadata;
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
import java.util.Optional;
import java.util.Set;

/**
 * 扫描本地 dgspace 目录中的 SKILL.md，供技能页「全部 / 已启用」Tab 使用。
 */
@Service
public class DgspaceLocalSkillService {

    private static final Logger log = LoggerFactory.getLogger(DgspaceLocalSkillService.class);

    private final GitDspaceSyncProperties props;
    private final Path dgspaceRepoRoot;
    private final SkillFileParser skillFileParser;

    public DgspaceLocalSkillService(GitDspaceSyncProperties props,
                                    SkillFileParser skillFileParser,
                                    @Value("${agentrt.dgspace.repo-root:./dgspace}") String dgspaceRepoRoot) {
        this.props = props;
        this.skillFileParser = skillFileParser;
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
            String directory,
            boolean loaded
    ) {}

    public record SkillMetadataDetail(
            String category,
            String trigger,
            List<String> tags,
            int priority,
            String model,
            String modelFallback,
            List<String> modelCapability,
            List<String> requiresMcp,
            List<String> requiresSkill,
            boolean hidden,
            boolean enabled,
            List<String> agents,
            String version,
            String systemPrompt
    ) {}

    public record LocalSkillDetail(
            String id,
            String name,
            String description,
            String status,
            String scope,
            String source,
            String ownerId,
            List<String> scenes,
            List<String> usedBy,
            String directory,
            boolean loaded,
            String body,
            SkillMetadataDetail metadata,
            List<String> files
    ) {}

    public List<LocalSkillItem> listSkills(String userCode) {
        LinkedHashMap<String, MutableSkill> merged = new LinkedHashMap<>();

        scanSkillsDir(dgspaceSystemSkillsRoot(), "system", null, null, "公共技能", merged);

        if (userCode != null && !userCode.isBlank()) {
            scanSkillsDir(dgspaceDoppelUserRoot(userCode).resolve("shared").resolve("skills"),
                    "user", userCode, userCode, "共享技能", merged);
            scanAgentLikeSkills(dgspaceDoppelUserRoot(userCode), "avatar", userCode, "分身技能", merged);
        }

        scanAgentLikeSkills(dgspaceAgentsRoot(), "agent", null, "智能体技能", merged);

        Path groupsRoot = dgspaceRoot().resolve("groups");
        scanAgentLikeSkills(groupsRoot, "group", null, "群组技能", merged);

        Set<String> loadedNames = RuntimeSkillIndex.loadedSkillNames(userCode);
        return merged.values().stream().map(skill -> skill.toItem(loadedNames)).toList();
    }

    /**
     * 读取单个技能目录详情：frontmatter 元数据、正文、附属文件列表。
     */
    public LocalSkillDetail getSkillDetail(String directory, String userCode) {
        Path skillDir = resolveSkillDirectory(directory);
        if (skillDir == null) {
            return null;
        }
        Path skillMd = skillDir.resolve("SKILL.md");
        try {
            String raw = Files.readString(skillMd);
            SkillFileParser.FrontmatterResult fm = skillFileParser.parseFrontmatter(raw);
            SkillMetadata metadata = fm.getMetadata() != null ? fm.getMetadata() : SkillMetadata.builder().build();
            String inferred = skillDir.getFileName().toString();
            String name = fm.getName() != null && !fm.getName().isBlank() ? fm.getName().trim() : inferred;
            String description = fm.getDescription() != null ? fm.getDescription().trim() : "";
            String dirStr = skillDir.toString();
            String status = resolveStatus(dirStr, name);
            String body = fm.getBodyContent() != null ? fm.getBodyContent().trim() : "";
            SkillMetadataDetail metadataDetail = toMetadataDetail(metadata);
            List<String> files = listSkillFiles(skillDir);

            Optional<LocalSkillItem> matched = listSkills(userCode).stream()
                    .filter(item -> dirStr.equals(item.directory()))
                    .findFirst();
            if (matched.isPresent()) {
                LocalSkillItem item = matched.get();
                return new LocalSkillDetail(
                        item.id(),
                        item.name(),
                        item.description(),
                        item.status(),
                        item.scope(),
                        item.source(),
                        item.ownerId(),
                        item.scenes(),
                        item.usedBy(),
                        item.directory(),
                        item.loaded(),
                        body,
                        metadataDetail,
                        files
                );
            }
            Set<String> loadedNames = RuntimeSkillIndex.loadedSkillNames(userCode);
            return new LocalSkillDetail(
                    name,
                    name,
                    description,
                    status,
                    "未知",
                    "unknown",
                    null,
                    List.of(),
                    List.of(),
                    dirStr,
                    loadedNames.contains(name),
                    body,
                    metadataDetail,
                    files
            );
        } catch (Exception e) {
            log.warn("Read skill detail failed: {} ({})", skillMd, e.getMessage());
            return null;
        }
    }

    private Path resolveSkillDirectory(String directory) {
        if (directory == null || directory.isBlank()) {
            return null;
        }
        Path dir = Path.of(directory.trim()).toAbsolutePath().normalize();
        if (!dir.startsWith(dgspaceRepoRoot)) {
            return null;
        }
        if (!Files.isDirectory(dir)) {
            return null;
        }
        if (!Files.isRegularFile(dir.resolve("SKILL.md"))) {
            return null;
        }
        return dir;
    }

    private static SkillMetadataDetail toMetadataDetail(SkillMetadata metadata) {
        return new SkillMetadataDetail(
                metadata.getCategory(),
                metadata.getTrigger(),
                metadata.getTags(),
                metadata.getPriority(),
                metadata.getModel(),
                metadata.getModelFallback(),
                metadata.getModelCapability(),
                metadata.getRequiresMcp(),
                metadata.getRequiresSkill(),
                metadata.isHidden(),
                metadata.isEnabled(),
                metadata.getAgents(),
                metadata.getVersion(),
                metadata.getSystemPrompt()
        );
    }

    private List<String> listSkillFiles(Path skillDir) {
        List<String> files = new ArrayList<>();
        try (var stream = Files.walk(skillDir)) {
            stream.filter(Files::isRegularFile)
                    .map(skillDir::relativize)
                    .map(path -> path.toString().replace('\\', '/'))
                    .sorted()
                    .forEach(files::add);
        } catch (Exception e) {
            log.warn("List skill files failed under {}: {}", skillDir, e.getMessage());
        }
        return files;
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
        walkSkillFiles(skillsRoot, skillMd -> {
            ParsedSkill skill = parseSkillFileLenient(skillMd);
            if (skill == null) {
                return;
            }
            mergeSkill(merged, skill, source, ownerId, scope, usedByLabel);
        });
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
                        walkSkillFiles(skillsDir, skillMd -> {
                            ParsedSkill skill = parseSkillFileLenient(skillMd);
                            if (skill == null) {
                                return;
                            }
                            mergeSkill(merged, skill, source, ownerId, scope, usedByLabel);
                        });
                    });
        } catch (Exception e) {
            log.warn("Scan {} skills failed: {}", source, e.getMessage());
        }
    }

    @FunctionalInterface
    private interface SkillFileConsumer {
        void accept(Path skillMd);
    }

    private void walkSkillFiles(Path root, SkillFileConsumer consumer) {
        if (!Files.isDirectory(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> "SKILL.md".equals(p.getFileName().toString()))
                    .forEach(consumer::accept);
        } catch (Exception e) {
            log.warn("Walk skill files failed under {}: {}", root, e.getMessage());
        }
    }

    /**
     * 列表展示用宽松解析：目录名与 frontmatter name 不一致时仍收录（WinCode 导入常见）。
     * 管理页展示全部磁盘技能，含 metadata.hidden（会话技能 picker 仍由 Runtime 侧过滤）。
     */
    private ParsedSkill parseSkillFileLenient(Path skillMd) {
        try {
            String raw = Files.readString(skillMd);
            SkillFileParser.FrontmatterResult fm = skillFileParser.parseFrontmatter(raw);
            SkillMetadata metadata = fm.getMetadata() != null ? fm.getMetadata() : SkillMetadata.builder().build();
            String inferred = inferSkillDirName(skillMd);
            String name = fm.getName() != null && !fm.getName().isBlank() ? fm.getName().trim() : inferred;
            String description = fm.getDescription() != null ? fm.getDescription().trim() : "";
            String directory = skillMd.getParent() != null ? skillMd.getParent().toString() : "";
            String status = resolveStatus(directory, name);
            return new ParsedSkill(name, description, directory, status, metadata);
        } catch (Exception e) {
            log.warn("Parse skill file failed: {} ({})", skillMd, e.getMessage());
            return null;
        }
    }

    private static String inferSkillDirName(Path skillMd) {
        return skillMd.getParent() != null ? skillMd.getParent().getFileName().toString() : skillMd.toString();
    }

    private record ParsedSkill(
            String name,
            String description,
            String directory,
            String status,
            SkillMetadata metadata
    ) {}

    private void mergeSkill(LinkedHashMap<String, MutableSkill> merged,
                            ParsedSkill skill,
                            String source,
                            String ownerId,
                            String scope,
                            String usedByLabel) {
        List<String> tags = skill.metadata().getTags();
        List<String> agents = skill.metadata().getAgents();

        MutableSkill existing = merged.get(skill.name());
        if (existing == null) {
            MutableSkill created = new MutableSkill(skill);
            created.scope = scope;
            created.source = source;
            created.ownerId = ownerId;
            if (usedByLabel != null && !usedByLabel.isBlank()) {
                created.usedBy.add(usedByLabel);
            }
            if (!agents.isEmpty()) {
                created.usedBy.addAll(agents);
            }
            if (!tags.isEmpty()) {
                created.scenes.addAll(tags);
            }
            merged.put(skill.name(), created);
            return;
        }

        existing.merge(skill.status(), scope, source, ownerId, usedByLabel, agents, tags);
    }

    private String resolveStatus(String directory, String name) {
        String rawStatus = readRawStatus(directory);
        if (rawStatus != null) {
            return mapStatus(rawStatus);
        }
        String normalized = name != null ? name.toLowerCase(Locale.ROOT) : "";
        if (normalized.contains("-test") || normalized.endsWith("test")) {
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

    private Path dgspaceSystemSkillsRoot() {
        return dgspaceRoot().resolve(props.getSystem().getLocal()).resolve("skills");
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

        private MutableSkill(ParsedSkill skill) {
            this.id = skill.name();
            this.name = skill.name();
            this.description = skill.description() != null ? skill.description() : "";
            this.directory = skill.directory();
            this.status = skill.status();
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
                case "共享技能" -> 1;
                case "智能体技能" -> 2;
                case "分身技能" -> 3;
                case "群组技能" -> 4;
                default -> 5;
            };
        }

        private LocalSkillItem toItem(Set<String> loadedNames) {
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
                    directory,
                    loadedNames.contains(name)
            );
        }
    }
}
