package com.winning.ihs.agentrt.asset.bundle;

import com.winning.ihs.agentrt.core.skills.SkillErrors;
import com.winning.ihs.agentrt.core.skills.SkillFileParser;
import com.winning.ihs.agentrt.core.skills.SkillInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Predicate;

/** 加载 bundle {@code skills/} → {@link SkillInfo}。 */
final class SkillAssetsLoader {

    private static final Logger log = LoggerFactory.getLogger(SkillAssetsLoader.class);
    private static final SkillFileParser PARSER = new SkillFileParser();

    private SkillAssetsLoader() {}

    static List<SkillInfo> load(Path bundleRoot, String bundleId) {
        Path skillsRoot = bundleRoot.resolve(BundleAssetType.SKILL.dirName());
        if (!Files.isDirectory(skillsRoot)) {
            return List.of();
        }
        LinkedHashMap<String, SkillInfo> byName = new LinkedHashMap<>();
        collectSkillFiles(skillsRoot, bundleId, byName,
                name -> name.equals("SKILL.md") || name.endsWith(".skill.md"));
        return List.copyOf(byName.values());
    }

    private static void collectSkillFiles(Path root, String bundleId,
                                          LinkedHashMap<String, SkillInfo> byName,
                                          Predicate<String> fileNameMatch) {
        try (var stream = Files.walk(root)) {
            for (Path file : stream.filter(Files::isRegularFile)
                    .filter(p -> fileNameMatch.test(p.getFileName().toString()))
                    .toList()) {
                try {
                    SkillInfo skill = PARSER.loadSkillFile(file, bundleId);
                    if (byName.containsKey(skill.getName())) {
                        log.warn("Duplicate skill {} in {}, skipping {}", skill.getName(), bundleId, file);
                        continue;
                    }
                    byName.put(skill.getName(), skill);
                } catch (SkillErrors.InvalidError | SkillErrors.NameMismatchError e) {
                    log.warn("Invalid skill {}: {}", file, e.getMessage());
                } catch (Exception e) {
                    log.warn("Failed to load skill {}: {}", file, e.getMessage());
                }
            }
        } catch (IOException e) {
            log.warn("Failed to walk skills root {}: {}", root, e.getMessage());
        }
    }
}
