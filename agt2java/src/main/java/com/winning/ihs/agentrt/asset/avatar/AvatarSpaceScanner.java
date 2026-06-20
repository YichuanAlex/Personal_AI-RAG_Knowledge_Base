package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.asset.dgspace.DgSpacePaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class AvatarSpaceScanner {

    private static final String INSTANCE_DIR = "instance";

    private AvatarSpaceScanner() {}

    public static List<AvatarSpaceEntry> scan(Path userRepoRoot) throws IOException {
        if (!Files.isDirectory(userRepoRoot)) return List.of();
        List<AvatarSpaceEntry> result = new ArrayList<>();
        try (var stream = Files.list(userRepoRoot)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                String dirName = dir.getFileName().toString();
                if (DgSpacePaths.isHiddenOrSharedDir(dirName)) continue;
                if (INSTANCE_DIR.equals(dirName)) continue;

                Path manifest = DgSpacePaths.avatarManifestFile(userRepoRoot, dirName);
                if (!Files.isRegularFile(manifest)) {
                    manifest = dir.resolve(DgSpacePaths.AGENT_CONFIG_DIR)
                            .resolve(DgSpacePaths.AVATAR_MANIFEST_FILE);
                }
                if (Files.isRegularFile(manifest)) {
                    result.add(new AvatarSpaceEntry(dirName, manifest, false, true));
                    continue;
                }

                Path primary = DgSpacePaths.avatarConfigFile(userRepoRoot, dirName);
                if (Files.isRegularFile(primary)) {
                    result.add(new AvatarSpaceEntry(dirName, primary, false, false));
                    continue;
                }
                Path dotAgent = dir.resolve(DgSpacePaths.AGENT_CONFIG_DIR);
                if (Files.isDirectory(dotAgent)) {
                    List<Path> mdFiles;
                    try (var mdStream = Files.list(dotAgent)) {
                        mdFiles = mdStream
                                .filter(Files::isRegularFile)
                                .filter(p -> p.getFileName().toString().endsWith(".md"))
                                .filter(p -> !DgSpacePaths.AVATAR_MANIFEST_FILE.equals(
                                        p.getFileName().toString()))
                                .sorted()
                                .toList();
                    }
                    if (!mdFiles.isEmpty()) {
                        result.add(new AvatarSpaceEntry(dirName, mdFiles.get(0), false, false));
                        continue;
                    }
                }
                Path legacyYaml = userRepoRoot.resolve(INSTANCE_DIR).resolve(dirName).resolve("avatar.yaml");
                if (Files.isRegularFile(legacyYaml)) {
                    result.add(new AvatarSpaceEntry(dirName, legacyYaml, true, false));
                }
            }
        }
        return result;
    }
}
