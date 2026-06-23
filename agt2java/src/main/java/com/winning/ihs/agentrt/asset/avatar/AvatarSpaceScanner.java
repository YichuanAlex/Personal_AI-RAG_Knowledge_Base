package com.winning.ihs.agentrt.asset.avatar;

import com.winning.ihs.agentrt.asset.space.DgSpacePaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** 扫描用户 doppel 仓下的 v2 分身：{@code {avatar}/.agent/agent.md}。 */
public final class AvatarSpaceScanner {

    private AvatarSpaceScanner() {}

    public static List<AvatarSpaceEntry> scan(Path userRepoRoot) throws IOException {
        if (!Files.isDirectory(userRepoRoot)) return List.of();
        List<AvatarSpaceEntry> result = new ArrayList<>();
        try (var stream = Files.list(userRepoRoot)) {
            for (Path dir : stream.filter(Files::isDirectory).toList()) {
                String dirName = dir.getFileName().toString();
                if (DgSpacePaths.isHiddenOrSharedDir(dirName)) continue;

                Path agentMd = DgSpacePaths.avatarAgentFile(userRepoRoot, dirName);
                if (Files.isRegularFile(agentMd)) {
                    result.add(new AvatarSpaceEntry(dirName, agentMd));
                }
            }
        }
        return result;
    }
}
