package com.winning.ihs.agentrt.asset.avatar;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** 分身仓库扫描与 {@link AvatarInfo} 构建。 */
public final class AvatarConfigLoader {

    private static final Logger log = LoggerFactory.getLogger(AvatarConfigLoader.class);

    private AvatarConfigLoader() {}

    public static List<AvatarInfo> loadAvatars(Path userRepoPath, String userId) {
        try {
            List<AvatarSpaceEntry> entries = AvatarSpaceScanner.scan(userRepoPath);
            List<AvatarInfo> result = new ArrayList<>();
            for (AvatarSpaceEntry entry : entries) {
                AvatarInfo info = AvatarAgentLoader.load(entry, userId);
                if (info != null) result.add(info);
            }
            return result;
        } catch (IOException e) {
            log.warn("Failed to scan avatars under {}: {}", userRepoPath, e.getMessage());
            return List.of();
        }
    }
}
