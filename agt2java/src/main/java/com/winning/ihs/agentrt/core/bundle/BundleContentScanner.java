package com.winning.ihs.agentrt.core.bundle;

import com.winning.ihs.agentrt.core.dgspace.DgSpacePathResolver;
import com.winning.ihs.agentrt.core.skills.SkillFileParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
    * 数字空间资源目录扫描 — system / user 仓库内的 skills、mcp、a2ui 等
 */
public class BundleContentScanner {

    private static final Logger log = LoggerFactory.getLogger(BundleContentScanner.class);

    public List<BundleEntry> scanSkillRoots(Path skillsRoot, String bundleId, int priority) {
        List<BundleEntry> entries = new ArrayList<>();
        if (!Files.isDirectory(skillsRoot)) {
            return entries;
        }
        collectSkillFiles(skillsRoot, bundleId, priority, entries,
                name -> name.equals("SKILL.md") || name.endsWith(".skill.md"));
        return entries;
    }

    private void collectSkillFiles(Path root, String bundleId, int priority,
                                   List<BundleEntry> entries, Predicate<String> fileNameMatch) {
        try (var stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> fileNameMatch.test(p.getFileName().toString()))
                    .forEach(p -> entries.add(new BundleEntry(
                            BundleAssetType.SKILL,
                            inferSkillName(p),
                            p,
                            p.getParent(),
                            bundleId,
                            priority
                    )));
        } catch (IOException e) {
            log.warn("Failed to walk skill root {}: {}", root, e.getMessage());
        }
    }

    static String inferSkillName(Path skillFile) {
        SkillFileParser parser = new SkillFileParser();
        return parser.inferNameFromFile(skillFile);
    }

    public List<BundleEntry> scanA2uiRoots(Path a2uiRoot, String bundleId, int priority) {
        List<BundleEntry> entries = new ArrayList<>();
        if (!Files.isDirectory(a2uiRoot)) {
            return entries;
        }
        try (var stream = Files.list(a2uiRoot)) {
            for (Path child : stream.sorted().toList()) {
                if (Files.isRegularFile(child)) {
                    addFlatA2uiFile(child, bundleId, priority, entries);
                    continue;
                }
                if (!Files.isDirectory(child)) continue;
                String templateId = child.getFileName().toString();
                if (DgSpacePathResolver.isHiddenOrSharedDir(templateId)) continue;
                collectA2uiFiles(child, templateId, bundleId, priority, entries);
            }
        } catch (IOException e) {
            log.warn("Failed to scan a2ui root {}: {}", a2uiRoot, e.getMessage());
        }
        collectA2uiFiles(a2uiRoot, "root", bundleId, priority, entries);
        return entries;
    }

    private void addFlatA2uiFile(Path file, String bundleId, int priority, List<BundleEntry> entries) {
        String lower = file.getFileName().toString().toLowerCase();
        if (!lower.endsWith(".json") && !lower.endsWith(".yaml") && !lower.endsWith(".yml")) {
            return;
        }
        String templateId = file.getFileName().toString();
        int dot = templateId.lastIndexOf('.');
        if (dot > 0) templateId = templateId.substring(0, dot);
        entries.add(new BundleEntry(
                BundleAssetType.A2UI,
                templateId,
                file,
                file.getParent(),
                bundleId,
                priority
        ));
    }

    private void collectA2uiFiles(Path dir, String templateId, String bundleId, int priority,
                                  List<BundleEntry> entries) {
        if (!Files.isDirectory(dir)) return;
        try (var stream = Files.walk(dir, 3)) {
            for (Path file : stream.filter(Files::isRegularFile).toList()) {
                String lower = file.getFileName().toString().toLowerCase();
                if (lower.endsWith(".md")) continue;
                if (!lower.endsWith(".json") && !lower.endsWith(".yaml") && !lower.endsWith(".yml")) {
                    continue;
                }
                if (lower.endsWith("manifest.md") || lower.endsWith("schema.md") || lower.endsWith("preview.md")) {
                    continue;
                }
                String name = templateId + "/" + dir.relativize(file).toString().replace('\\', '/');
                entries.add(new BundleEntry(
                        BundleAssetType.A2UI,
                        name,
                        file,
                        dir,
                        bundleId,
                        priority
                ));
            }
        } catch (IOException e) {
            log.warn("Failed to walk a2ui dir {}: {}", dir, e.getMessage());
        }
    }

    public record A2uiScanDir(String bundleId, Path path) {}
}
