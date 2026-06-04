package com.winning.ihs.agentrt.core.digitalspace;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class AvatarSpaceScanner {

    private static final String INSTANCE_DIR = "instance";

    private AvatarSpaceScanner() {}

    public record Entry(String avatarDir, Path configFile, boolean legacy, boolean manifest) {}

    public static List<Entry> scan(Path userRepoRoot) throws IOException {
        if (!Files.isDirectory(userRepoRoot)) return List.of();
        List<Entry> result = new ArrayList<>();
        try (var stream = Files.list(userRepoRoot)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                String dirName = dir.getFileName().toString();
                if (DigitalSpacePathResolver.isHiddenOrResourceDir(dirName)) continue;
                if (INSTANCE_DIR.equals(dirName)) continue;

                Path manifest = DigitalSpacePathResolver.avatarManifestFile(userRepoRoot, dirName);
                if (!Files.isRegularFile(manifest)) {
                    manifest = dir.resolve(DigitalSpacePathResolver.AGENT_CONFIG_DIR)
                            .resolve(DigitalSpacePathResolver.AVATAR_MANIFEST_FILE);
                }
                if (Files.isRegularFile(manifest)) {
                    result.add(new Entry(dirName, manifest, false, true));
                    continue;
                }

                Path primary = DigitalSpacePathResolver.avatarConfigFile(userRepoRoot, dirName);
                if (Files.isRegularFile(primary)) {
                    result.add(new Entry(dirName, primary, false, false));
                    continue;
                }
                Path dotAgent = dir.resolve(DigitalSpacePathResolver.AGENT_CONFIG_DIR);
                if (Files.isDirectory(dotAgent)) {
                    List<Path> mdFiles;
                    try (var mdStream = Files.list(dotAgent)) {
                        mdFiles = mdStream
                                .filter(Files::isRegularFile)
                                .filter(p -> p.getFileName().toString().endsWith(".md"))
                                .filter(p -> !DigitalSpacePathResolver.AVATAR_MANIFEST_FILE.equals(
                                        p.getFileName().toString()))
                                .sorted()
                                .toList();
                    }
                    if (!mdFiles.isEmpty()) {
                        result.add(new Entry(dirName, mdFiles.get(0), false, false));
                        continue;
                    }
                }
                Path legacyYaml = userRepoRoot.resolve(INSTANCE_DIR).resolve(dirName).resolve("avatar.yaml");
                if (Files.isRegularFile(legacyYaml)) {
                    result.add(new Entry(dirName, legacyYaml, true, false));
                }
            }
        }
        return result;
    }
}
